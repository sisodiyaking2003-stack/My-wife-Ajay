package com.example.dhanno.firebase

import android.content.Context
import com.example.R
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.expansion.FeatureCategory
import com.example.dhanno.expansion.FeatureStatus
import com.example.dhanno.expansion.FutureFeatureCloudStore
import com.example.dhanno.expansion.FutureFeatureRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Cloud Firestore sync adapter for `/users/{userId}/futureFeatures/{featureId}`.
 * Matches `firestore.rules` 1:1 (owner-only, no `"id"` key in write maps, immutable `createdAt`,
 * `updatedAt <= request.time`, no `is`-prefixed booleans, and `Result`-safe error logging).
 */
class FutureFeatureFirestoreSync(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : FutureFeatureCloudStore {

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
        auth = Firebase.auth,
    )

    override val status: ServiceStatus = ServiceStatus.OPERATIONAL

    private val idRegex = Regex("[^a-zA-Z0-9_\\-]")

    private fun requireUserId(): String = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        ?: throw IllegalStateException("Sign in with Google to sync Future Feature plans.")

    private fun sanitizeId(raw: String): String =
        raw.replace(idRegex, "_").trim('_').take(128).ifEmpty { UUID.randomUUID().toString() }

    private fun collection(uid: String) =
        db.collection("users").document(uid).collection("futureFeatures")

    override suspend fun pushFeatures(items: List<FutureFeatureRecord>): BrainResult<Int> {
        if (items.isEmpty()) return BrainResult.Success(0)
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return BrainResult.Failure(BrainErrorCode.UNAUTHORIZED, e.message ?: "Sign in required.", cause = e)
        }

        var synced = 0
        var lastError: Exception? = null
        var lastPath = "users/$uid/futureFeatures"

        for (item in items) {
            val safeId = sanitizeId(item.id)
            val docRef = collection(uid).document(safeId)
            lastPath = docRef.path
            try {
                val safeStatus = item.status.name
                val safeCategory = item.category.name
                val safeProposedBy = if (item.proposedBy in setOf("SYSTEM", "USER", "DHANNO")) item.proposedBy else "USER"
                val existing = docRef.get().await()
                if (existing.exists()) {
                    // Partial update: preserve immutable userId and createdAt
                    val updateMap = mapOf<String, Any>(
                        "name" to item.name.trim().take(120).ifEmpty { safeId },
                        "hindiName" to item.hindiName.trim().take(120),
                        "description" to item.description.trim().take(1000).ifEmpty { "Planned feature" },
                        "category" to safeCategory,
                        "status" to safeStatus,
                        "requirements" to item.requirements.trim().take(300),
                        "dependencies" to item.dependencies.trim().take(300),
                        "enabled" to (item.enabled && !item.safetyLocked),
                        "addLaterQueued" to item.addLaterQueued,
                        "canAddNow" to item.canAddNow,
                        "requiresNewApk" to item.requiresNewApk,
                        "safetyLocked" to item.safetyLocked,
                        "configEndpoint" to item.configEndpoint.trim().take(300),
                        "configNotes" to item.configNotes.trim().take(1000),
                        "pluginId" to item.pluginId.trim().take(120),
                        "priority" to item.priority.coerceIn(1, 5),
                        "configVersion" to item.configVersion.coerceAtLeast(1),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    docRef.update(updateMap).await()
                } else {
                    val createMap = mapOf<String, Any>(
                        "userId" to uid,
                        "name" to item.name.trim().take(120).ifEmpty { safeId },
                        "hindiName" to item.hindiName.trim().take(120),
                        "description" to item.description.trim().take(1000).ifEmpty { "Planned feature" },
                        "category" to safeCategory,
                        "status" to safeStatus,
                        "requirements" to item.requirements.trim().take(300),
                        "dependencies" to item.dependencies.trim().take(300),
                        "enabled" to (item.enabled && !item.safetyLocked),
                        "addLaterQueued" to item.addLaterQueued,
                        "canAddNow" to item.canAddNow,
                        "requiresNewApk" to item.requiresNewApk,
                        "safetyLocked" to item.safetyLocked,
                        "proposedBy" to safeProposedBy,
                        "configEndpoint" to item.configEndpoint.trim().take(300),
                        "configNotes" to item.configNotes.trim().take(1000),
                        "pluginId" to item.pluginId.trim().take(120),
                        "priority" to item.priority.coerceIn(1, 5),
                        "configVersion" to item.configVersion.coerceAtLeast(1),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    docRef.set(createMap).await()
                }
                synced++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, lastPath)
                lastError = e
            }
        }

        return if (lastError != null && synced == 0) {
            BrainResult.Failure(
                BrainErrorCode.EXECUTION_FAILED,
                "Cloud sync failed: ${lastError.localizedMessage ?: lastError.message}",
                cause = lastError,
            )
        } else {
            BrainResult.Success(synced)
        }
    }

    override suspend fun pullFeatures(): BrainResult<List<FutureFeatureRecord>> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return BrainResult.Failure(BrainErrorCode.UNAUTHORIZED, e.message ?: "Sign in required.", cause = e)
        }
        val path = "users/$uid/futureFeatures"
        return try {
            val snap = collection(uid).get().await()
            val records = snap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val createdMs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: System.currentTimeMillis()
                val updatedMs = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: createdMs
                val rawCat = data["category"] as? String ?: ""
                val rawStatus = data["status"] as? String ?: ""
                FutureFeatureRecord(
                    id = doc.id,
                    name = data["name"] as? String ?: doc.id,
                    hindiName = data["hindiName"] as? String ?: "",
                    description = data["description"] as? String ?: "",
                    category = FeatureCategory.entries.firstOrNull { it.name == rawCat } ?: FeatureCategory.AUTOMATION_PLUGIN,
                    status = FeatureStatus.entries.firstOrNull { it.name == rawStatus } ?: FeatureStatus.PLANNED,
                    requirements = data["requirements"] as? String ?: "",
                    dependencies = data["dependencies"] as? String ?: "",
                    enabled = data["enabled"] as? Boolean ?: false,
                    addLaterQueued = data["addLaterQueued"] as? Boolean ?: false,
                    canAddNow = data["canAddNow"] as? Boolean ?: false,
                    requiresNewApk = data["requiresNewApk"] as? Boolean ?: false,
                    safetyLocked = data["safetyLocked"] as? Boolean ?: false,
                    proposedBy = data["proposedBy"] as? String ?: "USER",
                    configEndpoint = data["configEndpoint"] as? String ?: "",
                    configNotes = data["configNotes"] as? String ?: "",
                    pluginId = data["pluginId"] as? String ?: "",
                    priority = (data["priority"] as? Number)?.toInt()?.coerceIn(1, 5) ?: 3,
                    configVersion = (data["configVersion"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1,
                    syncedToCloud = true,
                    createdAtMs = createdMs,
                    updatedAtMs = updatedMs,
                )
            }
            BrainResult.Success(records)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            BrainResult.Failure(
                BrainErrorCode.EXECUTION_FAILED,
                "Failed to pull future feature plans: ${e.localizedMessage ?: e.message}",
                cause = e,
            )
        }
    }
}
