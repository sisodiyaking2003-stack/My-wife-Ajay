package com.example.dhanno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dhanno.avatar.HolographicAvatar
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.operator.CompanionStyle
import com.example.dhanno.operator.NotificationFrequency
import com.example.dhanno.operator.ScreenDataRetention
import com.example.dhanno.operator.SoftwareProjectType
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompanionControlsTabContent(viewModel: BrainViewModel) {
    val companion by viewModel.companionState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val mood by viewModel.currentMood.collectAsStateWithLifecycle()
    val avatarStyle by viewModel.avatarStyle.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HolographicAvatar(voiceState = voiceState, emotion = mood.detected, style = avatarStyle, size = 140.dp)
                    Text("DHANNO AI Companion (AI Character — धन कवर से अलग वास्तविक पहचान सुरक्षित)", style = MaterialTheme.typography.labelSmall)
                    Text("Activity: ${companion.currentActivity}", fontWeight = FontWeight.Bold)
                    Text("Why: ${companion.currentReason}", style = MaterialTheme.typography.bodySmall)
                    companion.blockedReason?.let { Text("Blocked: $it", color = AmberWarn, style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Companion Controls", fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Quiet Mode")
                        Switch(checked = companion.quietMode, onCheckedChange = viewModel::setCompanionQuietMode)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Mute Voice")
                        Switch(checked = companion.muted, onCheckedChange = viewModel::setCompanionMuted)
                    }
                    Text("Speaking Speed: ${"%.1f".format(companion.speakingRate)}x", style = MaterialTheme.typography.labelMedium)
                    Slider(value = companion.speakingRate, onValueChange = viewModel::setCompanionSpeakingRate, valueRange = 0.6f..1.6f)
                    Text("Notification Frequency:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NotificationFrequency.entries.forEach { freq ->
                            FilterChip(selected = companion.notificationFrequency == freq, onClick = { viewModel.setNotificationFrequency(freq) }, label = { Text(freq.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    Text("Conversation Style:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompanionStyle.entries.forEach { st ->
                            FilterChip(selected = companion.style == st, onClick = { viewModel.setCompanionStyle(st) }, label = { Text(st.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.setCompanionPaused(!companion.paused) }) { Text(if (companion.paused) "Resume" else "Pause") }
                        OutlinedButton(onClick = viewModel::stopSpeaking) { Text("Stop Voice") }
                        Button(onClick = viewModel::triggerEmergencyStop) { Text("Emergency Stop") }
                    }
                    Text("Note: Respects Android OS limits — background work cannot survive force-stop, shutdown, or revoked permissions.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenGuardTabContent(viewModel: BrainViewModel) {
    val cfg by viewModel.screenGuardConfig.collectAsStateWithLifecycle()
    val lastAnalysis by viewModel.lastScreenAnalysis.collectAsStateWithLifecycle()
    var samplePkg by remember { mutableStateOf("com.android.chrome") }
    var sampleText by remember { mutableStateOf("Error: Connection timed out. Retry button visible.") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Screen Understanding Guard", fontWeight = FontWeight.Bold)
                    Text("OFF by default. Uses explicit AccessibilityService / MediaProjection opt-in only. Zero hidden surveillance, keylogging, or credential reading.", style = MaterialTheme.typography.bodySmall)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (cfg.activeSharingIndicator) "ACTIVE SHARING INDICATOR ON" else "Screen Access OFF", color = if (cfg.activeSharingIndicator) AmberWarn else EmeraldOk, fontWeight = FontWeight.Bold)
                        Switch(checked = cfg.globalEnabled, onCheckedChange = viewModel::setScreenUnderstandingEnabled, modifier = Modifier.testTag("screen_guard_global_switch"))
                    }
                    Text("Retention Policy:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScreenDataRetention.entries.forEach { ret ->
                            FilterChip(selected = cfg.retention == ret, onClick = { viewModel.setScreenRetention(ret) }, label = { Text(ret.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    Text("Per-App Allowlist:", style = MaterialTheme.typography.labelMedium)
                    listOf("com.android.chrome" to "Chrome", "com.google.android.apps.maps" to "Maps", "com.whatsapp" to "WhatsApp").forEach { (pkg, label) ->
                        val allowed = pkg in cfg.allowedPackages
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("$label ($pkg)", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = allowed, onCheckedChange = { viewModel.setScreenAppAllowed(pkg, it) })
                        }
                    }
                    OutlinedButton(onClick = viewModel::stopScreenAccess, modifier = Modifier.fillMaxWidth().testTag("screen_guard_stop")) {
                        Text("STOP SCREEN ACCESS IMMEDIATELY", color = RoseDanger, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Test Context Analyzer (Dry Run)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = samplePkg, onValueChange = { samplePkg = it }, label = { Text("App Package") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = sampleText, onValueChange = { sampleText = it }, label = { Text("Sample Visible Text") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { viewModel.analyzeSampleScreen(samplePkg, sampleText) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Analyze Screen Snapshot")
                    }
                    lastAnalysis?.let { a ->
                        Text(
                            if (a.blockedSensitive) "BLOCKED SENSITIVE SCREEN: ${a.contextSummary}" else a.contextSummary,
                            color = if (a.blockedSensitive) RoseDanger else EmeraldOk,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("Next: ${a.recommendedNextAction}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoftwareFactoryTabContent(viewModel: BrainViewModel) {
    val workspaces by viewModel.factoryBlueprints.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("Ajay Business Portal") }
    var type by remember { mutableStateOf(SoftwareProjectType.BUSINESS_WEBSITE) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Software Factory Workspace", fontWeight = FontWeight.Bold)
                    Text("Generate isolated multi-file project blueprints, tests & security checklists before touching stable production code.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoftwareProjectType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    Button(onClick = { viewModel.generateFactoryBlueprint(name, type) }, modifier = Modifier.fillMaxWidth().testTag("factory_generate_button")) {
                        Text("Generate Project Blueprint")
                    }
                }
            }
        }
        items(workspaces, key = { it.id }) { bp ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${bp.name} [${bp.type.label}]", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.deleteFactoryBlueprint(bp.id) }) { Text("Delete", color = RoseDanger) }
                    }
                    Text("Stack: ${bp.stackSummary}", style = MaterialTheme.typography.bodySmall)
                    Text("Files:\n${bp.fileTree.joinToString("\n") { "  • $it" }}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text("Tests: ${bp.testChecklist.joinToString(" • ")}", style = MaterialTheme.typography.labelSmall, color = EmeraldOk)
                    Text(bp.deploymentNote, style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                }
            }
        }
    }
}

@Composable
fun ModelRouterTabContent(viewModel: BrainViewModel) {
    val routes by viewModel.modelRoutes.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Model Routing & Cost Matrix", fontWeight = FontWeight.Bold)
                    Text("Provider-independent routing with automatic offline/low-cost fallback. Never pretends cloud models run offline.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(routes, key = { it.taskCategory }) { r ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(r.taskCategory, fontWeight = FontWeight.Bold)
                    Text("Primary: ${r.primaryModel} → Fallback: ${r.fallbackModel}", style = MaterialTheme.typography.labelMedium)
                    Text("Offline Option: ${r.localOfflineOption}", style = MaterialTheme.typography.labelSmall, color = EmeraldOk)
                    Text("Cost: ${r.estimatedCostLabel} • Status: ${r.status.label}", style = MaterialTheme.typography.labelSmall, color = if (r.status == ServiceStatus.OPERATIONAL) EmeraldOk else AmberWarn)
                }
            }
        }
    }
}
