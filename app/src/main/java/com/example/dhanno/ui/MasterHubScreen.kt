package com.example.dhanno.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dhanno.avatar.AvatarStyle
import com.example.dhanno.avatar.HolographicAvatar
import com.example.dhanno.core.AutonomousMode
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

enum class HubSection(val label: String) {
    OWNER_CONTROL("Owner Control"),
    AVATAR_VOICE("Avatar & Voice"),
    PHONE("Phone Assistant"),
    STUDIO("Creative Studio"),
    API_PLUGINS("API & Plugins"),
    SECURITY_DIAG("Security & Repair"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MasterHubScreen(
    viewModel: BrainViewModel,
    onOpenFutureCenter: () -> Unit,
    onOpenEcosystemCenter: () -> Unit = onOpenFutureCenter,
    onOpenOperator: () -> Unit = onOpenEcosystemCenter,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var activeSection by remember { mutableStateOf(HubSection.OWNER_CONTROL) }
    val mood by viewModel.currentMood.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val operatingMode by viewModel.operatingMode.collectAsStateWithLifecycle()
    val memoryEnabled by viewModel.memoryEnabled.collectAsStateWithLifecycle()
    val ownerToggles by viewModel.ownerToggles.collectAsStateWithLifecycle()
    val costBudget by viewModel.costBudget.collectAsStateWithLifecycle()
    val restorePoints by viewModel.restorePoints.collectAsStateWithLifecycle()
    val permissionHistory by viewModel.permissionHistory.collectAsStateWithLifecycle()
    val avatarStyle by viewModel.avatarStyle.collectAsStateWithLifecycle()
    val selectedModel by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val ttsReady by viewModel.ttsReady.collectAsStateWithLifecycle()
    val lastAssistantPlan by viewModel.lastAssistantPlan.collectAsStateWithLifecycle()
    val lastStoryboard by viewModel.lastStoryboard.collectAsStateWithLifecycle()
    val lastApiTest by viewModel.lastApiTestResult.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HubSection.entries.forEach { section ->
                FilterChip(
                    selected = activeSection == section,
                    onClick = { activeSection = section },
                    label = { Text(section.label) },
                    modifier = Modifier.testTag("hub_tab_${section.name.lowercase()}"),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (activeSection) {
                HubSection.OWNER_CONTROL -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Owner Control Center (स्वामी नियंत्रण केंद्र)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Owner: Ajay Sisodiya • DHANNO plans & executes permitted steps. Owner retains final authority over permissions, OTPs, financial actions & private data.", style = MaterialTheme.typography.bodySmall)
                                Text("Autonomous Operating Mode:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AutonomousMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = operatingMode == mode,
                                            onClick = { viewModel.setAutonomousMode(mode) },
                                            label = { Text(mode.hindiLabel, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("owner_mode_${mode.name.lowercase()}"),
                                        )
                                    }
                                }
                                Text(operatingMode.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Ecosystem Master Switches", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                val switchItems = listOf(
                                    Triple("Autonomous Mode", ownerToggles.autonomousModeEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(autonomousModeEnabled = v)) },
                                    Triple("Self-Upgrade Center", ownerToggles.selfUpgradeEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(selfUpgradeEnabled = v)) },
                                    Triple("API Discovery", ownerToggles.apiDiscoveryEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(apiDiscoveryEnabled = v)) },
                                    Triple("Plugin Installation", ownerToggles.pluginInstallEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(pluginInstallEnabled = v)) },
                                    Triple("Agent Creation", ownerToggles.agentCreationEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(agentCreationEnabled = v)) },
                                    Triple("Automatic Maintenance", ownerToggles.autoMaintenanceEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(autoMaintenanceEnabled = v)) },
                                    Triple("Cloud Sync (Firebase)", ownerToggles.cloudSyncEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(cloudSyncEnabled = v)) },
                                    Triple("Local Long-Term Memory", memoryEnabled) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(localMemoryEnabled = v)) },
                                    Triple("Require Update Approval", ownerToggles.requireApprovalForUpdates) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(requireApprovalForUpdates = v)) },
                                    Triple("Require Paid API Approval", ownerToggles.requireApprovalForPaidApis) { v: Boolean -> viewModel.updateOwnerToggles(ownerToggles.copy(requireApprovalForPaidApis = v)) },
                                )
                                switchItems.forEach { (label, checked, onChange) ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                        Switch(checked = checked, onCheckedChange = onChange)
                                    }
                                }
                                Text(
                                    "Cost & Limits: Est. $${"%.2f".format(costBudget.estimatedMonthlySpendUsd)} / Budget $${"%.2f".format(costBudget.monthlyBudgetUsd)} (Alert ${costBudget.alertThresholdPct}%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (costBudget.alerts.isEmpty()) EmeraldOk else AmberWarn,
                                )
                                Text("Live Real-Money Trading: HARD LOCKED OFF • OTPs/PINs/Passwords: NEVER read, stored, or treated as permission.", style = MaterialTheme.typography.labelSmall, color = RoseDanger)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!ownerToggles.emergencyStopActive) {
                                        OutlinedButton(
                                            onClick = viewModel::triggerEmergencyStop,
                                            modifier = Modifier.testTag("owner_emergency_stop"),
                                        ) { Text("EMERGENCY STOP", color = RoseDanger, fontWeight = FontWeight.Bold) }
                                    } else {
                                        Button(
                                            onClick = viewModel::clearEmergencyStop,
                                            modifier = Modifier.testTag("owner_clear_emergency_stop"),
                                        ) { Text("Clear Emergency Stop") }
                                    }
                                    val latestPoint = restorePoints.firstOrNull()
                                    if (latestPoint != null) {
                                        OutlinedButton(onClick = { viewModel.restoreVersionPoint(latestPoint.id) }) {
                                            Text("Restore Stable (${latestPoint.version})")
                                        }
                                    }
                                }
                                Button(onClick = onOpenOperator, modifier = Modifier.fillMaxWidth().testTag("owner_open_universal_operator")) {
                                    Text("Open Universal AI Operator (25 Agents & Screen Guard)")
                                }
                                OutlinedButton(onClick = onOpenEcosystemCenter, modifier = Modifier.fillMaxWidth().testTag("owner_open_ecosystem_center")) {
                                    Text("Open Self-Upgrade, API Market, Plugins & Code Lab")
                                }
                                OutlinedButton(onClick = onOpenFutureCenter, modifier = Modifier.fillMaxWidth().testTag("owner_open_upgrade_center")) {
                                    Text("Open All Modules & Future Registry (9 Statuses)")
                                }
                            }
                        }
                    }

                    item {
                        val runtimePerms = listOf(
                            "Microphone" to Manifest.permission.RECORD_AUDIO,
                            "Camera" to Manifest.permission.CAMERA,
                            "Location" to Manifest.permission.ACCESS_FINE_LOCATION,
                            "Contacts" to Manifest.permission.READ_CONTACTS,
                        )
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Android OS Permission Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                runtimePerms.forEach { (name, perm) ->
                                    val granted = ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
                                    Text(
                                        "$name: ${if (granted) "GRANTED" else "NOT GRANTED (manage in OS Settings)"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (granted) EmeraldOk else AmberWarn,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("open_app_permissions_settings"),
                                ) { Text("Manage / Revoke Permissions in Android Settings") }
                            }
                        }
                    }

                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Permission Change History (${permissionHistory.size})", fontWeight = FontWeight.Bold)
                                if (permissionHistory.isEmpty()) {
                                    Text("No runtime consent changes yet.", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    permissionHistory.take(8).forEach { entry ->
                                        Text(entry, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                HubSection.AVATAR_VOICE -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                HolographicAvatar(
                                    voiceState = voiceState,
                                    emotion = mood.detected,
                                    style = avatarStyle,
                                    size = 190.dp,
                                )
                                Text(
                                    "धन्नो एआई डिजिटल साथी • असली पारिवारिक रिश्तों का सम्मान करते हुए",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AvatarStyle.entries.forEach { st ->
                                        FilterChip(
                                            selected = avatarStyle == st,
                                            onClick = { viewModel.setAvatarStyle(st) },
                                            label = { Text(st.label) },
                                            modifier = Modifier.testTag("avatar_style_${st.name.lowercase()}"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        var speakText by remember { mutableStateOf("नमस्ते अजय जी! मैं धन्नो एआई हूँ। आज का काम शुरू करें?") }
                        var rate by remember { mutableFloatStateOf(1.0f) }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Hindi Voice Assistant (hi-IN TTS)", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    if (ttsReady) "Device Hindi TTS Engine ready." else "Tap 'Init TTS' to initialize Android Hindi voice output. Live Gemini microphone voice requires RECORD_AUDIO + new APK.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ttsReady) EmeraldOk else AmberWarn,
                                )
                                OutlinedTextField(
                                    value = speakText,
                                    onValueChange = { speakText = it },
                                    label = { Text("Text for DHANNO to speak") },
                                    modifier = Modifier.fillMaxWidth().testTag("voice_speak_input"),
                                )
                                Text("Speech Rate: ${"%.1f".format(rate)}x", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = rate,
                                    onValueChange = {
                                        rate = it
                                        viewModel.updateSpeechRate(it)
                                    },
                                    valueRange = 0.6f..1.6f,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = viewModel::initializeVoiceTts, modifier = Modifier.testTag("voice_init_button")) {
                                        Text("Init TTS")
                                    }
                                    Button(onClick = { viewModel.speakWithDhanno(speakText) }, modifier = Modifier.testTag("voice_speak_button")) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Speak Hindi")
                                    }
                                    OutlinedButton(onClick = viewModel::stopSpeaking, modifier = Modifier.testTag("voice_stop_button")) {
                                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }
                }

                HubSection.PHONE -> {
                    item {
                        var cmd by remember { mutableStateOf("") }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Permission-Based Phone Assistant", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Safe launcher intents only. Calls, SMS, payments & screen-reading require explicit user confirmation and Android permissions — never bypassed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = cmd,
                                    onValueChange = { cmd = it },
                                    label = { Text("Command (e.g. open maps, call office)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("phone_command_input"),
                                )
                                Button(
                                    onClick = {
                                        viewModel.planPhoneCommand(cmd)
                                        cmd = ""
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("phone_plan_button"),
                                ) { Text("Analyze & Plan Safely") }

                                val plan = lastAssistantPlan
                                if (plan != null) {
                                    Surface(
                                        color = if (plan.requiresConfirmation) AmberWarn.copy(alpha = 0.16f) else EmeraldOk.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(plan.actionType, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                            Text(plan.message, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val quickApps = listOf(
                            "Google Maps" to "com.google.android.apps.maps",
                            "YouTube" to "com.google.android.youtube",
                            "Chrome" to "com.android.chrome",
                            "Gmail" to "com.google.android.gm",
                            "WhatsApp" to "com.whatsapp",
                        )
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Quick App Launchers (if installed)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    quickApps.forEach { (label, pkg) ->
                                        OutlinedButton(onClick = { viewModel.launchPermittedApp(context, pkg, label) }) {
                                            Icon(Icons.Filled.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(label)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val history = viewModel.getPhoneAssistantHistory()
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Task History (${history.size})", fontWeight = FontWeight.Bold)
                                if (history.isEmpty()) {
                                    Text("No commands run yet.", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    history.takeLast(6).reversed().forEach {
                                        Text(it, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                HubSection.STUDIO -> {
                    item {
                        var topic by remember { mutableStateOf("DHANNO AI daily productivity guide") }
                        var ratio by remember { mutableStateOf("16:9") }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.MovieCreation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Photo & Video Creative Studio", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Storyboard & Hindi SRT subtitle generation work 100% locally. Cloud image/video rendering requires Firebase Blaze or external paid provider keys (never enabled without consent).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarn,
                                )
                                OutlinedTextField(
                                    value = topic,
                                    onValueChange = { topic = it },
                                    label = { Text("Topic / Scene Prompt") },
                                    modifier = Modifier.fillMaxWidth().testTag("studio_topic_input"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("16:9", "9:16").forEach { r ->
                                        FilterChip(selected = ratio == r, onClick = { ratio = r }, label = { Text(r) })
                                    }
                                }
                                Button(
                                    onClick = { viewModel.generateVideoStoryboard(topic, ratio) },
                                    modifier = Modifier.fillMaxWidth().testTag("studio_generate_storyboard_button"),
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Generate Storyboard & Hindi SRT")
                                }
                            }
                        }
                    }

                    val board = lastStoryboard
                    if (board != null) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Storyboard: ${board.title} (${board.aspectRatio})", fontWeight = FontWeight.Bold)
                                    board.scenes.forEach { scene ->
                                        Text("${scene.index}. [${scene.durationSec}s] ${scene.captionHindi}", style = MaterialTheme.typography.bodyMedium)
                                        Text("Visual: ${scene.visualPrompt}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    HorizontalDivider()
                                    Text("SRT Subtitles", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                    Text(board.srtSubtitles, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                HubSection.API_PLUGINS -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Api, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Central API & Gemini Model Manager", style = MaterialTheme.typography.titleMedium)
                                }
                                Text("Select primary Gemini model (runtime configurable):", style = MaterialTheme.typography.labelMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    viewModel.availableGeminiModels.forEach { modelId ->
                                        FilterChip(
                                            selected = selectedModel == modelId,
                                            onClick = { viewModel.selectGeminiModel(modelId) },
                                            label = { Text(modelId, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("model_chip_$modelId"),
                                        )
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = viewModel::testGeminiConnection, modifier = Modifier.testTag("test_gemini_api_button")) {
                                        Text("Test Gemini")
                                    }
                                    listOf("Web Search", "Maps", "Image API", "Video API").forEach { api ->
                                        OutlinedButton(onClick = { viewModel.testExternalAdapterStatus(api) }) {
                                            Text("Check $api")
                                        }
                                    }
                                }
                                val testMsg = lastApiTest
                                if (testMsg != null) {
                                    Text(testMsg, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                }
                                Text(
                                    "Security Rule: Never store secret keys in client source code. Use AI Studio Secrets / backend .env.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn,
                                )
                            }
                        }
                    }

                    item { Text("Plugin Manager (${plugins.size})", style = MaterialTheme.typography.titleMedium) }
                    items(plugins, key = { it.id }) { p ->
                        val locked = p.id == "plugin.trading.broker_bridge"
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${p.name} (v${p.version})", fontWeight = FontWeight.Bold)
                                    Text(p.description, style = MaterialTheme.typography.bodySmall)
                                    Text("Requires: ${p.requiredConfigKeys.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                                }
                                Spacer(Modifier.width(8.dp))
                                if (locked) {
                                    Icon(Icons.Filled.Lock, contentDescription = "Hard locked", tint = RoseDanger)
                                } else {
                                    Switch(
                                        checked = p.enabled,
                                        onCheckedChange = { viewModel.togglePluginEnabled(p.id, it) },
                                        modifier = Modifier.testTag("plugin_switch_${p.id}"),
                                    )
                                }
                            }
                        }
                    }
                }

                HubSection.SECURITY_DIAG -> {
                    item {
                        var prefConsent by remember { mutableStateOf(viewModel.hasUserConsent("preference_learning")) }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Security, Privacy & Consent Center", style = MaterialTheme.typography.titleMedium)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Allow Preference Learning", modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = prefConsent,
                                        onCheckedChange = {
                                            prefConsent = it
                                            viewModel.setUserConsent("preference_learning", it)
                                        },
                                    )
                                }
                                Text(
                                    "Hard-Locked Safety Rules: Live trading OFF • Silent self-edits OFF • Private memories excluded from cloud/export • Audit logs append-only.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldOk,
                                )
                            }
                        }
                    }

                    item {
                        val errs = remember(auditLogs.size) { viewModel.recentDiagnosticErrors() }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Maintenance, Backup & Diagnostics", style = MaterialTheme.typography.titleMedium)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = viewModel::exportBackup) { Text("Export Backup") }
                                    OutlinedButton(onClick = viewModel::syncPendingQueue) { Text("Retry Sync Queue") }
                                    OutlinedButton(onClick = viewModel::runSelfImprovementScan) { Text("Run Health Scan") }
                                    OutlinedButton(onClick = onOpenFutureCenter) { Text("Upgrade Center") }
                                }
                                if (errs.isEmpty()) {
                                    Text("No recent errors or warnings recorded.", style = MaterialTheme.typography.labelMedium, color = EmeraldOk)
                                } else {
                                    errs.forEach { line ->
                                        Text(line, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = AmberWarn)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
