package com.example.dhanno.firebase

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val TAG = "ConnectionSetup"
private const val PREFS_NAME = "dhanno_connection_prefs"
private const val KEY_BACKEND_URL = "custom_backend_url"

data class ConnectionDiagnostics(
    val applicationId: String,
    val appVersion: String,
    val signingSha1: String,
    val signingSha256: String,
    val firebaseProjectId: String,
    val firestoreDatabaseId: String,
    val hasWebClientId: Boolean,
    val hasRecaptchaKey: Boolean,
    val isFirebaseInitialized: Boolean,
    val signedInEmail: String?,
    val customBackendUrl: String,
    val isGoogleClientMatchedHint: String,
)

/**
 * Easy self-service connection & diagnostics helper so the owner can inspect,
 * copy SHA-1/SHA-256, open Firebase Console, update optional backend URL,
 * and verify connectivity directly inside DHANNO AI without command-line tools.
 */
object ConnectionSetupHelper {

    fun loadBackendUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_BACKEND_URL, "").orEmpty()
    }

    internal fun getDefaultWebClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (id == 0) return null
        return context.getString(id).takeIf(String::isNotBlank)
    }

    fun saveBackendUrl(context: Context, url: String): Boolean {
        val cleaned = url.trim()
        if (cleaned.isNotEmpty() && !cleaned.startsWith("https://") && !cleaned.startsWith("http://")) {
            return false
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_BACKEND_URL, cleaned).apply()
        return true
    }

    fun clearBackendUrl(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_BACKEND_URL).apply()
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun openFirebaseConsole(context: Context, projectId: String) {
        val target = if (projectId.isNotBlank() && projectId != "Not configured") {
            "https://console.firebase.google.com/project/$projectId/settings/general"
        } else {
            "https://console.firebase.google.com/"
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { e ->
            Log.e(TAG, "Unable to open Firebase Console", e)
        }
    }

    fun collectDiagnostics(context: Context): ConnectionDiagnostics {
        val sha1 = readSigningFingerprint(context, "SHA-1")
        val sha256 = readSigningFingerprint(context, "SHA-256")
        val firebaseApp = runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseApp.getInstance()
        }.getOrNull()
        val projectId = firebaseApp?.options?.projectId.orEmpty().ifBlank { "Not configured" }
        val dbId = runCatching {
            val id = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
            if (id == 0) "" else context.getString(id)
        }.getOrDefault("")
        val hasWebClient = getDefaultWebClientId(context) != null
        val hasRecaptcha = runCatching {
            val id = context.resources.getIdentifier("recaptcha_site_key", "string", context.packageName)
            id != 0 && context.getString(id).isNotBlank()
        }.getOrDefault(false)
        val email = runCatching { Firebase.auth.currentUser?.email ?: Firebase.auth.currentUser?.displayName }.getOrNull()
        val backendUrl = loadBackendUrl(context)

        val hint = if (projectId != "Not configured" && hasWebClient) {
            "Firebase config जुड़ी है। यदि Google Sign-In cancel हो, तो नीचे दिए SHA-1 व SHA-256 को Firebase Console → Project Settings → ${BuildConfig.APPLICATION_ID} में जोड़ें।"
        } else {
            "Firebase config अधूरी है। Local / Offline मोड पूरी तरह काम कर रहा है।"
        }

        return ConnectionDiagnostics(
            applicationId = BuildConfig.APPLICATION_ID,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            signingSha1 = sha1,
            signingSha256 = sha256,
            firebaseProjectId = projectId,
            firestoreDatabaseId = dbId.ifBlank { "Not set" },
            hasWebClientId = hasWebClient,
            hasRecaptchaKey = hasRecaptcha,
            isFirebaseInitialized = firebaseApp != null,
            signedInEmail = email,
            customBackendUrl = backendUrl,
            isGoogleClientMatchedHint = hint,
        )
    }

    /**
     * Checks live reachability of an optional self-hosted DHANNO backend URL (`/health` or base URL).
     */
    suspend fun pingBackendUrl(rawUrl: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isEmpty()) return@withContext false to "Backend URL खाली है (optional)।"
        if (!cleaned.startsWith("https://") && !cleaned.startsWith("http://")) {
            return@withContext false to "URL https:// या http:// से शुरू होना चाहिए।"
        }
        val target = if (cleaned.endsWith("/health")) cleaned else "$cleaned/health"
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder().url(target).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "Backend connected! (HTTP ${resp.code})"
                } else {
                    false to "Server responded HTTP ${resp.code}. URL जाँचें।"
                }
            }
        } catch (e: Exception) {
            false to "Connection failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
    }

    @Suppress("DEPRECATION")
    private fun readSigningFingerprint(context: Context, algorithm: String): String {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return "Unavailable"

            val digest = MessageDigest.getInstance(algorithm).digest(certBytes)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read $algorithm fingerprint", e)
            "Unavailable"
        }
    }
}
