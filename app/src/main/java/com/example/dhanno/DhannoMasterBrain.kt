package com.example.dhanno

import android.content.Context
import com.example.dhanno.agents.AgentOrchestrator
import com.example.dhanno.agents.AndroidPhoneAgent
import com.example.dhanno.agents.BusinessAgent
import com.example.dhanno.agents.DataAnalysisAgent
import com.example.dhanno.agents.FinanceAgent
import com.example.dhanno.agents.ImageCreationAgent
import com.example.dhanno.agents.PlanningAgent
import com.example.dhanno.agents.ProgrammingAgent
import com.example.dhanno.agents.QualityAssuranceAgent
import com.example.dhanno.agents.ResearchAgent
import com.example.dhanno.agents.SecurityAgent
import com.example.dhanno.agents.TradingAgent
import com.example.dhanno.agents.VideoCreationAgent
import com.example.dhanno.ai.AiChatRequest
import com.example.dhanno.ai.AiRepository
import com.example.dhanno.ai.IntentAnalysis
import com.example.dhanno.ai.IntelligenceEngine
import com.example.dhanno.ai.PlaceholderAiRepository
import com.example.dhanno.api.DhannoClient
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainEvent
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.LogLevel
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.SystemEventBus
import com.example.dhanno.core.ToolDefinition
import com.example.dhanno.core.ToolPermission
import com.example.dhanno.core.UserRole
import com.example.dhanno.emotion.EmotionEngine
import com.example.dhanno.engines.AndroidAssistantEngine
import com.example.dhanno.engines.AutomationEngine
import com.example.dhanno.engines.BusinessEngine
import com.example.dhanno.engines.CloudSyncAdapter
import com.example.dhanno.engines.DocumentEngine
import com.example.dhanno.engines.ImageEngine
import com.example.dhanno.engines.OfflineEngine
import com.example.dhanno.engines.PlanningEngine
import com.example.dhanno.engines.ResearchEngine
import com.example.dhanno.engines.SecurityEngine
import com.example.dhanno.engines.SystemHealthEngine
import com.example.dhanno.engines.TradingEngine
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.engines.VideoEngine
import com.example.dhanno.engines.VoiceEngine
import com.example.dhanno.expansion.FutureFeatureCloudStore
import com.example.dhanno.expansion.FutureFeatureRegistry
import com.example.dhanno.expansion.LocalOnlyFutureFeatureCloudStore
import com.example.dhanno.memory.DhannoDatabase
import com.example.dhanno.memory.MemoryEngine
import com.example.dhanno.plugins.PluginRegistry
import com.example.dhanno.plugins.createDefaultExtensionPlugins
import com.example.dhanno.ecosystem.AgentBuilderEngine
import com.example.dhanno.ecosystem.ApiMarketplaceEngine
import com.example.dhanno.ecosystem.EcosystemPersistence
import com.example.dhanno.ecosystem.MaintenanceRepairEngine
import com.example.dhanno.ecosystem.OwnerEcosystemToggles
import com.example.dhanno.ecosystem.SelfUpgradeEngine
import com.example.dhanno.ecosystem.VersionRestorePoint
import com.example.dhanno.operator.CompanionController
import com.example.dhanno.operator.ModelRouterEngine
import com.example.dhanno.operator.PersistentCheckpointStore
import com.example.dhanno.operator.ScreenUnderstandingEngine
import com.example.dhanno.operator.SoftwareFactoryEngine
import com.example.dhanno.operator.UniversalOperatorEngine
import com.example.dhanno.integrations.LiveWebResearchClient
import com.example.dhanno.integrations.OAuthIntegrationManager
import com.example.dhanno.services.DhannoAccessibilityService
import com.example.dhanno.services.DhannoMediaProjectionService
import com.example.dhanno.selfimprovement.SelfImprovementEngine
import com.example.dhanno.tools.ToolRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ProcessedMessageResponse(
    val replyText: String,
    val isPlaceholder: Boolean,
    val handledOffline: Boolean,
    val status: ServiceStatus,
    val notice: String?,
    val intent: IntentAnalysis,
    val emotion: EmotionSnapshot,
    val verificationNotes: List<String>,
    val latencyMs: Long,
)

/**
 * Unified facade assembling all 21 DHANNO AI Master Brain modules with constructor injection.
 * Compatible with direct embedding inside Ajay Sisodiya's existing Android application.
 */
class DhannoMasterBrain(
    database: DhannoDatabase,
    private val appContext: Context? = null,
    val aiRepository: AiRepository = PlaceholderAiRepository(),
    val cloudSyncAdapter: CloudSyncAdapter = UnconfiguredFirebaseCloudSyncAdapter(),
    val featureCloudStore: FutureFeatureCloudStore = LocalOnlyFutureFeatureCloudStore(),
) {
    val eventBus = SystemEventBus()
    val intelligenceEngine = IntelligenceEngine()
    val emotionEngine = EmotionEngine()
    val securityEngine = SecurityEngine(database.auditLogDao(), eventBus)
    val featureRegistry = FutureFeatureRegistry(database.futureFeatureDao(), securityEngine, featureCloudStore)
    val memoryEngine = MemoryEngine(database.memoryDao(), database.syncQueueDao(), eventBus)
    val offlineEngine = OfflineEngine(memoryEngine, database.syncQueueDao(), cloudSyncAdapter, eventBus)
    val researchEngine = ResearchEngine(aiRepository)
    val imageEngine = ImageEngine(aiRepository)
    val videoEngine = VideoEngine(aiRepository)
    val documentEngine = DocumentEngine()
    val tradingEngine = TradingEngine(database.tradeJournalDao())
    val businessEngine = BusinessEngine(database.businessEntryDao())
    val planningEngine = PlanningEngine(database.planningGoalDao())
    val automationEngine = AutomationEngine(database.automationRuleDao())
    val androidAssistantEngine = AndroidAssistantEngine()
    val voiceEngine = VoiceEngine(appContext)
    val selfImprovementEngine = SelfImprovementEngine()
    val healthEngine = SystemHealthEngine()
    val pluginRegistry = PluginRegistry()
    val toolRegistry = ToolRegistry(securityEngine, eventBus)
    val apiClient = DhannoClient()
    val webSearchAdapter = com.example.dhanno.integrations.WebSearchIntegrationAdapter()
    val mapsAdapter = com.example.dhanno.integrations.MapsIntegrationAdapter()
    val imageApiAdapter = com.example.dhanno.integrations.ImageApiIntegrationAdapter()
    val videoApiAdapter = com.example.dhanno.integrations.VideoApiIntegrationAdapter()
    val ecosystemPersistence = EcosystemPersistence(appContext)
    val selfUpgradeEngine = SelfUpgradeEngine(ecosystemPersistence, securityEngine)
    val apiMarketplaceEngine = ApiMarketplaceEngine(ecosystemPersistence, securityEngine)
    val agentBuilderEngine = AgentBuilderEngine(ecosystemPersistence, securityEngine)
    val maintenanceRepairEngine = MaintenanceRepairEngine(database, memoryEngine, pluginRegistry, ecosystemPersistence)
    val checkpointStore = PersistentCheckpointStore(appContext)
    val universalOperatorEngine = UniversalOperatorEngine(securityEngine, checkpointStore)
    val screenUnderstandingEngine = ScreenUnderstandingEngine()
    val oauthManager = OAuthIntegrationManager()
    val liveResearchClient = LiveWebResearchClient()
    val companionController = CompanionController()
    val modelRouterEngine = ModelRouterEngine()
    val softwareFactoryEngine = SoftwareFactoryEngine()

    private val _ownerToggles = MutableStateFlow(ecosystemPersistence.loadToggles())
    val ownerToggles: StateFlow<OwnerEcosystemToggles> = _ownerToggles.asStateFlow()

    val orchestrator = AgentOrchestrator(
        intelligenceEngine = intelligenceEngine,
        memoryEngine = memoryEngine,
        agents = listOf(
            ResearchAgent(researchEngine),
            ProgrammingAgent(aiRepository),
            BusinessAgent(businessEngine),
            TradingAgent(tradingEngine),
            FinanceAgent(businessEngine),
            AndroidPhoneAgent(androidAssistantEngine),
            ImageCreationAgent(imageEngine),
            VideoCreationAgent(videoEngine),
            DataAnalysisAgent(documentEngine),
            PlanningAgent(planningEngine),
            SecurityAgent(securityEngine),
            QualityAssuranceAgent(memoryEngine),
        ),
        eventBus = eventBus,
    )

    init {
        registerDefaultTools()
        createDefaultExtensionPlugins().forEach { pluginRegistry.register(it) }
        val loadedToggles = _ownerToggles.value
        memoryEngine.setMemoryEnabled(loadedToggles.localMemoryEnabled)
        if (!loadedToggles.autonomousModeEnabled) {
            orchestrator.setOperatingMode(com.example.dhanno.core.AutonomousMode.ASSISTANT)
        }
        selfUpgradeEngine.captureRestorePoint(
            version = DhannoConfig.BRAIN_VERSION,
            label = "Stable startup baseline",
            toggles = loadedToggles,
            budgetUsd = apiMarketplaceEngine.budget.value.monthlyBudgetUsd,
            customAgentCount = agentBuilderEngine.customAgents.value.size,
            customApiCount = apiMarketplaceEngine.providers.value.count { it.isCustom },
        )
        if (appContext != null) {
            DhannoAccessibilityService.activeEngine = screenUnderstandingEngine
        }
        BrainLogger.log(LogLevel.INFO, "MasterBrain", "DHANNO AI v${DhannoConfig.BRAIN_VERSION} initialized (AI=${aiRepository.status.label})")
    }

    fun updateOwnerToggles(updated: OwnerEcosystemToggles) {
        _ownerToggles.value = updated
        ecosystemPersistence.saveToggles(updated)
        memoryEngine.setMemoryEnabled(updated.localMemoryEnabled)
        if (!updated.autonomousModeEnabled || updated.emergencyStopActive) {
            orchestrator.setOperatingMode(com.example.dhanno.core.AutonomousMode.ASSISTANT)
        }
    }

    suspend fun triggerEmergencyStop() {
        selfUpgradeEngine.pauseAllActiveTasks()
        voiceEngine.interruptSpeaking()
        screenUnderstandingEngine.stopScreenAccess()
        appContext?.let { DhannoMediaProjectionService.stopIndicator(it) }
        companionController.emergencyStop()
        val stopped = _ownerToggles.value.copy(
            autonomousModeEnabled = false,
            selfUpgradeEnabled = false,
            pluginInstallEnabled = false,
            agentCreationEnabled = false,
            autoMaintenanceEnabled = false,
            emergencyStopActive = true,
        )
        updateOwnerToggles(stopped)
        securityEngine.logAudit(DhannoConfig.OWNER_NAME, UserRole.OWNER, "EMERGENCY_STOP", "master_brain", "ACTIVATED")
    }

    fun clearEmergencyStop() {
        updateOwnerToggles(_ownerToggles.value.copy(emergencyStopActive = false))
    }

    fun saveVersionRestorePoint(label: String): VersionRestorePoint =
        selfUpgradeEngine.captureRestorePoint(
            version = DhannoConfig.BRAIN_VERSION,
            label = label,
            toggles = _ownerToggles.value,
            budgetUsd = apiMarketplaceEngine.budget.value.monthlyBudgetUsd,
            customAgentCount = agentBuilderEngine.customAgents.value.size,
            customApiCount = apiMarketplaceEngine.providers.value.count { it.isCustom },
        )

    fun restoreVersionPoint(pointId: String): BrainResult<VersionRestorePoint> {
        val target = selfUpgradeEngine.restorePoints.value.firstOrNull { it.id == pointId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Restore point not found.")
        updateOwnerToggles(target.togglesSnapshot)
        selfUpgradeEngine.setSchedule(target.schedule)
        apiMarketplaceEngine.updateBudgetSettings(
            monthlyBudgetUsd = target.budgetUsd,
            alertThresholdPct = apiMarketplaceEngine.budget.value.alertThresholdPct,
            preferFree = apiMarketplaceEngine.budget.value.preferFreeAlternatives,
        )
        return BrainResult.Success(target)
    }

    /**
     * Full end-to-end intelligence pipeline:
     * Rate Limit → Secret Redaction → Offline Command Check → Intent Analysis → Emotion Continuity
     * → Consent-gated Preference Candidate → Memory Context Retrieval → AiRepository Call
     * → Self-Verification → Turn Recording → Audit & Health Telemetry.
     */
    suspend fun processMessage(
        rawInput: String,
        actor: String = DhannoConfig.OWNER_NAME,
        role: UserRole = UserRole.OWNER,
    ): BrainResult<ProcessedMessageResponse> {
        val start = System.currentTimeMillis()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Message cannot be empty.")
        }
        if (!securityEngine.checkRateLimit(actor)) {
            healthEngine.recordCall(0, succeeded = false)
            return BrainResult.Failure(BrainErrorCode.RATE_LIMITED, "Too many requests — please wait a moment.")
        }

        val sanitizedInput = securityEngine.redactSecrets(trimmed)
        val intent = intelligenceEngine.analyzeIntent(sanitizedInput)
        val emotion = emotionEngine.analyze(sanitizedInput)
        memoryEngine.recordTurn("user", sanitizedInput)

        // 1. Check offline local commands first
        val offlineReply = offlineEngine.tryHandleLocalCommand(sanitizedInput)
        if (offlineReply != null && offlineReply.handledLocally) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            memoryEngine.recordTurn("model", offlineReply.reply)
            healthEngine.recordCall(latency, succeeded = true)
            eventBus.emit(BrainEvent.MessageProcessed(intent.language, emotion.detected))
            securityEngine.logAudit(actor, role, "PROCESS_MESSAGE", "offline_router", "SUCCESS")
            return BrainResult.Success(
                ProcessedMessageResponse(
                    replyText = offlineReply.reply,
                    isPlaceholder = false,
                    handledOffline = true,
                    status = ServiceStatus.OPERATIONAL,
                    notice = "Handled locally by OfflineEngine.",
                    intent = intent,
                    emotion = emotion,
                    verificationNotes = listOf("Local deterministic command executed."),
                    latencyMs = latency,
                ),
            )
        }

        // 2. If offline and not a local command, queue for sync & report honestly
        if (!offlineEngine.isOnline.value) {
            offlineEngine.enqueueTask("CHAT_MESSAGE", sanitizedInput)
            val reply = "अजय जी, अभी इंटरनेट ऑफलाइन है। आपका संदेश लोकल कतार में सुरक्षित रख लिया गया है और कनेक्शन लौटते ही आगे बढ़ाया जाएगा।"
            memoryEngine.recordTurn("model", reply)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            healthEngine.recordCall(latency, succeeded = true)
            return BrainResult.Success(
                ProcessedMessageResponse(
                    replyText = reply,
                    isPlaceholder = false,
                    handledOffline = true,
                    status = ServiceStatus.OPERATIONAL,
                    notice = "Offline mode active — queued in Room.",
                    intent = intent,
                    emotion = emotion,
                    verificationNotes = listOf("Safely queued offline."),
                    latencyMs = latency,
                ),
            )
        }

        // 3. Optional preference capture (only when user granted consent)
        intent.extractedPreferenceCandidate?.let { (prefKey, prefValue) ->
            if (securityEngine.hasConsent("preference_learning")) {
                memoryEngine.saveMemory(
                    type = MemoryType.PREFERENCE,
                    key = prefKey,
                    content = prefValue,
                    tags = listOf("preference", "auto_learned"),
                    importance = 7,
                    consentGranted = true,
                    source = "conversation",
                )
            }
        }

        // 4. Assemble memory context + DHANNO persona prompt & route through single AiRepository boundary
        val memorySnippet = memoryEngine.buildContextSnippet(sanitizedInput)
        val systemPrompt = emotionEngine.buildSystemInstruction(intent.language, emotion)
        val aiRes = aiRepository.chat(
            AiChatRequest(
                prompt = sanitizedInput,
                history = memoryEngine.shortTermHistory.value,
                systemInstruction = systemPrompt,
                language = intent.language,
                emotionSnapshot = emotion,
                modelTier = intent.recommendedModelTier,
                memoryContext = memorySnippet,
            ),
        )

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return when (aiRes) {
            is BrainResult.Success -> {
                val (verifiedText, notes) = intelligenceEngine.verifyAndRefine(aiRes.data.text, intent.selfVerificationChecks)
                val finalBody = if (intent.essentialQuestions.isNotEmpty()) {
                    verifiedText + "\n\n❓ " + intent.essentialQuestions.joinToString("\n❓ ")
                } else verifiedText
                memoryEngine.recordTurn("model", finalBody)
                healthEngine.recordCall(latency, succeeded = true)
                eventBus.emit(BrainEvent.MessageProcessed(intent.language, emotion.detected))
                securityEngine.logAudit(actor, role, "PROCESS_MESSAGE", aiRes.data.modelUsed, if (aiRes.data.isPlaceholder) "PLACEHOLDER" else "SUCCESS")
                BrainResult.Success(
                    ProcessedMessageResponse(
                        replyText = finalBody,
                        isPlaceholder = aiRes.data.isPlaceholder,
                        handledOffline = false,
                        status = aiRes.status,
                        notice = aiRes.data.notice,
                        intent = intent,
                        emotion = emotion,
                        verificationNotes = notes,
                        latencyMs = latency,
                    ),
                    status = aiRes.status,
                    note = aiRes.note,
                )
            }
            is BrainResult.Failure -> {
                healthEngine.recordCall(latency, succeeded = false)
                BrainLogger.log(LogLevel.ERROR, "MasterBrain", "AI processing failed: ${aiRes.message}")
                securityEngine.logAudit(actor, role, "PROCESS_MESSAGE", "ai_repository", "FAILED:${aiRes.code.name}")
                aiRes
            }
        }
    }

    private fun registerDefaultTools() {
        toolRegistry.register(
            ToolDefinition(
                id = "memory.search",
                name = "Search Local Memory",
                description = "Searches Room multi-tier memory store by keyword and importance.",
                permission = ToolPermission.READ_ONLY,
            ),
        ) { params ->
            val hits = memoryEngine.search(params["query"].orEmpty(), limit = 5)
            BrainResult.Success(
                if (hits.isEmpty()) "No matching memories found."
                else hits.joinToString("\n") { "[${it.type.name}] ${it.key}: ${it.content}" },
            )
        }

        toolRegistry.register(
            ToolDefinition(
                id = "trading.position_size",
                name = "Position Size Calculator",
                description = "Computes safe quantity and Risk/Reward ratio for paper trading.",
                permission = ToolPermission.READ_ONLY,
            ),
        ) { params ->
            val capital = params["capital"]?.toDoubleOrNull() ?: 100000.0
            val riskPct = params["riskPct"]?.toDoubleOrNull() ?: 1.0
            val entry = params["entry"]?.toDoubleOrNull() ?: 100.0
            val sl = params["stopLoss"]?.toDoubleOrNull() ?: 95.0
            val target = params["target"]?.toDoubleOrNull() ?: 110.0
            when (val res = tradingEngine.calculatePositionSize(capital, riskPct, entry, sl, target)) {
                is BrainResult.Success -> BrainResult.Success(
                    "Qty=${res.data.recommendedQty}, Risk=₹${"%.2f".format(res.data.riskAmount)}, R:R=1:${"%.2f".format(res.data.riskRewardRatio)}",
                )
                is BrainResult.Failure -> res
            }
        }

        toolRegistry.register(
            ToolDefinition(
                id = "trading.live_order",
                name = "Live Broker Order (HARD LOCKED)",
                description = "Executes a real-money order. Permanently blocked until configured & authorized.",
                permission = ToolPermission.FINANCIAL_LIVE_LOCKED,
                requiresApproval = true,
                serviceStatus = ServiceStatus.SAFETY_LOCKED,
                requiredConfig = "Broker API + Explicit Owner Live Unlock",
            ),
        ) { params ->
            tradingEngine.attemptLiveTrade(
                params["symbol"] ?: "NIFTY",
                params["side"] ?: "BUY",
                params["qty"]?.toIntOrNull() ?: 1,
                params["price"]?.toDoubleOrNull() ?: 0.0,
            )
        }

        toolRegistry.register(
            ToolDefinition(
                id = "business.pnl_report",
                name = "Business P&L Report",
                description = "Generates profit & loss summary from the local business ledger.",
                permission = ToolPermission.READ_ONLY,
            ),
        ) {
            BrainResult.Success(businessEngine.generateQuickReport())
        }

        toolRegistry.register(
            ToolDefinition(
                id = "android.sensitive_action",
                name = "Sensitive Device Action",
                description = "Placeholder gate requiring explicit owner approval before calls/SMS/deletions.",
                permission = ToolPermission.CONSEQUENTIAL_ACTION,
                requiresApproval = true,
                serviceStatus = ServiceStatus.UNCONFIGURED_EXTERNAL,
                requiredConfig = "Owner Approval + Device Permission",
            ),
        ) { params ->
            BrainResult.Success("Approved action payload logged: ${params["action"] ?: "unspecified"}")
        }

        toolRegistry.register(
            ToolDefinition(
                id = "self_improvement.analyze",
                name = "Self-Improvement Scan",
                description = "Analyzes logged errors and proposes tested, owner-approved patches.",
                permission = ToolPermission.LOCAL_WRITE,
            ),
        ) {
            val proposals = selfImprovementEngine.analyzeErrorsAndGenerateProposals()
            BrainResult.Success("Generated ${proposals.size} proposal(s) awaiting owner approval.")
        }
    }
}
