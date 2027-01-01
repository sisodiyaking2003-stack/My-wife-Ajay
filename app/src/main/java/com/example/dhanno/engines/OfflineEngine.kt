package com.example.dhanno.engines

import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.SystemEventBus
import com.example.dhanno.memory.MemoryEngine
import com.example.dhanno.memory.PendingSyncEntity
import com.example.dhanno.memory.SyncQueueDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class OfflineCommandResponse(
    val handledLocally: Boolean,
    val reply: String,
    val queuedForSync: Boolean,
)

/**
 * Offline-first engine: local Hindi/English commands, cached knowledge, Room-backed pending queue,
 * connectivity toggle/state, and automatic sync coordinator when connectivity + cloud return.
 */
class OfflineEngine(
    private val memoryEngine: MemoryEngine,
    private val syncQueueDao: SyncQueueDao,
    private val cloudSyncAdapter: CloudSyncAdapter,
    private val eventBus: SystemEventBus,
) {
    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    val pendingQueue: Flow<List<PendingSyncEntity>> = syncQueueDao.observePending()

    private val cachedKnowledge = mapOf(
        "owner" to "${DhannoConfig.OWNER_NAME} (${DhannoConfig.OWNER_NAME_HINDI})",
        "wife" to DhannoConfig.WIFE_NAME_HINDI,
        "ai_name" to "${DhannoConfig.AI_NAME} (${DhannoConfig.AI_NAME_HINDI})",
        "language" to "Primary: Hindi (${DhannoConfig.PRIMARY_LANGUAGE}), Secondary: English (${DhannoConfig.SECONDARY_LANGUAGE})",
        "trading_safety" to "Real-money trading is HARD-LOCKED disabled. Only paper trading & analysis are enabled.",
        "cloud_status" to if (cloudSyncAdapter.status == ServiceStatus.OPERATIONAL) {
            "Cloud sync active: ${cloudSyncAdapter.providerDescription}. Local Room memory & offline queue remain primary."
        } else {
            "Cloud sync pending (${cloudSyncAdapter.status.label}) — local Room memory & offline queue are active."
        },
    )

    fun setConnectivity(online: Boolean) {
        _isOnline.value = online
        eventBus.emit(BrainEvent.SyncStateChanged(pendingCount = 0, online = online))
    }

    suspend fun tryHandleLocalCommand(input: String): OfflineCommandResponse? {
        val lower = input.lowercase().trim()
        return when {
            lower in setOf("status", "स्थिति", "offline status") -> OfflineCommandResponse(
                handledLocally = true,
                reply = "ऑफलाइन इंजन सक्रिय है। इंटरनेट: ${if (_isOnline.value) "ऑनलाइन" else "ऑफलाइन"} | क्लाउड सिंक: ${cloudSyncAdapter.status.label}",
                queuedForSync = false,
            )
            lower.contains("mera naam") || lower.contains("owner") || lower.contains("मालिक") -> OfflineCommandResponse(
                handledLocally = true,
                reply = "मेरे स्वामी ${DhannoConfig.OWNER_NAME_HINDI} (${DhannoConfig.OWNER_NAME}) हैं, और धर्मपत्नी का नाम ${DhannoConfig.WIFE_NAME_HINDI} है।",
                queuedForSync = false,
            )
            lower.contains("search memory ") || lower.contains("याद खोज ") -> {
                val q = input.substringAfter("memory ", input.substringAfter("खोज ", "")).trim()
                val hits = memoryEngine.search(q, limit = 5)
                val body = if (hits.isEmpty()) "लोकल मेमोरी में '$q' के लिए कोई रिकॉर्ड नहीं मिला।"
                else hits.joinToString("\n") { "• ${it.key}: ${it.content}" }
                OfflineCommandResponse(handledLocally = true, reply = body, queuedForSync = false)
            }
            lower.contains("queue sync ") -> {
                val payload = input.substringAfter("queue sync ").trim()
                enqueueTask("USER_COMMAND", payload)
                OfflineCommandResponse(
                    handledLocally = true,
                    reply = "ऑफलाइन कतार में सुरक्षित सेव कर दिया गया है। क्लाउड तैयार होने पर सिंक होगा।",
                    queuedForSync = true,
                )
            }
            else -> null
        }
    }

    fun getCachedKnowledge(topic: String): String? = cachedKnowledge[topic.lowercase()]

    fun getOfflineCapabilityReport(): Map<String, String> = mapOf(
        "Local Memory (Room)" to "AVAILABLE",
        "Emotion & Personality Engine" to "AVAILABLE",
        "Trading Indicators & Paper Trading" to "AVAILABLE",
        "Business P&L & Forecasting" to "AVAILABLE",
        "Planning & Automation Rules" to "AVAILABLE",
        "CSV/Text Document Extraction" to "AVAILABLE",
        "Security RBAC, Rate Limit & Audit" to "AVAILABLE",
        "Hindi Local Android TTS" to "AVAILABLE (device voice dependent)",
        "Gemini Cloud AI" to "CONFIGURED VIA FIREBASE AI LOGIC",
        "Firestore Multi-Device Sync" to if (cloudSyncAdapter.status == ServiceStatus.OPERATIONAL) "AVAILABLE (ACTIVE)" else "REQUIRES FIREBASE SIGN-IN",
        "Live Market Broker Trading" to "SAFETY LOCKED (DISABLED)",
    )

    suspend fun enqueueTask(entityType: String, payloadJson: String): PendingSyncEntity {
        val item = PendingSyncEntity(
            id = UUID.randomUUID().toString(),
            entityType = entityType,
            entityId = UUID.randomUUID().toString(),
            operation = "UPSERT",
            payloadJson = payloadJson,
            retryCount = 0,
            status = "PENDING",
            createdAtMs = System.currentTimeMillis(),
        )
        syncQueueDao.enqueue(item)
        return item
    }

    suspend fun attemptSyncPendingQueue(): BrainResult<String> {
        val pending = syncQueueDao.getPending()
        if (!_isOnline.value) {
            return BrainResult.Success(
                "Offline — ${pending.size} task(s) remain safely queued in Room.",
                status = ServiceStatus.OPERATIONAL,
            )
        }
        val pushRes = cloudSyncAdapter.pushBatch(pending)
        return when (pushRes) {
            is BrainResult.Success -> {
                if (pushRes.data != pending.size) {
                    val processed = pushRes.data.coerceIn(0, pending.size)
                    return BrainResult.Success(
                        "$processed/${pending.size} pending items were handled; the complete batch remains in Room until every item is confirmed.",
                        status = cloudSyncAdapter.status,
                    )
                }
                pending.forEach { syncQueueDao.updateStatus(it.id, "SYNCED", it.retryCount) }
                eventBus.emit(BrainEvent.SyncStateChanged(pendingCount = 0, online = true))
                BrainResult.Success("Synced ${pending.size} pending items.")
            }
            is BrainResult.Failure -> {
                // Keep items safely queued — never drop user data when cloud is unconfigured
                BrainResult.Success(
                    "${pending.size} item(s) retained in local queue. Cloud sync unavailable: ${pushRes.message}",
                    status = cloudSyncAdapter.status,
                )
            }
        }
    }
}
