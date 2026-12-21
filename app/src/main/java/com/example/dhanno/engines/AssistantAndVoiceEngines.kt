package com.example.dhanno.engines

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class AssistantCommandPlan(
    val rawCommand: String,
    val actionType: String,
    val message: String,
    val requiresConfirmation: Boolean,
    val requiresPermissionSetup: Boolean,
)

/**
 * Android Phone Assistant adapter with explicit permission checks, confirmation gates for
 * sensitive actions, execution history, and safe Intent builders.
 */
class AndroidAssistantEngine {
    private val history = mutableListOf<String>()

    fun prepareCommand(command: String): AssistantCommandPlan {
        val lower = command.lowercase()
        val plan = when {
            lower.contains("call") || lower.contains("sms") || lower.contains("pay") || lower.contains("delete") ||
                lower.contains("कॉल") || lower.contains("पेमेंट") -> AssistantCommandPlan(
                rawCommand = command,
                actionType = "SENSITIVE_ACTION_CONFIRM",
                message = "Sensitive device action detected ('$command'). Explicit owner confirmation is required before execution.",
                requiresConfirmation = true,
                requiresPermissionSetup = true,
            )
            lower.contains("screen") || lower.contains("scroll") || lower.contains("click") || lower.contains("स्क्रीन") -> AssistantCommandPlan(
                rawCommand = command,
                actionType = "ACCESSIBILITY_ACTION",
                message = "Screen understanding/navigation requires enabling the user-consented AccessibilityService in Android Settings.",
                requiresConfirmation = false,
                requiresPermissionSetup = true,
            )
            lower.contains("open ") || lower.contains("launch ") || lower.contains("खोलो") -> AssistantCommandPlan(
                rawCommand = command,
                actionType = "APP_LAUNCH",
                message = "Ready to build safe PackageManager launch intent for '$command'.",
                requiresConfirmation = false,
                requiresPermissionSetup = false,
            )
            else -> AssistantCommandPlan(
                rawCommand = command,
                actionType = "GENERAL_DEVICE_HELP",
                message = "Device assistant logged command '$command'. Notifications & accessibility bridges remain opt-in.",
                requiresConfirmation = false,
                requiresPermissionSetup = true,
            )
        }
        history += "${System.currentTimeMillis()}: ${plan.actionType} — ${command.take(60)}"
        return plan
    }

    fun tryLaunchPackage(context: Context, packageName: String): BrainResult<String> = runCatching {
        val launchIntent: Intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return BrainResult.Failure(com.example.dhanno.core.BrainErrorCode.NOT_FOUND, "App '$packageName' not installed or has no launcher activity.")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        BrainResult.Success("Launched $packageName")
    }.getOrElse { ex ->
        BrainResult.Failure(com.example.dhanno.core.BrainErrorCode.EXECUTION_FAILED, "Launch failed: ${ex.message}", cause = ex)
    }

    fun getHistory(): List<String> = history.toList()
}

enum class VoiceSessionState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    INTERRUPTED,
}

/**
 * Voice Engine combining local Android Hindi TextToSpeech (hi-IN) with VAD/barge-in session state,
 * configurable voice settings, and consent tracking for future custom voice models.
 */
class VoiceEngine(private val context: Context?) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _sessionState = MutableStateFlow(VoiceSessionState.IDLE)
    val sessionState: StateFlow<VoiceSessionState> = _sessionState.asStateFlow()

    var selectedLocaleTag: String = DhannoConfig.PRIMARY_LANGUAGE
    var speechRate: Float = 1.0f
    var customVoiceConsentGranted: Boolean = false

    fun initializeTts(onReady: (Boolean) -> Unit = {}) {
        val ctx = context ?: run {
            onReady(false)
            return
        }
        runCatching {
            tts = TextToSpeech(ctx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val locale = Locale.forLanguageTag(selectedLocaleTag)
                    val res = tts?.setLanguage(locale)
                    ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                    tts?.setSpeechRate(speechRate)
                    onReady(ttsReady)
                } else {
                    ttsReady = false
                    onReady(false)
                }
            }
        }.onFailure { onReady(false) }
    }

    fun speakHindi(text: String): BrainResult<String> {
        if (!ttsReady || tts == null) {
            return BrainResult.Failure(
                com.example.dhanno.core.BrainErrorCode.UNCONFIGURED_SERVICE,
                "Device Hindi TTS engine is not initialized or Hindi voice pack is unavailable.",
            )
        }
        _sessionState.value = VoiceSessionState.SPEAKING
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dhanno_${System.currentTimeMillis()}")
        return BrainResult.Success("Speaking in $selectedLocaleTag", ServiceStatus.OPERATIONAL)
    }

    fun interruptSpeaking() {
        tts?.stop()
        _sessionState.value = VoiceSessionState.INTERRUPTED
    }

    fun updateVadState(voiceDetected: Boolean) {
        if (voiceDetected && _sessionState.value == VoiceSessionState.SPEAKING) {
            interruptSpeaking()
        } else {
            _sessionState.value = if (voiceDetected) VoiceSessionState.LISTENING else VoiceSessionState.IDLE
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        _sessionState.value = VoiceSessionState.IDLE
    }
}
