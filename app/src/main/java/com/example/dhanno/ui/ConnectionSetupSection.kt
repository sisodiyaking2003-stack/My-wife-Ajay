package com.example.dhanno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dhanno.firebase.ConnectionSetupHelper
import com.example.dhanno.firebase.GoogleSignInButton
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger
import kotlinx.coroutines.launch

/**
 * Easy in-app "Firebase & Server Connect / Update Hub".
 * Gives Ajay 1-tap copy for Package ID, SHA-1, SHA-256, 1-tap Firebase Console launch,
 * live status checks, Google Sign-In/retry, and optional backend server URL updates.
 */
@Composable
fun ConnectionSetupCard(
    isSignedIn: Boolean,
    onSignInSuccess: () -> Unit = {},
    onNotify: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var diagnostics by remember { mutableStateOf(ConnectionSetupHelper.collectDiagnostics(context)) }
    var backendUrl by remember { mutableStateOf(diagnostics.customBackendUrl) }
    var pingResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var isTesting by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("connection_setup_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = if (isSignedIn) EmeraldOk else MaterialTheme.colorScheme.primary,
                    )
                    Text("Easy Connect & Update Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = {
                        diagnostics = ConnectionSetupHelper.collectDiagnostics(context)
                        onNotify("Connection status refreshed.")
                    },
                    modifier = Modifier.testTag("refresh_connection_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh connection diagnostics")
                }
            }

            // Live status checklist
            StatusCheckRow("Firebase Project", diagnostics.firebaseProjectId, diagnostics.isFirebaseInitialized)
            StatusCheckRow("Google Sign-In Config", if (diagnostics.hasWebClientId) "Web Client Ready" else "Missing", diagnostics.hasWebClientId)
            StatusCheckRow("App Check Key", if (diagnostics.hasRecaptchaKey) "reCAPTCHA Configured" else "Debug Only", diagnostics.hasRecaptchaKey)
            StatusCheckRow(
                "Account Status",
                if (isSignedIn) "Connected (${diagnostics.signedInEmail ?: "Google"})" else "Local / Offline Mode (No Sign-In)",
                isSignedIn,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Text(
                text = "आसानी से Firebase से जोड़ने के लिए (Copy-Paste Ready):",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )

            CopyableInfoRow(
                label = "Package / Application ID",
                value = diagnostics.applicationId,
                testTag = "copy_package_id_button",
                onCopy = {
                    ConnectionSetupHelper.copyToClipboard(context, "Application ID", diagnostics.applicationId)
                    onNotify("Application ID copied!")
                },
            )
            CopyableInfoRow(
                label = "SHA-1 Fingerprint",
                value = diagnostics.signingSha1,
                testTag = "copy_sha1_button",
                onCopy = {
                    ConnectionSetupHelper.copyToClipboard(context, "SHA-1", diagnostics.signingSha1)
                    onNotify("SHA-1 fingerprint copied!")
                },
            )
            CopyableInfoRow(
                label = "SHA-256 Fingerprint",
                value = diagnostics.signingSha256,
                testTag = "copy_sha256_button",
                onCopy = {
                    ConnectionSetupHelper.copyToClipboard(context, "SHA-256", diagnostics.signingSha256)
                    onNotify("SHA-256 fingerprint copied!")
                },
            )

            Text(
                text = diagnostics.isGoogleClientMatchedHint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { ConnectionSetupHelper.openFirebaseConsole(context, diagnostics.firebaseProjectId) },
                    modifier = Modifier.weight(1f).testTag("open_firebase_console_button"),
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Firebase Console")
                }
            }

            if (!isSignedIn) {
                GoogleSignInButton(
                    onAuthSuccess = {
                        diagnostics = ConnectionSetupHelper.collectDiagnostics(context)
                        onNotify("Google Sign-In सफल! Live Gemini और Firestore सक्रिय।")
                        onSignInSuccess()
                    },
                    onAuthError = { err ->
                        onNotify("Sign-In failed: $err — नीचे SHA-1 को Firebase Console में जोड़कर फिर कोशिश करें।")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Text(
                text = "Optional Backend Server URL (Update / Test)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = backendUrl,
                onValueChange = { backendUrl = it },
                placeholder = { Text("https://your-dhanno-backend.example.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("backend_url_input"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        if (ConnectionSetupHelper.saveBackendUrl(context, backendUrl)) {
                            diagnostics = ConnectionSetupHelper.collectDiagnostics(context)
                            onNotify(if (backendUrl.isBlank()) "Backend URL cleared." else "Backend URL saved!")
                        } else {
                            onNotify("URL https:// या http:// से शुरू होना चाहिए।")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("save_backend_url_button"),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save URL")
                }
                OutlinedButton(
                    onClick = {
                        if (isTesting) return@OutlinedButton
                        isTesting = true
                        scope.launch {
                            pingResult = ConnectionSetupHelper.pingBackendUrl(backendUrl)
                            isTesting = false
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("test_backend_url_button"),
                ) {
                    Text(if (isTesting) "Testing..." else "Test Server")
                }
            }
            pingResult?.let { (ok, msg) ->
                Surface(
                    color = (if (ok) EmeraldOk else RoseDanger).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        color = if (ok) EmeraldOk else RoseDanger,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCheckRow(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = if (ok) "Ready" else "Pending",
                tint = if (ok) EmeraldOk else AmberWarn,
                modifier = Modifier.size(16.dp),
            )
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        Text(value, style = MaterialTheme.typography.labelMedium, color = if (ok) EmeraldOk else AmberWarn)
    }
}

@Composable
private fun CopyableInfoRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            IconButton(onClick = onCopy, modifier = Modifier.testTag(testTag)) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
            }
        }
    }
}
