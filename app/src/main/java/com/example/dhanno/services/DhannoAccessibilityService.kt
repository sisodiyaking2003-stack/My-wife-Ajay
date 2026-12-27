package com.example.dhanno.services

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.dhanno.operator.ScreenUnderstandingEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live opt-in AccessibilityService for DHANNO Screen Understanding.
 * - Read-only (canPerformGestures = false).
 * - Global OFF by default and per-app allowlist checked BEFORE reading window content.
 * - Sensitive app packages are rejected before reading window content.
 * - Password fields are never read.
 * - Never records, logs, or transmits credentials.
 */
class DhannoAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val engine = activeEngine ?: return
        val cfg = engine.config.value
        if (!cfg.globalEnabled) return

        val pkg = event?.packageName?.toString() ?: return
        if (pkg == applicationContext.packageName) return

        // Fail closed: do not even obtain the active window until the app is explicitly allowed.
        if (pkg !in cfg.allowedPackages) return

        // Reject known sensitive app categories before reading any view text.
        val pkgLower = pkg.lowercase()
        if (SENSITIVE_PACKAGE_TOKENS.any { pkgLower.contains(it) }) return

        val root = rootInActiveWindow ?: return
        val collected = StringBuilder()
        extractSafeText(root, collected, maxDepth = 4, depth = 0)
        val snippet = collected.toString().take(1800)
        if (snippet.isNotBlank()) {
            engine.analyzeScreenSnapshot(pkg, snippet)
            _lastPackageSeen.value = pkg
        }
    }

    override fun onInterrupt() {
        // Respect system interruption cleanly.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    private fun extractSafeText(node: AccessibilityNodeInfo?, out: StringBuilder, maxDepth: Int, depth: Int) {
        if (node == null || depth > maxDepth || out.length >= 1800) return
        if (node.isPassword) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let {
            out.appendLine(it.take(120))
        }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
            out.appendLine(it.take(120))
        }
        for (i in 0 until node.childCount) {
            extractSafeText(node.getChild(i), out, maxDepth, depth + 1)
        }
    }

    companion object {
        private val SENSITIVE_PACKAGE_TOKENS = listOf(
            "bank", "upi", "paytm", "phonepe", "gpay", "google.android.apps.wallet",
            "authenticator", "password", "wallet", "bhim", "sbi", "hdfc", "icici",
            "axis", "kotak", "pnb", "canara", "bob", "idfc", "credit",
        )

        @Volatile var activeEngine: ScreenUnderstandingEngine? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _lastPackageSeen = MutableStateFlow<String?>(null)
        val lastPackageSeen: StateFlow<String?> = _lastPackageSeen.asStateFlow()

        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, DhannoAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            runCatching {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }
}
