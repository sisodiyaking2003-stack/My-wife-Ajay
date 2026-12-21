package com.example.dhanno.firebase

import android.content.Context
import com.example.R
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.engines.CloudSyncAdapter
import com.example.dhanno.engines.SyncConflictResolution
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.memory.PendingSyncEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.UUID

/**
 * Live Cloud Firestore implementation of [CloudSyncAdapter].
 * Always connects to the single named database ID in `R.string.firestore_database_id`
 * and strictly mirrors `firestore.rules` (owner-scoped paths, no `"id"` in write maps,
 * `privateEntry == false`, `mode == "PAPER"`, immutable `createdAt`, append-only audit logs).
 */
class FirestoreCloudSyncAdapter(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : CloudSyncAdapter {

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
        auth = Firebase.auth,
    )

    override val status: ServiceStatus = ServiceStatus.OPERATIONAL
    override val providerDescription: String =
        "Firebase Auth (Google Sign-In) + Cloud Firestore (named DB synced)"

    private val allowedMemoryTypes = setOf(
        "SHORT_TERM", "LONG_TERM", "EPISODIC", "SEMANTIC",
        "PREFERENCE", "PROJECT", "TASK", "SUMMARY",
    )
    private val idSanitizeRegex = Regex("[^a-zA-Z0-9_\\-]")

    private fun requireUserId(): String = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(idSanitizeRegex, "_").trim('_').take(128)
        return cleaned.ifEmpty { UUID.randomUUID().toString() }
    }

    private fun memoriesCollection(uid: String) =
        db.collection("users").document(uid).collection("memories")

    private fun tradesCollection(uid: String) =
        db.collection("users").document(uid).collection("tradeJournal")

    private fun auditCollection(uid: String) =
        db.collection("users").document(uid).collection("auditLogs")

    override suspend fun pushBatch(items: List<PendingSyncEntity>): BrainResult<Int> {
        if (items.isEmpty()) return BrainResult.Success(0, ServiceStatus.OPERATIONAL)
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return BrainResult.Failure(BrainErrorCode.UNAUTHORIZED, e.message ?: "Sign in required.", cause = e)
        }

        var syncedCount = 0
        var lastError: Exception? = null
        var lastPath = "users/$uid/memories"

        for (item in items) {
            if (item.entityType != "MEMORY") continue
            val docId = sanitizeId(item.entityId)
            val docRef = memoriesCollection(uid).document(docId)
            lastPath = docRef.path

            try {
                if (item.operation.equals("DELETE", ignoreCase = true)) {
                    docRef.delete().await()
                    syncedCount++
                    continue
                }

                val json = JSONObject(item.payloadJson)
                val isPrivate = json.optBoolean("isPrivate", false) ||
                    json.optBoolean("privateEntry", false) ||
                    json.optString("content") == "[PRIVATE_EXCLUDED_FROM_CLOUD]"
                if (isPrivate) {
                    // Privacy rule: private records remain strictly on-device in Room.
                    syncedCount++
                    continue
                }

                val rawType = json.optString("type", "LONG_TERM").uppercase()
                val safeType = if (rawType in allowedMemoryTypes) rawType else "LONG_TERM"
                val key = json.optString("key", docId).trim().take(120).ifEmpty { docId }
                val content = json.optString("content", "").trim().take(4000)
                if (content.isEmpty()) continue
                val importance = json.optInt("importance", 5).coerceIn(1, 10)
                val version = json.optInt("version", 1).coerceAtLeast(1)

                val existingSnap = docRef.get().await()
                if (existingSnap.exists()) {
                    // Partial update: preserve immutable userId, privateEntry, createdAt
                    val updatePayload = mapOf<String, Any>(
                        "type" to safeType,
                        "memoryKey" to key,
                        "content" to content,
                        "importance" to importance,
                        "version" to version,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    docRef.update(updatePayload).await()
                } else {
                    // Create: exact keys matching firestore.rules allow create (NO "id" key!)
                    val createPayload = mapOf<String, Any>(
                        "userId" to uid,
                        "type" to safeType,
                        "memoryKey" to key,
                        "content" to content,
                        "importance" to importance,
                        "privateEntry" to false,
                        "version" to version,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    docRef.set(createPayload).await()
                }
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, lastPath)
                lastError = e
            }
        }

        return if (lastError != null && syncedCount == 0) {
            BrainResult.Failure(
                code = BrainErrorCode.EXECUTION_FAILED,
                message = "Firestore sync failed: ${lastError.localizedMessage ?: lastError.message}",
                cause = lastError,
            )
        } else {
            val note = if (lastError != null) "Partial sync ($syncedCount/${items.size}); error: ${lastError.message}" else null
            BrainResult.Success(syncedCount, ServiceStatus.OPERATIONAL, note = note)
        }
    }

    override suspend fun pullSince(sinceEpochMs: Long): BrainResult<List<Map<String, Any?>>> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return BrainResult.Failure(BrainErrorCode.UNAUTHORIZED, e.message ?: "Sign in required.", cause = e)
        }
        val path = "users/$uid/memories"
        return try {
            val snap = memoriesCollection(uid).get().await()
            val list = snap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val updatedAtMs = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: 0L
                if (updatedAtMs >= sinceEpochMs) {
                    mapOf<String, Any?>(
                        "id" to doc.id,
                        "userId" to (data["userId"] as? String ?: uid),
                        "type" to (data["type"] as? String ?: "LONG_TERM"),
                        "key" to (data["memoryKey"] as? String ?: doc.id),
                        "content" to (data["content"] as? String ?: ""),
                        "importance" to ((data["importance"] as? Number)?.toInt() ?: 5),
                        "privateEntry" to ((data["privateEntry"] as? Boolean) ?: false),
                        "version" to ((data["version"] as? Number)?.toInt() ?: 1),
                        "updatedAtMs" to updatedAtMs,
                    )
                } else {
                    null
                }
            }
            BrainResult.Success(list, ServiceStatus.OPERATIONAL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            BrainResult.Failure(
                code = BrainErrorCode.EXECUTION_FAILED,
                message = "Firestore pull failed: ${e.localizedMessage ?: e.message}",
                cause = e,
            )
        }
    }

    /** Real-time observation of owner-scoped non-private cloud memories. */
    fun observeMemories(): Flow<List<CloudMemory>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/memories"
        emitAll(
            memoriesCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    /** Real-time observation of owner-scoped PAPER trades. */
    fun observeTrades(): Flow<List<CloudTradeEntry>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/tradeJournal"
        emitAll(
            tradesCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudTradeEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    /** Writes a PAPER trade matching `firestore.rules` (LIVE mode rejected server-side & client-side). */
    suspend fun recordPaperTrade(
        tradeId: String,
        symbol: String,
        side: String,
        quantity: Int,
        entryPrice: Double,
        stopLoss: Double,
        targetPrice: Double,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tradeJournal/$tradeId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeId(tradeId)
            val docRef = tradesCollection(uid).document(safeId)
            docPath = docRef.path
            val safeSide = if (side.equals("SELL", ignoreCase = true)) "SELL" else "BUY"
            val payload = mapOf<String, Any>(
                "userId" to uid,
                "symbol" to symbol.trim().uppercase().take(30),
                "side" to safeSide,
                "quantity" to quantity.coerceIn(1, 1_000_000),
                "entryPrice" to entryPrice.coerceAtLeast(0.01),
                "stopLoss" to stopLoss.coerceAtLeast(0.0),
                "targetPrice" to targetPrice.coerceAtLeast(0.0),
                "mode" to "PAPER",
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /** Closes an OPEN paper trade (terminal statuses are locked by `firestore.rules`). */
    suspend fun closePaperTrade(
        tradeId: String,
        status: String,
        exitPrice: Double,
        pnl: Double,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tradeJournal/$tradeId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeId(tradeId)
            val docRef = tradesCollection(uid).document(safeId)
            docPath = docRef.path
            val allowedTerminal = setOf("CLOSED", "STOPPED_OUT", "TARGET_HIT")
            val safeStatus = if (status.uppercase() in allowedTerminal) status.uppercase() else "CLOSED"
            docRef.update(
                mapOf<String, Any>(
                    "status" to safeStatus,
                    "exitPrice" to exitPrice,
                    "pnl" to pnl,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** Appends an immutable audit entry under `/users/{uid}/auditLogs/{logId}`. */
    suspend fun appendAuditLog(action: String, resource: String, outcome: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/auditLogs"
        return try {
            val uid = requireUserId()
            val docRef = auditCollection(uid).document()
            docPath = docRef.path
            val payload = mapOf<String, Any>(
                "userId" to uid,
                "action" to action.trim().take(100).ifEmpty { "EVENT" },
                "resource" to resource.trim().take(200).ifEmpty { "brain" },
                "outcome" to outcome.trim().take(100).ifEmpty { "RECORDED" },
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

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
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Cloud Storage bucket is not provisioned yet. Enable Cloud Storage manually in Firebase Console (gen-lang-client-0306229278) to upload backups.",
        )

    override suspend fun downloadLatestBackup(): BrainResult<String> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Cloud Storage bucket is not provisioned yet. Use local JSON export/restore in Memory tab.",
        )
}
