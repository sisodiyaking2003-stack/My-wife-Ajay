package com.example.dhanno.engines

import com.example.dhanno.core.ApprovalRequest
import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.AuditLogEntry
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.SystemEventBus
import com.example.dhanno.core.ToolPermission
import com.example.dhanno.core.UserRole
import com.example.dhanno.memory.AuditLogDao
import com.example.dhanno.memory.AuditLogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Security & Governance engine:
 * - Role-based access control (OWNER / TRUSTED / GUEST)
 * - Sliding-window rate limiter
 * - Consent registry
 * - Human-in-the-loop approval queue for consequential actions
 * - Append-only Room audit logging
 * - Secret redaction & input validation helpers
 */
class SecurityEngine(
    private val auditLogDao: AuditLogDao,
    private val eventBus: SystemEventBus,
) {
    private val requestWindows = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val consents = ConcurrentHashMap<String, Boolean>().apply {
        put("local_memory", true)
        put("preference_learning", true)
        put("custom_voice_clone", false)
        put("live_trading_real_money", false)
        put("proactive_suggestions", true)
        put("silent_code_modification", false)
    }

    private val _pendingApprovals = MutableStateFlow<List<ApprovalRequest>>(emptyList())
    val pendingApprovals: StateFlow<List<ApprovalRequest>> = _pendingApprovals.asStateFlow()

    private val _permissionHistory = MutableStateFlow<List<String>>(emptyList())
    val permissionHistory: StateFlow<List<String>> = _permissionHistory.asStateFlow()

    val auditLogs: Flow<List<AuditLogEntry>> = auditLogDao.observeRecent().map { list ->
        list.map {
            AuditLogEntry(
                id = it.id,
                actor = it.actor,
                role = UserRole.entries.firstOrNull { r -> r.name == it.role } ?: UserRole.GUEST,
                action = it.action,
                resource = it.resource,
                outcome = it.outcome,
                metadataJson = it.metadataJson,
                timestampMs = it.timestampMs,
            )
        }
    }

    private val secretPatterns = listOf(
        Regex("AIza[0-9A-Za-z_-]{20,}"),
        Regex("sk-[0-9A-Za-z]{20,}"),
        Regex("(?i)(api[_-]?key|secret|password|passwd|bearer|otp|pin|cvv|passcode)\\s*[:=]\\s*\\S+"),
    )

    private val credentialCueRegex = Regex("(?i)\\b(otp|one[- ]time[- ]password|cvv|atm pin|upi pin|banking password|netbanking password|card pin)\\b")

    fun containsSensitiveAuthCredential(text: String): Boolean =
        credentialCueRegex.containsMatchIn(text)

    fun checkRoleAccess(role: UserRole, required: UserRole): Boolean = role.level >= required.level

    fun checkRateLimit(actorId: String, maxPerMinute: Int = DhannoConfig.DEFAULT_RATE_LIMIT_PER_MINUTE): Boolean {
        val now = System.currentTimeMillis()
        val window = requestWindows.computeIfAbsent(actorId) { ArrayDeque() }
        synchronized(window) {
            while (window.isNotEmpty() && now - window.first() > 60_000L) {
                window.removeFirst()
            }
            if (window.size >= maxPerMinute) {
                eventBus.emit(BrainEvent.SecurityAlert("WARN", "Rate limit exceeded for $actorId"))
                return false
            }
            window.addLast(now)
            return true
        }
    }

    fun hasConsent(scope: String): Boolean = consents[scope] == true

    fun setConsent(scope: String, granted: Boolean): BrainResult<Boolean> {
        if (scope == "live_trading_real_money" && granted) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "Real-money trading consent cannot be unlocked via runtime toggle; broker credentials & offline owner unlock are required.",
            )
        }
        if (scope == "silent_code_modification" && granted) {
            return BrainResult.Failure(
                BrainErrorCode.SAFETY_LOCKED,
                "Silent application code modification is permanently prohibited by policy.",
            )
        }
        consents[scope] = granted
        val entry = "${if (granted) "GRANTED" else "REVOKED"}: $scope"
        _permissionHistory.value = (listOf(entry) + _permissionHistory.value).take(40)
        return BrainResult.Success(granted)
    }

    fun getAllConsents(): Map<String, Boolean> = consents.toMap()

    fun isPermissionAllowed(role: UserRole, permission: ToolPermission): BrainResult<Unit> = when {
        permission == ToolPermission.FINANCIAL_LIVE_LOCKED ->
            BrainResult.Failure(BrainErrorCode.SAFETY_LOCKED, "Real-money financial actions are locked.")
        permission == ToolPermission.CONSEQUENTIAL_ACTION && role != UserRole.OWNER ->
            BrainResult.Failure(BrainErrorCode.FORBIDDEN, "Only OWNER (${DhannoConfig.OWNER_NAME}) may approve consequential actions.")
        else -> BrainResult.Success(Unit)
    }

    fun requestApproval(actionType: String, target: String, description: String, requestedBy: String, riskLevel: String = "HIGH"): ApprovalRequest {
        val req = ApprovalRequest(
            id = UUID.randomUUID().toString(),
            actionType = actionType,
            target = target,
            description = description,
            requestedBy = requestedBy,
            riskLevel = riskLevel,
        )
        _pendingApprovals.value = _pendingApprovals.value + req
        eventBus.emit(BrainEvent.ApprovalRequested(req.id, "$actionType -> $target"))
        return req
    }

    fun resolveApproval(requestId: String, approve: Boolean): BrainResult<ApprovalRequest> {
        val existing = _pendingApprovals.value.firstOrNull { it.id == requestId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Approval request $requestId not found.")
        val updated = existing.copy(
            status = if (approve) ApprovalStatus.APPROVED else ApprovalStatus.REJECTED,
            resolvedAtMs = System.currentTimeMillis(),
        )
        _pendingApprovals.value = _pendingApprovals.value.map { if (it.id == requestId) updated else it }
        return BrainResult.Success(updated)
    }

    fun redactSecrets(input: String): String {
        var sanitized = input
        secretPatterns.forEach { regex ->
            sanitized = sanitized.replace(regex, "[REDACTED_SECRET]")
        }
        return sanitized
    }

    suspend fun logAudit(
        actor: String,
        role: UserRole,
        action: String,
        resource: String,
        outcome: String,
        metadataJson: String = "{}",
    ) {
        val entity = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            actor = actor,
            role = role.name,
            action = action,
            resource = resource,
            outcome = outcome,
            metadataJson = redactSecrets(metadataJson),
            timestampMs = System.currentTimeMillis(),
        )
        auditLogDao.insert(entity)
    }

    suspend fun clearAuditLogs() = auditLogDao.clearAll()
}
