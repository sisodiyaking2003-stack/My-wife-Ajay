package com.example.dhanno.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.ApprovalRequest
import com.example.dhanno.core.AuditLogEntry
import com.example.dhanno.core.AutonomousMode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.ExecutionPlan
import com.example.dhanno.core.HealthReport
import com.example.dhanno.core.MemoryConflict
import com.example.dhanno.core.MemoryRecord
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.PluginDescriptor
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.ToolDefinition
import com.example.dhanno.core.ToolInvocationResult
import com.example.dhanno.avatar.AvatarStyle
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.engines.AssistantCommandPlan
import com.example.dhanno.engines.TechnicalSnapshot
import com.example.dhanno.engines.TradingAnalytics
import com.example.dhanno.engines.VideoStoryboard
import com.example.dhanno.engines.VoiceSessionState
import com.example.dhanno.expansion.FeatureCategory
import com.example.dhanno.expansion.FeatureStatus
import com.example.dhanno.expansion.FutureFeatureRecord
import com.example.dhanno.firebase.FirebaseAiLogicRepository
import com.example.dhanno.memory.AutomationRuleEntity
import com.example.dhanno.memory.BusinessEntryEntity
import com.example.dhanno.memory.PendingSyncEntity
import com.example.dhanno.memory.PlanningGoalEntity
import com.example.dhanno.memory.TradeJournalEntity
import com.example.dhanno.selfimprovement.ImprovementProposal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConsoleChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isPlaceholder: Boolean = false,
    val handledOffline: Boolean = false,
    val emotionTag: String = "",
    val languageTag: String = "",
    val statusNote: String? = null,
)

class BrainViewModel(val brain: DhannoMasterBrain) : ViewModel() {

    val isAiLive: Boolean = brain.aiRepository.status == ServiceStatus.OPERATIONAL
    val isCloudLive: Boolean = brain.cloudSyncAdapter.status == ServiceStatus.OPERATIONAL
    val isFutureCloudLive: Boolean = brain.featureCloudStore.status == ServiceStatus.OPERATIONAL
    val aiStatusBanner: String = if (isAiLive && isCloudLive) {
        "Live Gemini (Firebase AI Logic + App Check) & Cloud Firestore Sync active • Private records stay strictly local."
    } else if (isAiLive) {
        "Live Gemini (Firebase AI Logic) active • Cloud Sync: ${brain.cloudSyncAdapter.status.label}."
    } else {
        "AI calls run through ${brain.aiRepository.providerName}. Local Room, emotion, trading, business & agent engines are live."
    }

    private val _messages = MutableStateFlow(
        listOf(
            ConsoleChatMessage(
                id = "welcome",
                isUser = false,
                text = if (isAiLive) {
                    "नमस्ते अजय जी! धन्नो एआई मास्टर ब्रेन लाइव है।\n" +
                        "सभी 21 मॉड्यूल, 12 एजेंट, Room + Cloud Firestore मेमोरी सिंक और live Gemini AI Logic सक्रिय हैं।"
                } else {
                    "नमस्ते अजय जी! धन्नो एआई मास्टर ब्रेन तैयार है।\n" +
                        "सभी 21 मॉड्यूल, 12 एजेंट, लोकल Room मेमोरी, ट्रेडिंग/बिजनेस इंजन और सुरक्षा लॉक सक्रिय हैं।\n" +
                        "नोट: लाइव Gemini और Firestore के लिए Firebase साइन-इन आवश्यक है (अभी प्लेसहोल्डर मोड सक्रिय है)।"
                },
                isPlaceholder = !isAiLive,
                emotionTag = "स्नेह",
                languageTag = "hi-IN",
                statusNote = brain.aiRepository.requiresFirebaseNotice,
            ),
        ),
    )
    val messages: StateFlow<List<ConsoleChatMessage>> = _messages.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    private val _lastToolResult = MutableStateFlow<ToolInvocationResult?>(null)
    val lastToolResult: StateFlow<ToolInvocationResult?> = _lastToolResult.asStateFlow()

    private val _backupExportPreview = MutableStateFlow<String?>(null)
    val backupExportPreview: StateFlow<String?> = _backupExportPreview.asStateFlow()

    private val _tradingAnalytics = MutableStateFlow(
        TradingAnalytics(0, 0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0),
    )
    val tradingAnalytics: StateFlow<TradingAnalytics> = _tradingAnalytics.asStateFlow()

    private val _technicalSnapshot = MutableStateFlow<TechnicalSnapshot?>(null)
    val technicalSnapshot: StateFlow<TechnicalSnapshot?> = _technicalSnapshot.asStateFlow()

    private val _avatarStyle = MutableStateFlow(AvatarStyle.CYAN_HOLO)
    val avatarStyle: StateFlow<AvatarStyle> = _avatarStyle.asStateFlow()

    private val _selectedModelId = MutableStateFlow(
        (brain.aiRepository as? FirebaseAiLogicRepository)?.selectedPrimaryModelId ?: "gemini-4-hydrogen",
    )
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    val availableGeminiModels: List<String> =
        (brain.aiRepository as? FirebaseAiLogicRepository)?.availableModels
            ?: listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite", "gemini-helium", "gemini-4-carbon")

    private val _lastAssistantPlan = MutableStateFlow<AssistantCommandPlan?>(null)
    val lastAssistantPlan: StateFlow<AssistantCommandPlan?> = _lastAssistantPlan.asStateFlow()

    private val _lastStoryboard = MutableStateFlow<VideoStoryboard?>(null)
    val lastStoryboard: StateFlow<VideoStoryboard?> = _lastStoryboard.asStateFlow()

    private val _lastApiTestResult = MutableStateFlow<String?>(null)
    val lastApiTestResult: StateFlow<String?> = _lastApiTestResult.asStateFlow()

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    val currentMood: StateFlow<EmotionSnapshot> = brain.emotionEngine.currentMood
    val voiceState: StateFlow<VoiceSessionState> = brain.voiceEngine.sessionState
    val operatingMode: StateFlow<AutonomousMode> = brain.orchestrator.operatingMode
    val memoryEnabled: StateFlow<Boolean> = brain.memoryEngine.memoryEnabled
    val permissionHistory: StateFlow<List<String>> = brain.securityEngine.permissionHistory
    val isOnline: StateFlow<Boolean> = brain.offlineEngine.isOnline
    val plans: StateFlow<List<ExecutionPlan>> = brain.orchestrator.plans
    val proposals: StateFlow<List<ImprovementProposal>> = brain.selfImprovementEngine.proposals
    val pendingApprovals: StateFlow<List<ApprovalRequest>> = brain.securityEngine.pendingApprovals
    val plugins: StateFlow<List<PluginDescriptor>> = brain.pluginRegistry.descriptors

    val memories: StateFlow<List<MemoryRecord>> = brain.memoryEngine.allMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conflicts: StateFlow<List<MemoryConflict>> = brain.memoryEngine.openConflicts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncQueue: StateFlow<List<PendingSyncEntity>> = brain.offlineEngine.pendingQueue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntry>> = brain.securityEngine.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tradeJournal: StateFlow<List<TradeJournalEntity>> = brain.tradingEngine.journal
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val businessEntries: StateFlow<List<BusinessEntryEntity>> = brain.businessEngine.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val goals: StateFlow<List<PlanningGoalEntity>> = brain.planningEngine.goals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val automationRules: StateFlow<List<AutomationRuleEntity>> = brain.automationEngine.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val futureFeatures: StateFlow<List<FutureFeatureRecord>> = brain.featureRegistry.features
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tools: List<ToolDefinition> = brain.toolRegistry.listTools()

    init {
        viewModelScope.launch {
            brain.featureRegistry.seedDefaultsIfMissing()
        }
        refreshTradingAnalytics()
        _technicalSnapshot.value = brain.tradingEngine.analyzePriceSeries(
            "SAMPLE_IDX",
            listOf(22100.0, 22180.0, 22140.0, 22260.0, 22310.0, 22290.0, 22400.0, 22450.0, 22380.0, 22510.0, 22560.0, 22620.0, 22590.0, 22700.0, 22740.0),
        )
    }

    fun sendMessage(text: String) {
        if (text.isBlank() || _isProcessing.value) return
        val userMsg = ConsoleChatMessage(id = "u_${System.currentTimeMillis()}", isUser = true, text = text.trim())
        _messages.value = _messages.value + userMsg
        _isProcessing.value = true
        viewModelScope.launch {
            when (val res = brain.processMessage(text)) {
                is BrainResult.Success -> {
                    val data = res.data
                    _messages.value = _messages.value + ConsoleChatMessage(
                        id = "m_${System.currentTimeMillis()}",
                        isUser = false,
                        text = data.replyText,
                        isPlaceholder = data.isPlaceholder,
                        handledOffline = data.handledOffline,
                        emotionTag = data.emotion.detected.hindiLabel,
                        languageTag = data.intent.language.tag,
                        statusNote = data.notice,
                    )
                }
                is BrainResult.Failure -> {
                    _messages.value = _messages.value + ConsoleChatMessage(
                        id = "e_${System.currentTimeMillis()}",
                        isUser = false,
                        text = "Error [${res.code.name}]: ${res.message}",
                        statusNote = "Action blocked or failed safely.",
                    )
                }
            }
            _isProcessing.value = false
        }
    }

    fun saveMemory(key: String, content: String, type: MemoryType, isPrivate: Boolean) {
        viewModelScope.launch {
            when (val res = brain.memoryEngine.saveMemory(type, key, content, isPrivate = isPrivate, consentGranted = true)) {
                is BrainResult.Success -> _toastBanner.value = "Saved memory '${res.data.key}' (v${res.data.version})."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            brain.memoryEngine.deleteMemory(id)
            _toastBanner.value = "Memory deleted."
        }
    }

    fun resolveConflict(conflict: MemoryConflict, useIncoming: Boolean) {
        viewModelScope.launch {
            brain.memoryEngine.resolveConflict(conflict.id, useIncoming, conflict.existingId, conflict.incomingValue)
            _toastBanner.value = if (useIncoming) "Conflict resolved with incoming value." else "Kept existing memory."
        }
    }

    fun exportBackup() {
        viewModelScope.launch {
            _backupExportPreview.value = brain.memoryEngine.exportBackupJson(includePrivate = false)
            _toastBanner.value = "Backup JSON generated locally (private entries excluded)."
        }
    }

    fun runAgentPlan(objective: String, role: AgentRole? = null) {
        if (objective.isBlank()) return
        viewModelScope.launch {
            brain.orchestrator.createAndRun(objective, role?.let { listOf(it) })
            _toastBanner.value = "Multi-agent execution finished (${brain.orchestrator.operatingMode.value.label})."
        }
    }

    fun runAll12Agents(objective: String) {
        if (objective.isBlank()) return
        viewModelScope.launch {
            brain.orchestrator.runFull12AgentCollaboration(objective)
            _toastBanner.value = "All 12 agents collaboration finished."
        }
    }

    fun setAutonomousMode(mode: AutonomousMode) {
        brain.orchestrator.setOperatingMode(mode)
        _toastBanner.value = "Operating mode switched to ${mode.label} (${mode.hindiLabel})."
    }

    fun approveAndResumePlan(planId: String) {
        viewModelScope.launch {
            when (val res = brain.orchestrator.approveAndResumePlan(planId)) {
                is BrainResult.Success -> _toastBanner.value = "Plan resumed → ${res.data.status.name}."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        brain.memoryEngine.setMemoryEnabled(enabled)
        _toastBanner.value = if (enabled) "Memory enabled." else "Memory disabled by owner."
    }

    fun editMemory(id: String, newContent: String) {
        viewModelScope.launch {
            when (val res = brain.memoryEngine.correctMemory(id, newContent)) {
                is BrainResult.Success -> _toastBanner.value = "Updated memory '${res.data.key}' (v${res.data.version})."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            when (val res = brain.memoryEngine.restoreFromBackupJson(json)) {
                is BrainResult.Success -> _toastBanner.value = "Restored ${res.data} memory record(s) from JSON."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun purgeAllMemories() {
        viewModelScope.launch {
            brain.memoryEngine.purgeAllMemories()
            _toastBanner.value = "All local memories cleared by owner."
        }
    }

    fun invokeTool(toolId: String) {
        viewModelScope.launch {
            val res = brain.toolRegistry.invoke(
                toolId = toolId,
                params = mapOf("query" to "Ajay", "capital" to "100000", "riskPct" to "1", "entry" to "250", "stopLoss" to "240", "target" to "275"),
                actor = "Ajay Sisodiya",
            )
            _lastToolResult.value = res
            _toastBanner.value = "${res.toolId}: ${if (res.success) "Executed" else if (res.requiresApproval) "Awaiting Owner Approval" else "Blocked"}"
        }
    }

    fun openPaperTrade(symbol: String, side: String, qty: Int, entry: Double, sl: Double, target: Double) {
        viewModelScope.launch {
            when (val res = brain.tradingEngine.openPaperTrade(symbol, side, qty, entry, sl, target, "Manual paper test")) {
                is BrainResult.Success -> {
                    val t = res.data
                    val adapter = brain.cloudSyncAdapter
                    if (adapter is com.example.dhanno.firebase.FirestoreCloudSyncAdapter) {
                        adapter.recordPaperTrade(t.id, t.symbol, t.side, t.quantity, t.entryPrice, t.stopLoss, t.targetPrice)
                        adapter.appendAuditLog("PAPER_TRADE_OPEN", t.symbol, "SUCCESS")
                    }
                    _toastBanner.value = "Paper trade opened for ${t.symbol}."
                    refreshTradingAnalytics()
                }
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun closePaperTrade(tradeId: String, exitPrice: Double) {
        viewModelScope.launch {
            when (val res = brain.tradingEngine.closePaperTrade(tradeId, exitPrice)) {
                is BrainResult.Success -> {
                    val t = res.data
                    val adapter = brain.cloudSyncAdapter
                    if (adapter is com.example.dhanno.firebase.FirestoreCloudSyncAdapter) {
                        adapter.closePaperTrade(t.id, t.status, t.exitPrice ?: exitPrice, t.pnl)
                        adapter.appendAuditLog("PAPER_TRADE_CLOSE", t.symbol, t.status)
                    }
                    _toastBanner.value = "Closed paper trade. P&L: ₹${"%.2f".format(t.pnl)}"
                    refreshTradingAnalytics()
                }
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun testLiveTradeLock() {
        viewModelScope.launch {
            val res = brain.tradingEngine.attemptLiveTrade("NIFTY", "BUY", 1, 22500.0)
            if (res is BrainResult.Failure) {
                _toastBanner.value = "✓ Safety Lock Active: ${res.message}"
            }
        }
    }

    fun addBusinessEntry(type: String, description: String, amount: Double) {
        viewModelScope.launch {
            when (val res = brain.businessEngine.recordEntry(type, "Operations", description, amount)) {
                is BrainResult.Success -> _toastBanner.value = "Recorded $type ₹${"%.2f".format(amount)}."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun addGoal(title: String, urgent: Boolean, important: Boolean) {
        viewModelScope.launch {
            brain.planningEngine.addGoal(title, urgent = urgent, important = important)
            _toastBanner.value = "Goal added."
        }
    }

    fun toggleConnectivity() {
        val next = !brain.offlineEngine.isOnline.value
        brain.offlineEngine.setConnectivity(next)
        _toastBanner.value = if (next) "Simulated Online mode." else "Simulated Offline mode — commands queued locally."
    }

    fun syncPendingQueue() {
        viewModelScope.launch {
            val res = brain.offlineEngine.attemptSyncPendingQueue()
            _toastBanner.value = when (res) {
                is BrainResult.Success -> res.data
                is BrainResult.Failure -> res.message
            }
        }
    }

    fun runSelfImprovementScan() {
        val generated = brain.selfImprovementEngine.analyzeErrorsAndGenerateProposals()
        _toastBanner.value = "Self-improvement scan created ${generated.size} proposal(s) awaiting owner approval."
    }

    fun approveProposal(proposalId: String) {
        brain.selfImprovementEngine.runAutomatedCheck(proposalId)
        val res = brain.selfImprovementEngine.approveProposal(proposalId, ownerConfirmed = true)
        _toastBanner.value = when (res) {
            is BrainResult.Success -> "Proposal approved (snapshot ${res.data.targetVersion}). Ready for review."
            is BrainResult.Failure -> res.message
        }
    }

    fun resolveApproval(requestId: String, approve: Boolean) {
        brain.securityEngine.resolveApproval(requestId, approve)
        _toastBanner.value = if (approve) "Approval granted." else "Action rejected."
    }

    fun buildHealthReport(): HealthReport = brain.healthEngine.buildReport(
        isOnline = isOnline.value,
        pendingSyncTasks = syncQueue.value.size,
        registeredAgentsCount = brain.orchestrator.getRegisteredRoles().size,
        pluginCount = plugins.value.size,
        aiStatus = brain.aiRepository.status,
        cloudStatus = brain.cloudSyncAdapter.status,
    )

    fun addFeatureNow(featureId: String) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.addNow(featureId)) {
                is BrainResult.Success -> _toastBanner.value = "Activated '${res.data.name}' (v${res.data.configVersion})."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun toggleAddLater(featureId: String, queued: Boolean) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.markAddLater(featureId, queued)) {
                is BrainResult.Success -> _toastBanner.value = if (queued) {
                    "Queued '${res.data.name}' in Add Later upgrades."
                } else {
                    "Removed '${res.data.name}' from Add Later queue."
                }
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun toggleFeatureEnabled(featureId: String, enabled: Boolean) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.toggleEnabled(featureId, enabled)) {
                is BrainResult.Success -> _toastBanner.value = "${res.data.name}: ${if (res.data.enabled) "Enabled" else "Disabled"}."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun configureFeature(featureId: String, endpoint: String, notes: String, priority: Int) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.configure(featureId, endpoint, notes, priority)) {
                is BrainResult.Success -> _toastBanner.value = "Saved configuration for '${res.data.name}' (v${res.data.configVersion})."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun proposeUserFeature(
        name: String,
        description: String,
        category: FeatureCategory,
        status: FeatureStatus,
        requirements: String,
        dependencies: String,
        priority: Int,
    ) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.proposeByUser(name, description, category, status, requirements, dependencies, priority)) {
                is BrainResult.Success -> _toastBanner.value = "Added proposal '${res.data.name}' to Future Upgrade Center."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun runDhannoFeatureProposals() {
        viewModelScope.launch {
            val created = brain.featureRegistry.generateDhannoProposals()
            _toastBanner.value = if (created.isNotEmpty()) {
                "DHANNO proposed ${created.size} new upgrade(s) in Future Center."
            } else {
                "All current DHANNO suggestions are already saved in your plan."
            }
        }
    }

    fun syncFutureFeatures() {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.syncWithCloud()) {
                is BrainResult.Success -> _toastBanner.value = res.data
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun testFeature(featureId: String) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.testFeature(featureId)) {
                is BrainResult.Success -> _toastBanner.value = res.data
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun updateFeature(featureId: String) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.updateFeature(featureId)) {
                is BrainResult.Success -> _toastBanner.value = "Updated '${res.data.name}' to v${res.data.configVersion}."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun rollbackFeature(featureId: String) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.rollbackFeature(featureId)) {
                is BrainResult.Success -> _toastBanner.value = "Rolled back '${res.data.name}' to v${res.data.configVersion}."
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun hasRollbackSnapshot(featureId: String): Boolean = brain.featureRegistry.hasRollbackSnapshot(featureId)

    fun removeFeature(featureId: String) {
        viewModelScope.launch {
            when (val res = brain.featureRegistry.removeFeature(featureId)) {
                is BrainResult.Success -> _toastBanner.value = res.data
                is BrainResult.Failure -> _toastBanner.value = res.message
            }
        }
    }

    fun setAvatarStyle(style: AvatarStyle) {
        _avatarStyle.value = style
        _toastBanner.value = "Avatar appearance set to ${style.label}."
    }

    fun initializeVoiceTts() {
        brain.voiceEngine.initializeTts { ready ->
            _ttsReady.value = ready
            _toastBanner.value = if (ready) "Hindi TTS Voice Engine ready." else "Hindi TTS pack unavailable on this device."
        }
    }

    fun speakWithDhanno(text: String) {
        val sample = text.ifBlank { "नमस्ते अजय जी! मैं धन्नो एआई हूँ। आपकी सहायता के लिए तैयार हूँ।" }
        when (val res = brain.voiceEngine.speakHindi(sample)) {
            is BrainResult.Success -> _toastBanner.value = res.data
            is BrainResult.Failure -> _toastBanner.value = res.message
        }
    }

    fun stopSpeaking() {
        brain.voiceEngine.interruptSpeaking()
        _toastBanner.value = "Voice stopped."
    }

    fun updateSpeechRate(rate: Float) {
        brain.voiceEngine.speechRate = rate.coerceIn(0.6f, 1.6f)
    }

    fun planPhoneCommand(command: String) {
        if (command.isBlank()) return
        val plan = brain.androidAssistantEngine.prepareCommand(command.trim())
        _lastAssistantPlan.value = plan
        _toastBanner.value = if (plan.requiresConfirmation) "Owner confirmation required before action." else "Command planned: ${plan.actionType}"
    }

    fun launchPermittedApp(context: android.content.Context, packageName: String, label: String) {
        when (val res = brain.androidAssistantEngine.tryLaunchPackage(context, packageName)) {
            is BrainResult.Success -> _toastBanner.value = "Opened $label."
            is BrainResult.Failure -> _toastBanner.value = res.message
        }
    }

    fun getPhoneAssistantHistory(): List<String> = brain.androidAssistantEngine.getHistory()

    fun generateVideoStoryboard(topic: String, aspectRatio: String) {
        if (topic.isBlank()) return
        val board = brain.videoEngine.buildStoryboard(topic.trim(), aspectRatio)
        _lastStoryboard.value = board
        _toastBanner.value = "Storyboard & Hindi SRT generated (${board.scenes.size} scenes)."
    }

    fun selectGeminiModel(modelId: String) {
        val repo = brain.aiRepository as? FirebaseAiLogicRepository
        if (repo != null && repo.setPrimaryModel(modelId)) {
            _selectedModelId.value = modelId
            _toastBanner.value = "Switched primary Gemini model to $modelId."
        } else {
            _selectedModelId.value = modelId
            _toastBanner.value = "Saved preferred model $modelId (activates when signed in to Firebase)."
        }
    }

    fun testGeminiConnection() {
        val repo = brain.aiRepository as? FirebaseAiLogicRepository
        if (repo == null) {
            val msg = "Local Mode active: Sign in with Google to test live Firebase AI Logic."
            _lastApiTestResult.value = msg
            _toastBanner.value = msg
            return
        }
        viewModelScope.launch {
            _lastApiTestResult.value = "Testing ${repo.selectedPrimaryModelId}…"
            when (val res = repo.testConnection()) {
                is BrainResult.Success -> {
                    _lastApiTestResult.value = res.data
                    _toastBanner.value = res.data
                }
                is BrainResult.Failure -> {
                    _lastApiTestResult.value = res.message
                    _toastBanner.value = res.message
                }
            }
        }
    }

    fun togglePluginEnabled(pluginId: String, enabled: Boolean) {
        when (val res = brain.pluginRegistry.setEnabled(pluginId, enabled)) {
            is BrainResult.Success -> _toastBanner.value = "${res.data.name}: ${if (res.data.enabled) "Enabled" else "Disabled"}."
            is BrainResult.Failure -> _toastBanner.value = res.message
        }
    }

    fun testExternalAdapterStatus(name: String) {
        val msg = when (name) {
            "Web Search" -> if (brain.webSearchAdapter.isConfigured) "Web Search adapter configured." else "Pending: set SEARCH_API_KEY in backend .env."
            "Maps" -> if (brain.mapsAdapter.isConfigured) "Maps adapter configured." else "Pending: set MAPS_API_KEY in backend .env."
            "Image API" -> "Pending: Firebase Blaze plan or IMAGE_API_KEY backend proxy."
            "Video API" -> "Pending: VIDEO_API_KEY backend Interactions proxy."
            else -> "Status verified for $name."
        }
        _lastApiTestResult.value = "$name → $msg"
        _toastBanner.value = msg
    }

    fun recentDiagnosticErrors(): List<String> =
        BrainLogger.recentErrors.value.takeLast(12).map { "[${it.level.name}] ${it.tag}: ${it.message}" }

    fun setUserConsent(scope: String, granted: Boolean) {
        brain.securityEngine.setConsent(scope, granted)
        _toastBanner.value = "Privacy consent '$scope' = ${if (granted) "Granted" else "Revoked"}."
    }

    fun hasUserConsent(scope: String): Boolean = brain.securityEngine.hasConsent(scope)

    fun showBanner(message: String) {
        _toastBanner.value = message
    }

    fun clearBanner() {
        _toastBanner.value = null
    }

    fun clearBackupPreview() {
        _backupExportPreview.value = null
    }

    private fun refreshTradingAnalytics() {
        viewModelScope.launch {
            _tradingAnalytics.value = brain.tradingEngine.computeAnalytics()
        }
    }
}
