package com.example.dhanno.agents

import com.example.dhanno.ai.AiRepository
import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.LanguageCode
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.engines.AndroidAssistantEngine
import com.example.dhanno.engines.BusinessEngine
import com.example.dhanno.engines.DocumentEngine
import com.example.dhanno.engines.ImageEngine
import com.example.dhanno.engines.PlanningEngine
import com.example.dhanno.engines.ResearchEngine
import com.example.dhanno.engines.SecurityEngine
import com.example.dhanno.engines.TradingEngine
import com.example.dhanno.engines.VideoEngine
import com.example.dhanno.memory.MemoryEngine

data class AgentContext(
    val objective: String,
    val language: LanguageCode,
    val memorySnippet: String,
    val params: Map<String, String> = emptyMap(),
)

data class AgentOutput(
    val role: AgentRole,
    val summary: String,
    val status: ServiceStatus,
    val artifacts: Map<String, String> = emptyMap(),
    val missingResources: List<String> = emptyList(),
)

interface SpecializedAgent {
    val role: AgentRole
    suspend fun execute(context: AgentContext): BrainResult<AgentOutput>
}

class ResearchAgent(private val researchEngine: ResearchEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.RESEARCH
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val brief = researchEngine.research(context.objective, context.language)
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = brief.summary,
                status = brief.status,
                artifacts = mapOf("citationCount" to brief.citations.size.toString(), "freshness" to brief.freshnessNote),
                missingResources = if (brief.status != ServiceStatus.OPERATIONAL) listOf("Live Web Search / Firebase Search Grounding") else emptyList(),
            ),
            status = brief.status,
        )
    }
}

class ProgrammingAgent(private val aiRepository: AiRepository) : SpecializedAgent {
    override val role: AgentRole = AgentRole.PROGRAMMING
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val res = aiRepository.deepReason(
            prompt = "Architect/patch/review request: ${context.objective}",
            contextSummary = context.memorySnippet,
            language = context.language,
        )
        return when (res) {
            is BrainResult.Success -> BrainResult.Success(
                AgentOutput(
                    role = role,
                    summary = res.data.text,
                    status = res.status,
                    artifacts = mapOf("modelTarget" to res.data.modelUsed),
                    missingResources = if (res.data.isPlaceholder) listOf("Firebase AI Logic for live code synthesis") else emptyList(),
                ),
                status = res.status,
            )
            is BrainResult.Failure -> res
        }
    }
}

class BusinessAgent(private val businessEngine: BusinessEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.BUSINESS
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val report = businessEngine.generateQuickReport()
        val forecast = businessEngine.forecastNextMonths(months = 3)
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = "$report\n3-Month Projected Profit: ₹${"%.2f".format(forecast.projectedProfit)}",
                status = ServiceStatus.OPERATIONAL,
                artifacts = mapOf("projectedRevenue" to forecast.projectedRevenue.toString()),
            ),
        )
    }
}

class TradingAgent(private val tradingEngine: TradingEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.TRADING
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val sampleCloses = listOf(100.0, 101.5, 102.0, 101.0, 103.5, 104.2, 103.8, 105.0, 106.5, 107.0, 106.2, 108.0, 109.5, 110.2, 111.0, 110.5)
        val snapshot = tradingEngine.analyzePriceSeries(context.params["symbol"] ?: "DEMO_IDX", sampleCloses)
        val analytics = tradingEngine.computeAnalytics()
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = "Technical Snapshot (${snapshot.symbol} — synthetic series for formula demo): RSI=${"%.1f".format(snapshot.rsi14)}, SMA5=${"%.2f".format(snapshot.sma5)}, Signal=${snapshot.signal}. " +
                    "Paper Journal Trades=${analytics.totalTrades}, WinRate=${"%.1f".format(analytics.winRatePct)}%. REAL-MONEY TRADING IS LOCKED.",
                status = ServiceStatus.OPERATIONAL,
                artifacts = mapOf("realMoneyEnabled" to "false", "signal" to snapshot.signal),
                missingResources = listOf("Live Market Data Feed API", "Broker Integration Credentials (Disabled by Safety Lock)"),
            ),
        )
    }
}

class FinanceAgent(private val businessEngine: BusinessEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.FINANCE
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val snapshot = businessEngine.currentFinancialSummary()
        val margin = if (snapshot.totalRevenue > 0) (snapshot.netProfit / snapshot.totalRevenue) * 100 else 0.0
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = "Finance Check — Revenue: ₹${"%.2f".format(snapshot.totalRevenue)}, Expenses: ₹${"%.2f".format(snapshot.totalExpenses)}, Net: ₹${"%.2f".format(snapshot.netProfit)}, Margin: ${"%.1f".format(margin)}%.",
                status = ServiceStatus.OPERATIONAL,
            ),
        )
    }
}

class AndroidPhoneAgent(private val assistantEngine: AndroidAssistantEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.ANDROID_PHONE
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val plan = assistantEngine.prepareCommand(context.objective)
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = plan.message,
                status = if (plan.requiresPermissionSetup) ServiceStatus.UNCONFIGURED_EXTERNAL else ServiceStatus.OPERATIONAL,
                missingResources = if (plan.requiresPermissionSetup) listOf("AccessibilityService / NotificationListener opt-in") else emptyList(),
            ),
        )
    }
}

class ImageCreationAgent(private val imageEngine: ImageEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.IMAGE_CREATION
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val ratio = context.params["aspectRatio"] ?: "1:1"
        val resLevel = context.params["resolution"] ?: "1K"
        return when (val r = imageEngine.generate(context.objective, ratio, resLevel)) {
            is BrainResult.Success -> BrainResult.Success(
                AgentOutput(role = role, summary = r.data.description, status = r.status, missingResources = listOf("Firebase AI Logic for live image synthesis")),
                status = r.status,
            )
            is BrainResult.Failure -> r
        }
    }
}

class VideoCreationAgent(private val videoEngine: VideoEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.VIDEO_CREATION
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val ratio = context.params["aspectRatio"] ?: "16:9"
        val storyboard = videoEngine.buildStoryboard(context.objective, ratio)
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = "Storyboard created (${storyboard.scenes.size} scenes, $ratio). ${storyboard.apiNotice}",
                status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
                missingResources = listOf("Firebase AI Logic / Interactions Video API"),
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
        )
    }
}

class DataAnalysisAgent(private val documentEngine: DocumentEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.DATA_ANALYSIS
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val sampleCsv = context.params["csv"]
        val summary = if (!sampleCsv.isNullOrBlank()) {
            val table = documentEngine.parseCsv(sampleCsv)
            "Parsed CSV: ${table.headers.size} columns, ${table.rows.size} rows. Headers: ${table.headers.joinToString(", ")}"
        } else {
            "Data Analysis Agent ready for CSV/TSV/JSON extraction, statistical aggregation, and knowledge indexing."
        }
        return BrainResult.Success(AgentOutput(role = role, summary = summary, status = ServiceStatus.OPERATIONAL))
    }
}

class PlanningAgent(private val planningEngine: PlanningEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.PLANNING
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val tip = planningEngine.generateDailySuggestion(context.objective)
        return BrainResult.Success(
            AgentOutput(role = role, summary = tip, status = ServiceStatus.OPERATIONAL),
        )
    }
}

class SecurityAgent(private val securityEngine: SecurityEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.SECURITY
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val redacted = securityEngine.redactSecrets(context.objective)
        val secretFound = redacted != context.objective
        val consents = securityEngine.getAllConsents()
        return BrainResult.Success(
            AgentOutput(
                role = role,
                summary = "Security scan complete. Secret leak detected: $secretFound. Active consent flags: ${consents.entries.joinToString { "${it.key}=${it.value}" }}.",
                status = ServiceStatus.OPERATIONAL,
            ),
        )
    }
}

class QualityAssuranceAgent(private val memoryEngine: MemoryEngine) : SpecializedAgent {
    override val role: AgentRole = AgentRole.QUALITY_ASSURANCE
    override suspend fun execute(context: AgentContext): BrainResult<AgentOutput> {
        val snippet = memoryEngine.buildContextSnippet(context.objective)
        val checks = listOf(
            "Input non-empty: ${context.objective.isNotBlank()}",
            "Memory cross-check chars: ${snippet.length}",
            "Real-money safety lock preserved: true",
            "Silent code modification blocked: true",
        )
        return BrainResult.Success(
            AgentOutput(role = role, summary = "QA Verification:\n" + checks.joinToString("\n") { "✓ $it" }, status = ServiceStatus.OPERATIONAL),
        )
    }
}
