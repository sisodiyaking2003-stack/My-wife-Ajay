package com.example.dhanno.ai

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.LanguageCode
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Single AI boundary interface for cloud intelligence capabilities.
 *
 * Local-only mode deliberately fails AI requests rather than presenting generated placeholders
 * as completed work. Configured providers can be injected through this interface.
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
    val role: String,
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

class PlaceholderAiRepository : AiRepository {
    override val providerName: String = "Unconfigured AI provider"
    override val status: ServiceStatus = ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED
    override val requiresFirebaseNotice: String =
        "Cloud AI is not configured in local mode. Sign in to use the configured provider; no AI request was completed."

    private val allowedAspectRatios = setOf("1:1", "2:3", "3:2", "3:4", "4:3", "9:16", "16:9", "21:9")
    private val allowedResolutions = setOf("1K", "2K", "4K")

    private fun <T> unavailable(): BrainResult<T> = BrainResult.Failure(
        code = BrainErrorCode.UNCONFIGURED_SERVICE,
        message = requiresFirebaseNotice,
    )

    override suspend fun chat(request: AiChatRequest): BrainResult<AiResponse> = unavailable()

    override fun chatStream(request: AiChatRequest): Flow<AiStreamChunk> = flow {
        throw IllegalStateException(requiresFirebaseNotice)
    }

    override suspend fun deepReason(
        prompt: String,
        contextSummary: String,
        language: LanguageCode,
    ): BrainResult<AiResponse> = unavailable()

    override suspend fun generateStructuredJson(prompt: String, schemaDescription: String): BrainResult<AiResponse> =
        unavailable()

    override suspend fun searchGrounded(query: String, language: LanguageCode): BrainResult<AiGroundedResponse> =
        unavailable()

    override suspend fun mapsGrounded(query: String, latitude: Double?, longitude: Double?): BrainResult<AiGroundedResponse> =
        unavailable()

    override suspend fun analyzeImage(prompt: String, mimeType: String, byteSize: Int): BrainResult<AiResponse> =
        unavailable()

    override suspend fun generateImage(
        prompt: String,
        aspectRatio: String,
        resolution: String,
    ): BrainResult<AiMediaResponse> {
        if (aspectRatio !in allowedAspectRatios || resolution !in allowedResolutions) {
            return BrainResult.Failure(
                code = BrainErrorCode.INVALID_INPUT,
                message = "Unsupported image config. Allowed aspect ratios: $allowedAspectRatios, resolutions: $allowedResolutions.",
            )
        }
        return unavailable()
    }

    override suspend fun analyzeVideo(prompt: String, mimeType: String, durationSeconds: Int): BrainResult<AiResponse> =
        unavailable()

    override suspend fun generateVideo(
        prompt: String,
        aspectRatio: String,
        fromImage: Boolean,
    ): BrainResult<AiMediaResponse> {
        if (aspectRatio != "16:9" && aspectRatio != "9:16") {
            return BrainResult.Failure(
                code = BrainErrorCode.INVALID_INPUT,
                message = "Video aspect ratio must be 16:9 (landscape) or 9:16 (portrait).",
            )
        }
        return unavailable()
    }

    override suspend fun generateMusic(prompt: String, durationSeconds: Int): BrainResult<AiMediaResponse> = unavailable()

    override suspend fun transcribeAudio(
        mimeType: String,
        durationSeconds: Int,
        liveMode: Boolean,
    ): BrainResult<AiResponse> = unavailable()

    override suspend fun synthesizeSpeech(
        text: String,
        voiceName: String,
        fast: Boolean,
    ): BrainResult<AiMediaResponse> = unavailable()
}
