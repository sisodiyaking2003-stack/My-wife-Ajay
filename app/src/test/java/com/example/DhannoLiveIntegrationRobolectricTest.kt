package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.memory.DhannoDatabase
import com.example.dhanno.operator.OperatorStepStatus
import com.example.dhanno.operator.PersistentCheckpointStore
import com.example.dhanno.operator.SoftwareProjectType
import com.example.dhanno.operator.UniversalOperatorEngine
import com.example.dhanno.services.DhannoAccessibilityService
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
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DhannoLiveIntegrationRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: DhannoDatabase
    private lateinit var brain: DhannoMasterBrain

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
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
    fun `oauth manager prepares pkce s256 challenge and keeps unconfigured gmail honest`() {
        val gmail = brain.oauthManager.connectors.value.first { it.id == "oauth_gmail" }
        assertFalse(gmail.connected)
        assertEquals(ServiceStatus.UNCONFIGURED_EXTERNAL, gmail.status)

        val pkce = brain.oauthManager.preparePkceChallenge("oauth_gmail")
        assertTrue(pkce is BrainResult.Success)
        val challenge = (pkce as BrainResult.Success).data
        assertTrue(challenge.stateToken.length >= 16)
        assertTrue(challenge.codeChallengeS256.length >= 32)
        assertTrue(challenge.scopes.any { it.contains("gmail.readonly") })

        val missing = brain.oauthManager.preparePkceChallenge("oauth_unknown")
        assertTrue(missing is BrainResult.Failure && missing.code == BrainErrorCode.NOT_FOUND)
    }

    @Test
    fun `persistent checkpoint store survives instance restart and excludes private data in sync summary`() {
        val plan = (brain.universalOperatorEngine.planAndRunGoal("Create a website for my business") as BrainResult.Success).data
        val reloadedStore = PersistentCheckpointStore(context)
        val loaded = reloadedStore.loadCheckpoints()
        assertTrue(loaded.any { it.id == plan.id && it.goal == plan.goal })

        val restoredEngine = UniversalOperatorEngine(brain.securityEngine, reloadedStore)
        assertTrue(restoredEngine.tasks.value.any { it.id == plan.id })

        val summaryLocal = reloadedStore.buildCrossDeviceSyncSummary(
            nonPrivateMemoryCount = 4,
            blueprintCount = 2,
            checkpointCount = loaded.size,
            cloudSignedIn = false,
        )
        assertTrue(summaryLocal.contains("LOCAL_ONLY"))
        assertTrue(summaryLocal.contains("strictly excluded"))

        val offlineResume = restoredEngine.resumePendingCheckpoints(isOnline = false)
        assertTrue(offlineResume is BrainResult.Failure && offlineResume.code == BrainErrorCode.OFFLINE)

        val onlineResume = restoredEngine.resumePendingCheckpoints(isOnline = true)
        assertTrue(onlineResume is BrainResult.Success)
        val stillAwaitingApproval = restoredEngine.tasks.value.first { it.id == plan.id }
        assertEquals(OperatorStepStatus.AWAITING_APPROVAL, stillAwaitingApproval.overallStatus)
    }

    @Test
    fun `software factory writes real multi file projects to disk and passes secret scan`() {
        val tempRoot: File = Files.createTempDirectory("dhanno_factory_test").toFile()
        try {
            val webRes = brain.softwareFactoryEngine.generateAndVerifyProjectFiles(
                tempRoot,
                "Ajay Test Site",
                SoftwareProjectType.BUSINESS_WEBSITE,
            )
            assertTrue(webRes is BrainResult.Success)
            val webReport = (webRes as BrainResult.Success).data
            assertEquals(6, webReport.fileCount)
            assertTrue(webReport.totalBytes > 100)
            assertTrue(webReport.secretScanPassed)
            assertTrue(File(webReport.outputDirectory, "index.html").exists())
            assertTrue(File(webReport.outputDirectory, "tests/smoke.test.js").exists())

            val apiRes = brain.softwareFactoryEngine.generateAndVerifyProjectFiles(
                tempRoot,
                "Billing API",
                SoftwareProjectType.BACKEND_API,
            )
            assertTrue(apiRes is BrainResult.Success)
            val apiReport = (apiRes as BrainResult.Success).data
            assertTrue(apiReport.secretScanPassed)
            assertTrue(File(apiReport.outputDirectory, "src/server.js").exists())
            assertTrue(File(apiReport.outputDirectory, ".env.example").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `live web research client rejects insecure http probe urls safely`() = runTest {
        val insecure = brain.liveResearchClient.probeHttpsEndpoint("http://example.com")
        assertTrue(insecure is BrainResult.Failure && insecure.code == BrainErrorCode.INVALID_INPUT)

        val emptySearch = brain.liveResearchClient.searchWikipedia("   ", hindiFirst = true)
        assertTrue(emptySearch is BrainResult.Failure && emptySearch.code == BrainErrorCode.INVALID_INPUT)
    }

    @Test
    fun `accessibility service defaults off and binds master brain screen engine`() {
        assertFalse(DhannoAccessibilityService.isEnabledInSettings(context))
        assertNotNull(DhannoAccessibilityService.activeEngine)
        assertEquals(brain.screenUnderstandingEngine, DhannoAccessibilityService.activeEngine)
    }
}
