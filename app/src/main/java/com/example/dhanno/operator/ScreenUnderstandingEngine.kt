package com.example.dhanno.operator

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ScreenDataRetention(val label: String) {
    NEVER_SAVE("Never Save"),
    EPHEMERAL_ONLY("In-Memory Only"),
    SESSION_ONLY("Clear When Session Ends"),
}

data class ScreenAnalysisResult(
    val packageName: String,
    val blockedSensitive: Boolean,
    val detectedElements: List<String>,
    val detectedErrors: List<String>,
    val contextSummary: String,
    val recommendedNextAction: String,
    val requiresApprovalBeforeAction: Boolean,
)

data class ScreenGuardConfig(
    val globalEnabled: Boolean = false,
    val activeSharingIndicator: Boolean = false,
    val retention: ScreenDataRetention = ScreenDataRetention.NEVER_SAVE,
    val sensitiveScreenProtection: Boolean = true,
    val allowedPackages: Set<String> = setOf("com.android.chrome", "com.google.android.apps.maps"),
)

/**
 * Controlled Live Screen Understanding Subsystem:
 * - Global OFF by default; requires explicit opt-in & Accessibility/MediaProjection consent
 * - Automatic sensitive-screen blocking (banking, UPI, OTP, password, authentication screens)
 * - Per-app allowlist, retention controls, live sharing indicator & instant stop
 * - ZERO hidden surveillance, keylogging, or credential extraction!
 */
class ScreenUnderstandingEngine {
    private val _config = MutableStateFlow(ScreenGuardConfig())
    val config: StateFlow<ScreenGuardConfig> = _config.asStateFlow()

    private val _lastAnalysis = MutableStateFlow<ScreenAnalysisResult?>(null)
    val lastAnalysis: StateFlow<ScreenAnalysisResult?> = _lastAnalysis.asStateFlow()

    private val sensitivePackageTokens = listOf("bank", "upi", "paytm", "phonepe", "gpay", "authenticator", "password", "wallet", "bhim", "sbi", "hdfc", "icici")
    private val sensitiveTextRegex = Regex("(?i)\\b(otp|one[- ]time password|enter pin|upi pin|cvv|card number|password|netbanking|passcode|seed phrase)\\b")

    fun setGlobalEnabled(enabled: Boolean) {
        _config.value = _config.value.copy(
            globalEnabled = enabled,
            activeSharingIndicator = enabled,
        )
    }

    fun stopScreenAccess() {
        _config.value = _config.value.copy(globalEnabled = false, activeSharingIndicator = false)
        _lastAnalysis.value = null
    }

    fun setRetention(retention: ScreenDataRetention) {
        _config.value = _config.value.copy(retention = retention)
    }

    fun setAppAllowed(packageName: String, allowed: Boolean) {
        val current = _config.value.allowedPackages
        _config.value = _config.value.copy(
            allowedPackages = if (allowed) current + packageName else current - packageName,
        )
    }

    fun isSensitiveScreen(packageName: String, visibleText: String): Boolean {
        val pkgLower = packageName.lowercase()
        if (sensitivePackageTokens.any { pkgLower.contains(it) }) return true
        return sensitiveTextRegex.containsMatchIn(visibleText)
    }

    fun analyzeScreenSnapshot(packageName: String, visibleText: String): BrainResult<ScreenAnalysisResult> {
        val cfg = _config.value
        if (!cfg.globalEnabled) {
            return BrainResult.Failure(
                BrainErrorCode.CONSENT_REQUIRED,
                "Screen Understanding is OFF. Enable it explicitly in Screen Guard (Android AccessibilityService/MediaProjection opt-in required for live capture).",
            )
        }
        if (packageName !in cfg.allowedPackages) {
            return BrainResult.Failure(
                BrainErrorCode.FORBIDDEN,
                "App '$packageName' is not in your allowed screen-understanding list.",
            )
        }
        if (cfg.sensitiveScreenProtection && isSensitiveScreen(packageName, visibleText)) {
            val blocked = ScreenAnalysisResult(
                packageName = packageName,
                blockedSensitive = true,
                detectedElements = emptyList(),
                detectedErrors = emptyList(),
                contextSummary = "Sensitive authentication/banking/OTP screen detected — content NOT read or stored.",
                recommendedNextAction = "Complete verification yourself. DHANNO pauses screen understanding on sensitive screens.",
                requiresApprovalBeforeAction = true,
            )
            _lastAnalysis.value = blocked
            return BrainResult.Success(blocked)
        }

        val lines = visibleText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val errors = lines.filter { Regex("(?i)(error|failed|denied|missing|timeout|not found|त्रुटि|असफल)").containsMatchIn(it) }
        val actions = lines.filter { Regex("(?i)(save|submit|retry|allow|install|continue|next|ok|sign in|send|buy|pay|delete)").containsMatchIn(it) }
        val needsApproval = actions.any { Regex("(?i)(send|buy|pay|delete|install)").containsMatchIn(it) }

        val res = ScreenAnalysisResult(
            packageName = packageName,
            blockedSensitive = false,
            detectedElements = actions.take(6),
            detectedErrors = errors.take(4),
            contextSummary = if (errors.isNotEmpty()) {
                "Detected ${errors.size} error message(s) and ${actions.size} interactive action(s) in $packageName."
            } else {
                "Detected ${lines.size} visible text item(s) and ${actions.size} button/action cue(s) in $packageName."
            },
            recommendedNextAction = when {
                errors.isNotEmpty() -> "Review error '${errors.first().take(60)}' and check connection/permission settings."
                needsApproval -> "Action involves sending, installing, paying, or deleting — owner approval required."
                actions.isNotEmpty() -> "Next suggested option: '${actions.first().take(40)}'."
                else -> "No urgent errors detected on screen."
            },
            requiresApprovalBeforeAction = needsApproval,
        )
        _lastAnalysis.value = res
        return BrainResult.Success(res)
    }
}
