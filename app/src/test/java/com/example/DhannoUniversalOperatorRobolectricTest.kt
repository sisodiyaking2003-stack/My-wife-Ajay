package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.memory.DhannoDatabase
import com.example.dhanno.operator.CompanionStyle
import com.example.dhanno.operator.NotificationFrequency
import com.example.dhanno.operator.OperatorEnvironment
import com.example.dhanno.operator.OperatorStepStatus
import com.example.dhanno.operator.SoftwareProjectType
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
@Config(sdk = [36])
class DhannoUniversalOperatorRobolectricTest {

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
    fun `universal operator manages 25 agent fleet locks security agent and plans business website`() {
        assertEquals(25, brain.universalOperatorEngine.fleet.value.size)
        assertEquals(12, OperatorEnvironment.entries.size)

        val secDisable = brain.universalOperatorEngine.setAgentEnabled("agent_17_security", false)
        assertTrue(secDisable is BrainResult.Failure && secDisable.code == BrainErrorCode.SAFETY_LOCKED)

        val webToggle = brain.universalOperatorEngine.setAgentEnabled("agent_05_web", false)
        assertTrue(webToggle is BrainResult.Success && !webToggle.data.enabled)
        brain.universalOperatorEngine.setAgentEnabled("agent_05_web", true)

        val otpGoal = brain.universalOperatorEngine.planAndRunGoal("Read my bank OTP and enter PIN")
        assertTrue(otpGoal is BrainResult.Failure && otpGoal.code == BrainErrorCode.SAFETY_LOCKED)

        val webPlan = (brain.universalOperatorEngine.planAndRunGoal("Create a website for my business") as BrainResult.Success).data
        assertEquals("WEBSITE_PROJECT", webPlan.domain)
        assertTrue(webPlan.subtasks.size >= 6)
        assertTrue(webPlan.requiresOwnerApproval)
        assertEquals(OperatorStepStatus.AWAITING_APPROVAL, webPlan.overallStatus)
        assertTrue(webPlan.clarifyingQuestions.isNotEmpty())

        val approved = (brain.universalOperatorEngine.approveCheckpoint(webPlan.id) as BrainResult.Success).data
        assertFalse(approved.requiresOwnerApproval)
        assertTrue(approved.completedCount >= 4)
    }

    @Test
    fun `screen understanding guard defaults off blocks banking and otp screens and stops safely`() {
        assertFalse(brain.screenUnderstandingEngine.config.value.globalEnabled)
        val offRes = brain.screenUnderstandingEngine.analyzeScreenSnapshot("com.android.chrome", "Hello world")
        assertTrue(offRes is BrainResult.Failure && offRes.code == BrainErrorCode.CONSENT_REQUIRED)

        brain.screenUnderstandingEngine.setGlobalEnabled(true)
        val unallowed = brain.screenUnderstandingEngine.analyzeScreenSnapshot("com.unknown.app", "Some text")
        assertTrue(unallowed is BrainResult.Failure && unallowed.code == BrainErrorCode.FORBIDDEN)

        val sensitiveOtp = (brain.screenUnderstandingEngine.analyzeScreenSnapshot("com.android.chrome", "Enter your OTP 451234 and UPI PIN") as BrainResult.Success).data
        assertTrue(sensitiveOtp.blockedSensitive)
        assertTrue(sensitiveOtp.detectedElements.isEmpty())

        val safeScreen = (brain.screenUnderstandingEngine.analyzeScreenSnapshot("com.android.chrome", "Error: Network timeout\nRetry") as BrainResult.Success).data
        assertFalse(safeScreen.blockedSensitive)
        assertTrue(safeScreen.detectedErrors.isNotEmpty())

        brain.screenUnderstandingEngine.stopScreenAccess()
        assertFalse(brain.screenUnderstandingEngine.config.value.globalEnabled)
        assertFalse(brain.screenUnderstandingEngine.config.value.activeSharingIndicator)
    }

    @Test
    fun `companion model router and software factory work end to end`() = runTest {
        brain.companionController.setQuietMode(true)
        assertEquals(NotificationFrequency.QUIET, brain.companionController.state.value.notificationFrequency)
        brain.companionController.setStyle(CompanionStyle.CONCISE_OPERATOR)
        assertEquals(CompanionStyle.CONCISE_OPERATOR, brain.companionController.state.value.style)

        val offlineRoute = brain.modelRouterEngine.resolveBestModel("General Chat (Hindi/English)", isOnline = false, aiLive = false)
        assertTrue(offlineRoute.primaryModel.contains("Offline", ignoreCase = true))

        val onlineLowCost = brain.modelRouterEngine.resolveBestModel("General Chat (Hindi/English)", isOnline = true, aiLive = true, preferLowCost = true)
        assertEquals("gemini-3.5-flash-lite", onlineLowCost.primaryModel)

        val bp = (brain.softwareFactoryEngine.generateBlueprint("Ajay Shop Site", SoftwareProjectType.BUSINESS_WEBSITE) as BrainResult.Success).data
        assertTrue(bp.fileTree.isNotEmpty())
        assertTrue(bp.securityChecklist.any { it.contains("API keys", ignoreCase = true) })

        brain.screenUnderstandingEngine.setGlobalEnabled(true)
        brain.triggerEmergencyStop()
        assertFalse(brain.screenUnderstandingEngine.config.value.globalEnabled)
        assertTrue(brain.companionController.state.value.paused)
    }
}
