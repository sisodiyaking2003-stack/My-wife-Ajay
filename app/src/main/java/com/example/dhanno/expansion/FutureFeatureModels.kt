package com.example.dhanno.expansion

import com.example.dhanno.core.BrainResult

/**
 * Standard lifecycle statuses required for DHANNO AI's Future-Ready Modular Expansion System.
 * Never drop or fake an unavailable capability — keep it honestly categorized here.
 */
enum class FeatureStatus(val label: String, val hindiLabel: String) {
    IMPLEMENTED("Implemented", "लागू"),
    PARTIALLY_IMPLEMENTED("Partially Implemented", "आंशिक लागू"),
    PLANNED("Planned", "योजनाबद्ध"),
    PENDING("Pending", "लंबित"),
    UNAVAILABLE("Unavailable", "अनुपलब्ध"),
    REQUIRES_API_KEY("Requires API Key", "API Key आवश्यक"),
    REQUIRES_PERMISSION("Requires Permission", "अनुमति आवश्यक"),
    REQUIRES_EXTERNAL_SERVICE("Requires External Service", "बाहरी सेवा आवश्यक"),
    REQUIRES_NEW_APK_BUILD("Requires New APK Build", "नया APK आवश्यक"),
}

enum class FeatureCategory(val label: String) {
    AI_MODEL("AI Models"),
    AGENT("Agents"),
    MEMORY("Memory"),
    VOICE("Voice"),
    VISION_MEDIA("Vision & Media"),
    RESEARCH_MAPS("Research & Maps"),
    TRADING_FINANCE("Trading & Finance"),
    BUSINESS("Business"),
    ANDROID_DEVICE("Android Device"),
    SECURITY_CLOUD("Security & Cloud"),
    AUTOMATION_PLUGIN("Automation & Plugins"),
}

/**
 * Modular, versioned future-feature record persisted in Room and synced to Cloud Firestore.
 * Avoids `is`-prefixed Booleans so Kotlin/Firestore field names match 1:1.
 */
data class FutureFeatureRecord(
    val id: String,
    val name: String,
    val hindiName: String = "",
    val description: String,
    val category: FeatureCategory,
    val status: FeatureStatus,
    val requirements: String,
    val dependencies: String,
    val enabled: Boolean,
    val addLaterQueued: Boolean,
    val canAddNow: Boolean,
    val requiresNewApk: Boolean,
    val safetyLocked: Boolean,
    val proposedBy: String, // "SYSTEM" | "USER" | "DHANNO"
    val configEndpoint: String = "",
    val configNotes: String = "",
    val pluginId: String = "",
    val priority: Int = 3, // 1 (Low) .. 5 (Critical)
    val configVersion: Int = 1,
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Pluggable adapter contract allowing future capabilities to register into
 * DHANNO AI without rewriting the core Master Brain or UI shell.
 */
interface FeaturePluginAdapter {
    val featureId: String
    val adapterVersion: String
    fun isReadyToActivate(): Boolean
    suspend fun activate(configEndpoint: String, configNotes: String): BrainResult<String>
    suspend fun deactivate(): BrainResult<String> = BrainResult.Success("Adapter deactivated cleanly.")
}
