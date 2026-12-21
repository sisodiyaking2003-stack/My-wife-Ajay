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

class PluginRegistry {
    private val plugins = linkedMapOf<String, DhannoPlugin>()
    private val _descriptors = MutableStateFlow<List<PluginDescriptor>>(emptyList())
    val descriptors: StateFlow<List<PluginDescriptor>> = _descriptors.asStateFlow()

    fun register(plugin: DhannoPlugin): BrainResult<PluginDescriptor> {
        plugins[plugin.descriptor.id] = plugin
        publish()
        return BrainResult.Success(plugin.descriptor)
    }

    fun unregister(pluginId: String): BrainResult<Unit> {
        if (plugins.remove(pluginId) == null) {
            return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Plugin $pluginId not found.")
        }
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

    private fun publish() {
        _descriptors.value = plugins.values.map { it.descriptor }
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
