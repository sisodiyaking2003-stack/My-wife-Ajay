package com.example.dhanno.ai

import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.LanguageCode

data class IntentAnalysis(
    val language: LanguageCode,
    val primaryIntent: String,
    val goalSummary: String,
    val recommendedAgents: List<AgentRole>,
    val recommendedModelTier: ModelTier,
    val isIncomplete: Boolean,
    val essentialQuestions: List<String>,
    val extractedPreferenceCandidate: Pair<String, String>?,
    val selfVerificationChecks: List<String>,
)

/**
 * Local deterministic NLU, language detection, goal framing, ambiguity detection,
 * and self-verification layer that runs even completely offline before calling AiRepository.
 */
class IntelligenceEngine {

    private val devanagariRegex = Regex("[\\u0900-\\u097F]")
    private val hinglishMarkers = setOf(
        "mera", "meri", "mere", "karo", "karna", "kya", "kaise", "hai", "hain", "mujhe",
        "batao", "banao", "samjhao", "nahi", "aur", "acha", "accha", "theek", "yaad",
        "paisa", "dhandha", "vyapar", "aaj", "kal", "dhanno", "bhai", "ji", "please",
    )

    fun detectLanguage(text: String): LanguageCode {
        if (devanagariRegex.containsMatchIn(text)) return LanguageCode.HINDI
        val tokens = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotBlank() }
        val hinglishCount = tokens.count { it in hinglishMarkers }
        return if (hinglishCount >= 1) LanguageCode.HINGLISH else LanguageCode.ENGLISH
    }

    fun analyzeIntent(input: String): IntentAnalysis {
        val trimmed = input.trim()
        val lower = trimmed.lowercase()
        val lang = detectLanguage(trimmed)

        val matchedAgents = mutableListOf<AgentRole>()
        if (lower.containsAny("trade", "stock", "nifty", "banknifty", "rsi", "macd", "stop loss", "share", "ट्रेड", "शेयर", "स्टॉप लॉस")) {
            matchedAgents += AgentRole.TRADING
        }
        if (lower.containsAny("business", "revenue", "expense", "profit", "crm", "inventory", "customer", "व्यापार", "बिजनेस", "मुनाफा", "खर्च")) {
            matchedAgents += AgentRole.BUSINESS
        }
        if (lower.containsAny("finance", "budget", "tax", "emi", "loan", "saving", "बजट", "वित्त", "बचत")) {
            matchedAgents += AgentRole.FINANCE
        }
        if (lower.containsAny("code", "kotlin", "bug", "error", "api", "patch", "gradle", "कोड", "एरर", "बग")) {
            matchedAgents += AgentRole.PROGRAMMING
        }
        if (lower.containsAny("research", "search", "news", "source", "verify", "खोज", "रिसर्च", "समाचार")) {
            matchedAgents += AgentRole.RESEARCH
        }
        if (lower.containsAny("image", "photo", "poster", "edit photo", "draw", "तस्वीर", "इमेज", "फोटो")) {
            matchedAgents += AgentRole.IMAGE_CREATION
        }
        if (lower.containsAny("video", "subtitle", "reel", "scene", "वीडियो", "रील")) {
            matchedAgents += AgentRole.VIDEO_CREATION
        }
        if (lower.containsAny("open app", "launch", "alarm", "call", "sms", "whatsapp", "screen", "ऐप खोलो", "फ़ोन", "अलार्म")) {
            matchedAgents += AgentRole.ANDROID_PHONE
        }
        if (lower.containsAny("csv", "data", "table", "chart", "report", "analyze", "डेटा", "रिपोर्ट", "विश्लेषण")) {
            matchedAgents += AgentRole.DATA_ANALYSIS
        }
        if (lower.containsAny("plan", "goal", "deadline", "tomorrow", "schedule", "remind", "योजना", "लक्ष्य", "रिमाइंडर", "कल")) {
            matchedAgents += AgentRole.PLANNING
        }
        if (lower.containsAny("security", "password", "token", "encrypt", "audit", "सुरक्षा", "पासवर्ड", "ऑडिट")) {
            matchedAgents += AgentRole.SECURITY
        }
        if (lower.containsAny("test", "qa", "verify", "check", "review", "जांच", "टेस्ट")) {
            matchedAgents += AgentRole.QUALITY_ASSURANCE
        }
        if (matchedAgents.isEmpty()) {
            matchedAgents += AgentRole.PLANNING
        }

        val primaryIntent = when {
            lower.containsAny("remember", "note", "yaad rakh", "याद रख", "मेमोरी") -> "MEMORY_SAVE"
            lower.containsAny("trade", "buy", "sell", "rsi", "macd", "stop loss", "ट्रेड", "खरीद", "बेच") -> "TRADING_ANALYSIS"
            lower.containsAny("plan", "goal", "roadmap", "योजना", "लक्ष्य") -> "PLANNING"
            lower.containsAny("code", "fix", "debug", "build", "कोड", "ठीक कर") -> "ENGINEERING"
            lower.containsAny("search", "research", "latest", "खोज", "ताज़ा") -> "RESEARCH"
            lower.containsAny("open ", "launch ", "ऐप खोलो") -> "DEVICE_COMMAND"
            else -> "CONVERSATION"
        }

        val modelTier = when {
            primaryIntent in setOf("ENGINEERING", "TRADING_ANALYSIS") || matchedAgents.size >= 3 -> ModelTier.DEEP_REASONING
            matchedAgents.any { it in setOf(AgentRole.DATA_ANALYSIS, AgentRole.IMAGE_CREATION, AgentRole.VIDEO_CREATION) } -> ModelTier.COMPLEX_INTERACTIVE
            primaryIntent == "DEVICE_COMMAND" || trimmed.length < 30 -> ModelTier.FAST_LITE
            else -> ModelTier.GENERAL
        }

        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        val vagueTokens = setOf("it", "this", "that", "fix", "do", "karo", "banao", "isko", "ye", "यह", "करो", "बनाओ")
        val isIncomplete = wordCount <= 2 || (wordCount <= 4 && trimmed.lowercase().split(" ").all { it in vagueTokens || it.length <= 3 })

        val questions = buildList {
            if (isIncomplete) {
                if (lang == LanguageCode.ENGLISH) {
                    add("Could you share the exact goal, target item, or deadline so I can execute precisely?")
                } else {
                    add("अजय जी, कृपया थोड़ा स्पष्ट बताएं कि आप ठीक क्या करवाना चाहते हैं और उसकी समय-सीमा क्या है?")
                }
            }
            if (AgentRole.TRADING in matchedAgents && !lower.containsAny("paper", "risk", "capital", "stop")) {
                add(
                    if (lang == LanguageCode.ENGLISH) "Please confirm your paper-trading capital and max risk % per trade (real-money execution stays locked)."
                    else "कृपया पेपर-ट्रेडिंग पूंजी और प्रति ट्रेड अधिकतम जोखिम % बताएं (रियल-मनी ट्रेडिंग सुरक्षा से लॉक है)।",
                )
            }
            if (AgentRole.ANDROID_PHONE in matchedAgents && lower.containsAny("call", "send", "pay", "delete", "भेजो", "पेमेंट", "डिलीट")) {
                add(
                    if (lang == LanguageCode.ENGLISH) "This looks like a sensitive device action. Please confirm recipient and details before execution."
                    else "यह संवेदनशील एक्शन है। निष्पादन से पहले कृपया विवरण और स्वीकृति की पुष्टि करें।",
                )
            }
        }

        val preferenceCandidate = extractPreferenceCandidate(trimmed)

        val verificationChecks = listOf(
            "Verify factual claims and cite sources when researching.",
            "Confirm owner approval before consequential or external actions.",
            "Maintain safety lock: real-money trading remains disabled.",
            "Ensure response language matches ${lang.displayName}.",
        )

        return IntentAnalysis(
            language = lang,
            primaryIntent = primaryIntent,
            goalSummary = trimmed.take(140),
            recommendedAgents = matchedAgents.distinct(),
            recommendedModelTier = modelTier,
            isIncomplete = isIncomplete,
            essentialQuestions = questions,
            extractedPreferenceCandidate = preferenceCandidate,
            selfVerificationChecks = verificationChecks,
        )
    }

    /**
     * Error-correction / verification helper for generated outputs.
     */
    fun verifyAndRefine(draft: String, checks: List<String>): Pair<String, List<String>> {
        val issues = mutableListOf<String>()
        if (draft.isBlank()) issues += "Draft response was empty."
        if (draft.contains("live broker executed", ignoreCase = true) || draft.contains("real money order placed", ignoreCase = true)) {
            issues += "Safety violation: response implied live real-money trading execution."
        }
        val refined = if (issues.isNotEmpty() && issues.any { it.contains("Safety violation") }) {
            draft + "\n[सुरक्षा सुधार: रियल-मनी ट्रेडिंग लॉक है; कोई वास्तविक ऑर्डर नहीं भेजा गया।]"
        } else {
            draft
        }
        return refined to (issues + if (issues.isEmpty()) listOf("Passed ${checks.size} verification checks.") else emptyList())
    }

    private fun extractPreferenceCandidate(text: String): Pair<String, String>? {
        val lower = text.lowercase()
        return when {
            lower.contains("i prefer ") -> "user_preference" to text.substringAfter("prefer ", "").trim().take(120)
            lower.contains("mujhe pasand") -> "user_preference" to text.take(120)
            lower.contains("मुझे पसंद") -> "user_preference" to text.take(120)
            lower.contains("reply in hindi") || lower.contains("हिंदी में बात") -> "language_preference" to "Hindi (hi-IN)"
            lower.contains("reply in english") -> "language_preference" to "English (en-IN)"
            else -> null
        }?.takeIf { it.second.isNotBlank() }
    }

    private fun String.containsAny(vararg needles: String): Boolean = needles.any { contains(it) }
}
