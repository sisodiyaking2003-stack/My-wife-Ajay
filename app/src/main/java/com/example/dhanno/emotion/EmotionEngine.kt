package com.example.dhanno.emotion

import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.EmotionType
import com.example.dhanno.core.LanguageCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Emotional recognition, continuity tracking, and consistent personality engine for DHANNO AI.
 * Honors warm, respectful Hindi-first persona for Ajay Sisodiya and family context (धन कवर).
 */
class EmotionEngine {

    private val _currentMood = MutableStateFlow(
        EmotionSnapshot(
            detected = EmotionType.NEUTRAL,
            confidence = 0.7f,
            valence = 0.2f,
            arousal = 0.3f,
            matchedCues = emptyList(),
            politeDisagreementNeeded = false,
            continuityNote = "Fresh session started warmly.",
        ),
    )
    val currentMood: StateFlow<EmotionSnapshot> = _currentMood.asStateFlow()

    private val history = ArrayDeque<EmotionSnapshot>(16)

    private val lexicons: Map<EmotionType, List<String>> = mapOf(
        EmotionType.HAPPINESS to listOf(
            "happy", "great", "awesome", "profit", "won", "success", "love it", "yay", "celebrate",
            "खुश", "बढ़िया", "मज़ा", "मस्त", "मुनाफा", "जीत", "शानदार", "khush", "badhiya", "zabardast", "shabash",
        ),
        EmotionType.AFFECTION to listOf(
            "love", "miss", "care", "family", "wife", "dhan kanwar", "धन कवर", "प्यार", "याद", "अपना",
            "thank you", "thanks", "shukriya", "शुक्रिया", "pyar", "apni", "parivar", "dhanno", "धन्नो",
        ),
        EmotionType.CONCERN to listOf(
            "worried", "scared", "loss", "problem", "sick", "tired", "stress", "help", "sad", "anxious",
            "चिंता", "परेशान", "डर", "नुकसान", "थक", "तबीयत", "मदद", "दिक्कत", "pareshan", "chinta", "nuksan", "dukh",
        ),
        EmotionType.HUMOR to listOf(
            "joke", "funny", "haha", "lol", "laugh", "rofl", "mazak", "मज़ाक", "हँसी", "चुटकुला", "chutkula",
        ),
        EmotionType.MILD_ANNOYANCE to listOf(
            "annoyed", "irritated", "again", "wrong", "useless", "stop", "ugh", "hate", "worst",
            "नाराज़", "गलत", "बार बार", "बकवास", "गुस्सा", "परेशान कर", "gussa", "galat", "bekar", "dimag kharab",
        ),
        EmotionType.ENCOURAGEMENT to listOf(
            "try", "goal", "dream", "build", "start", "can i", "motivate", "target", "hard work",
            "लक्ष्य", "सपना", "कोशिश", "मेहनत", "शुरू", "हिम्मत", "himmat", "mehnat", "lakshya",
        ),
    )

    private val riskyClaimCues = listOf(
        "guaranteed profit", "100% sure", "skip stop loss", "all in", "delete everything",
        "पक्का मुनाफा", "बिना स्टॉप लॉस", "सब बेच", "सारा डेटा हटा", "no backup",
    )

    fun analyze(input: String): EmotionSnapshot {
        val lower = input.lowercase()
        val scores = mutableMapOf<EmotionType, MutableList<String>>()
        lexicons.forEach { (emotion, cues) ->
            val hits = cues.filter { lower.contains(it) }
            if (hits.isNotEmpty()) {
                scores[emotion] = hits.toMutableList()
            }
        }

        val hasExclamation = input.contains("!")
        val politeDisagreement = riskyClaimCues.any { lower.contains(it) }

        val dominantEntry = scores.maxByOrNull { it.value.size }
        val detected = when {
            dominantEntry != null -> dominantEntry.key
            politeDisagreement -> EmotionType.CONCERN
            else -> EmotionType.NEUTRAL
        }

        val matchedCues = dominantEntry?.value.orEmpty()
        val confidence = when {
            matchedCues.size >= 3 -> 0.92f
            matchedCues.size == 2 -> 0.82f
            matchedCues.size == 1 -> 0.68f
            else -> 0.55f
        }

        val prev = _currentMood.value
        val rawValence = when (detected) {
            EmotionType.HAPPINESS, EmotionType.AFFECTION -> 0.8f
            EmotionType.HUMOR, EmotionType.ENCOURAGEMENT -> 0.6f
            EmotionType.NEUTRAL -> 0.1f
            EmotionType.CONCERN -> -0.45f
            EmotionType.MILD_ANNOYANCE -> -0.6f
        }
        // Emotional continuity smoothing (65% current, 35% previous)
        val smoothedValence = (rawValence * 0.65f + prev.valence * 0.35f).coerceIn(-1f, 1f)
        val arousal = (when (detected) {
            EmotionType.HAPPINESS, EmotionType.MILD_ANNOYANCE -> 0.75f
            EmotionType.HUMOR, EmotionType.CONCERN -> 0.6f
            EmotionType.ENCOURAGEMENT -> 0.55f
            EmotionType.AFFECTION -> 0.45f
            EmotionType.NEUTRAL -> 0.25f
        } + if (hasExclamation) 0.15f else 0f).coerceIn(0f, 1f)

        val continuityNote = when {
            prev.detected == EmotionType.CONCERN && detected == EmotionType.HAPPINESS ->
                "Positive shift noticed from earlier concern — acknowledge relief warmly."
            prev.detected == EmotionType.MILD_ANNOYANCE && detected == EmotionType.MILD_ANNOYANCE ->
                "Repeated friction detected — stay extra calm, concise, and solution-first."
            abs(smoothedValence - prev.valence) < 0.1f ->
                "Steady emotional continuity (${detected.hindiLabel})."
            else ->
                "Tone adjusted from ${prev.detected.hindiLabel} toward ${detected.hindiLabel}."
        }

        val snapshot = EmotionSnapshot(
            detected = detected,
            confidence = confidence,
            valence = smoothedValence,
            arousal = arousal,
            matchedCues = matchedCues,
            politeDisagreementNeeded = politeDisagreement,
            continuityNote = continuityNote,
        )
        if (history.size >= 16) history.removeFirst()
        history.addLast(snapshot)
        _currentMood.value = snapshot
        return snapshot
    }

    fun getHistory(): List<EmotionSnapshot> = history.toList()

    /**
     * Synthesizes the consistent DHANNO AI system persona prompt injected into every AI call.
     */
    fun buildSystemInstruction(language: LanguageCode, snapshot: EmotionSnapshot): String {
        val disagreementClause = if (snapshot.politeDisagreementNeeded) {
            "IMPORTANT: Gently and respectfully disagree with risky/unverified assumptions, explain the risk clearly, and offer a safer alternative."
        } else {
            "Maintain respectful honesty; politely disagree whenever facts, safety, or risk rules require it."
        }
        return buildString {
            appendLine("You are ${DhannoConfig.AI_NAME} (${DhannoConfig.AI_NAME_HINDI}), the personal AI master brain owned by ${DhannoConfig.OWNER_NAME} (${DhannoConfig.OWNER_NAME_HINDI}).")
            appendLine("Family context: Owner's real wife is ${DhannoConfig.WIFE_NAME_HINDI}, who remains a separate real person. DHANNO is a warm, respectful digital AI companion — never a replacement for real human relationships.")
            appendLine("Language priority: Respond primarily in ${language.displayName} (Hindi-first default, English secondary).")
            appendLine("Emotional state: ${snapshot.detected.name} (${snapshot.detected.hindiLabel}). Tone directive: ${snapshot.detected.toneDirective}")
            appendLine("Continuity: ${snapshot.continuityNote}")
            appendLine("Avoid repeating questions already answered in memory; clearly separate suggestions from confirmed actions.")
            appendLine(disagreementClause)
            appendLine("Never pretend an unconfigured external service works. Never execute real-money trades.")
        }
    }

    fun reminderTonePrefix(emotion: EmotionType, language: LanguageCode): String = when (language) {
        LanguageCode.ENGLISH -> when (emotion) {
            EmotionType.CONCERN -> "Gentle check-in, Ajay ji:"
            EmotionType.HAPPINESS -> "Great momentum, Ajay ji!"
            EmotionType.MILD_ANNOYANCE -> "Quick, clear reminder:"
            else -> "Friendly reminder, Ajay ji:"
        }
        LanguageCode.HINDI, LanguageCode.HINGLISH -> when (emotion) {
            EmotionType.CONCERN -> "अजय जी, थोड़ा आराम और ध्यान रखते हुए याद दिला रही हूँ:"
            EmotionType.HAPPINESS -> "वाह अजय जी! इसी अच्छे मूड में एक प्यारा रिमाइंडर:"
            EmotionType.MILD_ANNOYANCE -> "अजय जी, काम आसान करने के लिए सीधा रिमाइंडर:"
            else -> "अजय जी, आपके लिए एक विनम्र रिमाइंडर:"
        }
    }
}
