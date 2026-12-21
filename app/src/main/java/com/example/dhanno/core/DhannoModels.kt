package com.example.dhanno.core

enum class LanguageCode(val tag: String, val displayName: String) {
    HINDI("hi-IN", "हिन्दी"),
    HINGLISH("hi-Latn", "Hinglish"),
    ENGLISH("en-IN", "English"),
}

enum class EmotionType(val hindiLabel: String, val toneDirective: String) {
    HAPPINESS("प्रसन्नता", "Warm, celebratory, energetic and encouraging."),
    AFFECTION("स्नेह", "Gentle, deeply caring, respectful, family-warm."),
    CONCERN("चिंता", "Empathetic, calm, attentive, supportive with practical care."),
    HUMOR("हास्य", "Playful, light-hearted, witty without crossing respect."),
    MILD_ANNOYANCE("हल्की नाराज़गी", "Candid, slightly firm yet polite, focused on fixing the issue."),
    ENCOURAGEMENT("प्रोत्साहन", "Motivating, steady, confident in Ajay ji's strengths."),
    NEUTRAL("संतुलित", "Clear, grounded, helpful, calm Hindi-first tone."),
}

data class EmotionSnapshot(
    val detected: EmotionType,
    val confidence: Float,
    val valence: Float, // -1.0 (negative) to +1.0 (positive)
    val arousal: Float, // 0.0 (calm) to 1.0 (intense)
    val matchedCues: List<String>,
    val politeDisagreementNeeded: Boolean,
    val continuityNote: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class MemoryType {
    SHORT_TERM,
    LONG_TERM,
    EPISODIC,
    SEMANTIC,
    PREFERENCE,
    PROJECT,
    TASK,
    SUMMARY,
}

data class MemoryRecord(
    val id: String,
    val type: MemoryType,
    val key: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val importance: Int = 5, // 1..10
    val consentGranted: Boolean = true,
    val isPrivate: Boolean = false,
    val source: String = "conversation",
    val version: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val syncedToCloud: Boolean = false,
)

data class MemoryConflict(
    val id: String,
    val memoryKey: String,
    val existingId: String,
    val existingValue: String,
    val incomingValue: String,
    val detectedAtMs: Long = System.currentTimeMillis(),
    val resolved: Boolean = false,
)

enum class AgentRole(val hindiTitle: String, val domain: String, val requiredCapability: String) {
    RESEARCH("शोध एजेंट", "Research", "Web search, verification, summaries & citations"),
    PROGRAMMING("प्रोग्रामिंग एजेंट", "Programming", "Code analysis, patches, architecture & tests"),
    BUSINESS("व्यापार एजेंट", "Business", "Planning, P&L, CRM, inventory & forecasting"),
    TRADING("ट्रेडिंग एजेंट", "Trading", "Technical/fundamental analysis, risk & paper trading"),
    FINANCE("वित्त एजेंट", "Finance", "Budgeting, cash-flow, tax planning notes & ratios"),
    ANDROID_PHONE("एंड्रॉइड सहायक", "Android Phone", "App launch, navigation, accessibility & reminders"),
    IMAGE_CREATION("इमेज एजेंट", "Image Creation", "Prompting, aspect ratio/resolution & visual QA"),
    VIDEO_CREATION("वीडियो एजेंट", "Video Creation", "Storyboards, scene analysis, subtitles & export"),
    DATA_ANALYSIS("डेटा विश्लेषण एजेंट", "Data Analysis", "CSV/tables, statistics, trends & insights"),
    PLANNING("योजना एजेंट", "Planning", "Daily schedule, milestones, deadlines & priorities"),
    SECURITY("सुरक्षा एजेंट", "Security", "RBAC, secrets audit, threat checks & consent"),
    QUALITY_ASSURANCE("गुणवत्ता जांच एजेंट", "Quality Assurance", "Verification, regression checks & test reports"),
}

enum class TaskPriority(val weight: Int, val label: String) {
    CRITICAL(4, "अत्यावश्यक (Critical)"),
    HIGH(3, "उच्च (High)"),
    MEDIUM(2, "मध्यम (Medium)"),
    LOW(1, "सामान्य (Low)"),
}

enum class TaskStatus {
    PENDING,
    RUNNING,
    AWAITING_APPROVAL,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class AutonomousMode(val label: String, val hindiLabel: String, val description: String) {
    ASSISTANT("Assistant Mode", "सहायक मोड", "Explains, suggests, and asks before consequential actions."),
    AUTONOMOUS("Autonomous Mode", "स्वायत्त मोड", "Independently plans and executes authorized steps with safe retry."),
    ADVANCED_AGENT("Advanced Agent", "उन्नत स्वायत्त एजेंट", "Handles multi-step projects, cross-agent handoffs, verification, and recovery."),
}

data class ExecutionStep(
    val id: String,
    val index: Int,
    val title: String,
    val agent: AgentRole,
    val toolId: String? = null,
    val status: TaskStatus = TaskStatus.PENDING,
    val outputSummary: String? = null,
    val error: String? = null,
    val requiresApproval: Boolean = false,
    val missingResource: String? = null,
    val attemptCount: Int = 0,
)

data class ExecutionPlan(
    val id: String,
    val objective: String,
    val language: LanguageCode,
    val steps: List<ExecutionStep>,
    val status: TaskStatus = TaskStatus.PENDING,
    val essentialQuestions: List<String> = emptyList(),
    val missingResources: List<String> = emptyList(),
    val verificationNote: String? = null,
    val operatingMode: AutonomousMode = AutonomousMode.ASSISTANT,
    val toolsUsed: List<String> = emptyList(),
    val dataAccessed: List<String> = emptyList(),
    val whySummary: String = "",
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

enum class UserRole(val level: Int) {
    OWNER(100),
    TRUSTED(50),
    GUEST(10),
}

enum class ToolPermission {
    READ_ONLY,
    LOCAL_WRITE,
    NETWORK_READ,
    DEVICE_ACTION,
    CONSEQUENTIAL_ACTION,
    FINANCIAL_LIVE_LOCKED,
}

data class ToolDefinition(
    val id: String,
    val name: String,
    val description: String,
    val permission: ToolPermission,
    val minimumRole: UserRole = UserRole.OWNER,
    val requiresApproval: Boolean = false,
    val serviceStatus: ServiceStatus = ServiceStatus.OPERATIONAL,
    val requiredConfig: String? = null,
)

data class ToolInvocationResult(
    val toolId: String,
    val success: Boolean,
    val output: String,
    val status: ServiceStatus,
    val requiresApproval: Boolean = false,
    val approvalRequestId: String? = null,
    val durationMs: Long = 0L,
)

data class ApprovalRequest(
    val id: String,
    val actionType: String,
    val target: String,
    val description: String,
    val requestedBy: String,
    val riskLevel: String,
    val status: ApprovalStatus = ApprovalStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis(),
    val resolvedAtMs: Long? = null,
)

enum class ApprovalStatus { PENDING, APPROVED, REJECTED }

data class AuditLogEntry(
    val id: String,
    val actor: String,
    val role: UserRole,
    val action: String,
    val resource: String,
    val outcome: String,
    val metadataJson: String = "{}",
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class PluginCategory {
    AI_MODEL,
    EXTERNAL_API,
    AGENT,
    MEMORY_PROVIDER,
    ANDROID_CAPABILITY,
    BUSINESS_INTEGRATION,
    CREATIVE_TOOL,
}

data class PluginDescriptor(
    val id: String,
    val name: String,
    val version: String,
    val category: PluginCategory,
    val enabled: Boolean,
    val configured: Boolean,
    val description: String,
    val requiredConfigKeys: List<String> = emptyList(),
)

data class ModuleStatus(
    val moduleNumber: Int,
    val name: String,
    val status: ServiceStatus,
    val detail: String,
    val requiredConfiguration: String? = null,
)

data class HealthReport(
    val version: String,
    val uptimeMs: Long,
    val isOnline: Boolean,
    val totalRequests: Long,
    val failedRequests: Long,
    val averageLatencyMs: Double,
    val estimatedBudgetUsedPct: Float,
    val pendingSyncTasks: Int,
    val modules: List<ModuleStatus>,
    val generatedAtMs: Long = System.currentTimeMillis(),
)
