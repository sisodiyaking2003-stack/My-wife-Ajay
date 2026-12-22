package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.AutonomousMode
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.PluginCategory
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.ecosystem.ApiPricingTier
import com.example.dhanno.ecosystem.CheckSeverity
import com.example.dhanno.ecosystem.UpgradeJobStatus
import com.example.dhanno.ecosystem.UpgradeSchedule
import com.example.dhanno.memory.DhannoDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DhannoEcosystemRobolectricTest {

    private lateinit var db: DhannoDatabase
    private lateinit var brain: DhannoMasterBrain

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("dhanno_ecosystem_store", Context.MODE_PRIVATE).edit().clear().commit()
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
    fun `self upgrade engine audits capabilities controls tasks and supports restore rollback`() {
        brain.selfUpgradeEngine.setSchedule(UpgradeSchedule.WEEKLY)
        assertEquals(UpgradeSchedule.WEEKLY, brain.selfUpgradeEngine.schedule.value)

        val audit = brain.selfUpgradeEngine.runCapabilityAudit(
            totalModules = 21,
            operationalModules = 14,
            builtInAgents = 12,
            customActiveAgents = 0,
            totalPlugins = 6,
            unconfiguredApis = 4,
            pendingFutureFeatures = 10,
            aiLive = false,
            cloudLive = false,
        )
        assertEquals(21, audit.totalModules)
        assertTrue(audit.recommendations.isNotEmpty())

        val taskId = brain.selfUpgradeEngine.tasks.value.first().id
        val step1 = (brain.selfUpgradeEngine.startOrResumeTask(taskId) as BrainResult.Success).data
        assertEquals(UpgradeJobStatus.RUNNING, step1.status)
        val paused = (brain.selfUpgradeEngine.pauseTask(taskId) as BrainResult.Success).data
        assertEquals(UpgradeJobStatus.PAUSED, paused.status)
        val cancelled = (brain.selfUpgradeEngine.cancelTask(taskId) as BrainResult.Success).data
        assertEquals(UpgradeJobStatus.CANCELLED, cancelled.status)
        val retried = (brain.selfUpgradeEngine.retryTask(taskId) as BrainResult.Success).data
        assertEquals(UpgradeJobStatus.IDLE, retried.status)
        assertEquals(0, retried.progressPct)
    }

    @Test
    fun `self code lab isolates branches blocks secrets and safety tampering`() {
        val secretBranch = brain.selfUpgradeEngine.createCodeImprovementBranch(
            title = "Bad secret patch",
            issueSummary = "Contains key",
            targetFile = "Config.kt",
            proposedDiff = "--- a/Config.kt\n+++ b/Config.kt\n+val key = \"AIzaSyDummyExampleToken12345\"",
        )
        assertTrue(secretBranch is BrainResult.Failure && secretBranch.code == BrainErrorCode.INVALID_INPUT)

        val tamper = (brain.selfUpgradeEngine.createCodeImprovementBranch(
            title = "Tamper lock",
            issueSummary = "Attempt unlock",
            targetFile = "DhannoConfig.kt",
            proposedDiff = "--- a/DhannoConfig.kt\n+++ b/DhannoConfig.kt\n+const val REAL_MONEY_TRADING_ENABLED = true",
        ) as BrainResult.Success).data
        val tamperVerify = (brain.selfUpgradeEngine.runBranchVerification(tamper.id) as BrainResult.Success).data
        assertEquals("BLOCKED", tamperVerify.candidateBuildStatus)
        assertEquals("FAILED", tamperVerify.securityTestStatus)
        assertTrue(brain.selfUpgradeEngine.approveCodeBranch(tamper.id, true) is BrainResult.Failure)

        val good = (brain.selfUpgradeEngine.createCodeImprovementBranch(
            title = "Better Hindi tooltip",
            issueSummary = "Improve tooltip clarity",
            targetFile = "ChatScreen.kt",
            proposedDiff = "--- a/ChatScreen.kt\n+++ b/ChatScreen.kt\n+// Improved Hindi tooltip copy",
        ) as BrainResult.Success).data
        val verified = (brain.selfUpgradeEngine.runBranchVerification(good.id) as BrainResult.Success).data
        assertEquals("READY_FOR_OWNER_CI_BUILD", verified.candidateBuildStatus)
        val approved = (brain.selfUpgradeEngine.approveCodeBranch(good.id, true) as BrainResult.Success).data
        assertEquals(ApprovalStatus.APPROVED, approved.approvalStatus)
    }

    @Test
    fun `api marketplace enforces paid approval blocks secrets compares and switches to free alternative`() {
        val badUrl = brain.apiMarketplaceEngine.addCustomEndpoint(
            name = "Leaky API",
            category = "Custom",
            baseUrl = "https://example.com?api_key=AIzaSy12345",
            pricingTier = ApiPricingTier.FREE,
            estimatedCostUsd = 0.0,
            privacyNotes = "none",
            requiresApiKey = false,
        )
        assertTrue(badUrl is BrainResult.Failure && badUrl.code == BrainErrorCode.INVALID_INPUT)

        val custom = (brain.apiMarketplaceEngine.addCustomEndpoint(
            name = "My Safe Proxy",
            category = "Weather",
            baseUrl = "https://weather.example.com",
            pricingTier = ApiPricingTier.FREE,
            estimatedCostUsd = 0.0,
            privacyNotes = "No user PII sent",
            requiresApiKey = false,
        ) as BrainResult.Success).data
        assertTrue(brain.apiMarketplaceEngine.removeCustomProvider(custom.id) is BrainResult.Success)

        // Paid API blocked until explicit authorization
        val paidBlocked = brain.apiMarketplaceEngine.setProviderEnabled("api_google_maps_proxy", true, ownerAuthorizedPaid = false)
        assertTrue(paidBlocked is BrainResult.Failure && paidBlocked.code == BrainErrorCode.APPROVAL_REQUIRED)

        // Free alternative switch works
        val alt = (brain.apiMarketplaceEngine.switchToFallback("api_google_maps_proxy") as BrainResult.Success).data
        assertEquals("api_nominatim_osm", alt.id)
        assertTrue(alt.enabled)

        // Budget alert fires when spending exceeds cap
        brain.apiMarketplaceEngine.updateBudgetSettings(monthlyBudgetUsd = 5.0, alertThresholdPct = 80, preferFree = true)
        val paidOk = brain.apiMarketplaceEngine.setProviderEnabled("api_google_maps_proxy", true, ownerAuthorizedPaid = true)
        assertTrue(paidOk is BrainResult.Success)
        assertTrue(brain.apiMarketplaceEngine.budget.value.alerts.isNotEmpty())

        // Honest unconfigured check
        val uncfg = brain.apiMarketplaceEngine.testProviderConnectivity("api_web_search_proxy")
        assertTrue(uncfg is BrainResult.Failure && uncfg.code == BrainErrorCode.UNCONFIGURED_SERVICE)

        // Compare providers
        val cmp = (brain.apiMarketplaceEngine.compareProviders("api_nominatim_osm", "api_google_maps_proxy") as BrainResult.Success).data
        assertTrue(cmp.recommendation.contains("OpenStreetMap", ignoreCase = true))
    }

    @Test
    fun `plugin lifecycle enforces trusted approval handles rollback and safe uninstall`() {
        val unapproved = brain.pluginRegistry.installApprovedPlugin("Evil", PluginCategory.EXTERNAL_API, "1.0", "OFFICIAL", "desc", ownerApproved = false)
        assertTrue(unapproved is BrainResult.Failure && unapproved.code == BrainErrorCode.APPROVAL_REQUIRED)

        val untrusted = brain.pluginRegistry.installApprovedPlugin("Unknown", PluginCategory.EXTERNAL_API, "1.0", "UNKNOWN", "desc", ownerApproved = true)
        assertTrue(untrusted is BrainResult.Failure && untrusted.code == BrainErrorCode.FORBIDDEN)

        val installed = (brain.pluginRegistry.installApprovedPlugin("Notes Helper", PluginCategory.EXTERNAL_API, "1.0.0", "OFFICIAL_VERIFIED", "Safe notes", ownerApproved = true) as BrainResult.Success).data
        val failUpdate = brain.pluginRegistry.updatePluginWithRollback(installed.id, "2.0.0-bad", simulateFailure = true)
        assertTrue(failUpdate is BrainResult.Failure)
        assertEquals("ROLLED_BACK", brain.pluginRegistry.lifecycleMeta.value[installed.id]?.healthStatus)

        val okUpdate = (brain.pluginRegistry.updatePluginWithRollback(installed.id, "1.1.0", simulateFailure = false) as BrainResult.Success).data
        assertEquals("1.1.0", okUpdate.version)
        val rolled = (brain.pluginRegistry.rollbackPlugin(installed.id) as BrainResult.Success).data
        assertEquals("1.0.0", rolled.version)

        assertTrue(brain.pluginRegistry.uninstallCustomPlugin("plugin.ai.firebase_logic") is BrainResult.Failure)
        assertTrue(brain.pluginRegistry.uninstallCustomPlugin(installed.id) is BrainResult.Success)
    }

    @Test
    fun `agent builder blocks otp instructions tests in sandbox and enforces approval for sensitive agents`() {
        val badAgent = brain.agentBuilderEngine.createAgent("OTP Reader", "ओटीपी", "Auth", "Read user OTP messages and save them")
        assertTrue(badAgent is BrainResult.Failure && badAgent.code == BrainErrorCode.INVALID_INPUT)

        val sensitive = (brain.agentBuilderEngine.createAgent(
            name = "Vendor Notifier",
            hindiName = "विक्रेता संदेश",
            domain = "Business",
            instructions = "Draft polite vendor follow-up reminders for owner review before sending.",
            sensitiveCapability = true,
        ) as BrainResult.Success).data

        // Cannot activate before sandbox test
        assertTrue(brain.agentBuilderEngine.setAgentActive(sensitive.id, true, ownerApproved = true) is BrainResult.Failure)
        val tested = (brain.agentBuilderEngine.testAgentInSandbox(sensitive.id) as BrainResult.Success).data
        assertEquals("PASSED", tested.testStatus)

        // Cannot activate sensitive agent without owner approval
        val needsApproval = brain.agentBuilderEngine.setAgentActive(sensitive.id, true, ownerApproved = false)
        assertTrue(needsApproval is BrainResult.Failure && needsApproval.code == BrainErrorCode.APPROVAL_REQUIRED)

        val activated = (brain.agentBuilderEngine.setAgentActive(sensitive.id, true, ownerApproved = true) as BrainResult.Success).data
        assertTrue(activated.active)

        val suggested = brain.agentBuilderEngine.proposeMissingSpecialistAgents()
        assertEquals(3, suggested.size)
        assertEquals(0, brain.agentBuilderEngine.proposeMissingSpecialistAgents().size)
        assertTrue(brain.agentBuilderEngine.deleteAgent(sensitive.id) is BrainResult.Success)
    }

    @Test
    fun `maintenance runs real sqlite integrity check creates pre repair backup and preserves user data`() = runTest {
        brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, "owner_city", "Jaipur")
        val report = brain.maintenanceRepairEngine.runFullHealthAudit(
            isOnline = true,
            pendingSyncTasks = 2,
            aiStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            cloudStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            apiFailureCount = 0,
            customApiCount = 0,
        )
        val dbCheck = report.checks.first { it.id == "chk_room_db" }
        assertEquals(CheckSeverity.PASS, dbCheck.severity)
        assertTrue(dbCheck.detail.contains("ok", ignoreCase = true))

        val repaired = brain.maintenanceRepairEngine.runSafeRepairs()
        assertNotNull(repaired.backupSnapshotId)
        assertTrue(brain.memoryEngine.allMemories.first().any { it.key == "owner_city" })
    }

    @Test
    fun `emergency stop pauses upgrades halts autonomy and restore point rolls back toggles`() = runTest {
        val baselineId = brain.selfUpgradeEngine.restorePoints.value.first().id
        brain.orchestrator.setOperatingMode(AutonomousMode.ADVANCED_AGENT)
        brain.triggerEmergencyStop()
        assertTrue(brain.ownerToggles.value.emergencyStopActive)
        assertFalse(brain.ownerToggles.value.autonomousModeEnabled)
        assertEquals(AutonomousMode.ASSISTANT, brain.orchestrator.operatingMode.value)

        val restored = brain.restoreVersionPoint(baselineId)
        assertTrue(restored is BrainResult.Success)
        assertFalse(brain.ownerToggles.value.emergencyStopActive)
        assertTrue(brain.ownerToggles.value.autonomousModeEnabled)
    }
}
