package com.example.dhanno.engines

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.memory.PendingSyncEntity

data class SyncConflictResolution(
    val recordId: String,
    val strategy: String, // LAST_WRITE_WINS | LOCAL_PRIORITY | MANUAL_REVIEW
    val winningVersion: Int,
)

/**
 * Cloud & Data adapter interface covering Firebase Auth, Firestore, Cloud Storage, versioning,
 * multi-device sync, backup/restore, and conflict resolution.
 */
interface CloudSyncAdapter {
    val status: ServiceStatus
    val providerDescription: String
    suspend fun pushBatch(items: List<PendingSyncEntity>): BrainResult<Int>
    suspend fun pullSince(sinceEpochMs: Long): BrainResult<List<Map<String, Any?>>>
    fun resolveConflict(localVersion: Int, localUpdatedMs: Long, remoteVersion: Int, remoteUpdatedMs: Long, recordId: String): SyncConflictResolution
    suspend fun uploadBackup(jsonPayload: String): BrainResult<String>
    suspend fun downloadLatestBackup(): BrainResult<String>
}

/**
 * Honest unconfigured adapter active because Firebase setup was declined.
 * Still provides real deterministic versioned conflict-resolution logic.
 */
class UnconfiguredFirebaseCloudSyncAdapter : CloudSyncAdapter {
    override val status: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED
    override val providerDescription: String =
        "Firebase Auth + Firestore + Cloud Storage (Not provisioned — Firebase setup was declined)"

    override suspend fun pushBatch(items: List<PendingSyncEntity>): BrainResult<Int> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Firebase Firestore is not configured. ${items.size} item(s) kept safely in local Room queue.",
            recoverable = true,
        )

    override suspend fun pullSince(sinceEpochMs: Long): BrainResult<List<Map<String, Any?>>> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Firebase Firestore is not configured. Enable Firebase to sync across devices.",
            recoverable = true,
        )

    override fun resolveConflict(
        localVersion: Int,
        localUpdatedMs: Long,
        remoteVersion: Int,
        remoteUpdatedMs: Long,
        recordId: String,
    ): SyncConflictResolution = when {
        localVersion > remoteVersion -> SyncConflictResolution(recordId, "LOCAL_HIGHER_VERSION", localVersion)
        remoteVersion > localVersion -> SyncConflictResolution(recordId, "REMOTE_HIGHER_VERSION", remoteVersion)
        localUpdatedMs >= remoteUpdatedMs -> SyncConflictResolution(recordId, "LAST_WRITE_WINS_LOCAL", localVersion)
        else -> SyncConflictResolution(recordId, "LAST_WRITE_WINS_REMOTE", remoteVersion)
    }

    override suspend fun uploadBackup(jsonPayload: String): BrainResult<String> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Cloud backup requires Firebase/Cloud Storage configuration. Local JSON export (${jsonPayload.length} chars) is available.",
        )

    override suspend fun downloadLatestBackup(): BrainResult<String> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Cloud restore requires Firebase/Cloud Storage configuration. Use local JSON restore.",
        )
}

/**
 * Real REST-backed cloud sync adapter targeting `POST /dhanno/v1/memory/sync` on the DHANNO backend.
 * Excludes private entries automatically and preserves deterministic conflict resolution.
 */
class BackendRestCloudSyncAdapter(
    private val client: com.example.dhanno.api.DhannoClient,
    private val deviceId: String = "android-dhanno-device",
) : CloudSyncAdapter {
    override val status: ServiceStatus = ServiceStatus.OPERATIONAL
    override val providerDescription: String = "DHANNO Backend REST Sync (/dhanno/v1/memory/sync)"

    override suspend fun pushBatch(items: List<PendingSyncEntity>): BrainResult<Int> {
        val syncItems = mutableListOf<com.example.dhanno.api.MemorySyncItemDto>()
        var privateCount = 0
        for (entity in items) {
            if (!entity.entityType.equals("MEMORY", ignoreCase = true)) continue
            val json = try {
                org.json.JSONObject(entity.payloadJson)
            } catch (error: org.json.JSONException) {
                return BrainResult.Failure(
                    code = BrainErrorCode.INVALID_INPUT,
                    message = "A queued memory could not be decoded; it remains in the local queue.",
                    cause = error,
                )
            }
            if (json.optBoolean("isPrivate", false) ||
                json.optBoolean("privateEntry", false) ||
                json.optString("content") == "[PRIVATE_EXCLUDED_FROM_CLOUD]"
            ) {
                privateCount++
                continue
            }
            syncItems += com.example.dhanno.api.MemorySyncItemDto(
                id = json.optString("id", entity.entityId),
                type = json.optString("type", "LONG_TERM"),
                key = json.optString("key", entity.entityId),
                content = json.optString("content", ""),
                version = json.optInt("version", 1),
                updatedAtMs = json.optLong("updatedAtMs", entity.createdAtMs),
            )
        }
        if (syncItems.isEmpty()) {
            return BrainResult.Success(privateCount, ServiceStatus.OPERATIONAL)
        }
        val req = com.example.dhanno.api.MemorySyncRequestDto(
            deviceId = deviceId,
            lastSyncMs = 0L,
            items = syncItems,
        )
        return when (val res = client.safeSyncMemory(req)) {
            is BrainResult.Success -> BrainResult.Success(
                res.data.acceptedCount.coerceIn(0, syncItems.size) + privateCount,
                ServiceStatus.OPERATIONAL,
            )
            is BrainResult.Failure -> res
        }
    }

    override suspend fun pullSince(sinceEpochMs: Long): BrainResult<List<Map<String, Any?>>> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "Delta pull endpoint requires PostgreSQL DATABASE_URL on backend.",
        )

    override fun resolveConflict(
        localVersion: Int,
        localUpdatedMs: Long,
        remoteVersion: Int,
        remoteUpdatedMs: Long,
        recordId: String,
    ): SyncConflictResolution = UnconfiguredFirebaseCloudSyncAdapter()
        .resolveConflict(localVersion, localUpdatedMs, remoteVersion, remoteUpdatedMs, recordId)

    override suspend fun uploadBackup(jsonPayload: String): BrainResult<String> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "Cloud Storage bucket requires manual setup in Firebase Console.",
        )

    override suspend fun downloadLatestBackup(): BrainResult<String> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "Cloud Storage bucket requires manual setup in Firebase Console.",
        )
}
