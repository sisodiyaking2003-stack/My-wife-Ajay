package com.example.dhanno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.firebase.ConnectionSetupHelper
import com.example.dhanno.firebase.GoogleSignInButton
import com.example.dhanno.firebase.attemptAutoSignIn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

/**
 * Auth-gated Google Sign-In screen protecting Cloud Firestore owner memory and live Gemini AI Logic.
 * Includes a seamless "Local / Offline Mode" entry so the owner can always use all 21 local modules
 * and 12 AI agents immediately, plus 1-tap copy for Package ID / SHA-1 to link Firebase anytime.
 */
@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onContinueLocal: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val diagnostics = remember(context) { ConnectionSetupHelper.collectDiagnostics(context) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var showSetupHelp by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = { /* Keep interactive Sign-In and Local Mode buttons visible */ },
            scope = scope,
        )
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.size(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "DHANNO AI",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                Text(
                    text = "${DhannoConfig.AI_NAME} • ${DhannoConfig.AI_NAME_HINDI}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Master Brain for ${DhannoConfig.OWNER_NAME_HINDI} (${DhannoConfig.OWNER_NAME}) • धर्मपत्नी: ${DhannoConfig.WIFE_NAME_HINDI}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "सुरक्षित Firebase प्रवेश (Zero-Trust Security)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "• Live Gemini AI Logic + App Check सुरक्षा\n" +
                                "• Cloud Firestore में आपका निजी owner-scoped डेटा\n" +
                                "• सभी 21 मॉड्यूल और 12 AI एजेंट्स तैयार\n" +
                                "• निजी मेमोरी और लाइव ट्रेडिंग सुरक्षा लॉक सक्रिय",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        GoogleSignInButton(
                            onAuthSuccess = {
                                errorMessage = null
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                errorMessage = msg
                                showSetupHelp = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = onContinueLocal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("continue_local_mode_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Local / Offline Mode से शुरू करें")
                        }
                        TextButton(
                            onClick = { showSetupHelp = !showSetupHelp },
                            modifier = Modifier.align(Alignment.CenterHorizontally).testTag("toggle_setup_help_button"),
                        ) {
                            Text(if (showSetupHelp) "Firebase Setup Help छुपाएँ" else "जोड़ने में दिक्कत? Easy Setup Help खोलें")
                        }

                        if (showSetupHelp) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "बस 1 बार Firebase Console में ये जोड़ें:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text("Package: ${diagnostics.applicationId}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                    Text("SHA-1: ${diagnostics.signingSha1}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = {
                                                ConnectionSetupHelper.copyToClipboard(context, "SHA-1", diagnostics.signingSha1)
                                                infoMessage = "SHA-1 copy हो गया! Firebase Console में paste करें।"
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Copy SHA-1")
                                        }
                                        OutlinedButton(
                                            onClick = { ConnectionSetupHelper.openFirebaseConsole(context, diagnostics.firebaseProjectId) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Console")
                                        }
                                    }
                                }
                            }
                        }

                        infoMessage?.let { msg ->
                            Surface(
                                color = EmeraldOk.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(msg, color = EmeraldOk, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(10.dp))
                            }
                        }
                        errorMessage?.let { err ->
                            Surface(
                                color = RoseDanger.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag("auth_error_banner"),
                            ) {
                                Text(
                                    text = err,
                                    color = RoseDanger,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Local Mode में सभी 21 लोकल मॉड्यूल काम करते हैं। Google Sign-In के बाद लाइव Gemini और Cloud Sync अपने आप चालू हो जाएंगे।",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
