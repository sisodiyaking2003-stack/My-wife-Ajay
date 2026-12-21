package com.example.dhanno.agents

import com.example.dhanno.core.AgentRole
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.ConcurrentHashMap

data class AgentMessage(
    val from: AgentRole,
    val to: AgentRole?, // null = broadcast to all collaborating agents
    val topic: String,
    val payload: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Shared collaborative blackboard and message bus enabling all 12 DHANNO AI agents
 * to exchange context, pass handoff artifacts, and cross-verify each other's outputs.
 */
class AgentBlackboard {
    private val facts = ConcurrentHashMap<String, String>()
    private val agentSummaries = ConcurrentHashMap<AgentRole, String>()
    private val messageLog = mutableListOf<AgentMessage>()

    private val _bus = MutableSharedFlow<AgentMessage>(extraBufferCapacity = 64)
    val messageBus: SharedFlow<AgentMessage> = _bus.asSharedFlow()

    @Synchronized
    fun postMessage(message: AgentMessage) {
        messageLog += message
        if (messageLog.size > 200) messageLog.removeAt(0)
        facts["${message.from.name}:${message.topic}"] = message.payload
        _bus.tryEmit(message)
    }

    fun recordOutput(role: AgentRole, summary: String) {
        agentSummaries[role] = summary
    }

    fun getOutput(role: AgentRole): String? = agentSummaries[role]

    fun getAllFacts(): Map<String, String> = facts.toMap()

    @Synchronized
    fun getMessagesFor(role: AgentRole): List<AgentMessage> =
        messageLog.filter { it.to == null || it.to == role }

    @Synchronized
    fun getTranscript(): List<AgentMessage> = messageLog.toList()

    fun buildSharedContextSnippet(): String {
        if (agentSummaries.isEmpty() && facts.isEmpty()) return ""
        return buildString {
            agentSummaries.entries.forEach { (role, summary) ->
                appendLine("[${role.name}] ${summary.take(180)}")
            }
        }.trim()
    }

    @Synchronized
    fun clear() {
        facts.clear()
        agentSummaries.clear()
        messageLog.clear()
    }
}
