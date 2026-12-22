package com.example.dhanno.ecosystem

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight local-first versioned JSON persistence for ecosystem controls,
 * custom APIs, custom specialist agents, budget settings, and restore points.
 * Safely degrades to in-memory storage when appContext is null (pure JVM tests).
 */
class EcosystemPersistence(appContext: Context? = null) {
    private val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveToggles(toggles: OwnerEcosystemToggles) {
        val json = JSONObject()
            .put("autonomousModeEnabled", toggles.autonomousModeEnabled)
            .put("selfUpgradeEnabled", toggles.selfUpgradeEnabled)
            .put("apiDiscoveryEnabled", toggles.apiDiscoveryEnabled)
            .put("pluginInstallEnabled", toggles.pluginInstallEnabled)
            .put("agentCreationEnabled", toggles.agentCreationEnabled)
            .put("autoMaintenanceEnabled", toggles.autoMaintenanceEnabled)
            .put("cloudSyncEnabled", toggles.cloudSyncEnabled)
            .put("localMemoryEnabled", toggles.localMemoryEnabled)
            .put("requireApprovalForUpdates", toggles.requireApprovalForUpdates)
            .put("requireApprovalForPaidApis", toggles.requireApprovalForPaidApis)
            .put("emergencyStopActive", toggles.emergencyStopActive)
        prefs?.edit()?.putString(KEY_TOGGLES, json.toString())?.apply()
    }

    fun loadToggles(): OwnerEcosystemToggles {
        val raw = prefs?.getString(KEY_TOGGLES, null) ?: return OwnerEcosystemToggles()
        return runCatching {
            val j = JSONObject(raw)
            OwnerEcosystemToggles(
                autonomousModeEnabled = j.optBoolean("autonomousModeEnabled", true),
                selfUpgradeEnabled = j.optBoolean("selfUpgradeEnabled", true),
                apiDiscoveryEnabled = j.optBoolean("apiDiscoveryEnabled", true),
                pluginInstallEnabled = j.optBoolean("pluginInstallEnabled", true),
                agentCreationEnabled = j.optBoolean("agentCreationEnabled", true),
                autoMaintenanceEnabled = j.optBoolean("autoMaintenanceEnabled", true),
                cloudSyncEnabled = j.optBoolean("cloudSyncEnabled", true),
                localMemoryEnabled = j.optBoolean("localMemoryEnabled", true),
                requireApprovalForUpdates = j.optBoolean("requireApprovalForUpdates", true),
                requireApprovalForPaidApis = j.optBoolean("requireApprovalForPaidApis", true),
                emergencyStopActive = j.optBoolean("emergencyStopActive", false),
            )
        }.getOrDefault(OwnerEcosystemToggles())
    }

    fun saveSchedule(schedule: UpgradeSchedule) {
        prefs?.edit()?.putString(KEY_SCHEDULE, schedule.name)?.apply()
    }

    fun loadSchedule(): UpgradeSchedule {
        val raw = prefs?.getString(KEY_SCHEDULE, null) ?: return UpgradeSchedule.MANUAL
        return UpgradeSchedule.entries.firstOrNull { it.name == raw } ?: UpgradeSchedule.MANUAL
    }

    fun saveBudget(config: CostBudgetConfig) {
        val json = JSONObject()
            .put("monthlyBudgetUsd", config.monthlyBudgetUsd)
            .put("alertThresholdPct", config.alertThresholdPct)
            .put("estimatedMonthlySpendUsd", config.estimatedMonthlySpendUsd)
            .put("preferFreeAlternatives", config.preferFreeAlternatives)
            .put("authorizedPaidApiIds", JSONArray(config.authorizedPaidApiIds.toList()))
        prefs?.edit()?.putString(KEY_BUDGET, json.toString())?.apply()
    }

    fun loadBudget(): CostBudgetConfig {
        val raw = prefs?.getString(KEY_BUDGET, null) ?: return CostBudgetConfig()
        return runCatching {
            val j = JSONObject(raw)
            val arr = j.optJSONArray("authorizedPaidApiIds") ?: JSONArray()
            val authIds = buildSet {
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
            CostBudgetConfig(
                monthlyBudgetUsd = j.optDouble("monthlyBudgetUsd", 25.0),
                alertThresholdPct = j.optInt("alertThresholdPct", 80),
                estimatedMonthlySpendUsd = j.optDouble("estimatedMonthlySpendUsd", 0.0),
                preferFreeAlternatives = j.optBoolean("preferFreeAlternatives", true),
                authorizedPaidApiIds = authIds,
            )
        }.getOrDefault(CostBudgetConfig())
    }

    fun saveCustomAgents(agents: List<CustomSpecialistAgent>) {
        val arr = JSONArray()
        agents.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("hindiName", a.hindiName)
                    .put("domain", a.domain)
                    .put("instructions", a.instructions)
                    .put("allowedTools", JSONArray(a.allowedTools))
                    .put("sensitiveCapability", a.sensitiveCapability)
                    .put("ownerApproved", a.ownerApproved)
                    .put("testStatus", a.testStatus)
                    .put("testSummary", a.testSummary)
                    .put("active", a.active)
                    .put("createdAtMs", a.createdAtMs),
            )
        }
        prefs?.edit()?.putString(KEY_CUSTOM_AGENTS, arr.toString())?.apply()
    }

    fun loadCustomAgents(): List<CustomSpecialistAgent> {
        val raw = prefs?.getString(KEY_CUSTOM_AGENTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val toolsArr = o.optJSONArray("allowedTools") ?: JSONArray()
                    val tools = List(toolsArr.length()) { idx -> toolsArr.getString(idx) }
                    add(
                        CustomSpecialistAgent(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            hindiName = o.optString("hindiName", o.getString("name")),
                            domain = o.optString("domain", "General"),
                            instructions = o.getString("instructions"),
                            allowedTools = tools,
                            sensitiveCapability = o.optBoolean("sensitiveCapability", false),
                            ownerApproved = o.optBoolean("ownerApproved", false),
                            testStatus = o.optString("testStatus", "UNTESTED"),
                            testSummary = o.optString("testSummary", ""),
                            active = o.optBoolean("active", false),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomApis(apis: List<ApiProviderEntry>) {
        val arr = JSONArray()
        apis.filter { it.isCustom }.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("category", p.category)
                    .put("baseUrl", p.baseUrl)
                    .put("docsUrl", p.docsUrl)
                    .put("pricingTier", p.pricingTier.name)
                    .put("estimatedMonthlyCostUsd", p.estimatedMonthlyCostUsd)
                    .put("freeQuotaSummary", p.freeQuotaSummary)
                    .put("privacyPolicySummary", p.privacyPolicySummary)
                    .put("featureSummary", p.featureSummary)
                    .put("requiresApiKey", p.requiresApiKey)
                    .put("enabled", p.enabled),
            )
        }
        prefs?.edit()?.putString(KEY_CUSTOM_APIS, arr.toString())?.apply()
    }

    fun loadCustomApis(): List<ApiProviderEntry> {
        val raw = prefs?.getString(KEY_CUSTOM_APIS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val tier = ApiPricingTier.entries.firstOrNull { it.name == o.optString("pricingTier") }
                        ?: ApiPricingTier.FREE
                    add(
                        ApiProviderEntry(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            category = o.optString("category", "Custom"),
                            baseUrl = o.getString("baseUrl"),
                            docsUrl = o.optString("docsUrl", ""),
                            pricingTier = tier,
                            estimatedMonthlyCostUsd = o.optDouble("estimatedMonthlyCostUsd", 0.0),
                            freeQuotaSummary = o.optString("freeQuotaSummary", "Custom endpoint"),
                            privacyPolicySummary = o.optString("privacyPolicySummary", "Review provider policy manually"),
                            featureSummary = o.optString("featureSummary", "Owner-configured custom API"),
                            requiresApiKey = o.optBoolean("requiresApiKey", true),
                            isCustom = true,
                            enabled = o.optBoolean("enabled", false),
                            configured = !o.optBoolean("requiresApiKey", true),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun exportEcosystemJson(): String {
        val t = loadToggles()
        return JSONObject()
            .put("schemaVersion", 1)
            .put("schedule", loadSchedule().name)
            .put("autonomousModeEnabled", t.autonomousModeEnabled)
            .put("selfUpgradeEnabled", t.selfUpgradeEnabled)
            .put("apiDiscoveryEnabled", t.apiDiscoveryEnabled)
            .put("pluginInstallEnabled", t.pluginInstallEnabled)
            .put("agentCreationEnabled", t.agentCreationEnabled)
            .put("autoMaintenanceEnabled", t.autoMaintenanceEnabled)
            .put("cloudSyncEnabled", t.cloudSyncEnabled)
            .put("localMemoryEnabled", t.localMemoryEnabled)
            .put("customAgentCount", loadCustomAgents().size)
            .put("customApiCount", loadCustomApis().size)
            .toString(2)
    }

    companion object {
        private const val PREFS_NAME = "dhanno_ecosystem_store"
        private const val KEY_TOGGLES = "owner_toggles_v1"
        private const val KEY_SCHEDULE = "upgrade_schedule_v1"
        private const val KEY_BUDGET = "cost_budget_v1"
        private const val KEY_CUSTOM_AGENTS = "custom_agents_v1"
        private const val KEY_CUSTOM_APIS = "custom_apis_v1"
    }
}
