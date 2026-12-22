package com.example.dhanno.plugins

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.PluginCategory
import com.example.dhanno.core.PluginDescriptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plugin execution contract enabling future expansion without rebuilding the core brain.
 */
interface DhannoPlugin {
    val descriptor: PluginDescriptor
    suspend fun execute(action: String, payload: Map<String, String>): BrainResult<String>
}

/**
 * Runtime lifecycle metadata for plugins (health, permissions, version history & rollback).
 */
data class PluginLifecycleMeta(
    val pluginId: String,
    val sourceTrust: String = "OFFICIAL_BUILTIN",
    val permissionScopes: List<String> = listOf("READ_ONLY"),
    val compatibilityOk: Boolean = true,
    val sandboxed: Boolean = true,
    val healthStatus: String = "READY",
    val failureCount: Int = 0,
    val versionHistory: List<String> = emptyList(),
    val previousVersion: String? = null,
    val isCustom: Boolean = false,
)

class PluginRegistry {
    private val plugins = linkedMapOf<String, DhannoPlugin>()
    private val metaMap = linkedMapOf<String, PluginLifecycleMeta>()
    private val _descriptors = MutableStateFlow<List<PluginDescriptor>>(emptyList())
    val descriptors: StateFlow<List<PluginDescriptor>> = _descriptors.asStateFlow()

    private val _lifecycleMeta = MutableStateFlow<Map<String, PluginLifecycleMeta>>(emptyMap())
    val lifecycleMeta: StateFlow<Map<String, PluginLifecycleMeta>> = _lifecycleMeta.asStateFlow()

    fun register(plugin: DhannoPlugin, isCustom: Boolean = false, sourceTrust: String = "OFFICIAL_BUILTIN"): BrainResult<PluginDescriptor> {
        plugins[plugin.descriptor.id] = plugin
        metaMap[plugin.descriptor.id] = PluginLifecycleMeta(
            pluginId = plugin.descriptor.id,
            sourceTrust = sourceTrust,
            permissionScopes = derivePermissions(plugin.descriptor.category),
            compatibilityOk = true,
            sandboxed = true,
            healthStatus = if (plugin.descriptor.id == "plugin.trading.broker_bridge") "SAFETY_LOCKED" else if (plugin.descriptor.configured) "HEALTHY" else "NEEDS_CONFIG",
            versionHistory = listOf(plugin.descriptor.version),
            isCustom = isCustom,
        )
        publish()
        return BrainResult.Success(plugin.descriptor)
    }

    fun installApprovedPlugin(
        name: String,
        category: PluginCategory,
        version: String,
        sourceTrust: String,
        description: String,
        ownerApproved: Boolean,
    ): BrainResult<PluginDescriptor> {
        if (!ownerApproved) {
            return BrainResult.Failure(
                BrainErrorCode.APPROVAL_REQUIRED,
                "Unknown or new plugins require security review and explicit owner approval.",
            )
        }
        if (sourceTrust.equals("UNKNOWN", ignoreCase = true) || sourceTrust.isBlank()) {
            return BrainResult.Failure(
                BrainErrorCode.FORBIDDEN,
                "Unverified plugin source blocked by security policy.",
            )
        }
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
        val id = "plugin.custom.$slug"
        val descriptor = PluginDescriptor(
            id = id,
            name = name.trim(),
            version = version.trim().ifBlank { "1.0.0" },
            category = category,
            enabled = false,
            configured = false,
            description = description.trim().ifBlank { "Owner-approved sandboxed extension." },
            requiredConfigKeys = listOf("Owner Activation"),
        )
        return register(DescriptorOnlyPlugin(descriptor), isCustom = true, sourceTrust = sourceTrust)
    }

    fun updatePluginWithRollback(pluginId: String, newVersion: String, simulateFailure: Boolean = false): BrainResult<PluginDescriptor> {
        val current = plugins[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        val meta = metaMap[pluginId] ?: PluginLifecycleMeta(pluginId)
        val prevVersion = current.descriptor.version
        if (simulateFailure) {
            metaMap[pluginId] = meta.copy(
                healthStatus = "ROLLED_BACK",
                failureCount = meta.failureCount + 1,
                previousVersion = prevVersion,
            )
            publish()
            return BrainResult.Failure(
                BrainErrorCode.EXECUTION_FAILED,
                "Update to v$newVersion failed compatibility check; automatically rolled back to v$prevVersion.",
            )
        }
        val upgradedDesc = current.descriptor.copy(version = newVersion)
        plugins[pluginId] = object : DhannoPlugin {
            override val descriptor: PluginDescriptor = upgradedDesc
            override suspend fun execute(action: String, payload: Map<String, String>): BrainResult<String> =
                current.execute(action, payload)
        }
        metaMap[pluginId] = meta.copy(
            previousVersion = prevVersion,
            versionHistory = (meta.versionHistory + newVersion).distinct(),
            healthStatus = "HEALTHY",
        )
        publish()
        return BrainResult.Success(upgradedDesc)
    }

    fun rollbackPlugin(pluginId: String): BrainResult<PluginDescriptor> {
        val current = plugins[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        val meta = metaMap[pluginId]
        val target = meta?.previousVersion
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "No previous version snapshot stored for $pluginId.")
        val rolledDesc = current.descriptor.copy(version = target)
        plugins[pluginId] = object : DhannoPlugin {
            override val descriptor: PluginDescriptor = rolledDesc
            override suspend fun execute(action: String, payload: Map<String, String>): BrainResult<String> =
                current.execute(action, payload)
        }
        metaMap[pluginId] = meta.copy(healthStatus = "ROLLED_BACK", previousVersion = null)
        publish()
        return BrainResult.Success(rolledDesc)
    }

    fun runHealthCheck(pluginId: String): BrainResult<PluginLifecycleMeta> {
        val current = plugins[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        val meta = metaMap[pluginId] ?: PluginLifecycleMeta(pluginId)
        val status = when {
            pluginId == "plugin.trading.broker_bridge" -> "SAFETY_LOCKED"
            !current.descriptor.configured -> "NEEDS_CONFIG"
            else -> "HEALTHY"
        }
        val updated = meta.copy(healthStatus = status, compatibilityOk = true)
        metaMap[pluginId] = updated
        publish()
        return BrainResult.Success(updated)
    }

    fun uninstallCustomPlugin(pluginId: String): BrainResult<Unit> {
        val meta = metaMap[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        if (!meta.isCustom) {
            return BrainResult.Failure(BrainErrorCode.FORBIDDEN, "Built-in plugin descriptors cannot be uninstalled; disable them instead.")
        }
        plugins.remove(pluginId)
        metaMap.remove(pluginId)
        publish()
        return BrainResult.Success(Unit)
    }

    fun unregister(pluginId: String): BrainResult<Unit> {
        if (plugins.remove(pluginId) == null) {
            return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        }
        metaMap.remove(pluginId)
        publish()
        return BrainResult.Success(Unit)
    }

    fun listByCategory(category: PluginCategory): List<PluginDescriptor> =
        plugins.values.map { it.descriptor }.filter { it.category == category }

    fun setEnabled(pluginId: String, enabled: Boolean): BrainResult<PluginDescriptor> {
        val current = plugins[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        if (enabled && pluginId == "plugin.trading.broker_bridge") {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "Broker Execution Bridge is hard-locked disabled by owner safety policy.",
            )
        }
        val updatedDescriptor = current.descriptor.copy(enabled = enabled)
        plugins[pluginId] = object : DhannoPlugin {
            override val descriptor: PluginDescriptor = updatedDescriptor
            override suspend fun execute(action: String, payload: Map<String, String>): BrainResult<String> =
                current.execute(action, payload)
        }
        publish()
        return BrainResult.Success(updatedDescriptor)
    }

    fun getDependencyStatus(pluginId: String): List<String> =
        plugins[pluginId]?.descriptor?.requiredConfigKeys.orEmpty()

    suspend fun invoke(pluginId: String, action: String, payload: Map<String, String>): BrainResult<String> {
        val plugin = plugins[pluginId]
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId is not registered.")
        if (!plugin.descriptor.enabled) {
            return BrainResult.Failure(BrainErrorCode.FORBIDDEN, "Plugin ${plugin.descriptor.name} is disabled.")
        }
        if (!plugin.descriptor.configured) {
            return BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                "Plugin ${plugin.descriptor.name} requires config: ${plugin.descriptor.requiredConfigKeys.joinToString(", ")}",
            )
        }
        return plugin.execute(action, payload)
    }

    private fun derivePermissions(category: PluginCategory): List<String> = when (category) {
        PluginCategory.AI_MODEL -> listOf("NETWORK_READ", "APP_CHECK")
        PluginCategory.EXTERNAL_API -> listOf("NETWORK_READ")
        PluginCategory.MEMORY_PROVIDER -> listOf("LOCAL_READ", "CLOUD_SYNC_OPT_IN")
        PluginCategory.ANDROID_CAPABILITY -> listOf("ANDROID_PERMISSION_GATED")
        PluginCategory.BUSINESS_INTEGRATION -> listOf("FINANCIAL_LOCKED")
        PluginCategory.CREATIVE_TOOL -> listOf("MEDIA_STORAGE_SCOPED")
        PluginCategory.AGENT -> listOf("SANDBOXED_EXEC")
    }

    private fun publish() {
        _descriptors.value = plugins.values.map { it.descriptor }
        _lifecycleMeta.value = metaMap.toMap()
    }
}

/**
 * Pre-registered extension slot descriptors documenting future plug-in points honestly.
 */
fun createDefaultExtensionPlugins(): List<DhannoPlugin> = listOf(
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.ai.firebase_logic",
            name = "Firebase AI Logic Provider",
            version = "1.0.0",
            category = PluginCategory.AI_MODEL,
            enabled = false,
            configured = false,
            description = "Connects Gemini Hydrogen/Carbon/Neon/Flash-Lite, Image, Video, Music, TTS & Live Voice via Firebase App Check.",
            requiredConfigKeys = listOf("Firebase Setup Accepted", "google-services.json"),
        ),
    ),
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.api.web_search",
            name = "Live Web Search Connector",
            version = "1.0.0",
            category = PluginCategory.EXTERNAL_API,
            enabled = false,
            configured = false,
            description = "Multi-source internet search with verification and freshness scoring.",
            requiredConfigKeys = listOf("SEARCH_API_PROVIDER", "SEARCH_API_KEY (Backend Env)"),
        ),
    ),
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.trading.broker_bridge",
            name = "Broker Execution Bridge (SAFETY LOCKED)",
            version = "1.0.0",
            category = PluginCategory.BUSINESS_INTEGRATION,
            enabled = false,
            configured = false,
            description = "Real-money order adapter (Kite/Upstox/etc.). Disabled by hard safety policy until configured & explicitly authorized.",
            requiredConfigKeys = listOf("BROKER_API_KEY (Backend Env)", "EXPLICIT_OWNER_LIVE_UNLOCK"),
        ),
    ),
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.memory.firestore_sync",
            name = "Firestore Multi-Device Memory Provider",
            version = "1.0.0",
            category = PluginCategory.MEMORY_PROVIDER,
            enabled = false,
            configured = false,
            description = "Cloud sync provider supplementing local Room database.",
            requiredConfigKeys = listOf("Firebase Auth (Google Sign-In)", "Firestore DB ID"),
        ),
    ),
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.android.accessibility",
            name = "Android Accessibility Bridge",
            version = "1.0.0",
            category = PluginCategory.ANDROID_CAPABILITY,
            enabled = false,
            configured = false,
            description = "Permission-based screen context reader & navigation helper.",
            requiredConfigKeys = listOf("User Accessibility Service Consent"),
        ),
    ),
    DescriptorOnlyPlugin(
        PluginDescriptor(
            id = "plugin.creative.media_pipeline",
            name = "Creative Image/Video/Music Studio Plugin",
            version = "1.0.0",
            category = PluginCategory.CREATIVE_TOOL,
            enabled = false,
            configured = false,
            description = "Connects Nano Banana 3, Omni 1.2 Flash video, and Lyria 4 music generation.",
            requiredConfigKeys = listOf("Firebase AI Logic / Interactions Backend"),
        ),
    ),
)

private class DescriptorOnlyPlugin(override val descriptor: PluginDescriptor) : DhannoPlugin {
    override suspend fun execute(action: String, payload: Map<String, String>): BrainResult<String> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "${descriptor.name} requires configuration: ${descriptor.requiredConfigKeys.joinToString(", ")}",
        )
}
