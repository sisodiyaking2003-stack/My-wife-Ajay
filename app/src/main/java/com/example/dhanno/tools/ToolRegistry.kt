package com.example.dhanno.tools

import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.SystemEventBus
import com.example.dhanno.core.ToolDefinition
import com.example.dhanno.core.ToolInvocationResult
import com.example.dhanno.core.ToolPermission
import com.example.dhanno.core.UserRole
import com.example.dhanno.engines.SecurityEngine
import java.util.concurrent.ConcurrentHashMap

typealias ToolHandler = suspend (params: Map<String, String>) -> BrainResult<String>

/**
 * Central Tool Registry enforcing RBAC, consent, rate limiting, owner approval gating,
 * execution timing, and audit logging across every agent & API tool invocation.
 */
class ToolRegistry(
    private val securityEngine: SecurityEngine,
    private val eventBus: SystemEventBus,
) {
    private val definitions = ConcurrentHashMap<String, ToolDefinition>()
    private val handlers = ConcurrentHashMap<String, ToolHandler>()

    fun register(definition: ToolDefinition, handler: ToolHandler) {
        definitions[definition.id] = definition
        handlers[definition.id] = handler
    }

    fun listTools(): List<ToolDefinition> = definitions.values.sortedBy { it.id }

    fun getTool(toolId: String): ToolDefinition? = definitions[toolId]

    suspend fun invoke(
        toolId: String,
        params: Map<String, String>,
        actor: String,
        role: UserRole = UserRole.OWNER,
        ownerApproved: Boolean = false,
    ): ToolInvocationResult {
        val start = System.currentTimeMillis()
        val def = definitions[toolId] ?: return ToolInvocationResult(
            toolId = toolId,
            success = false,
            output = "Tool '$toolId' is not registered.",
            status = ServiceStatus.UNCONFIGURED_EXTERNAL,
        )

        if (!securityEngine.checkRateLimit("tool:$actor")) {
            securityEngine.logAudit(actor, role, "TOOL_INVOKE", toolId, "RATE_LIMITED")
            return ToolInvocationResult(toolId, false, "Rate limit exceeded. Try again shortly.", ServiceStatus.OPERATIONAL)
        }

        if (!securityEngine.checkRoleAccess(role, def.minimumRole)) {
            securityEngine.logAudit(actor, role, "TOOL_INVOKE", toolId, "FORBIDDEN_ROLE")
            eventBus.emit(BrainEvent.ToolExecuted(toolId, allowed = false))
            return ToolInvocationResult(toolId, false, "Role $role cannot invoke $toolId (requires ${def.minimumRole}).", ServiceStatus.OPERATIONAL)
        }

        val permCheck = securityEngine.isPermissionAllowed(role, def.permission)
        if (permCheck is BrainResult.Failure) {
            securityEngine.logAudit(actor, role, "TOOL_INVOKE", toolId, permCheck.code.name)
            eventBus.emit(BrainEvent.ToolExecuted(toolId, allowed = false))
            return ToolInvocationResult(toolId, false, permCheck.message, ServiceStatus.SAFETY_LOCKED)
        }

        if (def.requiresApproval && !ownerApproved) {
            val approval = securityEngine.requestApproval(
                actionType = "TOOL_EXECUTION",
                target = def.id,
                description = "${def.name} with params=${params.keys.joinToString(",")}",
                requestedBy = actor,
                riskLevel = if (def.permission == ToolPermission.CONSEQUENTIAL_ACTION) "HIGH" else "MEDIUM",
            )
            securityEngine.logAudit(actor, role, "TOOL_APPROVAL_REQUESTED", toolId, approval.id)
            return ToolInvocationResult(
                toolId = toolId,
                success = false,
                output = "Owner approval required before executing ${def.name}. Approval ID: ${approval.id}",
                status = def.serviceStatus,
                requiresApproval = true,
                approvalRequestId = approval.id,
            )
        }

        val handler = handlers[toolId] ?: return ToolInvocationResult(
            toolId = toolId,
            success = false,
            output = "No handler bound for tool '$toolId'.",
            status = ServiceStatus.UNCONFIGURED_EXTERNAL,
        )

        val res = handler(params)
        val duration = System.currentTimeMillis() - start
        eventBus.emit(BrainEvent.ToolExecuted(toolId, allowed = true))
        return when (res) {
            is BrainResult.Success -> {
                securityEngine.logAudit(actor, role, "TOOL_INVOKE", toolId, "SUCCESS", """{"durationMs":$duration}""")
                ToolInvocationResult(toolId, true, res.data, res.status, durationMs = duration)
            }
            is BrainResult.Failure -> {
                securityEngine.logAudit(actor, role, "TOOL_INVOKE", toolId, "FAILED:${res.code.name}")
                ToolInvocationResult(toolId, false, res.message, def.serviceStatus, durationMs = duration)
            }
        }
    }
}
