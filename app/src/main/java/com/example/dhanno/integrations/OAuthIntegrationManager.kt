package com.example.dhanno.integrations

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class OAuthConnectorStatus(
    val id: String,
    val providerName: String,
    val requiredScopes: List<String>,
    val status: ServiceStatus,
    val connected: Boolean,
    val supportedModeNote: String,
    val setupInstructions: String,
    val lastPkceState: String? = null,
)

data class PkceSessionChallenge(
    val providerId: String,
    val stateToken: String,
    val codeChallengeS256: String,
    val scopes: List<String>,
)

/**
 * Secure OAuth Integration Framework for Gmail & WhatsApp-supported workflows.
 * - Uses genuine SecureRandom PKCE (S256) challenge generation for OAuth 2.0 authorization.
 * - Stores ZERO client secrets, access tokens, or fake logged-in states.
 * - WhatsApp uses official user-confirmed deep-link/Intent composition (no unauthorized reading).
 */
class OAuthIntegrationManager {
    private val _connectors = MutableStateFlow(
        listOf(
            OAuthConnectorStatus(
                id = "oauth_gmail",
                providerName = "Gmail (Google OAuth 2.0)",
                requiredScopes = listOf(
                    "https://www.googleapis.com/auth/gmail.readonly",
                    "https://www.googleapis.com/auth/gmail.compose",
                ),
                status = ServiceStatus.UNCONFIGURED_EXTERNAL,
                connected = false,
                supportedModeNote = "Least-privilege readonly + draft compose scopes (never auto-sends without approval).",
                setupInstructions = "Requires Google Cloud OAuth Consent Screen + AI Studio OAuth setup with Gmail scopes.",
            ),
            OAuthConnectorStatus(
                id = "oauth_whatsapp",
                providerName = "WhatsApp Supported Integration",
                requiredScopes = listOf("android.intent.ACTION_VIEW (user-confirmed draft)"),
                status = ServiceStatus.OPERATIONAL,
                connected = true,
                supportedModeNote = "Uses official wa.me / Android Intent draft composer. Never reads other apps' private chats.",
                setupInstructions = "For automated Business messaging, configure Meta WhatsApp Business Cloud API + backend token.",
            ),
        ),
    )
    val connectors: StateFlow<List<OAuthConnectorStatus>> = _connectors.asStateFlow()

    /**
     * Generates a cryptographically strong PKCE S256 challenge + CSRF state token (never logs verifier).
     */
    fun preparePkceChallenge(providerId: String): BrainResult<PkceSessionChallenge> {
        val connector = _connectors.value.firstOrNull { it.id == providerId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "OAuth connector $providerId not found.")
        val random = SecureRandom()
        val verifierBytes = ByteArray(32).also { random.nextBytes(it) }
        val verifier = encodeBase64Url(verifierBytes)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = encodeBase64Url(digest)
        val stateBytes = ByteArray(16).also { random.nextBytes(it) }
        val state = encodeBase64Url(stateBytes)

        _connectors.value = _connectors.value.map {
            if (it.id == providerId) it.copy(lastPkceState = state) else it
        }
        return BrainResult.Success(
            PkceSessionChallenge(
                providerId = providerId,
                stateToken = state,
                codeChallengeS256 = challenge,
                scopes = connector.requiredScopes,
            ),
        )
    }

    /**
     * Opens official user-confirmed WhatsApp draft composer (no background sending or scraping).
     */
    fun openWhatsAppDraft(context: Context, phoneDigits: String, message: String): BrainResult<String> {
        val cleanPhone = phoneDigits.filter { it.isDigit() }
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val uriStr = if (cleanPhone.isNotEmpty()) {
            "https://wa.me/$cleanPhone?text=$encodedMsg"
        } else {
            "https://wa.me/?text=$encodedMsg"
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            BrainResult.Success("Opened WhatsApp draft composer for owner confirmation.")
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Could not open WhatsApp: ${ex.message}", cause = ex)
        }
    }

    /**
     * Opens official user-confirmed Gmail / email compose Intent.
     */
    fun openEmailDraft(context: Context, recipient: String, subject: String, body: String): BrainResult<String> {
        return runCatching {
            val uri = Uri.parse("mailto:${Uri.encode(recipient.trim())}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            BrainResult.Success("Opened email compose draft for owner confirmation.")
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "No email app available: ${ex.message}", cause = ex)
        }
    }

    private fun encodeBase64Url(bytes: ByteArray): String = runCatching {
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }.getOrElse {
        // Pure JVM fallback if android.util.Base64 isn't mocked
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
