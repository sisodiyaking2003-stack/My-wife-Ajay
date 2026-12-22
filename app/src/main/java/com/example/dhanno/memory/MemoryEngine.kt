package com.example.dhanno.memory

import com.example.dhanno.ai.AiChatTurn
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.MemoryConflict
import com.example.dhanno.core.MemoryRecord
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.SystemEventBus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Complete multi-tier memory engine:
 * - Short-term conversation buffer
 * - Long-term, episodic, semantic, preference, project, task, and summary stores (Room)
 * - Private entries held only in process memory until the private session is cleared
 * - Conflict detection & resolution
 * - Correction, deletion, privacy controls, consent enforcement
 * - Relevance-ranked search
 * - JSON export / backup / restore
 * - Pending cloud sync queue integration
 */
class MemoryEngine(
    private val memoryDao: MemoryDao,
    private val syncQueueDao: SyncQueueDao,
    private val eventBus: SystemEventBus,
) {
    private val shortTermTurns = ArrayDeque<AiChatTurn>(DhannoConfig.MAX_SHORT_TERM_TURNS)
    private val _shortTermFlow = MutableStateFlow<List<AiChatTurn>>(emptyList())
    val shortTermHistory: StateFlow<List<AiChatTurn>> = _shortTermFlow.asStateFlow()

    private val _memoryEnabled = MutableStateFlow(true)
    val memoryEnabled: StateFlow<Boolean> = _memoryEnabled.asStateFlow()

    private val _privateSessionMemories = MutableStateFlow<Map<String, MemoryRecord>>(emptyMap())

    fun setMemoryEnabled(enabled: Boolean) {
        _memoryEnabled.value = enabled
    }

    private val forbiddenSecretRegex = Regex("(?i)\\b(otp|one[- ]time[- ]password|cvv|atm pin|upi pin|banking password|netbanking password|password\\s*[:=]|pin\\s*[:=])\\b")

    val allMemories: Flow<List<MemoryRecord>> = combine(memoryDao.observeAll(), _privateSessionMemories) { stored, privateSession ->
        (stored.map { it.toDomain() } + privateSession.values).sortedByDescending { it.updatedAtMs }
    }
    val openConflicts: Flow<List<MemoryConflict>> = memoryDao.observeOpenConflicts().map { list ->
        list.map {
            MemoryConflict(
                id = it.id,
                memoryKey = it.memoryKey,
                existingId = it.existingId,
                existingValue = it.existingValue,
                incomingValue = it.incomingValue,
                detectedAtMs = it.detectedAtMs,
                resolved = it.resolved,
            )
        }
    }

    fun recordTurn(role: String, text: String) {
        if (text.isBlank()) return
        if (shortTermTurns.size >= DhannoConfig.MAX_SHORT_TERM_TURNS) {
            shortTermTurns.removeFirst()
        }
        shortTermTurns.addLast(AiChatTurn(role = role, text = text))
        _shortTermFlow.value = shortTermTurns.toList()
    }

    fun clearShortTerm() {
        shortTermTurns.clear()
        _shortTermFlow.value = emptyList()
        clearPrivateSession()
    }

    fun clearPrivateSession() {
        _privateSessionMemories.value = emptyMap()
    }

    /**
     * Builds a deterministic conversation summary from the current short-term buffer and saves it.
     */
    suspend fun saveConversationSummary(topic: String = "Session Summary"): BrainResult<MemoryRecord> {
        if (shortTermTurns.isEmpty()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "No conversation turns available to summarize.")
        }
        val userTurns = shortTermTurns.filter { it.role == "user" }.takeLast(5)
        val summaryText = "Topic: $topic | Turns: ${shortTermTurns.size} | Highlights: " +
            userTurns.joinToString(" ; ") { it.text.take(60) }
        return saveMemory(
            type = MemoryType.SUMMARY,
            key = "summary_${System.currentTimeMillis() / 60000}",
            content = summaryText,
            tags = listOf("summary", "conversation"),
            importance = 6,
            consentGranted = true,
            source = "auto_summary",
        )
    }

    suspend fun saveMemory(
        type: MemoryType,
        key: String,
        content: String,
        tags: List<String> = emptyList(),
        importance: Int = 5,
        consentGranted: Boolean = true,
        isPrivate: Boolean = false,
        source: String = "user",
        forceOverwrite: Boolean = false,
    ): BrainResult<MemoryRecord> {
        if (!_memoryEnabled.value) {
            return BrainResult.Failure(
                BrainErrorCode.CONSENT_REQUIRED,
                "Memory saving is disabled by the owner. Enable it in Owner Control Center or Memory tab.",
            )
        }
        val cleanKey = key.trim().lowercase().replace(Regex("\\s+"), "_")
        val cleanContent = content.trim()
        if (cleanKey.isBlank() || cleanContent.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Memory key and content must not be empty.")
        }
        if (forbiddenSecretRegex.containsMatchIn(cleanKey) || forbiddenSecretRegex.containsMatchIn(cleanContent)) {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Passwords, OTPs, PINs, and CVVs are never saved in DHANNO memory for owner security.",
            )
        }
        if (type == MemoryType.PREFERENCE && DhannoConfig.REQUIRE_CONSENT_FOR_PREFERENCE_LEARNING && !consentGranted) {
            return BrainResult.Failure(
                BrainErrorCode.CONSENT_REQUIRED,
                "User consent is required before saving personal preferences.",
            )
        }

        val storedExisting = memoryDao.findByKey(cleanKey)
        val privateExisting = _privateSessionMemories.value[cleanKey]
        val existing = if (isPrivate) privateExisting ?: storedExisting?.toDomain() else storedExisting?.toDomain()
        if (privateExisting != null && !privateExisting.content.equals(cleanContent, ignoreCase = true) && !forceOverwrite) {
            return BrainResult.Failure(
                BrainErrorCode.CONFLICT,
                "A different private value already exists for key '$cleanKey'. Confirm an overwrite to replace it.",
            )
        }
        if (!isPrivate && storedExisting != null && !storedExisting.content.equals(cleanContent, ignoreCase = true) && !forceOverwrite) {
            if (storedExisting.isPrivate) {
                return BrainResult.Failure(
                    BrainErrorCode.CONFLICT,
                    "A different value already exists for key '$cleanKey'. Confirm an overwrite to replace it.",
                )
            }
            val conflict = ConflictEntity(
                id = UUID.randomUUID().toString(),
                memoryKey = cleanKey,
                existingId = storedExisting.id,
                existingValue = storedExisting.content,
                incomingValue = cleanContent,
                detectedAtMs = System.currentTimeMillis(),
                resolved = false,
            )
            memoryDao.upsertConflict(conflict)
            return BrainResult.Failure(
                BrainErrorCode.CONFLICT,
                "Conflict detected for key '$cleanKey'. Existing value preserved until resolved or overwritten.",
            )
        }

        val now = System.currentTimeMillis()
        val record = MemoryRecord(
            id = existing?.id ?: UUID.randomUUID().toString(),
            type = type,
            key = cleanKey,
            content = cleanContent,
            tags = tags.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct(),
            importance = importance.coerceIn(1, 10),
            consentGranted = consentGranted,
            isPrivate = isPrivate,
            source = source,
            version = (existing?.version ?: 0) + 1,
            createdAtMs = existing?.createdAtMs ?: now,
            updatedAtMs = now,
            syncedToCloud = false,
        )

        if (record.isPrivate) {
            if (storedExisting != null) {
                memoryDao.deleteById(storedExisting.id)
                syncQueueDao.deleteMemoryOperations(storedExisting.id)
                syncQueueDao.enqueue(
                    PendingSyncEntity(
                        id = UUID.randomUUID().toString(),
                        entityType = "MEMORY",
                        entityId = storedExisting.id,
                        operation = "DELETE",
                        payloadJson = JSONObject().put("id", storedExisting.id).toString(),
                        retryCount = 0,
                        status = "PENDING",
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
            }
            _privateSessionMemories.value = _privateSessionMemories.value + (cleanKey to record)
        } else {
            memoryDao.upsert(record.toEntity())
            _privateSessionMemories.value = _privateSessionMemories.value - cleanKey
            enqueueSync(entityId = record.id, operation = if (existing == null) "CREATE" else "UPDATE", record = record)
        }
        eventBus.emit(BrainEvent.MemoryMutated(record.id, if (existing == null) "CREATE" else "UPDATE"))
        return BrainResult.Success(record)
    }

    suspend fun correctMemory(id: String, correctedContent: String): BrainResult<MemoryRecord> {
        val existing = _privateSessionMemories.value.values.firstOrNull { it.id == id }
            ?: memoryDao.findById(id)?.toDomain()
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Memory $id not found.")
        return saveMemory(
            type = existing.type,
            key = existing.key,
            content = correctedContent,
            tags = existing.tags,
            importance = existing.importance,
            consentGranted = existing.consentGranted,
            isPrivate = existing.isPrivate,
            source = "owner_correction",
            forceOverwrite = true,
        )
    }

    suspend fun deleteMemory(id: String): BrainResult<Unit> {
        val privateEntry = _privateSessionMemories.value.entries.firstOrNull { it.value.id == id }
        if (privateEntry != null) {
            _privateSessionMemories.value = _privateSessionMemories.value - privateEntry.key
            eventBus.emit(BrainEvent.MemoryMutated(id, "DELETE"))
            return BrainResult.Success(Unit)
        }
        val existing = memoryDao.findById(id)
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Memory $id not found.")
        memoryDao.deleteById(id)
        syncQueueDao.enqueue(
            PendingSyncEntity(
                id = UUID.randomUUID().toString(),
                entityType = "MEMORY",
                entityId = id,
                operation = "DELETE",
                payloadJson = JSONObject().put("id", id).put("key", existing.memoryKey).toString(),
                retryCount = 0,
                status = "PENDING",
                createdAtMs = System.currentTimeMillis(),
            ),
        )
        eventBus.emit(BrainEvent.MemoryMutated(id, "DELETE"))
        return BrainResult.Success(Unit)
    }

    suspend fun resolveConflict(conflictId: String, useIncoming: Boolean, existingId: String, incomingValue: String): BrainResult<Unit> {
        if (useIncoming) {
            val res = correctMemory(existingId, incomingValue)
            if (res is BrainResult.Failure) return res
        }
        memoryDao.markConflictResolved(conflictId)
        return BrainResult.Success(Unit)
    }

    suspend fun search(query: String, includePrivate: Boolean = false, limit: Int = 10): List<MemoryRecord> {
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        val all = memoryDao.getAll().map { it.toDomain() } +
            if (includePrivate) _privateSessionMemories.value.values else emptyList()
        if (tokens.isEmpty()) return all.sortedByDescending { it.importance }.take(limit)

        return all.mapNotNull { rec ->
            val haystack = "${rec.key} ${rec.content} ${rec.tags.joinToString(" ")}".lowercase()
            val hits = tokens.count { haystack.contains(it) }
            if (hits == 0) null else rec to (hits * 3 + rec.importance)
        }.sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun buildContextSnippet(query: String, includePrivate: Boolean = false): String {
        val relevant = search(query, includePrivate = includePrivate, limit = 5)
        if (relevant.isEmpty()) return ""
        return relevant.joinToString("\n") { "- [${it.type.name}] ${it.key}: ${it.content}" }
    }

    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("owner", DhannoConfig.OWNER_NAME)
        val items = JSONArray()
        memoryDao.getAll().map { it.toDomain() }.filterNot { it.isPrivate }.forEach { record ->
            items.put(
                JSONObject()
                    .put("id", record.id)
                    .put("type", record.type.name)
                    .put("key", record.key)
                    .put("content", record.content)
                    .put("tagsCsv", record.tags.joinToString(","))
                    .put("importance", record.importance)
                    .put("consentGranted", record.consentGranted)
                    .put("isPrivate", record.isPrivate)
                    .put("source", record.source)
                    .put("version", record.version)
                    .put("createdAtMs", record.createdAtMs)
                    .put("updatedAtMs", record.updatedAtMs),
            )
        }
        root.put("memories", items)
        return root.toString(2)
    }

    suspend fun restoreFromBackupJson(json: String): BrainResult<Int> = runCatching {
        val root = JSONObject(json)
        val arr = root.getJSONArray("memories")
        var restored = 0
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val memKey = obj.getString("key")
            val memContent = obj.getString("content")
            if (forbiddenSecretRegex.containsMatchIn(memKey) || forbiddenSecretRegex.containsMatchIn(memContent)) {
                continue
            }
            val entity = MemoryEntity(
                id = obj.optString("id", UUID.randomUUID().toString()),
                type = obj.optString("type", MemoryType.LONG_TERM.name),
                memoryKey = memKey,
                content = memContent,
                tagsCsv = obj.optString("tagsCsv", ""),
                importance = obj.optInt("importance", 5).coerceIn(1, 10),
                consentGranted = obj.optBoolean("consentGranted", true),
                isPrivate = obj.optBoolean("isPrivate", false),
                source = "backup_restore",
                version = obj.optInt("version", 1),
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                updatedAtMs = System.currentTimeMillis(),
                syncedToCloud = false,
            )
            if (entity.isPrivate) {
                val record = entity.toDomain()
                _privateSessionMemories.value = _privateSessionMemories.value + (record.key to record)
            } else {
                memoryDao.upsert(entity)
            }
            restored++
        }
        BrainResult.Success(restored)
    }.getOrElse { ex ->
        BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Backup restore failed: ${ex.message}", cause = ex)
    }

    suspend fun purgeAllMemories(): BrainResult<Unit> {
        memoryDao.deleteAll()
        clearShortTerm()
        eventBus.emit(BrainEvent.MemoryMutated("*", "PURGE_ALL"))
        return BrainResult.Success(Unit)
    }

    private suspend fun enqueueSync(entityId: String, operation: String, record: MemoryRecord) {
        if (record.isPrivate) return

        val payload = JSONObject()
            .put("id", record.id)
            .put("type", record.type.name)
            .put("key", record.key)
            .put("content", record.content)
            .put("importance", record.importance)
            .put("isPrivate", false)
            .put("version", record.version)
            .put("updatedAtMs", record.updatedAtMs)
            .toString()
        syncQueueDao.enqueue(
            PendingSyncEntity(
                id = UUID.randomUUID().toString(),
                entityType = "MEMORY",
                entityId = entityId,
                operation = operation,
                payloadJson = payload,
                retryCount = 0,
                status = "PENDING",
                createdAtMs = System.currentTimeMillis(),
            ),
        )
    }

    private fun MemoryEntity.toDomain(): MemoryRecord = MemoryRecord(
        id = id,
        type = MemoryType.entries.firstOrNull { it.name == type } ?: MemoryType.LONG_TERM,
        key = memoryKey,
        content = content,
        tags = tagsCsv.split(",").filter { it.isNotBlank() },
        importance = importance,
        consentGranted = consentGranted,
        isPrivate = isPrivate,
        source = source,
        version = version,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        syncedToCloud = syncedToCloud,
    )

    private fun MemoryRecord.toEntity(): MemoryEntity = MemoryEntity(
        id = id,
        type = type.name,
        memoryKey = key,
        content = content,
        tagsCsv = tags.joinToString(","),
        importance = importance,
        consentGranted = consentGranted,
        isPrivate = isPrivate,
        source = source,
        version = version,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        syncedToCloud = syncedToCloud,
    )
}
