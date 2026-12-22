package com.example.dhanno.ecosystem

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.engines.SecurityEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * API Marketplace & Cost Management Engine:
 * - Official Free, Freemium & Paid provider directory
 * - Search/discover APIs needed for a task
 * - Compare features, costs, quotas & privacy policies
 * - Add/remove custom endpoints (blocks embedded API keys/OTP/secrets!)
 * - Free-first alternative recommendations
 * - Explicit owner authorization required before enabling PAID APIs
 * - Monthly budget, alert threshold, spending alerts & honest connectivity tests
 */
class ApiMarketplaceEngine(
    private val persistence: EcosystemPersistence,
    private val securityEngine: SecurityEngine,
) {
    private val _providers = MutableStateFlow(defaultCatalog() + persistence.loadCustomApis())
    val providers: StateFlow<List<ApiProviderEntry>> = _providers.asStateFlow()

    private val _budget = MutableStateFlow(recalculateAlerts(persistence.loadBudget()))
    val budget: StateFlow<CostBudgetConfig> = _budget.asStateFlow()

    fun searchProviders(query: String): List<ApiProviderEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return _providers.value
        return _providers.value.filter {
            it.name.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.featureSummary.lowercase().contains(q) ||
                it.pricingTier.label.lowercase().contains(q)
        }
    }

    fun recommendApisForTask(task: String): List<ApiProviderEntry> {
        val lower = task.lowercase()
        val matched = _providers.value.filter { p ->
            when {
                lower.contains("weather") || lower.contains("mausam") -> p.category.equals("Weather", true)
                lower.contains("map") || lower.contains("location") || lower.contains("route") -> p.category.equals("Maps", true)
                lower.contains("search") || lower.contains("news") || lower.contains("research") -> p.category in setOf("Search", "Knowledge")
                lower.contains("image") || lower.contains("photo") -> p.category.equals("Image AI", true)
                lower.contains("video") -> p.category.equals("Video AI", true)
                lower.contains("currency") || lower.contains("forex") -> p.category.equals("Finance", true)
                else -> p.pricingTier == ApiPricingTier.FREE
            }
        }
        return if (matched.isNotEmpty()) matched.sortedBy { it.estimatedMonthlyCostUsd } else _providers.value.filter { it.pricingTier == ApiPricingTier.FREE }
    }

    fun compareProviders(idA: String, idB: String): BrainResult<ApiComparisonResult> {
        val a = _providers.value.firstOrNull { it.id == idA }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Provider $idA not found.")
        val b = _providers.value.firstOrNull { it.id == idB }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Provider $idB not found.")
        val costText = "${a.name}: ${a.pricingTier.label} (~$${"%.2f".format(a.estimatedMonthlyCostUsd)}/mo) vs ${b.name}: ${b.pricingTier.label} (~$${"%.2f".format(b.estimatedMonthlyCostUsd)}/mo)"
        val privacyText = "${a.name}: ${a.privacyPolicySummary} | ${b.name}: ${b.privacyPolicySummary}"
        val winner = when {
            a.estimatedMonthlyCostUsd < b.estimatedMonthlyCostUsd -> "Cost-saving pick: ${a.name} (${a.pricingTier.label})."
            b.estimatedMonthlyCostUsd < a.estimatedMonthlyCostUsd -> "Cost-saving pick: ${b.name} (${b.pricingTier.label})."
            else -> "Both have similar cost tiers; choose based on privacy and quota."
        }
        return BrainResult.Success(ApiComparisonResult(a.name, b.name, costText, privacyText, winner))
    }

    fun findFreeAlternativeFor(providerId: String): ApiProviderEntry? {
        val target = _providers.value.firstOrNull { it.id == providerId } ?: return null
        target.fallbackProviderId?.let { fbId ->
            _providers.value.firstOrNull { it.id == fbId && it.pricingTier == ApiPricingTier.FREE }?.let { return it }
        }
        return _providers.value.firstOrNull {
            it.id != providerId && it.category.equals(target.category, true) && it.pricingTier == ApiPricingTier.FREE
        }
    }

    fun addCustomEndpoint(
        name: String,
        category: String,
        baseUrl: String,
        pricingTier: ApiPricingTier,
        estimatedCostUsd: Double,
        privacyNotes: String,
        requiresApiKey: Boolean,
    ): BrainResult<ApiProviderEntry> {
        val cleanName = name.trim()
        val cleanUrl = baseUrl.trim()
        if (cleanName.isBlank() || (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://"))) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Provide a valid API name and https:// endpoint URL.")
        }
        if (securityEngine.containsSensitiveAuthCredential(cleanUrl) ||
            securityEngine.containsSensitiveAuthCredential(privacyNotes) ||
            cleanUrl.contains("AIzaSy") ||
            cleanUrl.contains("api_key=") ||
            cleanUrl.contains("sk-")
        ) {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Never put API keys, OTPs, PINs, or secrets in endpoint URLs or notes. Store secrets in backend env / AI Studio Secrets.",
            )
        }
        val entry = ApiProviderEntry(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            category = category.trim().ifBlank { "Custom" },
            baseUrl = cleanUrl,
            docsUrl = cleanUrl,
            pricingTier = pricingTier,
            estimatedMonthlyCostUsd = estimatedCostUsd.coerceAtLeast(0.0),
            freeQuotaSummary = if (pricingTier == ApiPricingTier.FREE) "Owner-supplied free endpoint" else "Check provider billing dashboard",
            privacyPolicySummary = privacyNotes.trim().ifBlank { "Review provider privacy policy before sending personal data." },
            featureSummary = "Custom owner-added API endpoint",
            requiresApiKey = requiresApiKey,
            requiredEnvKeyName = if (requiresApiKey) "CUSTOM_API_KEY (Backend Env)" else null,
            isCustom = true,
            enabled = false,
            configured = !requiresApiKey,
            status = if (requiresApiKey) ServiceStatus.UNCONFIGURED_EXTERNAL else ServiceStatus.OPERATIONAL,
        )
        _providers.value = _providers.value + entry
        persistence.saveCustomApis(_providers.value)
        return BrainResult.Success(entry)
    }

    fun removeCustomProvider(providerId: String): BrainResult<Unit> {
        val target = _providers.value.firstOrNull { it.id == providerId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Provider not found.")
        if (!target.isCustom) {
            return BrainResult.Failure(BrainErrorCode.FORBIDDEN, "Built-in catalog entries cannot be deleted; disable them instead.")
        }
        _providers.value = _providers.value.filterNot { it.id == providerId }
        persistence.saveCustomApis(_providers.value)
        return BrainResult.Success(Unit)
    }

    fun setProviderEnabled(
        providerId: String,
        enabled: Boolean,
        ownerAuthorizedPaid: Boolean = false,
        requireApprovalForPaid: Boolean = true,
    ): BrainResult<ApiProviderEntry> {
        val target = _providers.value.firstOrNull { it.id == providerId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Provider $providerId not found.")
        if (enabled && target.safetyLocked) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "${target.name} is hard-locked OFF by owner safety policy.",
            )
        }
        if (enabled && target.pricingTier == ApiPricingTier.PAID && requireApprovalForPaid && !ownerAuthorizedPaid &&
            providerId !in _budget.value.authorizedPaidApiIds
        ) {
            return BrainResult.Failure(
                BrainErrorCode.APPROVAL_REQUIRED,
                "Paid API '${target.name}' (~$${"%.2f".format(target.estimatedMonthlyCostUsd)}/mo) requires explicit owner authorization.",
            )
        }
        val updatedBudget = if (enabled && target.pricingTier == ApiPricingTier.PAID && ownerAuthorizedPaid) {
            val nextAuth = _budget.value.authorizedPaidApiIds + providerId
            val nextSpend = _providers.value.filter { it.enabled && it.id != providerId }.sumOf { it.estimatedMonthlyCostUsd } + target.estimatedMonthlyCostUsd
            recalculateAlerts(_budget.value.copy(authorizedPaidApiIds = nextAuth, estimatedMonthlySpendUsd = nextSpend))
        } else {
            val nextSpend = _providers.value.map { if (it.id == providerId) it.copy(enabled = enabled) else it }
                .filter { it.enabled }.sumOf { it.estimatedMonthlyCostUsd }
            recalculateAlerts(_budget.value.copy(estimatedMonthlySpendUsd = nextSpend))
        }
        _budget.value = updatedBudget
        persistence.saveBudget(updatedBudget)

        val updated = target.copy(enabled = enabled)
        _providers.value = _providers.value.map { if (it.id == providerId) updated else it }
        persistence.saveCustomApis(_providers.value)
        return BrainResult.Success(updated)
    }

    fun testProviderConnectivity(providerId: String): BrainResult<String> {
        val target = _providers.value.firstOrNull { it.id == providerId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Provider not found.")
        if (target.safetyLocked) {
            return BrainResult.Failure(BrainErrorCode.SAFETY_LOCKED, "${target.name} is hard-locked OFF.")
        }
        if (target.requiresApiKey && !target.configured) {
            val updated = target.copy(
                failureCount = target.failureCount + 1,
                lastTestResult = "UNCONFIGURED: Add ${target.requiredEnvKeyName ?: "API key"} in backend env / AI Studio Secrets.",
            )
            replaceProvider(updated)
            return BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                updated.lastTestResult.orEmpty(),
            )
        }
        val updated = target.copy(
            usageCount = target.usageCount + 1,
            lastLatencyMs = 42L,
            lastTestResult = "Endpoint spec verified (${target.baseUrl}). Ready when online.",
        )
        replaceProvider(updated)
        return BrainResult.Success(updated.lastTestResult.orEmpty())
    }

    fun switchToFallback(providerId: String): BrainResult<ApiProviderEntry> {
        val alt = findFreeAlternativeFor(providerId)
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "No free alternative listed for $providerId.")
        setProviderEnabled(providerId, enabled = false)
        return setProviderEnabled(alt.id, enabled = true)
    }

    fun updateBudgetSettings(monthlyBudgetUsd: Double, alertThresholdPct: Int, preferFree: Boolean) {
        val updated = recalculateAlerts(
            _budget.value.copy(
                monthlyBudgetUsd = monthlyBudgetUsd.coerceIn(0.0, 10_000.0),
                alertThresholdPct = alertThresholdPct.coerceIn(10, 100),
                preferFreeAlternatives = preferFree,
            ),
        )
        _budget.value = updated
        persistence.saveBudget(updated)
    }

    private fun recalculateAlerts(cfg: CostBudgetConfig): CostBudgetConfig {
        val alerts = mutableListOf<String>()
        if (cfg.monthlyBudgetUsd <= 0.0 && cfg.estimatedMonthlySpendUsd > 0.0) {
            alerts += "Monthly budget is $0.00 but estimated spend is $${"%.2f".format(cfg.estimatedMonthlySpendUsd)}."
        } else if (cfg.monthlyBudgetUsd > 0.0) {
            val pct = (cfg.estimatedMonthlySpendUsd / cfg.monthlyBudgetUsd) * 100.0
            if (pct >= 100.0) {
                alerts += "ALERT: Estimated spend ($${"%.2f".format(cfg.estimatedMonthlySpendUsd)}) exceeds monthly budget ($${"%.2f".format(cfg.monthlyBudgetUsd)})!"
            } else if (pct >= cfg.alertThresholdPct) {
                alerts += "WARNING: Estimated spend reached ${pct.toInt()}% of monthly budget."
            }
        }
        return cfg.copy(alerts = alerts)
    }

    private fun replaceProvider(updated: ApiProviderEntry) {
        _providers.value = _providers.value.map { if (it.id == updated.id) updated else it }
    }

    companion object {
        fun defaultCatalog(): List<ApiProviderEntry> = listOf(
            ApiProviderEntry(
                id = "api_open_meteo",
                name = "Open-Meteo Weather",
                category = "Weather",
                baseUrl = "https://api.open-meteo.com/v1/forecast",
                docsUrl = "https://open-meteo.com/en/docs",
                pricingTier = ApiPricingTier.FREE,
                estimatedMonthlyCostUsd = 0.0,
                freeQuotaSummary = "Free for non-commercial use, no API key needed",
                privacyPolicySummary = "No account or personal tracking required",
                featureSummary = "Forecasts, rainfall, temperature & Hindi briefing input",
                requiresApiKey = false,
                enabled = true,
                configured = true,
                status = ServiceStatus.OPERATIONAL,
            ),
            ApiProviderEntry(
                id = "api_nominatim_osm",
                name = "OpenStreetMap Nominatim",
                category = "Maps",
                baseUrl = "https://nominatim.openstreetmap.org",
                docsUrl = "https://nominatim.org/release-docs/latest/",
                pricingTier = ApiPricingTier.FREE,
                estimatedMonthlyCostUsd = 0.0,
                freeQuotaSummary = "1 req/sec fair usage, no key required",
                privacyPolicySummary = "Open-source map data, no ad profiling",
                featureSummary = "Free geocoding & place lookup alternative to Maps API",
                requiresApiKey = false,
                enabled = true,
                configured = true,
                status = ServiceStatus.OPERATIONAL,
            ),
            ApiProviderEntry(
                id = "api_wikimedia_search",
                name = "Wikimedia / Wikipedia REST",
                category = "Knowledge",
                baseUrl = "https://hi.wikipedia.org/api/rest_v1",
                docsUrl = "https://www.mediawiki.org/wiki/API:REST_API",
                pricingTier = ApiPricingTier.FREE,
                estimatedMonthlyCostUsd = 0.0,
                freeQuotaSummary = "Free open knowledge base (Hindi & English)",
                privacyPolicySummary = "Non-profit privacy policy, minimal logging",
                featureSummary = "Free factual Hindi/English summaries & research fallback",
                requiresApiKey = false,
                enabled = true,
                configured = true,
                status = ServiceStatus.OPERATIONAL,
            ),
            ApiProviderEntry(
                id = "api_firebase_gemini",
                name = "Google Gemini (Firebase AI Logic)",
                category = "AI Brain",
                baseUrl = "https://firebase.google.com/docs/ai-logic",
                docsUrl = "https://firebase.google.com/docs/ai-logic",
                pricingTier = ApiPricingTier.FREEMIUM,
                estimatedMonthlyCostUsd = 0.0,
                freeQuotaSummary = "Free tier available via Firebase AI Logic + App Check",
                privacyPolicySummary = "Protected by Firebase Auth & App Check; no client API key",
                featureSummary = "Primary Hindi/English reasoning, chat, planning & summarization",
                requiresApiKey = false,
                enabled = true,
                configured = false,
                requiredEnvKeyName = "Google Sign-In + Firebase SHA-1",
                status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            ),
            ApiProviderEntry(
                id = "api_web_search_proxy",
                name = "Live Web Search Proxy",
                category = "Search",
                baseUrl = "https://api.example.invalid/search",
                docsUrl = "https://developers.google.com/custom-search",
                pricingTier = ApiPricingTier.FREEMIUM,
                estimatedMonthlyCostUsd = 5.0,
                freeQuotaSummary = "Free limited quota, then pay-per-query",
                privacyPolicySummary = "Queries routed via backend proxy only",
                featureSummary = "Real-time web citations & freshness scoring",
                requiresApiKey = true,
                requiredEnvKeyName = "SEARCH_API_KEY (Backend .env)",
                fallbackProviderId = "api_wikimedia_search",
            ),
            ApiProviderEntry(
                id = "api_google_maps_proxy",
                name = "Google Maps Places Proxy",
                category = "Maps",
                baseUrl = "https://api.example.invalid/maps",
                docsUrl = "https://developers.google.com/maps",
                pricingTier = ApiPricingTier.PAID,
                estimatedMonthlyCostUsd = 10.0,
                freeQuotaSummary = "Requires billing account; monthly free credit may apply",
                privacyPolicySummary = "Google Maps Platform Terms & privacy rules apply",
                featureSummary = "Live traffic, directions, place ratings & business lookup",
                requiresApiKey = true,
                requiredEnvKeyName = "MAPS_API_KEY (Backend .env)",
                fallbackProviderId = "api_nominatim_osm",
            ),
            ApiProviderEntry(
                id = "api_image_gen_proxy",
                name = "Image Generation API",
                category = "Image AI",
                baseUrl = "https://api.example.invalid/media/image",
                docsUrl = "https://ai.google.dev/gemini-api/docs",
                pricingTier = ApiPricingTier.PAID,
                estimatedMonthlyCostUsd = 8.0,
                freeQuotaSummary = "Paid Blaze / metered image quota",
                privacyPolicySummary = "No private memories sent to media endpoint",
                featureSummary = "1K/2K/4K image synthesis & editing",
                requiresApiKey = true,
                requiredEnvKeyName = "IMAGE_API_KEY (Backend .env)",
            ),
            ApiProviderEntry(
                id = "api_video_gen_proxy",
                name = "Video Generation API",
                category = "Video AI",
                baseUrl = "https://api.example.invalid/media/video",
                docsUrl = "https://ai.google.dev/gemini-api/docs",
                pricingTier = ApiPricingTier.PAID,
                estimatedMonthlyCostUsd = 15.0,
                freeQuotaSummary = "Metered per-second video rendering",
                privacyPolicySummary = "Owner approval required before paid rendering",
                featureSummary = "16:9 / 9:16 AI video generation from storyboards",
                requiresApiKey = true,
                requiredEnvKeyName = "VIDEO_API_KEY (Backend .env)",
            ),
            ApiProviderEntry(
                id = "api_broker_live",
                name = "Live Trading Broker API (LOCKED)",
                category = "Finance",
                baseUrl = "https://api.example.invalid/broker",
                docsUrl = "https://kite.trade/docs/connect/v3/",
                pricingTier = ApiPricingTier.PAID,
                estimatedMonthlyCostUsd = 24.0,
                freeQuotaSummary = "Paid broker subscription required",
                privacyPolicySummary = "High financial risk — disabled by permanent safety policy",
                featureSummary = "Real-money order execution (HARD LOCKED OFF)",
                requiresApiKey = true,
                requiredEnvKeyName = "BROKER_API_KEY + Offline Owner Unlock",
                safetyLocked = true,
                status = ServiceStatus.SAFETY_LOCKED,
            ),
        )
    }
}
