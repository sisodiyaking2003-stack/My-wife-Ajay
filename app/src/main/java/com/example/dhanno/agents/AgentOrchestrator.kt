package com.example.dhanno.agents

import com.example.dhanno.ai.IntelligenceEngine
import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.AutonomousMode
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ExecutionPlan
import com.example.dhanno.core.ExecutionStep
import com.example.dhanno.core.SystemEventBus
import com.example.dhanno.core.TaskStatus
import com.example.dhanno.memory.MemoryEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Central Autonomous Multi-Agent Orchestrator:
 * - Understands final objective
 * - Builds structured execution plans
 * - Detects missing resources & essential clarifying questions
 * - Executes specialized agents step-by-step with monitoring & recovery
 * - Supports pausing and resuming interrupted plans
 * - Verifies outputs and reports honest limitations
 */
class AgentOrchestrator(
    private val intelligenceEngine: IntelligenceEngine,
    private val memoryEngine: MemoryEngine,
    private val agents: List<SpecializedAgent>,
    private val eventBus: SystemEventBus,
    val blackboard: AgentBlackboard = AgentBlackboard(),
) {
    private val agentMap: Map<AgentRole, SpecializedAgent> = agents.associateBy { it.role }

    private val _plans = MutableStateFlow<List<ExecutionPlan>>(emptyList())
    val plans: StateFlow<List<ExecutionPlan>> = _plans.asStateFlow()

    private val _operatingMode = MutableStateFlow(AutonomousMode.AUTONOMOUS)
    val operatingMode: StateFlow<AutonomousMode> = _operatingMode.asStateFlow()

    fun setOperatingMode(mode: AutonomousMode) {
        _operatingMode.value = mode
    }

    fun getRegisteredRoles(): List<AgentRole> = agentMap.keys.sortedBy { it.ordinal }

    private val consequentialRegex = Regex("(?i)\\b(call|sms|email|send message|pay|payment|upi|bank|trade live|delete all|wipe|uninstall|publish|otp|pin|cvv|password)\\b")

    fun createPlan(objective: String, explicitRoles: List<AgentRole>? = null): ExecutionPlan {
        val analysis = intelligenceEngine.analyzeIntent(objective)
        val mode = _operatingMode.value
        val baseRoles = explicitRoles?.takeIf { it.isNotEmpty() } ?: analysis.recommendedAgents
        val modeRoles = if (mode == AutonomousMode.ADVANCED_AGENT && explicitRoles.isNullOrEmpty()) {
            (baseRoles + listOf(AgentRole.PLANNING, AgentRole.SECURITY, AgentRole.QUALITY_ASSURANCE))
        } else {
            baseRoles + AgentRole.QUALITY_ASSURANCE
        }
        val selectedRoles = modeRoles.distinct()
        val isConsequential = consequentialRegex.containsMatchIn(objective)

        val steps = selectedRoles.mapIndexed { idx, role ->
            val needsApproval = when {
                isConsequential && (role == AgentRole.ANDROID_PHONE || role == AgentRole.SECURITY || role == AgentRole.TRADING || idx == 0) -> true
                mode == AutonomousMode.ASSISTANT && role == AgentRole.ANDROID_PHONE -> true
                else -> false
            }
            ExecutionStep(
                id = UUID.randomUUID().toString(),
                index = idx,
                title = "${role.hindiTitle}: ${objective.take(45)}",
                agent = role,
                requiresApproval = needsApproval,
            )
        }

        val whyText = when {
            objective.contains(Regex("(?i)\\b(otp|pin|cvv|password)\\b")) ->
                "Owner goal involves authentication/credential wording. DHANNO never requests/uses OTPs or passwords and pauses for official owner verification."
            mode == AutonomousMode.ADVANCED_AGENT ->
                "Advanced Autonomous Agent planned ${steps.size} collaborating steps with Security & QA checks to achieve the owner's goal."
            mode == AutonomousMode.AUTONOMOUS ->
                "Autonomous Mode planned ${steps.size} authorized steps with automatic safe retry."
            else ->
                "Assistant Mode prepared ${steps.size} advisory steps with approval gating for sensitive actions."
        }

        val plan = ExecutionPlan(
            id = UUID.randomUUID().toString(),
            objective = objective,
            language = analysis.language,
            steps = steps,
            status = TaskStatus.PENDING,
            essentialQuestions = analysis.essentialQuestions,
            operatingMode = mode,
            whySummary = whyText,
            dataAccessed = listOf("Local Memory (non-private)", "Agent Blackboard"),
        )
        _plans.value = listOf(plan) + _plans.value
        return plan
    }

    suspend fun runPlan(
        planId: String,
        params: Map<String, String> = emptyMap(),
        approvedStepIds: Set<String> = emptySet(),
    ): BrainResult<ExecutionPlan> {
        val initial = _plans.value.firstOrNull { it.id == planId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Execution plan $planId not found.")

        blackboard.clear()
        val memorySnippet = memoryEngine.buildContextSnippet(initial.objective)
        val updatedSteps = initial.steps.toMutableList()
        val missingResources = mutableSetOf<String>()
        var planStatus = TaskStatus.RUNNING
        updatePlan(initial.copy(status = TaskStatus.RUNNING))

        for (i in updatedSteps.indices) {
            val step = updatedSteps[i]
            if (step.status == TaskStatus.COMPLETED) continue

            if (step.requiresApproval && step.id !in approvedStepIds) {
                updatedSteps[i] = step.copy(status = TaskStatus.AWAITING_APPROVAL)
                planStatus = TaskStatus.AWAITING_APPROVAL
                break
            }

            val agent = agentMap[step.agent]
            if (agent == null) {
                updatedSteps[i] = step.copy(
                    status = TaskStatus.FAILED,
                    error = "No agent registered for role ${step.agent.name}",
                )
                missingResources += "Agent implementation: ${step.agent.name}"
                planStatus = TaskStatus.FAILED
                continue
            }

            val incomingHandoffs = blackboard.getMessagesFor(step.agent)
            val sharedContext = buildString {
                if (memorySnippet.isNotBlank()) appendLine("MEMORY:\n$memorySnippet")
                val board = blackboard.buildSharedContextSnippet()
                if (board.isNotBlank()) appendLine("AGENT_BOARD:\n$board")
                if (incomingHandoffs.isNotEmpty()) {
                    appendLine("HANDOFFS:")
                    incomingHandoffs.takeLast(4).forEach { appendLine("- from ${it.from.name}: ${it.payload.take(120)}") }
                }
            }

            val result = agent.execute(
                AgentContext(
                    objective = initial.objective,
                    language = initial.language,
                    memorySnippet = sharedContext,
                    params = params + ("handoffCount" to incomingHandoffs.size.toString()),
                ),
            )

            when (result) {
                is BrainResult.Success -> {
                    missingResources += result.data.missingResources
                    blackboard.recordOutput(step.agent, result.data.summary)
                    publishHandoffs(step.agent, result.data.summary)
                    updatedSteps[i] = step.copy(
                        status = TaskStatus.COMPLETED,
                        outputSummary = result.data.summary,
                        missingResource = result.data.missingResources.firstOrNull(),
                        attemptCount = step.attemptCount + 1,
                    )
                    eventBus.emit(BrainEvent.AgentStepCompleted(planId, step.agent, step.title))
                }
                is BrainResult.Failure -> {
                    val retry = if (result.recoverable && step.attemptCount < 1) {
                        agent.execute(
                            AgentContext(initial.objective, initial.language, sharedContext, params),
                        )
                    } else null

                    if (retry is BrainResult.Success) {
                        missingResources += retry.data.missingResources
                        blackboard.recordOutput(step.agent, retry.data.summary)
                        publishHandoffs(step.agent, retry.data.summary)
                        updatedSteps[i] = step.copy(
                            status = TaskStatus.COMPLETED,
                            outputSummary = "[Recovered on retry] ${retry.data.summary}",
                            attemptCount = step.attemptCount + 2,
                        )
                    } else {
                        updatedSteps[i] = step.copy(
                            status = TaskStatus.FAILED,
                            error = result.message,
                            attemptCount = step.attemptCount + 1,
                        )
                        planStatus = TaskStatus.PAUSED
                        break
                    }
                }
            }
        }

        if (planStatus == TaskStatus.RUNNING) {
            planStatus = if (updatedSteps.all { it.status == TaskStatus.COMPLETED }) TaskStatus.COMPLETED else TaskStatus.PAUSED
        }

        val handoffCount = blackboard.getTranscript().size
        val toolsUsedList = updatedSteps.filter { it.status == TaskStatus.COMPLETED }.map { it.agent.name }.distinct()
        val okCount = updatedSteps.count { it.status == TaskStatus.COMPLETED }
        val failCount = updatedSteps.count { it.status == TaskStatus.FAILED }
        val verification = if (planStatus == TaskStatus.COMPLETED) {
            "Verified $okCount/${updatedSteps.size} agent steps (${initial.operatingMode.label}) with $handoffCount inter-agent handoffs." +
                if (missingResources.isNotEmpty()) " External limitations noted: ${missingResources.joinToString("; ")}" else ""
        } else {
            "Plan paused at status $planStatus ($okCount ok, $failCount failed, $handoffCount handoffs). Resume once owner approval or blockers are resolved."
        }

        val finalized = initial.copy(
            steps = updatedSteps,
            status = planStatus,
            missingResources = missingResources.toList(),
            verificationNote = verification,
            toolsUsed = toolsUsedList,
            succeededCount = okCount,
            failedCount = failCount,
            updatedAtMs = System.currentTimeMillis(),
        )
        updatePlan(finalized)
        return BrainResult.Success(finalized)
    }

    suspend fun approveAndResumePlan(planId: String): BrainResult<ExecutionPlan> {
        val current = _plans.value.firstOrNull { it.id == planId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Execution plan $planId not found.")
        val awaitingIds = current.steps.filter { it.requiresApproval || it.status == TaskStatus.AWAITING_APPROVAL }.map { it.id }.toSet()
        return runPlan(planId, approvedStepIds = awaitingIds)
    }

    suspend fun createAndRun(objective: String, explicitRoles: List<AgentRole>? = null): BrainResult<ExecutionPlan> {
        val plan = createPlan(objective, explicitRoles)
        return runPlan(plan.id)
    }

    suspend fun runFull12AgentCollaboration(objective: String): BrainResult<ExecutionPlan> =
        createAndRun(objective, AgentRole.entries)

    private fun publishHandoffs(from: AgentRole, summary: String) {
        val snippet = summary.take(180)
        val targets: List<AgentRole?> = when (from) {
            AgentRole.PLANNING -> listOf(null) // broadcast milestones to all collaborating agents
            AgentRole.RESEARCH -> listOf(AgentRole.DATA_ANALYSIS, AgentRole.BUSINESS, AgentRole.TRADING)
            AgentRole.DATA_ANALYSIS -> listOf(AgentRole.BUSINESS, AgentRole.FINANCE, AgentRole.TRADING)
            AgentRole.BUSINESS -> listOf(AgentRole.FINANCE, AgentRole.PLANNING)
            AgentRole.TRADING -> listOf(AgentRole.FINANCE, AgentRole.SECURITY, AgentRole.QUALITY_ASSURANCE)
            AgentRole.FINANCE -> listOf(AgentRole.SECURITY, AgentRole.QUALITY_ASSURANCE)
            AgentRole.PROGRAMMING -> listOf(AgentRole.SECURITY, AgentRole.QUALITY_ASSURANCE)
            AgentRole.IMAGE_CREATION -> listOf(AgentRole.VIDEO_CREATION)
            AgentRole.VIDEO_CREATION -> listOf(AgentRole.QUALITY_ASSURANCE)
            AgentRole.ANDROID_PHONE -> listOf(AgentRole.SECURITY, AgentRole.QUALITY_ASSURANCE)
            AgentRole.SECURITY -> listOf(AgentRole.QUALITY_ASSURANCE)
            AgentRole.QUALITY_ASSURANCE -> emptyList()
        }
        targets.forEach { target ->
            blackboard.postMessage(
                AgentMessage(
                    from = from,
                    to = target,
                    topic = "handoff",
                    payload = snippet,
                ),
            )
        }
    }

    private fun updatePlan(plan: ExecutionPlan) {
        _plans.value = _plans.value.map { if (it.id == plan.id) plan else it }
    }
}
