package com.example.dhanno.ai

import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.LanguageCode
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Single AI boundary interface for all DHANNO AI cloud intelligence capabilities.
 *
 * Notice: Because Firebase setup was declined for this project, the active implementation is
 * [PlaceholderAiRepository]. To connect live Gemini models in Android AI Studio without API keys,
 * enable Firebase and swap in a FirebaseAiLogicRepository implementation of this interface.
 */
interface AiRepository {
    val providerName: String
    val status: ServiceStatus
    val requiresFirebaseNotice: String

    suspend fun chat(request: AiChatRequest): BrainResult<AiResponse>
    fun chatStream(request: AiChatRequest): Flow<AiStreamChunk>
    suspend fun deepReason(prompt: String, contextSummary: String, language: LanguageCode): BrainResult<AiResponse>
    suspend fun generateStructuredJson(prompt: String, schemaDescription: String): BrainResult<AiResponse>
    suspend fun searchGrounded(query: String, language: LanguageCode): BrainResult<AiGroundedResponse>
    suspend fun mapsGrounded(query: String, latitude: Double?, longitude: Double?): BrainResult<AiGroundedResponse>
    suspend fun analyzeImage(prompt: String, mimeType: String, byteSize: Int): BrainResult<AiResponse>
    suspend fun generateImage(prompt: String, aspectRatio: String, resolution: String): BrainResult<AiMediaResponse>
    suspend fun analyzeVideo(prompt: String, mimeType: String, durationSeconds: Int): BrainResult<AiResponse>
    suspend fun generateVideo(prompt: String, aspectRatio: String, fromImage: Boolean): BrainResult<AiMediaResponse>
    suspend fun generateMusic(prompt: String, durationSeconds: Int): BrainResult<AiMediaResponse>
    suspend fun transcribeAudio(mimeType: String, durationSeconds: Int, liveMode: Boolean): BrainResult<AiResponse>
    suspend fun synthesizeSpeech(text: String, voiceName: String, fast: Boolean): BrainResult<AiMediaResponse>
}

data class AiChatTurn(
    val role: String, // "user" | "model" | "system"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class AiChatRequest(
    val prompt: String,
    val history: List<AiChatTurn> = emptyList(),
    val systemInstruction: String = "",
    val language: LanguageCode = LanguageCode.HINDI,
    val emotionSnapshot: EmotionSnapshot? = null,
    val modelTier: ModelTier = ModelTier.GENERAL,
    val memoryContext: String = "",
)

enum class ModelTier(val targetModelId: String, val purpose: String) {
    DEEP_REASONING(DhannoConfig.MODEL_DEEP_REASONING, "High-thinking multi-step reasoning"),
    COMPLEX_INTERACTIVE(DhannoConfig.MODEL_COMPLEX_INTERACTIVE, "Multimodal & complex agents"),
    GENERAL(DhannoConfig.MODEL_GENERAL, "General Hindi/English dialogue & grounding"),
    FAST_LITE(DhannoConfig.MODEL_FAST_LITE, "Low-latency commands & classification"),
}

data class AiResponse(
    val text: String,
    val modelUsed: String,
    val isPlaceholder: Boolean,
    val notice: String? = null,
    val reasoningTrace: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val estimatedTokens: Int = 0,
)

data class AiStreamChunk(
    val delta: String,
    val isFinal: Boolean = false,
    val isPlaceholder: Boolean = true,
    val modelUsed: String = DhannoConfig.MODEL_GENERAL,
)

data class AiCitation(
    val title: String,
    val url: String,
    val snippet: String,
)

data class AiGroundedResponse(
    val text: String,
    val citations: List<AiCitation>,
    val modelUsed: String,
    val isPlaceholder: Boolean,
    val notice: String? = null,
)

data class AiMediaResponse(
    val description: String,
    val mimeType: String,
    val aspectRatio: String? = null,
    val resolution: String? = null,
    val modelUsed: String,
    val isPlaceholder: Boolean,
    val notice: String,
)

/**
 * Honest placeholder AI repository used because Firebase setup was declined.
 * Never fabricates live API outputs, never embeds API keys, and clearly labels every response.
 */
class PlaceholderAiRepository : AiRepository {
    override val providerName: String = "PlaceholderAiRepository (Local — Firebase Declined)"
    override val status: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED
    override val requiresFirebaseNotice: String =
        "Cloud Gemini AI requires Firebase AI Logic setup. Showing clearly labeled placeholder output — no live API call was made."

    private val allowedAspectRatios = setOf("1:1", "2:3", "3:2", "3:4", "4:3", "9:16", "16:9", "21:9")
    private val allowedResolutions = setOf("1K", "2K", "4K")

    override suspend fun chat(request: AiChatRequest): BrainResult<AiResponse> {
        val start = System.currentTimeMillis()
        val sampleText = buildPlaceholderReply(request)
        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return BrainResult.Success(
            data = AiResponse(
                text = sampleText,
                modelUsed = "${request.modelTier.targetModelId} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
                reasoningTrace = listOf(
                    "Detected language: ${request.language.displayName}",
                    "Emotion context: ${request.emotionSnapshot?.detected?.hindiLabel ?: "संतुलित"}",
                    "Memory context attached: ${if (request.memoryContext.isBlank()) "none" else "${request.memoryContext.length} chars"}",
                    "Live Gemini call skipped because Firebase setup was declined",
                ),
                latencyMs = latency,
                estimatedTokens = (request.prompt.length + sampleText.length) / 4,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override fun chatStream(request: AiChatRequest): Flow<AiStreamChunk> = flow {
        val full = buildPlaceholderReply(request)
        val chunks = full.chunked(48)
        chunks.forEachIndexed { idx, piece ->
            emit(
                AiStreamChunk(
                    delta = piece,
                    isFinal = idx == chunks.lastIndex,
                    isPlaceholder = true,
                    modelUsed = "${request.modelTier.targetModelId} (placeholder)",
                ),
            )
            delay(18L)
        }
    }

    override suspend fun deepReason(
        prompt: String,
        contextSummary: String,
        language: LanguageCode,
    ): BrainResult<AiResponse> {
        val body = if (language == LanguageCode.ENGLISH) {
            "[PLACEHOLDER — Firebase AI Logic not enabled]\nDeep Reasoning Plan (Target: ${DhannoConfig.MODEL_DEEP_REASONING}, ThinkingLevel.HIGH):\n" +
                "1. Frame objective: ${prompt.take(120)}\n" +
                "2. Incorporate memory context (${contextSummary.length} chars).\n" +
                "3. Cross-check assumptions and risks before execution.\n" +
                "Enable Firebase to run live deep reasoning."
        } else {
            "[PLACEHOLDER — Firebase AI Logic सक्रिय नहीं है]\nगहन चिंतन योजना (लक्ष्य मॉडल: ${DhannoConfig.MODEL_DEEP_REASONING}, ThinkingLevel.HIGH):\n" +
                "1. लक्ष्य समझना: ${prompt.take(120)}\n" +
                "2. स्मृति संदर्भ जोड़ना (${contextSummary.length} अक्षर)।\n" +
                "3. निष्पादन से पहले जोखिम और विकल्पों की जांच।\n" +
                "लाइव Gemini उत्तर के लिए Firebase सक्षम करें।"
        }
        return BrainResult.Success(
            data = AiResponse(
                text = body,
                modelUsed = "${DhannoConfig.MODEL_DEEP_REASONING} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
                reasoningTrace = listOf("ThinkingLevel.HIGH configured in contract", "Awaiting Firebase AI Logic provisioning"),
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun generateStructuredJson(prompt: String, schemaDescription: String): BrainResult<AiResponse> {
        val escapedPrompt = prompt.replace("\"", "\\\"").take(100)
        val sampleJson = """
            {
              "placeholder": true,
              "status": "FIREBASE_REQUIRED",
              "message": "Enable Firebase AI Logic to generate live structured JSON.",
              "promptPreview": "$escapedPrompt",
              "schemaTarget": "${schemaDescription.replace("\"", "\\\"").take(80)}"
            }
        """.trimIndent()
        return BrainResult.Success(
            data = AiResponse(
                text = sampleJson,
                modelUsed = "${DhannoConfig.MODEL_GENERAL} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun searchGrounded(query: String, language: LanguageCode): BrainResult<AiGroundedResponse> {
        return BrainResult.Success(
            data = AiGroundedResponse(
                text = "[PLACEHOLDER — Firebase AI Logic required] Live Google Search grounding (${DhannoConfig.MODEL_GENERAL}) is not active yet. Query queued: \"$query\".",
                citations = emptyList(),
                modelUsed = "${DhannoConfig.MODEL_GENERAL} + googleSearch (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun mapsGrounded(query: String, latitude: Double?, longitude: Double?): BrainResult<AiGroundedResponse> {
        val coords = if (latitude != null && longitude != null) "($latitude, $longitude)" else "no location provided"
        return BrainResult.Success(
            data = AiGroundedResponse(
                text = "[PLACEHOLDER — Firebase AI Logic required] Google Maps grounding (${DhannoConfig.MODEL_GENERAL}) is not active yet. Query: \"$query\" at $coords.",
                citations = emptyList(),
                modelUsed = "${DhannoConfig.MODEL_GENERAL} + googleMaps (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun analyzeImage(prompt: String, mimeType: String, byteSize: Int): BrainResult<AiResponse> {
        return BrainResult.Success(
            data = AiResponse(
                text = "[PLACEHOLDER — Firebase AI Logic required] Image understanding (${DhannoConfig.MODEL_COMPLEX_INTERACTIVE}) ready for $mimeType ($byteSize bytes). Prompt: \"$prompt\".",
                modelUsed = "${DhannoConfig.MODEL_COMPLEX_INTERACTIVE} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun generateImage(prompt: String, aspectRatio: String, resolution: String): BrainResult<AiMediaResponse> {
        val validRatio = aspectRatio in allowedAspectRatios
        val validRes = resolution in allowedResolutions
        if (!validRatio || !validRes) {
            return BrainResult.Failure(
                code = com.example.dhanno.core.BrainErrorCode.INVALID_INPUT,
                message = "Unsupported image config. Allowed aspect ratios: $allowedAspectRatios, resolutions: $allowedResolutions.",
            )
        }
        return BrainResult.Success(
            data = AiMediaResponse(
                description = "[PLACEHOLDER] Image generation contract validated for ${DhannoConfig.MODEL_IMAGE} ($aspectRatio, $resolution). Prompt: \"$prompt\". Enable Firebase AI Logic for live image synthesis.",
                mimeType = "image/png",
                aspectRatio = aspectRatio,
                resolution = resolution,
                modelUsed = "${DhannoConfig.MODEL_IMAGE} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun analyzeVideo(prompt: String, mimeType: String, durationSeconds: Int): BrainResult<AiResponse> {
        return BrainResult.Success(
            data = AiResponse(
                text = "[PLACEHOLDER — Firebase AI Logic required] Video understanding (${DhannoConfig.MODEL_COMPLEX_INTERACTIVE}) validated for $mimeType (${durationSeconds}s). Prompt: \"$prompt\".",
                modelUsed = "${DhannoConfig.MODEL_COMPLEX_INTERACTIVE} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun generateVideo(prompt: String, aspectRatio: String, fromImage: Boolean): BrainResult<AiMediaResponse> {
        if (aspectRatio != "16:9" && aspectRatio != "9:16") {
            return BrainResult.Failure(
                code = com.example.dhanno.core.BrainErrorCode.INVALID_INPUT,
                message = "Video aspect ratio must be 16:9 (landscape) or 9:16 (portrait).",
            )
        }
        return BrainResult.Success(
            data = AiMediaResponse(
                description = "[PLACEHOLDER] ${if (fromImage) "Image-to-Video" else "Text-to-Video"} contract validated for ${DhannoConfig.MODEL_VIDEO} ($aspectRatio). Enable Firebase AI Logic / Interactions API backend to render video.",
                mimeType = "video/mp4",
                aspectRatio = aspectRatio,
                modelUsed = "${DhannoConfig.MODEL_VIDEO} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun generateMusic(prompt: String, durationSeconds: Int): BrainResult<AiMediaResponse> {
        return BrainResult.Success(
            data = AiMediaResponse(
                description = "[PLACEHOLDER] Music generation contract validated for ${DhannoConfig.MODEL_MUSIC} (${durationSeconds}s). Enable Firebase AI Logic to generate audio.",
                mimeType = "audio/wav",
                modelUsed = "${DhannoConfig.MODEL_MUSIC} (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun transcribeAudio(mimeType: String, durationSeconds: Int, liveMode: Boolean): BrainResult<AiResponse> {
        val model = if (liveMode) DhannoConfig.MODEL_TRANSCRIBE_LIVE else DhannoConfig.MODEL_TRANSCRIBE
        return BrainResult.Success(
            data = AiResponse(
                text = "[PLACEHOLDER — Firebase AI Logic required] Audio transcription ($model) validated for $mimeType (${durationSeconds}s).",
                modelUsed = "$model (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    override suspend fun synthesizeSpeech(text: String, voiceName: String, fast: Boolean): BrainResult<AiMediaResponse> {
        val model = if (fast) DhannoConfig.MODEL_TTS_FAST else DhannoConfig.MODEL_TTS
        return BrainResult.Success(
            data = AiMediaResponse(
                description = "[PLACEHOLDER] Gemini TTS ($model, voice=$voiceName) ready for ${text.length} chars. Local Android Hindi TextToSpeech is available in VoiceEngine.",
                mimeType = "audio/wav",
                modelUsed = "$model (placeholder)",
                isPlaceholder = true,
                notice = requiresFirebaseNotice,
            ),
            status = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED,
            note = requiresFirebaseNotice,
        )
    }

    private fun buildPlaceholderReply(request: AiChatRequest): String {
        val emotionLabel = request.emotionSnapshot?.detected?.hindiLabel ?: "संतुलित"
        val ownerRef = if (request.language == LanguageCode.ENGLISH) "Ajay ji" else "अजय जी"
        return when (request.language) {
            LanguageCode.ENGLISH -> {
                "[SAMPLE / PLACEHOLDER — Firebase required for live Gemini]\n" +
                    "Namaste $ownerRef! DHANNO AI's local brain processed your message (Emotion: $emotionLabel, Tier: ${request.modelTier.name}).\n" +
                    "Request received: \"${request.prompt.take(160)}\"\n" +
                    "Enable Firebase AI Logic to replace this placeholder with live ${request.modelTier.targetModelId} responses."
            }
            LanguageCode.HINDI, LanguageCode.HINGLISH -> {
                "[उदाहरण / PLACEHOLDER — लाइव Gemini के लिए Firebase आवश्यक]\n" +
                    "नमस्ते $ownerRef! धन्नो एआई के लोकल ब्रेन ने आपका संदेश समझ लिया है (भाव: $emotionLabel, स्तर: ${request.modelTier.name})।\n" +
                    "आपका संदेश: \"${request.prompt.take(160)}\"\n" +
                    "लाइव ${request.modelTier.targetModelId} उत्तर पाने के लिए Firebase AI Logic सक्षम करें।"
            }
        }
    }
}
