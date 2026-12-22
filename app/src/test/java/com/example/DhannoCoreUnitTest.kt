package com.example

import com.example.dhanno.ai.IntelligenceEngine
import com.example.dhanno.ai.AiChatRequest
import com.example.dhanno.ai.PlaceholderAiRepository
import com.example.dhanno.api.ChatRequestDto
import com.example.dhanno.api.ChatResponseDto
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.EmotionType
import com.example.dhanno.core.LanguageCode
import com.example.dhanno.core.LogLevel
import com.example.dhanno.emotion.EmotionEngine
import com.example.dhanno.engines.DocumentEngine
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.engines.VideoEngine
import com.example.dhanno.plugins.PluginRegistry
import com.example.dhanno.plugins.createDefaultExtensionPlugins
import com.example.dhanno.selfimprovement.SelfImprovementEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DhannoCoreUnitTest {

    @Test
    fun `emotion engine detects Hindi affection and risky polite disagreement`() {
        val engine = EmotionEngine()
        val affection = engine.analyze("धन कवर और परिवार से मुझे बहुत प्यार है")
        assertEquals(EmotionType.AFFECTION, affection.detected)
        assertTrue(affection.valence > 0.2f)

        val risky = engine.analyze("बिना स्टॉप लॉस के all in कर दूँ, guaranteed profit होगा!")
        assertTrue(risky.politeDisagreementNeeded)
        val prompt = engine.buildSystemInstruction(LanguageCode.HINDI, risky)
        assertTrue(prompt.contains("धन कवर"))
        assertTrue(prompt.contains("disagree"))
    }

    @Test
    fun `intelligence engine detects languages and incomplete instructions`() {
        val intel = IntelligenceEngine()
        assertEquals(LanguageCode.HINDI, intel.detectLanguage("नमस्ते धन्नो आज का प्लान बनाओ"))
        assertEquals(LanguageCode.HINGLISH, intel.detectLanguage("mera aaj ka business plan batao ji"))
        assertEquals(LanguageCode.ENGLISH, intel.detectLanguage("Analyze my quarterly revenue report"))

        val vague = intel.analyzeIntent("fix it")
        assertTrue(vague.isIncomplete)
        assertTrue(vague.essentialQuestions.isNotEmpty())
    }

    @Test
    fun `intelligence engine verification catches unsafe live trade text`() {
        val intel = IntelligenceEngine()
        val (refined, issues) = intel.verifyAndRefine("Real money order placed on broker.", listOf("Check safety"))
        assertTrue(refined.contains("रियल-मनी ट्रेडिंग लॉक है"))
        assertTrue(issues.any { it.contains("Safety violation") })
    }

    @Test
    fun `unconfigured AI provider returns an explicit failure instead of generated placeholder text`() = runTest {
        val result = PlaceholderAiRepository().chat(AiChatRequest(prompt = "नमस्ते"))
        assertTrue(result is BrainResult.Failure)
        assertEquals(BrainErrorCode.UNCONFIGURED_SERVICE, (result as BrainResult.Failure).code)
    }

    @Test
    fun `document engine parses csv and searches indexed docs`() {
        val docs = DocumentEngine()
        val table = docs.parseCsv("symbol,qty,price\nTCS,5,3900\nINFY,10,1600")
        assertEquals(listOf("symbol", "qty", "price"), table.headers)
        assertEquals(2, table.rows.size)

        docs.indexDocument("policy_1", "Real money trading remains locked by Ajay Sisodiya")
        assertEquals(1, docs.searchIndexed("locked").size)
    }

    @Test
    fun `video engine generates valid SRT timestamps`() {
        val video = VideoEngine(PlaceholderAiRepository())
        val board = video.buildStoryboard("Hindi AI Basics", "16:9")
        assertEquals(3, board.scenes.size)
        assertTrue(board.srtSubtitles.contains("00:00:00,000 --> 00:00:04,000"))
    }

    @Test
    fun `self improvement enforces owner approval and supports rollback`() {
        BrainLogger.clearForTests()
        BrainLogger.log(LogLevel.ERROR, "TestModule", "Simulated runtime failure")
        val self = SelfImprovementEngine()
        val proposals = self.analyzeErrorsAndGenerateProposals()
        assertTrue(proposals.isNotEmpty())
        val first = proposals.first()

        val blocked = self.approveProposal(first.id, ownerConfirmed = false)
        assertTrue(blocked is BrainResult.Failure && blocked.code == BrainErrorCode.APPROVAL_REQUIRED)

        val checked = self.runAutomatedCheck(first.id)
        assertTrue(checked is BrainResult.Success && checked.data.testStatus == "PASSED")

        val approved = self.approveProposal(first.id, ownerConfirmed = true)
        assertTrue(approved is BrainResult.Success)
        assertTrue(self.snapshots.value.size >= 2)

        val rolled = self.rollbackTo("2.0.0")
        assertTrue(rolled is BrainResult.Success)
        assertEquals(1, self.snapshots.value.size)
    }

    @Test
    fun `plugin registry reports unconfigured slots honestly`() = runTest {
        val registry = PluginRegistry()
        createDefaultExtensionPlugins().forEach { registry.register(it) }
        assertTrue(registry.descriptors.value.size >= 6)
        val res = registry.invoke("plugin.ai.firebase_logic", "chat", emptyMap())
        assertTrue(res is BrainResult.Failure)
    }

    @Test
    fun `cloud sync adapter resolves version conflicts deterministically`() {
        val adapter = UnconfiguredFirebaseCloudSyncAdapter()
        val res = adapter.resolveConflict(localVersion = 3, localUpdatedMs = 100, remoteVersion = 2, remoteUpdatedMs = 200, recordId = "m1")
        assertEquals(3, res.winningVersion)
        assertEquals("LOCAL_HIGHER_VERSION", res.strategy)

        val resLww = adapter.resolveConflict(localVersion = 2, localUpdatedMs = 100, remoteVersion = 2, remoteUpdatedMs = 500, recordId = "m2")
        assertEquals("LAST_WRITE_WINS_REMOTE", resLww.strategy)
    }

    @Test
    fun `moshi serializes API contract DTOs cleanly`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val reqAdapter = moshi.adapter(ChatRequestDto::class.java)
        val respAdapter = moshi.adapter(ChatResponseDto::class.java)

        val reqJson = reqAdapter.toJson(ChatRequestDto(message = "नमस्ते", language = "hi-IN"))
        val decodedReq = reqAdapter.fromJson(reqJson)
        assertNotNull(decodedReq)
        assertEquals("नमस्ते", decodedReq?.message)

        val respJson = """{"reply":"ok","language":"hi-IN","emotion":"NEUTRAL","modelUsed":"m1","isPlaceholder":true,"verificationNotes":[],"latencyMs":12}"""
        val decodedResp = respAdapter.fromJson(respJson)
        assertNotNull(decodedResp)
        assertTrue(decodedResp!!.isPlaceholder)
        assertFalse(decodedResp.reply.isBlank())
    }
}
