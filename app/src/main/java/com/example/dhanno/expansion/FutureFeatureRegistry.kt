package com.example.dhanno.expansion

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.engines.SecurityEngine
import com.example.dhanno.memory.FutureFeatureDao
import com.example.dhanno.memory.FutureFeatureEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Abstraction for cloud persistence of future feature plans so unit/Robolectric tests
 * and Local Mode run cleanly while signed-in sessions persist straight to Cloud Firestore.
 */
interface FutureFeatureCloudStore {
    val status: ServiceStatus
    suspend fun pushFeatures(items: List<FutureFeatureRecord>): BrainResult<Int>
    suspend fun pullFeatures(): BrainResult<List<FutureFeatureRecord>>
}

class LocalOnlyFutureFeatureCloudStore : FutureFeatureCloudStore {
    override val status: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED
    override suspend fun pushFeatures(items: List<FutureFeatureRecord>): BrainResult<Int> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "Sign in with Google to sync ${items.size} future feature plan(s) to Cloud Firestore. Saved safely on device in Room.",
        )

    override suspend fun pullFeatures(): BrainResult<List<FutureFeatureRecord>> =
        BrainResult.Failure(
            BrainErrorCode.UNCONFIGURED_SERVICE,
            "Sign in with Google to restore future feature plans from Cloud Firestore.",
        )
}

/**
 * Central modular Future-Ready Feature Registry for DHANNO AI.
 * Keeps implemented, partially implemented, planned, unavailable, API-key-gated,
 * external-service-gated, and new-APK-required features honestly tracked, versioned,
 * pluggable, and synced across devices without removing unimplemented entries.
 */
class FutureFeatureRegistry(
    private val dao: FutureFeatureDao,
    private val securityEngine: SecurityEngine,
    private val cloudStore: FutureFeatureCloudStore = LocalOnlyFutureFeatureCloudStore(),
) {
    private val adapters = linkedMapOf<String, FeaturePluginAdapter>()
    private val rollbackSnapshots = linkedMapOf<String, FutureFeatureRecord>()

    val features: Flow<List<FutureFeatureRecord>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    fun registerAdapter(adapter: FeaturePluginAdapter) {
        adapters[adapter.featureId] = adapter
    }

    fun getRegisteredAdapterIds(): Set<String> = adapters.keys.toSet()
    fun hasRollbackSnapshot(featureId: String): Boolean = rollbackSnapshots.containsKey(featureId)

    /**
     * Idempotently seeds DHANNO AI's honest capability catalog without overwriting
     * any user edits, Add Later flags, proposals, or versioned configs.
     */
    suspend fun seedDefaultsIfMissing() {
        defaultCatalog().forEach { record ->
            dao.insertIfAbsent(record.toEntity())
        }
    }

    suspend fun getAll(): List<FutureFeatureRecord> = dao.getAll().map { it.toDomain() }

    /**
     * Attempts to activate a feature immediately ONLY when technically supported and safe.
     * Never fakes activation for missing API keys, external services, safety locks, or new-APK requirements.
     */
    suspend fun addNow(featureId: String): BrainResult<FutureFeatureRecord> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")

        if (existing.safetyLocked) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "${existing.name} is hard-locked by owner safety policy and cannot be auto-enabled.",
            )
        }
        if (existing.requiresNewApk || existing.status == FeatureStatus.REQUIRES_NEW_APK_BUILD) {
            return BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                "${existing.name} requires a new APK build (${existing.requirements}). Queued safely as Pending — never faked.",
            )
        }
        val adapter = adapters[featureId]
        if (adapter != null && adapter.isReadyToActivate()) {
            when (val res = adapter.activate(existing.configEndpoint, existing.configNotes)) {
                is BrainResult.Failure -> return res
                is BrainResult.Success -> Unit
            }
        } else if (!existing.canAddNow && existing.status != FeatureStatus.IMPLEMENTED && existing.status != FeatureStatus.PARTIALLY_IMPLEMENTED) {
            return BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                "${existing.name} needs setup first (${existing.requirements}). Use 'Add Later' or 'Configure'.",
            )
        }

        val updated = existing.copy(
            enabled = true,
            addLaterQueued = false,
            configVersion = existing.configVersion + 1,
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(updated.toEntity())
        pushSingleIfAvailable(updated)
        return BrainResult.Success(updated)
    }

    suspend fun markAddLater(featureId: String, queued: Boolean = true): BrainResult<FutureFeatureRecord> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        val updated = existing.copy(
            addLaterQueued = queued,
            configVersion = existing.configVersion + 1,
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(updated.toEntity())
        pushSingleIfAvailable(updated)
        return BrainResult.Success(updated)
    }

    suspend fun toggleEnabled(featureId: String, enabled: Boolean): BrainResult<FutureFeatureRecord> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        if (enabled && existing.safetyLocked) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "${existing.name} is hard-locked disabled by DHANNO safety policy.",
            )
        }
        if (enabled && !existing.canAddNow && existing.status in setOf(
                FeatureStatus.UNAVAILABLE,
                FeatureStatus.REQUIRES_NEW_APK_BUILD,
            )
        ) {
            return BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                "Cannot enable '${existing.name}' yet (${existing.status.label}). Queue with Add Later.",
            )
        }
        val updated = existing.copy(
            enabled = enabled,
            configVersion = existing.configVersion + 1,
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(updated.toEntity())
        pushSingleIfAvailable(updated)
        return BrainResult.Success(updated)
    }

    /**
     * Updates non-secret endpoint/notes/priority for future integration.
     * Blocks pasting raw secret keys (AIza..., sk-...) directly into synced configs.
     */
    suspend fun configure(
        featureId: String,
        endpoint: String,
        notes: String,
        priority: Int,
    ): BrainResult<FutureFeatureRecord> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        val cleanEndpoint = endpoint.trim().take(300)
        val cleanNotes = notes.trim().take(1000)
        val redactedEndpoint = securityEngine.redactSecrets(cleanEndpoint)
        val redactedNotes = securityEngine.redactSecrets(cleanNotes)
        if (redactedEndpoint != cleanEndpoint || redactedNotes != cleanNotes) {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Secret API keys detected! Store keys securely in Secrets panel / backend .env, never inside feature notes.",
            )
        }
        rollbackSnapshots[featureId] = existing
        val updated = existing.copy(
            configEndpoint = cleanEndpoint,
            configNotes = cleanNotes,
            priority = priority.coerceIn(1, 5),
            configVersion = existing.configVersion + 1,
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(updated.toEntity())
        pushSingleIfAvailable(updated)
        return BrainResult.Success(updated)
    }

    /**
     * Runs an honest readiness/compatibility diagnostic check on a single feature.
     * Never fakes external API health as passing when unconfigured.
     */
    suspend fun testFeature(featureId: String): BrainResult<String> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        val adapter = adapters[featureId]
        return when {
            existing.safetyLocked -> BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "TEST BLOCKED (Expected): ${existing.name} is hard-locked by owner safety policy.",
            )
            adapter != null && adapter.isReadyToActivate() -> BrainResult.Success(
                "TEST PASS: Adapter v${adapter.adapterVersion} ready for ${existing.name}.",
                ServiceStatus.OPERATIONAL,
            )
            existing.status == FeatureStatus.IMPLEMENTED -> BrainResult.Success(
                "TEST PASS: ${existing.name} (v${existing.configVersion}) is operational locally.",
                ServiceStatus.OPERATIONAL,
            )
            existing.status == FeatureStatus.PARTIALLY_IMPLEMENTED -> BrainResult.Success(
                "TEST PARTIAL: Core works; remaining setup → ${existing.requirements}",
                ServiceStatus.UNCONFIGURED_EXTERNAL,
            )
            else -> BrainResult.Failure(
                BrainErrorCode.UNCONFIGURED_SERVICE,
                "TEST PENDING (${existing.status.label}): ${existing.requirements}",
            )
        }
    }

    /**
     * Bumps config version safely after saving a rollback snapshot.
     * If an adapter is ready, marks it updated; otherwise logs an upgrade-ready note honestly.
     */
    suspend fun updateFeature(featureId: String): BrainResult<FutureFeatureRecord> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        if (existing.safetyLocked) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "${existing.name} cannot be updated while hard-locked by safety policy.",
            )
        }
        rollbackSnapshots[featureId] = existing
        val adapter = adapters[featureId]
        val statusNote = when {
            adapter != null && adapter.isReadyToActivate() -> "Updated adapter v${adapter.adapterVersion}"
            existing.requiresNewApk -> "Config bumped; new APK still required for native code"
            existing.status == FeatureStatus.IMPLEMENTED -> "Verified config v${existing.configVersion + 1}"
            else -> "Pending upgrade plan refreshed (${existing.status.label})"
        }
        val updated = existing.copy(
            configVersion = existing.configVersion + 1,
            configNotes = if (existing.configNotes.isBlank()) statusNote else "${existing.configNotes} | $statusNote".take(1000),
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(updated.toEntity())
        pushSingleIfAvailable(updated)
        return BrainResult.Success(updated, note = statusNote)
    }

    suspend fun rollbackFeature(featureId: String): BrainResult<FutureFeatureRecord> {
        val snapshot = rollbackSnapshots.remove(featureId)
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "No rollback snapshot saved for '$featureId'.")
        val restored = snapshot.copy(
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(restored.toEntity())
        pushSingleIfAvailable(restored)
        return BrainResult.Success(restored, note = "Rolled back to v${restored.configVersion}.")
    }

    /**
     * Safely removes user/DHANNO proposals only. Core SYSTEM entries and safety-locked policies
     * are preserved so no tracked requirement is silently lost.
     */
    suspend fun removeFeature(featureId: String): BrainResult<String> {
        val existing = dao.findById(featureId)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Feature '$featureId' not found.")
        if (existing.safetyLocked || existing.proposedBy == "SYSTEM") {
            return BrainResult.Failure(
                BrainErrorCode.FORBIDDEN,
                "Core or safety-locked entry '${existing.name}' cannot be removed. Disable or use Add Later instead.",
            )
        }
        rollbackSnapshots[featureId] = existing
        dao.deleteById(featureId)
        return BrainResult.Success("Removed proposal '${existing.name}'.")
    }

    suspend fun proposeByUser(
        name: String,
        description: String,
        category: FeatureCategory = FeatureCategory.AUTOMATION_PLUGIN,
        status: FeatureStatus = FeatureStatus.PLANNED,
        requirements: String = "To be defined during upgrade planning",
        dependencies: String = "DHANNO Core v2.0.0",
        priority: Int = 3,
    ): BrainResult<FutureFeatureRecord> {
        val cleanName = name.trim().take(120)
        val cleanDesc = description.trim().take(1000)
        if (cleanName.isBlank() || cleanDesc.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Feature name and description are required.")
        }
        val safeId = "user_" + cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40) +
            "_" + UUID.randomUUID().toString().take(6)
        val now = System.currentTimeMillis()
        val record = FutureFeatureRecord(
            id = safeId,
            name = cleanName,
            hindiName = cleanName,
            description = securityEngine.redactSecrets(cleanDesc),
            category = category,
            status = status,
            requirements = requirements.trim().ifEmpty { "Owner specification pending" }.take(300),
            dependencies = dependencies.trim().ifEmpty { "DHANNO Core v2.0.0" }.take(300),
            enabled = false,
            addLaterQueued = true,
            canAddNow = status == FeatureStatus.IMPLEMENTED,
            requiresNewApk = status == FeatureStatus.REQUIRES_NEW_APK_BUILD,
            safetyLocked = false,
            proposedBy = "USER",
            priority = priority.coerceIn(1, 5),
            configVersion = 1,
            syncedToCloud = false,
            createdAtMs = now,
            updatedAtMs = now,
        )
        dao.upsert(record.toEntity())
        pushSingleIfAvailable(record)
        return BrainResult.Success(record)
    }

    /**
     * Generates concrete, non-duplicate future upgrade proposals from DHANNO AI itself
     * based on current runtime errors and unconfigured capability gaps.
     */
    suspend fun generateDhannoProposals(): List<FutureFeatureRecord> {
        val existingIds = dao.getAll().map { it.id }.toSet()
        val recentErrors = BrainLogger.recentErrors.value.size
        val now = System.currentTimeMillis()
        val candidates = mutableListOf(
            FutureFeatureRecord(
                id = "dhanno_prop_smart_digest",
                name = "Morning Hindi Briefing Scheduler",
                hindiName = "सुबह का स्मार्ट हिन्दी ब्रीफिंग",
                description = "Daily 8:00 AM summary combining business P&L, paper trade alerts, pending goals, and queued Add Later upgrades.",
                category = FeatureCategory.AUTOMATION_PLUGIN,
                status = FeatureStatus.PLANNED,
                requirements = "WorkManager schedule + optional POST_NOTIFICATIONS opt-in",
                dependencies = "PlanningEngine, BusinessEngine, VoiceEngine",
                enabled = false,
                addLaterQueued = true,
                canAddNow = false,
                requiresNewApk = false,
                safetyLocked = false,
                proposedBy = "DHANNO",
                priority = 4,
                createdAtMs = now,
                updatedAtMs = now,
            ),
            FutureFeatureRecord(
                id = "dhanno_prop_memory_semantic_vector",
                name = "Semantic Vector Memory Recall",
                hindiName = "वेक्टर आधारित स्मार्ट मेमोरी खोज",
                description = "Upgrade keyword memory search to embedding-based semantic recall for deeper multi-month conversation continuity.",
                category = FeatureCategory.MEMORY,
                status = FeatureStatus.REQUIRES_EXTERNAL_SERVICE,
                requirements = "Embedding endpoint or local ONNX embedding model",
                dependencies = "MemoryEngine, Cloud Firestore Sync",
                enabled = false,
                addLaterQueued = true,
                canAddNow = false,
                requiresNewApk = false,
                safetyLocked = false,
                proposedBy = "DHANNO",
                priority = 4,
                createdAtMs = now,
                updatedAtMs = now,
            ),
            FutureFeatureRecord(
                id = "dhanno_prop_crash_guard_diagnostics",
                name = "Automated Diagnostics Bundle Exporter",
                hindiName = "डायग्नोस्टिक्स रिपोर्ट एक्सपोर्टर",
                description = "One-tap redacted error & health bundle generator ($recentErrors recent warnings/errors observed) for faster upgrades.",
                category = FeatureCategory.SECURITY_CLOUD,
                status = FeatureStatus.PLANNED,
                requirements = "Redaction filter + local share sheet",
                dependencies = "SystemHealthEngine, SecurityEngine",
                enabled = false,
                addLaterQueued = true,
                canAddNow = false,
                requiresNewApk = false,
                safetyLocked = false,
                proposedBy = "DHANNO",
                priority = if (recentErrors > 0) 5 else 3,
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
        val created = mutableListOf<FutureFeatureRecord>()
        for (item in candidates) {
            if (item.id !in existingIds) {
                dao.upsert(item.toEntity())
                pushSingleIfAvailable(item)
                created.add(item)
            }
        }
        return created
    }

    /**
     * Full two-way version-safe sync between Room and Cloud Firestore so future plans
     * survive reinstalling or switching phones.
     */
    suspend fun syncWithCloud(): BrainResult<String> {
        val local = dao.getAll().map { it.toDomain() }
        val pullRes = cloudStore.pullFeatures()
        if (pullRes is BrainResult.Failure) {
            return pullRes
        }
        val remoteList = (pullRes as BrainResult.Success).data
        val remoteMap = remoteList.associateBy { it.id }
        val localMap = local.associateBy { it.id }

        var pulledCount = 0
        for (remote in remoteList) {
            val current = localMap[remote.id]
            val remoteWins = current == null ||
                remote.configVersion > current.configVersion ||
                (remote.configVersion == current.configVersion && remote.updatedAtMs > current.updatedAtMs)
            if (remoteWins) {
                dao.upsert(remote.copy(syncedToCloud = true).toEntity())
                pulledCount++
            }
        }

        val toPush = local.filter { loc ->
            val rem = remoteMap[loc.id]
            rem == null ||
                !loc.syncedToCloud ||
                loc.configVersion > rem.configVersion ||
                (loc.configVersion == rem.configVersion && loc.updatedAtMs > rem.updatedAtMs)
        }
        if (toPush.isNotEmpty()) {
            when (val pushRes = cloudStore.pushFeatures(toPush)) {
                is BrainResult.Success -> toPush.forEach { dao.markSynced(it.id, true) }
                is BrainResult.Failure -> return pushRes
            }
        }
        return BrainResult.Success("Future Plans Synced: pushed ${toPush.size}, pulled $pulledCount.")
    }

    private suspend fun pushSingleIfAvailable(record: FutureFeatureRecord) {
        if (cloudStore.status == ServiceStatus.OPERATIONAL) {
            when (cloudStore.pushFeatures(listOf(record))) {
                is BrainResult.Success -> dao.markSynced(record.id, true)
                is BrainResult.Failure -> Unit // Stays safely queued with syncedToCloud = false
            }
        }
    }

    private fun FutureFeatureEntity.toDomain(): FutureFeatureRecord = FutureFeatureRecord(
        id = id,
        name = name,
        hindiName = hindiName,
        description = description,
        category = FeatureCategory.entries.firstOrNull { it.name == category } ?: FeatureCategory.AUTOMATION_PLUGIN,
        status = FeatureStatus.entries.firstOrNull { it.name == status } ?: FeatureStatus.PLANNED,
        requirements = requirements,
        dependencies = dependencies,
        enabled = enabled,
        addLaterQueued = addLaterQueued,
        canAddNow = canAddNow,
        requiresNewApk = requiresNewApk,
        safetyLocked = safetyLocked,
        proposedBy = proposedBy,
        configEndpoint = configEndpoint,
        configNotes = configNotes,
        pluginId = pluginId,
        priority = priority,
        configVersion = configVersion,
        syncedToCloud = syncedToCloud,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
    )

    private fun FutureFeatureRecord.toEntity(): FutureFeatureEntity = FutureFeatureEntity(
        id = id,
        name = name,
        hindiName = hindiName,
        description = description,
        category = category.name,
        status = status.name,
        requirements = requirements,
        dependencies = dependencies,
        enabled = enabled,
        addLaterQueued = addLaterQueued,
        canAddNow = canAddNow,
        requiresNewApk = requiresNewApk,
        safetyLocked = safetyLocked,
        proposedBy = proposedBy,
        configEndpoint = configEndpoint,
        configNotes = configNotes,
        pluginId = pluginId,
        priority = priority,
        configVersion = configVersion,
        syncedToCloud = syncedToCloud,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
    )

    companion object {
        fun defaultCatalog(): List<FutureFeatureRecord> {
            val base = 1766000000000L
            fun item(
                id: String,
                name: String,
                hindiName: String,
                desc: String,
                cat: FeatureCategory,
                status: FeatureStatus,
                req: String,
                deps: String,
                enabled: Boolean = false,
                canAddNow: Boolean = false,
                addLater: Boolean = false,
                newApk: Boolean = false,
                locked: Boolean = false,
                pluginId: String = "",
                priority: Int = 3,
            ) = FutureFeatureRecord(
                id = id,
                name = name,
                hindiName = hindiName,
                description = desc,
                category = cat,
                status = status,
                requirements = req,
                dependencies = deps,
                enabled = enabled,
                addLaterQueued = addLater,
                canAddNow = canAddNow,
                requiresNewApk = newApk,
                safetyLocked = locked,
                proposedBy = "SYSTEM",
                pluginId = pluginId,
                priority = priority,
                configVersion = 1,
                syncedToCloud = false,
                createdAtMs = base,
                updatedAtMs = base,
            )

            return listOf(
                // IMPLEMENTED
                item("feat_gemini_ai_logic", "Gemini AI Logic (Hydrogen + Flash-Lite)", "लाइव जेमिनी AI", "Multi-turn streaming chat, deep reasoning, structured JSON & vision via Firebase App Check.", FeatureCategory.AI_MODEL, FeatureStatus.IMPLEMENTED, "Google Sign-In + Firebase App Check", "FirebaseAiLogicRepository", enabled = true, canAddNow = true, pluginId = "plugin.ai.firebase_logic", priority = 5),
                item("feat_emotion_engine", "Emotion & Personality Engine", "भावना और व्यक्तित्व इंजन", "Hindi/Hinglish/English emotion recognition, affection, humor & polite disagreement continuity.", FeatureCategory.AI_MODEL, FeatureStatus.IMPLEMENTED, "None (100% local)", "DhannoConfig", enabled = true, canAddNow = true, priority = 5),
                item("feat_room_memory", "Room Multi-Tier Memory", "लोकल Room मेमोरी", "8-tier persistent memory, conflict detection, privacy exclusion & JSON export/restore.", FeatureCategory.MEMORY, FeatureStatus.IMPLEMENTED, "None (100% local)", "DhannoDatabase v2", enabled = true, canAddNow = true, priority = 5),
                item("feat_12_agents", "12-Agent Orchestrator & Blackboard", "12 AI एजेंट सिस्टम", "Autonomous planning, shared blackboard handoffs & QA verification across all 12 specialists.", FeatureCategory.AGENT, FeatureStatus.IMPLEMENTED, "None (local + AI boundary)", "AgentOrchestrator", enabled = true, canAddNow = true, priority = 5),
                item("feat_trading_paper", "Trading Indicators & Paper Journal", "पेपर ट्रेडिंग और विश्लेषण", "SMA/EMA/MACD/RSI-14/Bollinger, position sizing, Room paper journal & P&L analytics.", FeatureCategory.TRADING_FINANCE, FeatureStatus.IMPLEMENTED, "None (paper mode only)", "TradingEngine", enabled = true, canAddNow = true, priority = 4),
                item("feat_business_ledger", "Business P&L & Forecasting", "बिजनेस खाता-बही", "Revenue/expense ledger, break-even calculations & growth forecasting.", FeatureCategory.BUSINESS, FeatureStatus.IMPLEMENTED, "None (100% local)", "BusinessEngine", enabled = true, canAddNow = true, priority = 4),
                item("feat_planning_automation", "Planning & Automation Rules", "योजना और ऑटोमेशन", "Goals, Eisenhower prioritization & recurring rule persistence in Room.", FeatureCategory.AUTOMATION_PLUGIN, FeatureStatus.IMPLEMENTED, "None (100% local)", "PlanningEngine, AutomationEngine", enabled = true, canAddNow = true, priority = 4),
                item("feat_security_governance", "Security RBAC, Redaction & Audit", "सुरक्षा और ऑडिट लॉग", "Rate limiting, secret redaction, owner approval gates & append-only audit logs.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.IMPLEMENTED, "None (100% local + Firestore rules)", "SecurityEngine", enabled = true, canAddNow = true, priority = 5),
                item("feat_easy_connect_hub", "Easy Connect & Update Hub", "आसान कनेक्ट व अपडेट हब", "1-tap Package ID/SHA-1/SHA-256 copy, Firebase Console link, Local Mode & backend URL tester.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.IMPLEMENTED, "None", "ConnectionSetupHelper", enabled = true, canAddNow = true, priority = 5),
                item("feat_assistant_bridge", "com.dhanno.assistant Bridge", "कम्पैटिबिलिटी ब्रिज", "Drop-in Kotlin adapter keeping existing package compatibility intact.", FeatureCategory.AUTOMATION_PLUGIN, FeatureStatus.IMPLEMENTED, "None", "DhannoMasterBrain", enabled = true, canAddNow = true, priority = 5),

                // PARTIALLY IMPLEMENTED
                item("feat_voice_engine", "Voice Engine (Hindi TTS + Live Voice)", "वॉइस इंजन", "Android Hindi TextToSpeech is live; real-time bidirectional Gemini Live audio stream pending.", FeatureCategory.VOICE, FeatureStatus.PARTIALLY_IMPLEMENTED, "RECORD_AUDIO permission + Live Voice wiring", "VoiceEngine", enabled = true, canAddNow = true, addLater = true, priority = 4),
                item("feat_document_engine", "Document & Knowledge Engine", "डॉक्यूमेंट और ज्ञान इंजन", "CSV & plain-text indexing active; binary PDF/DOCX extractors pending.", FeatureCategory.MEMORY, FeatureStatus.PARTIALLY_IMPLEMENTED, "PDF/DOCX parser adapter library", "DocumentEngine", enabled = true, canAddNow = true, addLater = true, priority = 3),
                item("feat_cloud_sync", "Cloud Multi-Device Memory Sync", "क्लाउड मल्टी-डिवाइस सिंक", "Firestore owner-scoped sync active after Google Sign-In; full Cloud Storage snapshots pending.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.PARTIALLY_IMPLEMENTED, "Google Sign-In + SHA-1 on com.ajaysisodiya.dhannoai", "FirestoreCloudSyncAdapter", enabled = true, canAddNow = true, addLater = true, pluginId = "plugin.memory.firestore_sync", priority = 5),

                // REQUIRES API KEY
                item("feat_web_search", "Live Web Search Grounding", "लाइव इंटरनेट खोज", "Multi-source internet research with citation verification & freshness scoring.", FeatureCategory.RESEARCH_MAPS, FeatureStatus.REQUIRES_API_KEY, "SEARCH_API_KEY in backend .env / Secrets panel", "WebSearchIntegrationAdapter", addLater = true, pluginId = "plugin.api.web_search", priority = 4),
                item("feat_maps_grounding", "Google Maps Places & Routes", "गूगल मैप्स इंटीग्रेशन", "Location-aware business, travel & nearby place lookup via backend proxy.", FeatureCategory.RESEARCH_MAPS, FeatureStatus.REQUIRES_API_KEY, "MAPS_API_KEY in backend .env / Secrets panel", "MapsIntegrationAdapter", addLater = true, priority = 3),
                item("feat_video_rendering", "AI Video Rendering Studio", "वीडियो निर्माण स्टूडियो", "Storyboard & SRT already work; MP4 rendering requires external Video API backend.", FeatureCategory.VISION_MEDIA, FeatureStatus.REQUIRES_API_KEY, "VIDEO_API_KEY in backend .env", "VideoApiIntegrationAdapter", addLater = true, pluginId = "plugin.creative.media_pipeline", priority = 3),
                item("feat_external_image_api", "Custom External Image API", "बाहरी इमेज API", "Optional non-Firebase image synthesis connector (SD/Flux/custom endpoint).", FeatureCategory.VISION_MEDIA, FeatureStatus.REQUIRES_API_KEY, "IMAGE_API_KEY in backend .env", "ImageApiIntegrationAdapter", addLater = true, priority = 2),

                // REQUIRES EXTERNAL SERVICE
                item("feat_cloud_storage_backup", "Cloud Storage Full JSON Backup", "क्लाउड स्टोरेज बैकअप", "Upload & restore encrypted non-private memory snapshots from Firebase Cloud Storage.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.REQUIRES_EXTERNAL_SERVICE, "Enable Cloud Storage bucket in Firebase Console", "CloudSyncAdapter", addLater = true, priority = 4),
                item("feat_nano_banana_images", "Nano Banana Runtime Image Gen", "इमेज जेनरेशन (Blaze)", "Runtime AI image creation & editing inside DHANNO using gemini-nano-banana-2.1.", FeatureCategory.VISION_MEDIA, FeatureStatus.REQUIRES_EXTERNAL_SERVICE, "Firebase Blaze plan (owner consent required)", "FirebaseAiLogicRepository", addLater = true, priority = 3),
                item("feat_postgres_backend", "Self-Hosted PostgreSQL Backend", "PostgreSQL बैकएंड सिंक", "Optional Node.js/Express + Postgres multi-tenant API included in /dhanno-brain-package.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.REQUIRES_EXTERNAL_SERVICE, "Deploy backend + set DATABASE_URL + update Backend URL in Hub", "DhannoApiService", addLater = true, priority = 3),
                item("feat_cloud_tts_voice", "Cloud Gemini TTS Natural Voices", "क्लाउड नेचुरल वॉइस TTS", "High-expressive Hindi/English studio TTS supplementing local Android TTS.", FeatureCategory.VOICE, FeatureStatus.REQUIRES_EXTERNAL_SERVICE, "Server TTS integration / Firebase AI TTS endpoint", "VoiceEngine", addLater = true, priority = 3),

                // REQUIRES PERMISSION (Android runtime permission / user consent)
                item("feat_perm_location_context", "Location-Aware Assistance", "लोकेशन आधारित सहायता", "Provides nearby maps & context suggestions strictly when the owner grants Android location permission.", FeatureCategory.ANDROID_DEVICE, FeatureStatus.REQUIRES_PERMISSION, "ACCESS_FINE_LOCATION / COARSE_LOCATION runtime opt-in", "AndroidAssistantEngine, MapsIntegrationAdapter", addLater = true, priority = 3),
                item("feat_perm_contacts_lookup", "Owner-Approved Contacts Lookup", "संपर्क खोज (अनुमति सहित)", "Helps prepare call/message drafts for chosen contacts with owner approval and zero silent sharing.", FeatureCategory.ANDROID_DEVICE, FeatureStatus.REQUIRES_PERMISSION, "READ_CONTACTS opt-in + owner confirmation gate", "AndroidAssistantEngine", addLater = true, priority = 3),

                // REQUIRES NEW APK BUILD
                item("feat_accessibility_bridge", "Android Accessibility Assistant", "एक्सेसिबिलिटी फोन सहायक", "Opt-in screen context reading & guided UI actions with owner confirmation.", FeatureCategory.ANDROID_DEVICE, FeatureStatus.REQUIRES_NEW_APK_BUILD, "AccessibilityService XML + Manifest + User Opt-In + New APK", "AndroidAssistantEngine", addLater = true, newApk = true, pluginId = "plugin.android.accessibility", priority = 3),
                item("feat_notification_digest", "Smart Notification Listener", "स्मार्ट नोटिफिकेशन सारांश", "Summarizes incoming messages/alerts privately on device with opt-in permission.", FeatureCategory.ANDROID_DEVICE, FeatureStatus.REQUIRES_NEW_APK_BUILD, "NotificationListenerService + Manifest + New APK", "AndroidAssistantEngine", addLater = true, newApk = true, priority = 3),
                item("feat_live_mic_stt", "Live Microphone Wake-Word & STT", "लाइव माइक वॉयस कमांड", "Hands-free Hindi/English voice input with runtime permission flow.", FeatureCategory.VOICE, FeatureStatus.REQUIRES_NEW_APK_BUILD, "RECORD_AUDIO permission + Manifest + New APK", "VoiceEngine", addLater = true, newApk = true, priority = 4),
                item("feat_camerax_lens", "CameraX Live Multimodal Lens", "कैमरा लाइव विज़न लेंस", "Capture documents/photos directly into Gemini Vision analysis.", FeatureCategory.VISION_MEDIA, FeatureStatus.REQUIRES_NEW_APK_BUILD, "CAMERA permission + CameraX libs + New APK", "FirebaseAiLogicRepository.analyzeBitmap", addLater = true, newApk = true, priority = 3),

                // PLANNED
                item("feat_custom_voice_clone", "Owner-Consented Custom Voice", "कस्टम वॉइस (अनुमति सहित)", "Personalized DHANNO voice profile strictly gated behind explicit recorded consent.", FeatureCategory.VOICE, FeatureStatus.PLANNED, "Consent protocol + licensed voice synthesis backend", "VoiceEngine, SecurityEngine", addLater = true, priority = 2),
                item("feat_family_workspace", "Multi-User Family Shared Workspace", "परिवार साझा कार्यक्षेत्र", "Optional shared goals/reminders between Ajay ji & family with strict role permissions.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.PLANNED, "Shared Firestore ACL schema + invite flow", "FirestoreCloudSyncAdapter", addLater = true, priority = 2),
                item("feat_gemini_nano_local", "On-Device Offline LLM (Gemini Nano)", "ऑफलाइन ऑन-डिवाइस AI", "Zero-internet reasoning on supported AICore Android devices.", FeatureCategory.AI_MODEL, FeatureStatus.PLANNED, "AICore SDK + compatible device NPU", "AiRepository", addLater = true, priority = 3),
                item("feat_email_whatsapp_connectors", "Messaging & Email Smart Drafts", "ईमेल / मैसेजिंग कनेक्टर", "Zero-auto-send draft generator requiring explicit owner review before sending.", FeatureCategory.BUSINESS, FeatureStatus.PLANNED, "OAuth2 scopes / official APIs + approval gate", "SecurityEngine, BusinessEngine", addLater = true, priority = 3),

                // PENDING (awaiting user/owner action or registration)
                item("feat_sha1_firebase_link", "Google Sign-In SHA-1 Registration", "Firebase SHA-1 जोड़ना", "Pending manual SHA-1 registration on com.ajaysisodiya.dhannoai in Firebase Console to unlock live cloud sync.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.PENDING, "Add Debug SHA-1 in Firebase Console + download updated google-services.json", "GoogleAuthHelper", addLater = true, priority = 5),
                item("feat_release_keystore", "Signed Release APK Upload Key", "Release APK साइनिंग कुंजी", "Pending owner-provided private upload keystore (KEYSTORE_PATH/STORE_PASSWORD/KEY_PASSWORD) for Play/Release builds.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.PENDING, "Private upload .jks keystore stored securely outside Git", "Gradle signingConfigs.release", addLater = true, priority = 4),

                // UNAVAILABLE (HARD-LOCKED / POLICY)
                item("feat_live_broker_trading", "Real-Money Live Broker Execution", "लाइव रियल-मनी ट्रेडिंग (लॉक)", "Automated live broker orders (Kite/Upstox/etc.). Permanently disabled until legal, broker & explicit owner unlock.", FeatureCategory.TRADING_FINANCE, FeatureStatus.UNAVAILABLE, "Broker API + Compliance Review + Explicit Owner Unlock", "TradingEngine", enabled = false, locked = true, pluginId = "plugin.trading.broker_bridge", priority = 1),
                item("feat_silent_self_mod", "Silent Self-Modifying Code", "स्वतः कोड बदलाव (लॉक)", "Unapproved self-edits to core brain logic. Permanently disabled by zero-trust safety policy.", FeatureCategory.SECURITY_CLOUD, FeatureStatus.UNAVAILABLE, "Blocked by SILENT_SELF_MODIFICATION_ALLOWED = false", "SelfImprovementEngine", enabled = false, locked = true, priority = 1),
            )
        }
    }
}
