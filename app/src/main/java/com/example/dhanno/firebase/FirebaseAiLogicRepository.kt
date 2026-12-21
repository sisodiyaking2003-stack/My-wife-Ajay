package com.example.dhanno.firebase

import android.graphics.Bitmap
import android.util.Log
import com.example.dhanno.ai.AiChatRequest
import com.example.dhanno.ai.AiGroundedResponse
import com.example.dhanno.ai.AiMediaResponse
import com.example.dhanno.ai.AiRepository
import com.example.dhanno.ai.AiResponse
import com.example.dhanno.ai.AiStreamChunk
import com.example.dhanno.ai.ModelTier
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.LanguageCode
import com.example.dhanno.core.ServiceStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseAiLogicRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val PRIMARY_MODEL_ID = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_ID = "gemini-3.5-flash-lite"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

/**
 * Live Gemini implementation of [AiRepository] powered by Firebase AI Logic + App Check.
 * Uses lazy initialization, `gemini-4-hydrogen` (`ThinkingLevel.LOW`) as primary, and automatic
 * split-timeout failover (`25s` -> `35s`) to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`)
 * strictly on transient availability failures (never on HTTP 400/401/403/App Check/Cancellation).
 *
 * Unwired capabilities (search grounding API, maps proxy, Blaze-gated image/video/music generation,
 * audio transcription) honestly return `UNCONFIGURED_SERVICE` rather than fake placeholder replies.
 */
class FirebaseAiLogicRepository : AiRepository {
    val availableModels: List<String> = listOf(
        PRIMARY_MODEL_ID,
        FALLBACK_MODEL_ID,
        DhannoConfig.MODEL_GENERAL,
        DhannoConfig.MODEL_DEEP_REASONING,
    )

    @Volatile
    var selectedPrimaryModelId: String = PRIMARY_MODEL_ID
        private set

    fun setPrimaryModel(modelId: String): Boolean {
        if (modelId !in availableModels) return false
        selectedPrimaryModelId = modelId
        return true
    }

    override val providerName: String
        get() = "Firebase AI Logic ($selectedPrimaryModelId → $FALLBACK_MODEL_ID)"
    override val status: ServiceStatus = ServiceStatus.OPERATIONAL
    override val requiresFirebaseNotice: String =
        "Live Gemini via Firebase AI Logic + App Check active (no client API key needed)."

    suspend fun testConnection(): BrainResult<String> = try {
        val model = createModel(selectedPrimaryModelId, ThinkingLevel.LOW, maxTokens = 32)
        val buffer = StringBuilder()
        withTimeout(15_000L) {
            model.generateContentStream("Reply with OK").collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
        }
        val text = buffer.toString().trim()
        if (text.isBlank()) {
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Model responded empty.")
        } else {
            BrainResult.Success("Connected to $selectedPrimaryModelId: \"${text.take(40)}\"", ServiceStatus.OPERATIONAL)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        BrainResult.Failure(
            BrainErrorCode.EXECUTION_FAILED,
            "Connection check failed: ${e.localizedMessage ?: e.message}",
            cause = e,
        )
    }

    private val defaultSystemInstructionText =
        "You are DHANNO AI (धन्नो एआई), the loyal, emotionally intelligent Master Brain created for owner " +
            "${DhannoConfig.OWNER_NAME} (${DhannoConfig.OWNER_NAME_HINDI}, wife: ${DhannoConfig.WIFE_NAME_HINDI}). " +
            "Respond naturally in Hindi (Devanagari) by default, switching to English or Hinglish when requested. " +
            "Be honest about limitations, never claim real-money trades or unconfigured actions succeeded, " +
            "and always require owner confirmation before consequential device or financial actions."

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String? = defaultSystemInstructionText,
        maxTokens: Int? = null,
        jsonSchema: Schema? = null,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let { sys ->
            content { text(sys) }
        },
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            if (maxTokens != null) {
                maxOutputTokens = maxTokens
            }
            if (jsonSchema != null) {
                responseMimeType = "application/json"
                responseSchema = jsonSchema
            }
        },
    )

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW balances quality & latency.
        createModel(modelName = PRIMARY_MODEL_ID, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL_ID, level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel, String) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL_ID) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL_ID", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL_ID", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL_ID) }
    }

    private fun buildHistory(request: AiChatRequest): List<Content> =
        request.history
            .filter { it.role == "user" || it.role == "model" }
            .takeLast(12)
            .map { turn ->
                content(turn.role) { text(turn.text) }
            }

    private fun buildPromptWithContext(request: AiChatRequest): String = buildString {
        if (request.memoryContext.isNotBlank()) {
            append("Relevant owner memory context:\n").append(request.memoryContext).append("\n\n")
        }
        request.emotionSnapshot?.let { snap ->
            append("Detected user mood: ${snap.detected.hindiLabel} (confidence ${(snap.confidence * 100).toInt()}%).\n\n")
        }
        append(request.prompt)
    }

    override suspend fun chat(request: AiChatRequest): BrainResult<AiResponse> {
        val start = System.currentTimeMillis()
        val sysPrompt = request.systemInstruction.takeIf { it.isNotBlank() } ?: defaultSystemInstructionText
        val primary = if (request.systemInstruction.isNotBlank() || selectedPrimaryModelId != PRIMARY_MODEL_ID) {
            createModel(selectedPrimaryModelId, ThinkingLevel.LOW, sysPrompt)
        } else {
            primaryModel
        }
        val fallback = if (request.systemInstruction.isNotBlank()) {
            createModel(FALLBACK_MODEL_ID, ThinkingLevel.MINIMAL, sysPrompt)
        } else {
            fallbackModel
        }
        val history = buildHistory(request)
        val composedPrompt = buildPromptWithContext(request)

        return try {
            val (text, modelUsed) = if (request.modelTier == ModelTier.FAST_LITE) {
                val buffer = StringBuilder()
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    val chat = fallback.startChat(history)
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                }
                buffer.toString() to FALLBACK_MODEL_ID
            } else {
                runWithFallback(primary, fallback) { model, usedId ->
                    val buffer = StringBuilder()
                    val chat = model.startChat(history)
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString() to usedId
                }
            }

            if (text.isBlank()) {
                return BrainResult.Failure(
                    code = BrainErrorCode.EXECUTION_FAILED,
                    message = "Gemini returned an empty response.",
                )
            }

            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            BrainResult.Success(
                data = AiResponse(
                    text = text,
                    modelUsed = modelUsed,
                    isPlaceholder = false,
                    notice = "Live response from $modelUsed via Firebase AI Logic.",
                    reasoningTrace = listOf(
                        "Provider: Firebase AI Logic (App Check protected)",
                        "Model used: $modelUsed",
                        "Language: ${request.language.displayName}",
                        "History turns attached: ${history.size}",
                    ),
                    latencyMs = latency,
                    estimatedTokens = (composedPrompt.length + text.length) / 4,
                ),
                status = ServiceStatus.OPERATIONAL,
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chat timed out after fallback attempt", e)
            BrainResult.Failure(
                code = BrainErrorCode.TIMEOUT,
                message = "Gemini request timed out. Please try again.",
                cause = e,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI chat failed", e)
            BrainResult.Failure(
                code = BrainErrorCode.EXECUTION_FAILED,
                message = e.localizedMessage ?: "Firebase AI Logic request failed.",
                cause = e,
            )
        }
    }

    override fun chatStream(request: AiChatRequest): Flow<AiStreamChunk> = flow {
        val sysPrompt = request.systemInstruction.takeIf { it.isNotBlank() } ?: defaultSystemInstructionText
        val primary = if (request.systemInstruction.isNotBlank()) {
            createModel(PRIMARY_MODEL_ID, ThinkingLevel.LOW, sysPrompt)
        } else {
            primaryModel
        }
        val fallback = if (request.systemInstruction.isNotBlank()) {
            createModel(FALLBACK_MODEL_ID, ThinkingLevel.MINIMAL, sysPrompt)
        } else {
            fallbackModel
        }
        val composedPrompt = buildPromptWithContext(request)

        try {
            var usedModelId = PRIMARY_MODEL_ID
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    val chat = primary.startChat(buildHistory(request))
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emit(AiStreamChunk(delta = delta, isFinal = false, isPlaceholder = false, modelUsed = PRIMARY_MODEL_ID))
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                usedModelId = FALLBACK_MODEL_ID
                Log.w(TAG, "Stream timed out on primary; retrying with $FALLBACK_MODEL_ID", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    val chat = fallback.startChat(buildHistory(request))
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emit(AiStreamChunk(delta = delta, isFinal = false, isPlaceholder = false, modelUsed = FALLBACK_MODEL_ID))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                usedModelId = FALLBACK_MODEL_ID
                Log.w(TAG, "Stream transient failure on primary; retrying with $FALLBACK_MODEL_ID", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    val chat = fallback.startChat(buildHistory(request))
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emit(AiStreamChunk(delta = delta, isFinal = false, isPlaceholder = false, modelUsed = FALLBACK_MODEL_ID))
                        }
                    }
                }
            }
            emit(AiStreamChunk(delta = "", isFinal = true, isPlaceholder = false, modelUsed = usedModelId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI stream failed", e)
            throw e
        }
    }

    override suspend fun deepReason(
        prompt: String,
        contextSummary: String,
        language: LanguageCode,
    ): BrainResult<AiResponse> {
        val fullPrompt = buildString {
            append("Perform careful step-by-step reasoning and verify assumptions.\n")
            if (contextSummary.isNotBlank()) {
                append("Context:\n").append(contextSummary).append("\n\n")
            }
            append("Task (reply in ${language.displayName}):\n").append(prompt)
        }
        val primary = createModel(PRIMARY_MODEL_ID, ThinkingLevel.MEDIUM, defaultSystemInstructionText)
        val fallback = createModel(FALLBACK_MODEL_ID, ThinkingLevel.LOW, defaultSystemInstructionText)
        return try {
            val (text, used) = runWithFallback(primary, fallback) { model, id ->
                val buffer = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString() to id
            }
            if (text.isBlank()) {
                BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Deep reasoning returned empty text.")
            } else {
                BrainResult.Success(
                    AiResponse(
                        text = text,
                        modelUsed = used,
                        isPlaceholder = false,
                        notice = "Live reasoning via $used.",
                        reasoningTrace = listOf("ThinkingLevel.MEDIUM primary ($PRIMARY_MODEL_ID)", "Fallback: $FALLBACK_MODEL_ID"),
                    ),
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Deep reasoning timed out", e)
            BrainResult.Failure(BrainErrorCode.TIMEOUT, "Deep reasoning timed out.", cause = e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Deep reasoning failed", e)
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, e.localizedMessage ?: "Deep reasoning failed.", cause = e)
        }
    }

    override suspend fun generateStructuredJson(prompt: String, schemaDescription: String): BrainResult<AiResponse> {
        val structuredSchema = Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "Concise answer summary"),
                "items" to Schema.array(
                    items = Schema.string(),
                    description = "Structured result items matching requested schema",
                ),
                "confidence" to Schema.double(description = "Confidence score from 0.0 to 1.0"),
                "schemaNote" to Schema.string(description = "Brief note describing alignment with requested schema"),
            ),
            optionalProperties = listOf("schemaNote"),
        )
        val primary = createModel(PRIMARY_MODEL_ID, ThinkingLevel.LOW, maxTokens = 4096, jsonSchema = structuredSchema)
        val fallback = createModel(FALLBACK_MODEL_ID, ThinkingLevel.MINIMAL, maxTokens = 4096, jsonSchema = structuredSchema)
        val fullPrompt = "Target schema description: $schemaDescription\n\nRequest: $prompt"

        return try {
            val (jsonText, used) = runWithFallback(primary, fallback) { model, id ->
                val buffer = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to id
            }
            if (jsonText.isBlank()) {
                BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Structured JSON generation returned empty output.")
            } else {
                BrainResult.Success(
                    AiResponse(
                        text = jsonText,
                        modelUsed = used,
                        isPlaceholder = false,
                        notice = "Live structured JSON via $used (responseSchema enforced).",
                    ),
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Structured JSON timed out", e)
            BrainResult.Failure(BrainErrorCode.TIMEOUT, "Structured JSON generation timed out.", cause = e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Structured JSON failed", e)
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, e.localizedMessage ?: "Structured JSON failed.", cause = e)
        }
    }

    /**
     * Real multimodal bitmap analysis via Firebase AI Logic (`content { image(bitmap); text(prompt) }`).
     */
    suspend fun analyzeBitmap(prompt: String, bitmap: Bitmap): BrainResult<AiResponse> {
        val promptContent = content {
            image(bitmap)
            text(prompt)
        }
        return try {
            val (text, used) = runWithFallback { model, id ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString() to id
            }
            if (text.isBlank()) {
                BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Vision analysis returned empty text.")
            } else {
                BrainResult.Success(AiResponse(text = text, modelUsed = used, isPlaceholder = false))
            }
        } catch (e: TimeoutCancellationException) {
            BrainResult.Failure(BrainErrorCode.TIMEOUT, "Vision analysis timed out.", cause = e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Vision analysis failed", e)
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, e.localizedMessage ?: "Vision analysis failed.", cause = e)
        }
    }

    override suspend fun searchGrounded(query: String, language: LanguageCode): BrainResult<AiGroundedResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Live Web Search grounding requires SEARCH_API_KEY/backend proxy or Grounding tool enablement. Use WebSearchIntegrationAdapter once configured.",
        )

    override suspend fun mapsGrounded(query: String, latitude: Double?, longitude: Double?): BrainResult<AiGroundedResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Live Maps grounding requires MAPS_API_KEY backend proxy. Use MapsIntegrationAdapter once configured.",
        )

    override suspend fun analyzeImage(prompt: String, mimeType: String, byteSize: Int): BrainResult<AiResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.INVALID_INPUT,
            message = "Metadata-only analyzeImage() cannot inspect pixels ($mimeType, $byteSize bytes). Call FirebaseAiLogicRepository.analyzeBitmap(prompt, bitmap) with an actual image.",
        )

    override suspend fun generateImage(prompt: String, aspectRatio: String, resolution: String): BrainResult<AiMediaResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Live image synthesis (gemini-nano-banana-2.1) requires Firebase Blaze billing + ImageApiIntegrationAdapter or image-generation model enablement.",
        )

    override suspend fun analyzeVideo(prompt: String, mimeType: String, durationSeconds: Int): BrainResult<AiResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Video byte analysis ($mimeType, ${durationSeconds}s) requires uploading/passing video Content parts (under 20MB inline or Cloud Storage URI).",
        )

    override suspend fun generateVideo(prompt: String, aspectRatio: String, fromImage: Boolean): BrainResult<AiMediaResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Live video rendering requires a configured backend Video API (VideoApiIntegrationAdapter + VIDEO_API_KEY).",
        )

    override suspend fun generateMusic(prompt: String, durationSeconds: Int): BrainResult<AiMediaResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Live music generation (${DhannoConfig.MODEL_MUSIC}) is not enabled in this client build.",
        )

    override suspend fun transcribeAudio(mimeType: String, durationSeconds: Int, liveMode: Boolean): BrainResult<AiResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Audio transcription requires recorded audio bytes ($mimeType, ${durationSeconds}s) and RECORD_AUDIO consent.",
        )

    override suspend fun synthesizeSpeech(text: String, voiceName: String, fast: Boolean): BrainResult<AiMediaResponse> =
        BrainResult.Failure(
            code = BrainErrorCode.UNCONFIGURED_SERVICE,
            message = "Cloud Gemini TTS is not wired yet. Use local on-device Android Hindi TextToSpeech via VoiceEngine.",
        )
}
