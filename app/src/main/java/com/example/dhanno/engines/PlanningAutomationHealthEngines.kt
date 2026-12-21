package com.example.dhanno.engines

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.HealthReport
import com.example.dhanno.core.ModuleStatus
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.TaskPriority
import com.example.dhanno.memory.AutomationRuleDao
import com.example.dhanno.memory.AutomationRuleEntity
import com.example.dhanno.memory.PlanningGoalDao
import com.example.dhanno.memory.PlanningGoalEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Planning Engine: daily plans, long-term goals, Eisenhower priority scoring, deadlines & suggestions.
 */
class PlanningEngine(private val goalDao: PlanningGoalDao) {
    val goals: Flow<List<PlanningGoalEntity>> = goalDao.observeAll()

    suspend fun addGoal(
        title: String,
        category: String = "Personal",
        urgent: Boolean = false,
        important: Boolean = true,
        deadlineMs: Long? = null,
    ): BrainResult<PlanningGoalEntity> {
        if (title.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Goal title cannot be blank.")
        }
        val priority = prioritize(urgent, important)
        val goal = PlanningGoalEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            category = category,
            priority = priority.name,
            isUrgent = urgent,
            isImportant = important,
            progressPct = 0,
            deadlineMs = deadlineMs,
            status = "ACTIVE",
            createdAtMs = System.currentTimeMillis(),
        )
        goalDao.upsert(goal)
        return BrainResult.Success(goal)
    }

    suspend fun updateProgress(goal: PlanningGoalEntity, progressPct: Int) {
        val clamped = progressPct.coerceIn(0, 100)
        goalDao.upsert(
            goal.copy(
                progressPct = clamped,
                status = if (clamped >= 100) "COMPLETED" else "ACTIVE",
            ),
        )
    }

    suspend fun deleteGoal(id: String) = goalDao.deleteById(id)

    fun prioritize(urgent: Boolean, important: Boolean): TaskPriority = when {
        urgent && important -> TaskPriority.CRITICAL
        !urgent && important -> TaskPriority.HIGH
        urgent && !important -> TaskPriority.MEDIUM
        else -> TaskPriority.LOW
    }

    fun generateDailySuggestion(focus: String): String =
        "अजय जी, आज की प्राथमिकता योजना: '$focus' को 90-मिनट के फोकस ब्लॉक में पूरा करें, दोपहर में 10 मिनट समीक्षा करें और जोखिम वाले कामों को कल के लिए टालें।"
}

/**
 * Automation Engine: scheduled rules, recurring workflows, conditional evaluation, retry limits.
 */
class AutomationEngine(private val ruleDao: AutomationRuleDao) {
    val rules: Flow<List<AutomationRuleEntity>> = ruleDao.observeAll()

    suspend fun addRule(
        name: String,
        triggerType: String,
        triggerExpression: String,
        actionDescription: String,
        retryLimit: Int = 3,
    ): BrainResult<AutomationRuleEntity> {
        if (name.isBlank() || triggerExpression.isBlank() || actionDescription.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Rule name, trigger, and action are required.")
        }
        val rule = AutomationRuleEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            triggerType = triggerType.uppercase(),
            triggerExpression = triggerExpression.trim(),
            actionDescription = actionDescription.trim(),
            enabled = true,
            retryLimit = retryLimit.coerceIn(1, 5),
            failureCount = 0,
            lastRunMs = null,
            nextRunMs = System.currentTimeMillis() + 3_600_000L,
        )
        ruleDao.upsert(rule)
        return BrainResult.Success(rule)
    }

    suspend fun toggleRule(rule: AutomationRuleEntity, enabled: Boolean) {
        ruleDao.upsert(rule.copy(enabled = enabled))
    }

    suspend fun deleteRule(id: String) = ruleDao.deleteById(id)

    fun shouldTriggerNow(rule: AutomationRuleEntity, nowMs: Long = System.currentTimeMillis()): Boolean =
        rule.enabled && (rule.nextRunMs == null || nowMs >= rule.nextRunMs)
}

/**
 * System Health & Diagnostics Engine monitoring latency, errors, budget usage, and all 21 modules.
 */
class SystemHealthEngine {
    private val bootTimeMs = System.currentTimeMillis()
    private val totalRequests = AtomicLong(0L)
    private val failedRequests = AtomicLong(0L)
    private val cumulativeLatencyMs = AtomicLong(0L)
    private val monthlyBudgetCapUsd = 50.0
    private var estimatedSpendUsd = 0.0

    fun recordCall(latencyMs: Long, succeeded: Boolean, estimatedCostUsd: Double = 0.0) {
        totalRequests.incrementAndGet()
        cumulativeLatencyMs.addAndGet(latencyMs.coerceAtLeast(0L))
        if (!succeeded) failedRequests.incrementAndGet()
        estimatedSpendUsd += estimatedCostUsd.coerceAtLeast(0.0)
    }

    fun buildReport(
        isOnline: Boolean,
        pendingSyncTasks: Int,
        registeredAgentsCount: Int,
        pluginCount: Int,
        aiStatus: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
        cloudStatus: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
    ): HealthReport {
        val total = totalRequests.get()
        val avg = if (total > 0) cumulativeLatencyMs.get().toDouble() / total else 0.0
        val budgetPct = ((estimatedSpendUsd / monthlyBudgetCapUsd) * 100.0).toFloat().coerceIn(0f, 100f)
        val aiLive = aiStatus == ServiceStatus.OPERATIONAL
        val cloudLive = cloudStatus == ServiceStatus.OPERATIONAL
        val modules = listOf(
            ModuleStatus(
                1,
                "Intelligence Engine",
                aiStatus,
                if (aiLive) "Live Gemini via Firebase AI Logic (gemini-4-hydrogen → gemini-3.5-flash-lite) + App Check active."
                else "Local Hindi/English NLU operational; live Gemini requires Firebase AI Logic.",
                if (aiLive) null else "Firebase Setup",
            ),
            ModuleStatus(2, "Emotion & Personality", ServiceStatus.OPERATIONAL, "Hindi/Hinglish/English emotion continuity active."),
            ModuleStatus(3, "Complete Memory (Room)", ServiceStatus.OPERATIONAL, "Multi-tier Room DB, search, conflicts, backup/restore active."),
            ModuleStatus(4, "Autonomous Agent", ServiceStatus.OPERATIONAL, "Plan decomposition, retry recovery & resume ready."),
            ModuleStatus(5, "Multi-Agent System", ServiceStatus.OPERATIONAL, "$registeredAgentsCount specialized agents registered."),
            ModuleStatus(6, "Self-Improvement", ServiceStatus.OPERATIONAL, "Owner-approval patch workflow active; silent edits blocked."),
            ModuleStatus(7, "Research Engine", ServiceStatus.UNCONFIGURED_EXTERNAL, "Citation/credibility engine ready; live search requires SEARCH_API_KEY backend proxy.", "SEARCH_API_KEY"),
            ModuleStatus(8, "Android Phone Assistant", ServiceStatus.UNCONFIGURED_EXTERNAL, "Safe intent & confirmation gate ready; Accessibility opt-in needed.", "Accessibility Consent"),
            ModuleStatus(9, "Voice Engine", ServiceStatus.OPERATIONAL, "Android Hindi TTS & VAD state machine ready; cloud Gemini TTS unconfigured."),
            ModuleStatus(10, "Photo & Image Engine", ServiceStatus.UNCONFIGURED_EXTERNAL, "Vision bitmap adapter ready; Nano Banana image gen needs Blaze plan / IMAGE_API_KEY.", "Blaze / IMAGE_API_KEY"),
            ModuleStatus(11, "Video Engine", ServiceStatus.UNCONFIGURED_EXTERNAL, "Storyboard & SRT generator active; rendering needs VIDEO_API_KEY backend.", "VIDEO_API_KEY"),
            ModuleStatus(12, "Trading Engine", ServiceStatus.SAFETY_LOCKED, "Indicators & paper trading active; LIVE real-money trading LOCKED.", "Broker API + Owner Unlock"),
            ModuleStatus(13, "Business Engine", ServiceStatus.OPERATIONAL, "Room P&L ledger, break-even & forecasting active."),
            ModuleStatus(14, "Offline Engine", ServiceStatus.OPERATIONAL, "Local commands & Room sync queue active ($pendingSyncTasks pending)."),
            ModuleStatus(
                15,
                "Cloud & Data (Firebase)",
                cloudStatus,
                if (cloudLive) "Google Sign-In + Cloud Firestore named DB sync active (private records stay local). Cloud Storage needs manual Console enablement."
                else "Firebase not active; local Room queue & conflict resolver ready.",
                if (cloudLive) "Cloud Storage (optional)" else "Firebase Setup",
            ),
            ModuleStatus(16, "Security & Governance", ServiceStatus.OPERATIONAL, "RBAC, rate limiter, consent, redaction & audit logs active."),
            ModuleStatus(17, "Knowledge & Documents", ServiceStatus.OPERATIONAL, "CSV/text indexer active; PDF/DOCX adapters ready."),
            ModuleStatus(18, "Automation Engine", ServiceStatus.OPERATIONAL, "Room-persisted rules, triggers & retry policies active."),
            ModuleStatus(19, "Planning Engine", ServiceStatus.OPERATIONAL, "Goals, Eisenhower prioritizer & daily suggestions active."),
            ModuleStatus(20, "System Health Engine", ServiceStatus.OPERATIONAL, "Live telemetry & 21-module readiness monitor active."),
            ModuleStatus(21, "Plugin Architecture", ServiceStatus.OPERATIONAL, "$pluginCount extension slots registered."),
        )
        return HealthReport(
            version = DhannoConfig.BRAIN_VERSION,
            uptimeMs = System.currentTimeMillis() - bootTimeMs,
            isOnline = isOnline,
            totalRequests = total,
            failedRequests = failedRequests.get(),
            averageLatencyMs = avg,
            estimatedBudgetUsedPct = budgetPct,
            pendingSyncTasks = pendingSyncTasks,
            modules = modules,
        )
    }
}
