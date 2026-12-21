package com.example.dhanno.core

import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Central immutable configuration for the DHANNO AI Master Brain.
 * Preserves owner identity, language priority, safety locks, and honest integration state.
 */
object DhannoConfig {
    const val BRAIN_VERSION = "2.0.0"
    const val API_CONTRACT_VERSION = "v1"
    const val OWNER_NAME = "Ajay Sisodiya"
    const val OWNER_NAME_HINDI = "अजय सिसोदिया"
    const val AI_NAME = "DHANNO AI"
    const val AI_NAME_HINDI = "धन्नो एआई"
    const val WIFE_NAME_HINDI = "धन कवर"
    const val PRIMARY_LANGUAGE = "hi-IN"
    const val SECONDARY_LANGUAGE = "en-IN"

    // Safety hard-locks (cannot be bypassed by prompts or agents)
    const val REAL_MONEY_TRADING_ENABLED = false
    const val SILENT_SELF_MODIFICATION_ALLOWED = false
    const val REQUIRE_OWNER_APPROVAL_FOR_CONSEQUENTIAL_ACTIONS = true
    const val REQUIRE_CONSENT_FOR_PREFERENCE_LEARNING = true
    const val REQUIRE_CONSENT_FOR_CUSTOM_VOICE = true

    // Recommended model routing targets (active only once Firebase AI Logic is enabled)
    const val MODEL_DEEP_REASONING = "gemini-4-carbon"
    const val MODEL_COMPLEX_INTERACTIVE = "gemini-4-neon"
    const val MODEL_GENERAL = "gemini-helium"
    const val MODEL_FAST_LITE = "gemini-3.5-flash-lite"
    const val MODEL_LIVE_VOICE = "gemini-4-live"
    const val MODEL_TTS = "gemini-3.8-flash-tts"
    const val MODEL_TTS_FAST = "gemini-3.8-flash-lite-tts"
    const val MODEL_TRANSCRIBE = "gemini-3.5-transcribe"
    const val MODEL_TRANSCRIBE_LIVE = "gemini-3.5-transcribe-live"
    const val MODEL_IMAGE = "gemini-nano-banana-3"
    const val MODEL_VIDEO = "gemini-omni-1.2-flash"
    const val MODEL_MUSIC = "lyria-4"

    // Cloud backend placeholder base URL for existing Android app adapter
    const val DEFAULT_BACKEND_BASE_URL = "https://api.example.invalid/dhanno/v1/"

    // Operational limits
    const val MAX_SHORT_TERM_TURNS = 24
    const val DEFAULT_RATE_LIMIT_PER_MINUTE = 60
    const val MAX_AUDIT_LOG_MEMORY_CACHE = 250
}

enum class ServiceStatus(val label: String) {
    OPERATIONAL("Operational (Local)"),
    PLACEHOLDER_FIREBASE_REQUIRED("Placeholder — Firebase Required"),
    UNCONFIGURED_EXTERNAL("Unconfigured — External Setup Needed"),
    SAFETY_LOCKED("Safety Locked — Disabled by Policy"),
}

sealed interface BrainResult<out T> {
    data class Success<T>(val data: T, val status: ServiceStatus = ServiceStatus.OPERATIONAL, val note: String? = null) : BrainResult<T>
    data class Failure(
        val code: BrainErrorCode,
        val message: String,
        val recoverable: Boolean = true,
        val cause: Throwable? = null,
    ) : BrainResult<Nothing>
}

enum class BrainErrorCode {
    INVALID_INPUT,
    UNAUTHORIZED,
    FORBIDDEN,
    RATE_LIMITED,
    APPROVAL_REQUIRED,
    CONSENT_REQUIRED,
    SAFETY_LOCKED,
    UNCONFIGURED_SERVICE,
    OFFLINE,
    CONFLICT,
    NOT_FOUND,
    EXECUTION_FAILED,
    TIMEOUT,
}

data class BrainLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

enum class LogLevel { DEBUG, INFO, WARN, ERROR }

/**
 * Structured in-memory ring-buffer logger + Android Log wrapper for diagnostics & self-improvement.
 */
object BrainLogger {
    private val entries = ConcurrentLinkedQueue<BrainLogEntry>()
    private var seq = 0L
    private val _recentErrors = MutableStateFlow<List<BrainLogEntry>>(emptyList())
    val recentErrors: StateFlow<List<BrainLogEntry>> = _recentErrors.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val entry = BrainLogEntry(
            id = ++seq,
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = if (throwable != null) "$message | ${throwable.javaClass.simpleName}: ${throwable.message}" else message,
        )
        entries.add(entry)
        while (entries.size > DhannoConfig.MAX_AUDIT_LOG_MEMORY_CACHE) {
            entries.poll()
        }
        if (level == LogLevel.ERROR || level == LogLevel.WARN) {
            _recentErrors.value = entries.filter { it.level == LogLevel.ERROR || it.level == LogLevel.WARN }.takeLast(50)
        }
        runCatching {
            when (level) {
                LogLevel.DEBUG -> Log.d("DHANNO:$tag", entry.message)
                LogLevel.INFO -> Log.i("DHANNO:$tag", entry.message)
                LogLevel.WARN -> Log.w("DHANNO:$tag", entry.message, throwable)
                LogLevel.ERROR -> Log.e("DHANNO:$tag", entry.message, throwable)
            }
        }
    }

    fun getAll(): List<BrainLogEntry> = entries.toList()
    fun clearForTests() {
        entries.clear()
        _recentErrors.value = emptyList()
    }
}

sealed interface BrainEvent {
    val timestampMs: Long
    data class MessageProcessed(val language: LanguageCode, val emotion: EmotionType, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class MemoryMutated(val memoryId: String, val operation: String, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class AgentStepCompleted(val planId: String, val agent: AgentRole, val stepTitle: String, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class ToolExecuted(val toolId: String, val allowed: Boolean, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class ApprovalRequested(val requestId: String, val summary: String, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class SecurityAlert(val severity: String, val message: String, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
    data class SyncStateChanged(val pendingCount: Int, val online: Boolean, override val timestampMs: Long = System.currentTimeMillis()) : BrainEvent
}

class SystemEventBus {
    private val _events = MutableSharedFlow<BrainEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<BrainEvent> = _events.asSharedFlow()

    fun emit(event: BrainEvent) {
        _events.tryEmit(event)
    }
}
