package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.TaskStatus
import com.example.dhanno.core.UserRole
import com.example.dhanno.engines.CloudSyncAdapter
import com.example.dhanno.engines.OfflineEngine
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.memory.DhannoDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DhannoIntegrationRobolectricTest {

    private lateinit var db: DhannoDatabase
    private lateinit var brain: DhannoMasterBrain

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DhannoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        brain = DhannoMasterBrain(database = db, appContext = context)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `offline owner query returns real local Hindi response`() = runTest {
        val res = brain.processMessage("mera naam kya hai")
        assertTrue(res is BrainResult.Success)
        val data = (res as BrainResult.Success).data
        assertTrue(data.handledOffline)
        assertFalse(data.isPlaceholder)
        assertTrue(data.replyText.contains("अजय सिसोदिया"))
        assertTrue(data.replyText.contains("धन कवर"))
    }

    @Test
    fun `memory engine detects conflict resolves it and excludes private entries on export`() = runTest {
        val first = brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "city", "Jaipur", isPrivate = false)
        assertTrue(first is BrainResult.Success)

        val conflict = brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "city", "Udaipur", isPrivate = false)
        assertTrue(conflict is BrainResult.Failure && conflict.code == BrainErrorCode.CONFLICT)
        val openConflicts = brain.memoryEngine.openConflicts.first()
        assertEquals(1, openConflicts.size)

        brain.memoryEngine.resolveConflict(openConflicts.first().id, useIncoming = true, openConflicts.first().existingId, "Udaipur")
        val hits = brain.memoryEngine.search("Udaipur")
        assertEquals(1, hits.size)

        brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "secret_note", "Private data", isPrivate = true)
        val backupJson = brain.memoryEngine.exportBackupJson(includePrivate = false)
        assertTrue(backupJson.contains("Udaipur"))
        assertFalse(backupJson.contains("Private data"))
    }

    @Test
    fun `orchestrator runs multi-agent plan and completes QA verification`() = runTest {
        val res = brain.orchestrator.createAndRun("Analyze weekly business revenue and trading risk")
        assertTrue(res is BrainResult.Success)
        val plan = (res as BrainResult.Success).data
        assertEquals(TaskStatus.COMPLETED, plan.status)
        assertTrue(plan.steps.size >= 2)
        assertTrue(plan.verificationNote?.contains("Verified") == true)
    }

    @Test
    fun `tool registry blocks live trading and requires approval for sensitive phone actions`() = runTest {
        val liveRes = brain.toolRegistry.invoke("trading.live_order", mapOf("symbol" to "NIFTY"), actor = "Ajay")
        assertFalse(liveRes.success)
        assertTrue(liveRes.output.contains("LOCKED", ignoreCase = true) || liveRes.output.contains("locked", ignoreCase = true))

        val sensitiveRes = brain.toolRegistry.invoke("android.sensitive_action", mapOf("action" to "send_sms"), actor = "Ajay", role = UserRole.OWNER, ownerApproved = false)
        assertFalse(sensitiveRes.success)
        assertTrue(sensitiveRes.requiresApproval)

        val approvedRes = brain.toolRegistry.invoke("android.sensitive_action", mapOf("action" to "send_sms"), actor = "Ajay", role = UserRole.OWNER, ownerApproved = true)
        assertTrue(approvedRes.success)
    }

    @Test
    fun `trading engine computes indicators paper analytics and blocks live order`() = runTest {
        val closes = (1..20).map { 100.0 + it * 1.5 }
        val snap = brain.tradingEngine.analyzePriceSeries("TEST", closes)
        assertTrue(snap.rsi14 > 70.0)
        assertTrue(snap.sma5 > snap.sma20)

        val sizeRes = brain.tradingEngine.calculatePositionSize(100_000.0, 1.0, 100.0, 95.0, 115.0)
        assertTrue(sizeRes is BrainResult.Success)
        assertEquals(200, (sizeRes as BrainResult.Success).data.recommendedQty)
        assertEquals(3.0, sizeRes.data.riskRewardRatio, 0.01)

        val t1 = (brain.tradingEngine.openPaperTrade("TCS", "BUY", 10, 3800.0, 3750.0, 3900.0, "Breakout") as BrainResult.Success).data
        brain.tradingEngine.closePaperTrade(t1.id, 3900.0, "TARGET_HIT")
        val analytics = brain.tradingEngine.computeAnalytics()
        assertEquals(1, analytics.closedTrades)
        assertEquals(100.0, analytics.winRatePct, 0.01)
        assertEquals(1000.0, analytics.totalPnl, 0.01)

        val liveBlocked = brain.tradingEngine.attemptLiveTrade("TCS", "BUY", 1, 3800.0)
        assertTrue(liveBlocked is BrainResult.Failure && liveBlocked.code == BrainErrorCode.SAFETY_LOCKED)
    }

    @Test
    fun `business engine persists ledger and forecasts growth`() = runTest {
        brain.businessEngine.recordEntry("REVENUE", "Sales", "Order A", 20000.0)
        brain.businessEngine.recordEntry("EXPENSE", "Ops", "Server", 5000.0)
        val summary = brain.businessEngine.currentFinancialSummary()
        assertEquals(15000.0, summary.netProfit, 0.01)

        val forecast = brain.businessEngine.forecastNextMonths(3, monthlyGrowthRatePct = 10.0)
        assertTrue(forecast.projectedRevenue > 20000.0)
    }

    @Test
    fun `offline mode queues message safely and retains sync queue without firebase`() = runTest {
        brain.offlineEngine.setConnectivity(false)
        val res = brain.processMessage("Prepare a detailed marketing strategy for next quarter")
        assertTrue(res is BrainResult.Success)
        assertTrue((res as BrainResult.Success).data.handledOffline)

        val pending = brain.offlineEngine.pendingQueue.first()
        assertTrue(pending.isNotEmpty())

        brain.offlineEngine.setConnectivity(true)
        val syncRes = brain.offlineEngine.attemptSyncPendingQueue()
        assertTrue(syncRes is BrainResult.Success)
        assertTrue(brain.offlineEngine.pendingQueue.first().isNotEmpty())
    }

    @Test
    fun `partial sync success keeps the full local queue until every item is confirmed`() = runTest {
        val partialAdapter = object : CloudSyncAdapter by UnconfiguredFirebaseCloudSyncAdapter() {
            override val status = ServiceStatus.OPERATIONAL
            override val providerDescription = "Test adapter"
            override suspend fun pushBatch(items: List<com.example.dhanno.memory.PendingSyncEntity>) =
                BrainResult.Success(1, ServiceStatus.OPERATIONAL)
        }
        val partialEngine = OfflineEngine(brain.memoryEngine, db.syncQueueDao(), partialAdapter, brain.eventBus)
        partialEngine.enqueueTask("MEMORY", """{"id":"one"}""")
        partialEngine.enqueueTask("MEMORY", """{"id":"two"}""")

        val partialResult = partialEngine.attemptSyncPendingQueue()
        assertTrue(partialResult is BrainResult.Success)
        assertTrue((partialResult as BrainResult.Success).data.contains("remains in Room"))
        assertEquals(2, partialEngine.pendingQueue.first().size)
        assertTrue(partialEngine.pendingQueue.first().all { it.status == "PENDING" })

        val completeAdapter = object : CloudSyncAdapter by UnconfiguredFirebaseCloudSyncAdapter() {
            override val status = ServiceStatus.OPERATIONAL
            override val providerDescription = "Test adapter"
            override suspend fun pushBatch(items: List<com.example.dhanno.memory.PendingSyncEntity>) =
                BrainResult.Success(items.size, ServiceStatus.OPERATIONAL)
        }
        val completeEngine = OfflineEngine(brain.memoryEngine, db.syncQueueDao(), completeAdapter, brain.eventBus)
        completeEngine.attemptSyncPendingQueue()
        assertTrue(completeEngine.pendingQueue.first().isEmpty())
    }

    @Test
    fun `security engine redacts api secrets before logging`() {
        val raw = "Use api_key=AIzaSyDummyExampleToken1234567890123 for test"
        val clean = brain.securityEngine.redactSecrets(raw)
        assertFalse(clean.contains("AIzaSy"))
        assertTrue(clean.contains("[REDACTED_SECRET]"))
    }

    @Test
    fun `all 12 agents collaborate through shared blackboard with inter-agent handoffs`() = runTest {
        val res = brain.orchestrator.runFull12AgentCollaboration("Full weekly business, trading, research, security, and creative review")
        assertTrue(res is BrainResult.Success)
        val plan = (res as BrainResult.Success).data
        assertEquals(12, plan.steps.size)
        assertTrue(plan.steps.all { it.status == TaskStatus.COMPLETED })
        assertTrue(brain.orchestrator.blackboard.getTranscript().isNotEmpty())
        assertTrue(plan.verificationNote?.contains("inter-agent handoffs") == true)
    }

    @Test
    fun `com_dhanno_assistant bridge exposes full master brain without package rename`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = com.dhanno.assistant.DhannoAssistantBridge(context)
        val res = bridge.ask("status")
        assertTrue(res is BrainResult.Success)
        val factRes = bridge.rememberFact("bridge_check", "compatible")
        assertTrue(factRes is BrainResult.Success)
    }

    @Test
    fun `external web search maps image and video adapters report unconfigured honestly`() = runTest {
        val searchRes = brain.webSearchAdapter.search("latest AI news")
        assertTrue(searchRes is BrainResult.Failure && searchRes.code == BrainErrorCode.UNCONFIGURED_SERVICE)

        val mapsRes = brain.mapsAdapter.searchPlaces("Jaipur hospitals")
        assertTrue(mapsRes is BrainResult.Failure && mapsRes.code == BrainErrorCode.UNCONFIGURED_SERVICE)

        val imgRes = brain.imageApiAdapter.generate(com.example.dhanno.integrations.ImageGenRequest("sunset", "16:9", "2K"))
        assertTrue(imgRes is BrainResult.Failure && imgRes.code == BrainErrorCode.UNCONFIGURED_SERVICE)

        val vidRes = brain.videoApiAdapter.generate(com.example.dhanno.integrations.VideoGenRequest("ocean", "16:9"))
        assertTrue(vidRes is BrainResult.Failure && vidRes.code == BrainErrorCode.UNCONFIGURED_SERVICE)
    }

    @Test
    fun `future feature registry seeds all 9 statuses enforces safety locks and rejects secrets`() = runTest {
        brain.featureRegistry.seedDefaultsIfMissing()
        val all = brain.featureRegistry.getAll()
        assertTrue(all.size >= 25)
        val presentStatuses = all.map { it.status }.toSet()
        assertEquals(com.example.dhanno.expansion.FeatureStatus.entries.toSet(), presentStatuses)

        // Add Later toggle & version increment
        val queuedRes = brain.featureRegistry.markAddLater("feat_web_search", queued = true)
        assertTrue(queuedRes is BrainResult.Success)
        assertTrue((queuedRes as BrainResult.Success).data.addLaterQueued)
        assertEquals(2, queuedRes.data.configVersion)

        // Secret rejection in configure()
        val secretRes = brain.featureRegistry.configure("feat_web_search", "https://api.example.com", "key=AIzaSyDummyExampleToken1234567890123", 4)
        assertTrue(secretRes is BrainResult.Failure && secretRes.code == BrainErrorCode.INVALID_INPUT)

        val validConfig = brain.featureRegistry.configure("feat_web_search", "https://search.example.com", "Planned Q2 backend proxy", 5)
        assertTrue(validConfig is BrainResult.Success)
        assertEquals(5, (validConfig as BrainResult.Success).data.priority)

        // Safety lock on live broker trading
        val liveAdd = brain.featureRegistry.addNow("feat_live_broker_trading")
        assertTrue(liveAdd is BrainResult.Failure && liveAdd.code == BrainErrorCode.SAFETY_LOCKED)
        val liveToggle = brain.featureRegistry.toggleEnabled("feat_live_broker_trading", true)
        assertTrue(liveToggle is BrainResult.Failure && liveToggle.code == BrainErrorCode.SAFETY_LOCKED)

        // New APK required cannot be faked via addNow
        val apkAdd = brain.featureRegistry.addNow("feat_camerax_lens")
        assertTrue(apkAdd is BrainResult.Failure && apkAdd.code == BrainErrorCode.UNCONFIGURED_SERVICE)

        // Re-seeding must preserve user configuration
        brain.featureRegistry.seedDefaultsIfMissing()
        val reloaded = brain.featureRegistry.getAll().first { it.id == "feat_web_search" }
        assertEquals("https://search.example.com", reloaded.configEndpoint)
    }

    @Test
    fun `user and DHANNO proposals persist without duplicates and bridge exposes future features`() = runTest {
        brain.featureRegistry.seedDefaultsIfMissing()
        val userProp = brain.featureRegistry.proposeByUser(
            name = "Hindi Invoice OCR",
            description = "Scan paper invoices into BusinessEngine",
            category = com.example.dhanno.expansion.FeatureCategory.BUSINESS,
            status = com.example.dhanno.expansion.FeatureStatus.REQUIRES_NEW_APK_BUILD,
            requirements = "CAMERA + ML Kit OCR",
            dependencies = "BusinessEngine",
            priority = 4,
        )
        assertTrue(userProp is BrainResult.Success)
        assertEquals("USER", (userProp as BrainResult.Success).data.proposedBy)
        assertTrue(userProp.data.requiresNewApk)

        val firstSuggest = brain.featureRegistry.generateDhannoProposals()
        assertEquals(3, firstSuggest.size)
        val secondSuggest = brain.featureRegistry.generateDhannoProposals()
        assertEquals(0, secondSuggest.size)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = com.dhanno.assistant.DhannoAssistantBridge(context)
        bridge.brain.featureRegistry.seedDefaultsIfMissing()
        assertTrue(bridge.observeFutureFeatures().first().isNotEmpty())
    }

    @Test
    fun `future feature cloud sync merges newer remote version and pushes local changes`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val remoteStore = mutableMapOf<String, com.example.dhanno.expansion.FutureFeatureRecord>()
        val fakeCloud = object : com.example.dhanno.expansion.FutureFeatureCloudStore {
            override val status = com.example.dhanno.core.ServiceStatus.OPERATIONAL
            override suspend fun pushFeatures(items: List<com.example.dhanno.expansion.FutureFeatureRecord>): BrainResult<Int> {
                items.forEach { remoteStore[it.id] = it }
                return BrainResult.Success(items.size)
            }
            override suspend fun pullFeatures(): BrainResult<List<com.example.dhanno.expansion.FutureFeatureRecord>> =
                BrainResult.Success(remoteStore.values.toList())
        }
        val syncBrain = DhannoMasterBrain(database = db, appContext = context, featureCloudStore = fakeCloud)
        syncBrain.featureRegistry.seedDefaultsIfMissing()
        val firstSync = syncBrain.featureRegistry.syncWithCloud()
        assertTrue(firstSync is BrainResult.Success)
        assertTrue(remoteStore.containsKey("feat_web_search"))

        val remoteNewer = remoteStore.getValue("feat_web_search").copy(
            configEndpoint = "https://remote-upgrade.example.com",
            configVersion = 99,
            updatedAtMs = System.currentTimeMillis() + 10_000,
        )
        remoteStore["feat_web_search"] = remoteNewer
        val secondSync = syncBrain.featureRegistry.syncWithCloud()
        assertTrue(secondSync is BrainResult.Success)
        val localAfter = syncBrain.featureRegistry.getAll().first { it.id == "feat_web_search" }
        assertEquals("https://remote-upgrade.example.com", localAfter.configEndpoint)
        assertEquals(99, localAfter.configVersion)
        assertTrue(localAfter.syncedToCloud)
    }

    @Test
    fun `future feature test update rollback and safe remove lifecycle works`() = runTest {
        brain.featureRegistry.seedDefaultsIfMissing()

        // Test implemented feature passes; safety-locked fails as expected
        val implTest = brain.featureRegistry.testFeature("feat_room_memory")
        assertTrue(implTest is BrainResult.Success)
        val lockTest = brain.featureRegistry.testFeature("feat_live_broker_trading")
        assertTrue(lockTest is BrainResult.Failure && lockTest.code == BrainErrorCode.SAFETY_LOCKED)

        // Update bumps version & saves rollback snapshot; rollback restores version
        val updated = brain.featureRegistry.updateFeature("feat_web_search")
        assertTrue(updated is BrainResult.Success)
        val afterUpdate = (updated as BrainResult.Success).data
        assertEquals(2, afterUpdate.configVersion)
        assertTrue(brain.featureRegistry.hasRollbackSnapshot("feat_web_search"))

        val rolledBack = brain.featureRegistry.rollbackFeature("feat_web_search")
        assertTrue(rolledBack is BrainResult.Success)
        assertEquals(1, (rolledBack as BrainResult.Success).data.configVersion)

        // Core SYSTEM entry cannot be removed; USER proposal can be safely removed
        val denyCoreRemove = brain.featureRegistry.removeFeature("feat_room_memory")
        assertTrue(denyCoreRemove is BrainResult.Failure && denyCoreRemove.code == BrainErrorCode.FORBIDDEN)

        val prop = (brain.featureRegistry.proposeByUser("Custom Test Plugin", "Temp entry") as BrainResult.Success).data
        val removeOk = brain.featureRegistry.removeFeature(prop.id)
        assertTrue(removeOk is BrainResult.Success)
    }

    @Test
    fun `personality keeps real wife boundary plugin lock blocks broker and storyboard builds srt`() {
        val snap = brain.emotionEngine.analyze("नमस्ते धन्नो")
        val prompt = brain.emotionEngine.buildSystemInstruction(com.example.dhanno.core.LanguageCode.HINDI, snap)
        assertTrue(prompt.contains("धन कवर"))
        assertTrue(prompt.contains("separate real person"))

        val lockRes = brain.pluginRegistry.setEnabled("plugin.trading.broker_bridge", true)
        assertTrue(lockRes is BrainResult.Failure && lockRes.code == BrainErrorCode.SAFETY_LOCKED)

        val okPlugin = brain.pluginRegistry.setEnabled("plugin.api.web_search", true)
        assertTrue(okPlugin is BrainResult.Success && okPlugin.data.enabled)

        val board = brain.videoEngine.buildStoryboard("Daily Hindi Briefing", "9:16")
        assertEquals(3, board.scenes.size)
        assertTrue(board.srtSubtitles.contains("00:00:00,000 --> 00:00:04,000"))

        val phonePlan = brain.androidAssistantEngine.prepareCommand("call office now")
        assertTrue(phonePlan.requiresConfirmation)
    }

    @Test
    fun `autonomous modes support assistant advanced agent approval pause and resume`() = runTest {
        brain.orchestrator.setOperatingMode(com.example.dhanno.core.AutonomousMode.ASSISTANT)
        assertEquals(com.example.dhanno.core.AutonomousMode.ASSISTANT, brain.orchestrator.operatingMode.value)
        val assistantPlan = (brain.orchestrator.createAndRun("Summarize today's focus tasks") as BrainResult.Success).data
        assertEquals(com.example.dhanno.core.AutonomousMode.ASSISTANT, assistantPlan.operatingMode)
        assertEquals(TaskStatus.COMPLETED, assistantPlan.status)
        assertTrue(assistantPlan.whySummary.isNotBlank())
        assertTrue(assistantPlan.toolsUsed.isNotEmpty())
        assertTrue(assistantPlan.succeededCount >= 1)

        brain.orchestrator.setOperatingMode(com.example.dhanno.core.AutonomousMode.ADVANCED_AGENT)
        val advPlan = (brain.orchestrator.createAndRun("Check quarterly revenue growth") as BrainResult.Success).data
        assertEquals(com.example.dhanno.core.AutonomousMode.ADVANCED_AGENT, advPlan.operatingMode)
        assertEquals(TaskStatus.COMPLETED, advPlan.status)
        assertTrue(advPlan.steps.any { it.agent == com.example.dhanno.core.AgentRole.PLANNING })
        assertTrue(advPlan.steps.any { it.agent == com.example.dhanno.core.AgentRole.SECURITY })
        assertTrue(advPlan.steps.any { it.agent == com.example.dhanno.core.AgentRole.QUALITY_ASSURANCE })

        // Consequential / OTP goal MUST pause for owner approval and resume only after approveAndResumePlan()
        brain.orchestrator.setOperatingMode(com.example.dhanno.core.AutonomousMode.AUTONOMOUS)
        val pausedPlan = (brain.orchestrator.createAndRun("Send SMS with OTP verification") as BrainResult.Success).data
        assertEquals(TaskStatus.AWAITING_APPROVAL, pausedPlan.status)
        assertTrue(pausedPlan.whySummary.contains("OTP", ignoreCase = true))

        val resumedPlan = (brain.orchestrator.approveAndResumePlan(pausedPlan.id) as BrainResult.Success).data
        assertEquals(TaskStatus.COMPLETED, resumedPlan.status)
        assertEquals(resumedPlan.steps.size, resumedPlan.succeededCount)
        assertEquals(0, resumedPlan.failedCount)
    }

    @Test
    fun `security engine redacts otp pin cvv detects auth cues and tracks permission history`() {
        val raw = "otp=482910 pin: 1234 cvv=999 passcode=secret99 api_key=AIzaSyDummyExampleToken1234567890123"
        val clean = brain.securityEngine.redactSecrets(raw)
        assertFalse(clean.contains("482910"))
        assertFalse(clean.contains("1234"))
        assertFalse(clean.contains("999"))
        assertFalse(clean.contains("secret99"))
        assertFalse(clean.contains("AIzaSy"))
        assertTrue(brain.securityEngine.containsSensitiveAuthCredential("Please enter my ATM PIN and OTP"))
        assertFalse(brain.securityEngine.containsSensitiveAuthCredential("Remind me to drink water at 5pm"))

        assertTrue(brain.securityEngine.setConsent("proactive_suggestions", false) is BrainResult.Success)
        assertTrue(brain.securityEngine.setConsent("proactive_suggestions", true) is BrainResult.Success)
        val history = brain.securityEngine.permissionHistory.value
        assertTrue(history.contains("REVOKED: proactive_suggestions"))
        assertTrue(history.contains("GRANTED: proactive_suggestions"))
    }

    @Test
    fun `memory engine respects disable toggle blocks otp secrets edits and round trips backup json`() = runTest {
        // Blocking OTP/PIN/CVV/password saves
        val otpSave = brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "bank_otp", "My OTP is 123456")
        assertTrue(otpSave is BrainResult.Failure && otpSave.code == BrainErrorCode.INVALID_INPUT)
        val pinSave = brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "card_note", "ATM PIN 7890")
        assertTrue(pinSave is BrainResult.Failure && pinSave.code == BrainErrorCode.INVALID_INPUT)

        // Disable toggle rejects new saves
        brain.memoryEngine.setMemoryEnabled(false)
        assertFalse(brain.memoryEngine.memoryEnabled.value)
        val blocked = brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "goal", "Learn Kotlin")
        assertTrue(blocked is BrainResult.Failure && blocked.code == BrainErrorCode.CONSENT_REQUIRED)

        // Re-enable, save, edit, export, purge, restore
        brain.memoryEngine.setMemoryEnabled(true)
        val saved = (brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "goal", "Learn Kotlin") as BrainResult.Success).data
        val edited = (brain.memoryEngine.correctMemory(saved.id, "Master Kotlin & Compose") as BrainResult.Success).data
        assertEquals("Master Kotlin & Compose", edited.content)

        val backupJson = brain.memoryEngine.exportBackupJson(includePrivate = false)
        assertTrue(backupJson.contains("Master Kotlin & Compose"))

        brain.memoryEngine.purgeAllMemories()
        assertTrue(brain.memoryEngine.allMemories.first().isEmpty())

        val restored = brain.memoryEngine.restoreFromBackupJson(backupJson)
        assertTrue(restored is BrainResult.Success && restored.data == 1)
        assertEquals("Master Kotlin & Compose", brain.memoryEngine.search("Kotlin").first().content)
    }
}
