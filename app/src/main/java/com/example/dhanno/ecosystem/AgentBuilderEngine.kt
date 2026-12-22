package com.example.dhanno.ecosystem

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.engines.SecurityEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Autonomous Agent Builder Engine:
 * - Preserves all 12 built-in core agents unchanged
 * - Lets owner or DHANNO propose specialist helper agents
 * - Supports create, edit, isolated sandbox test, approve, activate, deactivate & delete
 * - Enforces owner approval before activating sensitive capabilities
 * - Blocks OTP/PIN/password harvesting inside custom agent instructions
 */
class AgentBuilderEngine(
    private val persistence: EcosystemPersistence,
    private val securityEngine: SecurityEngine,
) {
    private val _customAgents = MutableStateFlow(persistence.loadCustomAgents())
    val customAgents: StateFlow<List<CustomSpecialistAgent>> = _customAgents.asStateFlow()

    fun createAgent(
        name: String,
        hindiName: String,
        domain: String,
        instructions: String,
        allowedTools: List<String> = emptyList(),
        sensitiveCapability: Boolean = false,
    ): BrainResult<CustomSpecialistAgent> {
        if (name.isBlank() || instructions.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Agent name and instructions are required.")
        }
        if (securityEngine.containsSensitiveAuthCredential(instructions)) {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Security policy blocks OTP, PIN, CVV, or password instructions inside custom agents.",
            )
        }
        val agent = CustomSpecialistAgent(
            id = "agt_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            hindiName = hindiName.trim().ifBlank { name.trim() },
            domain = domain.trim().ifBlank { "Helper" },
            instructions = instructions.trim(),
            allowedTools = allowedTools.distinct(),
            sensitiveCapability = sensitiveCapability,
            ownerApproved = !sensitiveCapability,
            testStatus = "UNTESTED",
            active = false,
        )
        _customAgents.value = listOf(agent) + _customAgents.value
        persistence.saveCustomAgents(_customAgents.value)
        return BrainResult.Success(agent)
    }

    fun editAgent(
        agentId: String,
        name: String,
        domain: String,
        instructions: String,
        sensitiveCapability: Boolean,
    ): BrainResult<CustomSpecialistAgent> {
        val current = _customAgents.value.firstOrNull { it.id == agentId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Custom agent not found.")
        if (name.isBlank() || instructions.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Name and instructions cannot be empty.")
        }
        if (securityEngine.containsSensitiveAuthCredential(instructions)) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Blocked forbidden credential wording in instructions.")
        }
        val updated = current.copy(
            name = name.trim(),
            domain = domain.trim().ifBlank { current.domain },
            instructions = instructions.trim(),
            sensitiveCapability = sensitiveCapability,
            testStatus = "UNTESTED",
            testSummary = "Edited — re-run sandbox test before activation.",
            active = false,
        )
        replaceAgent(updated)
        return BrainResult.Success(updated)
    }

    /**
     * Runs an isolated dry-run validation inside a safe sandbox (no device mutations or live APIs).
     */
    fun testAgentInSandbox(agentId: String): BrainResult<CustomSpecialistAgent> {
        val current = _customAgents.value.firstOrNull { it.id == agentId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Custom agent not found.")
        val safeInstructions = !securityEngine.containsSensitiveAuthCredential(current.instructions)
        val noLiveTrade = !current.allowedTools.contains("trading.live_order")
        val minLengthOk = current.instructions.length >= 12
        val passed = safeInstructions && noLiveTrade && minLengthOk
        val summary = buildString {
            append(if (passed) "SANDBOX PASS: " else "SANDBOX FAIL: ")
            append("Safety=${if (safeInstructions) "OK" else "BLOCKED"} • ")
            append("Tools=${if (noLiveTrade) "OK" else "LIVE_TRADE_LOCKED"} • ")
            append("PromptLength=${current.instructions.length} chars")
        }
        val updated = current.copy(
            testStatus = if (passed) "PASSED" else "FAILED",
            testSummary = summary,
        )
        replaceAgent(updated)
        return BrainResult.Success(updated)
    }

    fun setAgentActive(agentId: String, active: Boolean, ownerApproved: Boolean = false): BrainResult<CustomSpecialistAgent> {
        val current = _customAgents.value.firstOrNull { it.id == agentId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Custom agent not found.")
        if (active && current.testStatus != "PASSED") {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Test '${current.name}' in sandbox before activating.",
            )
        }
        if (active && current.sensitiveCapability && !current.ownerApproved && !ownerApproved) {
            return BrainResult.Failure(
                BrainErrorCode.APPROVAL_REQUIRED,
                "Sensitive specialist agent '${current.name}' requires explicit owner approval.",
            )
        }
        val updated = current.copy(
            active = active,
            ownerApproved = current.ownerApproved || ownerApproved,
        )
        replaceAgent(updated)
        return BrainResult.Success(updated)
    }

    fun deleteAgent(agentId: String): BrainResult<Unit> {
        if (_customAgents.value.none { it.id == agentId }) {
            return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Custom agent not found.")
        }
        _customAgents.value = _customAgents.value.filterNot { it.id == agentId }
        persistence.saveCustomAgents(_customAgents.value)
        return BrainResult.Success(Unit)
    }

    fun proposeMissingSpecialistAgents(): List<CustomSpecialistAgent> {
        val existingNames = _customAgents.value.map { it.name }.toSet()
        val proposals = listOf(
            Triple("Tax & GST Helper", "कर और जीएसटी सहायक", "Organize quarterly GST receipts, expense totals, and remind owner before filing deadlines. Read-only advisory only."),
            Triple("Hindi Learning Tutor", "हिन्दी शिक्षण सहायक", "Break technical topics into clear Hindi explanations with daily 10-minute practice exercises."),
            Triple("Supplier Follow-up Agent", "आपूर्तिकर्ता फॉलो-अप सहायक", "Draft polite Hindi/English vendor follow-up messages for owner review before sending."),
        )
        val created = mutableListOf<CustomSpecialistAgent>()
        proposals.forEach { (name, hindi, instr) ->
            if (name !in existingNames) {
                val res = createAgent(
                    name = name,
                    hindiName = hindi,
                    domain = "Specialist Helper",
                    instructions = instr,
                    allowedTools = listOf("memory.search"),
                    sensitiveCapability = false,
                )
                if (res is BrainResult.Success) created += res.data
            }
        }
        return created
    }

    private fun replaceAgent(updated: CustomSpecialistAgent) {
        _customAgents.value = _customAgents.value.map { if (it.id == updated.id) updated else it }
        persistence.saveCustomAgents(_customAgents.value)
    }
}
