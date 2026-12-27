package com.example.dhanno.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dhanno.avatar.AvatarStyle
import com.example.dhanno.avatar.HolographicAvatar
import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.AutonomousMode
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.EmotionSnapshot
import com.example.dhanno.core.MemoryRecord
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.core.TaskStatus
import com.example.dhanno.engines.VoiceSessionState
import com.example.dhanno.expansion.FeatureStatus
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.dhanno.viewmodel.ConsoleChatMessage
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

@Composable
fun PlaceholderNoticeBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("firebase_placeholder_notice"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Info, contentDescription = "Notice", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
fun StatusPill(status: ServiceStatus) {
    val color = when (status) {
        ServiceStatus.OPERATIONAL -> EmeraldOk
        ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED -> AmberWarn
        ServiceStatus.UNCONFIGURED_EXTERNAL -> MaterialTheme.colorScheme.secondary
        ServiceStatus.SAFETY_LOCKED -> RoseDanger
    }
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun BrainChatTab(
    messages: List<ConsoleChatMessage>,
    currentMood: EmotionSnapshot,
    isProcessing: Boolean,
    isOnline: Boolean,
    statusBanner: String,
    onSend: (String) -> Unit,
    onToggleOnline: () -> Unit,
    voiceState: VoiceSessionState = VoiceSessionState.IDLE,
    avatarStyle: AvatarStyle = AvatarStyle.CYAN_HOLO,
) {
    var input by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var speechStatus by remember { mutableStateOf("") }
    val context = LocalContext.current
    val speechAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    DisposableEffect(context, speechAvailable) {
        if (speechAvailable) {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    speechStatus = "सुन रही हूँ… हिंदी में बोलें।"
                }
                override fun onBeginningOfSpeech() { isListening = true }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { isListening = false; speechStatus = "आवाज़ समझ रही हूँ…" }
                override fun onError(error: Int) {
                    isListening = false
                    speechStatus = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "माइक्रोफोन अनुमति नहीं मिली।"
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "आवाज़ समझ नहीं आई। फिर कोशिश करें।"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "वॉइस सेवा व्यस्त है। थोड़ी देर बाद कोशिश करें।"
                        else -> "वॉइस पहचान में समस्या हुई (कोड $error)। टेक्स्ट से भी लिख सकते हैं।"
                    }
                }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    val recognized = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (recognized.isNotBlank()) {
                        input = recognized
                        speechStatus = "पहचाना गया। भेजने से पहले टेक्स्ट जाँच लें।"
                    } else {
                        speechStatus = "कोई शब्द नहीं मिला। फिर कोशिश करें।"
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        } else {
            speechStatus = "इस डिवाइस पर Speech Recognition सेवा उपलब्ध नहीं है।"
        }
        onDispose {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
            isListening = false
        }
    }

    fun startHindiRecognition() {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            speechStatus = "Speech Recognition सेवा उपलब्ध नहीं है।"
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                isListening = false
                speechStatus = "माइक शुरू नहीं हो पाया: ${it.localizedMessage ?: "अज्ञात त्रुटि"}"
            }
    }

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startHindiRecognition()
        else speechStatus = "माइक्रोफोन अनुमति अस्वीकार हुई। आप टेक्स्ट टाइप कर सकते हैं।"
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Spacer(Modifier.height(6.dp))
        PlaceholderNoticeBanner(statusBanner)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HolographicAvatar(
                    voiceState = if (isProcessing) VoiceSessionState.PROCESSING else voiceState,
                    emotion = currentMood.detected,
                    style = avatarStyle,
                    size = 46.dp,
                    showCaption = false,
                )
                Column {
                    Text(
                        text = DhannoConfig.AI_NAME_HINDI,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Mood: ${currentMood.detected.hindiLabel} (${(currentMood.confidence * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            AssistChip(
                onClick = onToggleOnline,
                label = { Text(if (isOnline) "Online" else "Offline Mode") },
                leadingIcon = { Icon(Icons.Filled.Sync, contentDescription = "Toggle connectivity", modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("toggle_online_chip"),
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (msg.isUser) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (msg.isUser) DhannoConfig.OWNER_NAME_HINDI else DhannoConfig.AI_NAME_HINDI,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (msg.isUser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                        Text(text = msg.text, style = MaterialTheme.typography.bodyMedium)
                        if (!msg.isUser && (msg.emotionTag.isNotBlank() || msg.handledOffline || msg.isPlaceholder)) {
                            Text(
                                text = buildString {
                                    if (msg.handledOffline) append("LOCAL OFFLINE")
                                    else if (msg.isPlaceholder) append("PLACEHOLDER")
                                    if (msg.languageTag.isNotBlank()) append(" • ${msg.languageTag}")
                                    if (msg.emotionTag.isNotBlank()) append(" • ${msg.emotionTag}")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val quickPrompts = listOf(
                "मेरा नाम क्या है?",
                "status",
                "आज का व्यापार प्लान बनाओ",
                "NIFTY paper trade risk check",
            )
            items(quickPrompts) { prompt ->
                AssistChip(
                    onClick = { onSend(prompt) },
                    label = { Text(prompt, style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("हिन्दी या English में लिखें…") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("chat_input_field"),
            )
            IconButton(
                onClick = {
                    if (isListening) {
                        speechRecognizer?.cancel()
                        isListening = false
                        speechStatus = "वॉइस इनपुट रोक दिया गया।"
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startHindiRecognition()
                    } else {
                        microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !isProcessing && speechAvailable,
                modifier = Modifier.testTag("chat_voice_input_button"),
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (isListening) "Stop Hindi voice input" else "Start Hindi voice input",
                    tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = {
                    if (input.isNotBlank()) {
                        onSend(input)
                        input = ""
                        speechStatus = ""
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.testTag("chat_send_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (speechStatus.isNotBlank()) {
            Text(
                text = speechStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentsToolsTab(viewModel: BrainViewModel) {
    var objective by remember { mutableStateOf("Launch weekly business & trading risk review") }
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val operatingMode by viewModel.operatingMode.collectAsStateWithLifecycle()
    val approvals by viewModel.pendingApprovals.collectAsStateWithLifecycle()
    val lastTool by viewModel.lastToolResult.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Autonomous Agent Center (स्वायत्त एजेंट केंद्र)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutonomousMode.entries.forEach { mode ->
                    FilterChip(
                        selected = operatingMode == mode,
                        onClick = { viewModel.setAutonomousMode(mode) },
                        label = { Text(mode.hindiLabel, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("agent_mode_${mode.name.lowercase()}"),
                    )
                }
            }
            Text(
                operatingMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = objective,
                onValueChange = { objective = it },
                label = { Text("लक्ष्य / Objective for DHANNO") },
                modifier = Modifier.fillMaxWidth().testTag("agent_objective_input"),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.runAgentPlan(objective) },
                    modifier = Modifier.weight(1f).testTag("run_orchestrator_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Plan & Run")
                }
                OutlinedButton(
                    onClick = { viewModel.runAll12Agents(objective) },
                    modifier = Modifier.weight(1f).testTag("run_all_12_agents_button"),
                ) {
                    Text("All 12 Agents")
                }
            }
        }

        item {
            Text("12 Specialized Agents", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AgentRole.entries) { role ->
                    AssistChip(
                        onClick = { viewModel.runAgentPlan(objective, role) },
                        label = { Text(role.domain) },
                    )
                }
            }
        }

        if (approvals.any { it.status == ApprovalStatus.PENDING }) {
            item {
                Text("Pending Owner Approvals", style = MaterialTheme.typography.titleMedium, color = AmberWarn)
            }
            items(approvals.filter { it.status == ApprovalStatus.PENDING }, key = { it.id }) { req ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${req.actionType}: ${req.target}", fontWeight = FontWeight.Bold)
                        Text(req.description, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.resolveApproval(req.id, true) }) { Text("Approve") }
                            OutlinedButton(onClick = { viewModel.resolveApproval(req.id, false) }) { Text("Reject") }
                        }
                    }
                }
            }
        }

        if (plans.isNotEmpty()) {
            item { Text("Execution Plans & Transparency (${plans.size})", style = MaterialTheme.typography.titleMedium) }
            items(plans.take(5), key = { it.id }) { plan ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${plan.status.name} • ${plan.operatingMode.label} • ${plan.objective}", fontWeight = FontWeight.SemiBold)
                        if (plan.whySummary.isNotBlank()) {
                            Text("Why: ${plan.whySummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Text(
                            "Tools: ${plan.toolsUsed.ifEmpty { listOf("None yet") }.joinToString(", ")} • OK: ${plan.succeededCount} • Failed: ${plan.failedCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        plan.steps.forEach { step ->
                            Text("• ${step.agent.hindiTitle} [${step.status.name}]: ${step.outputSummary?.take(120) ?: step.error ?: "pending"}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (plan.status == TaskStatus.AWAITING_APPROVAL) {
                            Button(
                                onClick = { viewModel.approveAndResumePlan(plan.id) },
                                modifier = Modifier.testTag("approve_resume_plan_${plan.id}"),
                            ) {
                                Text("Owner Approve & Resume")
                            }
                        }
                        if (!plan.verificationNote.isNullOrBlank()) {
                            Text(plan.verificationNote, style = MaterialTheme.typography.labelMedium, color = EmeraldOk)
                        }
                    }
                }
            }
        }

        item { Text("Tool Registry (${viewModel.tools.size} tools)", style = MaterialTheme.typography.titleMedium) }
        val currentLastTool = lastTool
        if (currentLastTool != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Last Result • ${currentLastTool.toolId}", style = MaterialTheme.typography.labelMedium)
                        Text(currentLastTool.output, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        items(viewModel.tools, key = { it.id }) { tool ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tool.name, fontWeight = FontWeight.SemiBold)
                        Text(tool.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        StatusPill(tool.serviceStatus)
                    }
                    IconButton(onClick = { viewModel.invokeTool(tool.id) }, modifier = Modifier.testTag("invoke_${tool.id}")) {
                        Icon(if (tool.serviceStatus == ServiceStatus.SAFETY_LOCKED) Icons.Filled.Lock else Icons.Filled.PlayArrow, contentDescription = "Invoke ${tool.name}")
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryTab(viewModel: BrainViewModel) {
    var key by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<MemoryRecord?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showPurgeConfirm by remember { mutableStateOf(false) }
    val memoryEnabled by viewModel.memoryEnabled.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val syncQueue by viewModel.syncQueue.collectAsStateWithLifecycle()
    val exportJson by viewModel.backupExportPreview.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Owner Memory Center (Room)", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (memoryEnabled) "Active" else "Paused", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = memoryEnabled,
                        onCheckedChange = viewModel::setMemoryEnabled,
                        modifier = Modifier.testTag("memory_enabled_switch"),
                    )
                }
            }
            Text(
                "OTPs, PINs, CVVs & passwords are automatically blocked from memory storage.",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldOk,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Memory Key (e.g. wife_name)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("memory_key_input"))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Content") }, modifier = Modifier.fillMaxWidth().testTag("memory_content_input"))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Private (exclude from cloud/export)")
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        viewModel.saveMemory(key, content, MemoryType.LONG_TERM, isPrivate)
                        key = ""; content = ""
                    },
                    modifier = Modifier.weight(1f).testTag("save_memory_button"),
                ) {
                    Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
                OutlinedButton(onClick = { viewModel.exportBackup() }, modifier = Modifier.weight(1f).testTag("export_backup_button")) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { showImportDialog = true }, modifier = Modifier.weight(1f).testTag("import_backup_button")) {
                    Text("Import JSON")
                }
                OutlinedButton(
                    onClick = { showPurgeConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseDanger),
                    modifier = Modifier.weight(1f).testTag("purge_memories_button"),
                ) {
                    Text("Forget All")
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Pending Cloud Sync Queue: ${syncQueue.size}", style = MaterialTheme.typography.labelMedium)
                    OutlinedButton(onClick = { viewModel.syncPendingQueue() }) { Text("Try Sync") }
                }
            }
        }

        val previewJson = exportJson
        if (previewJson != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Backup JSON Preview", fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = { viewModel.clearBackupPreview() }) { Text("Close") }
                        }
                        Text(previewJson.take(600), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (conflicts.isNotEmpty()) {
            item { Text("Memory Conflicts (${conflicts.size})", style = MaterialTheme.typography.titleMedium, color = AmberWarn) }
            items(conflicts, key = { it.id }) { c ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Key: ${c.memoryKey}", fontWeight = FontWeight.Bold)
                        Text("Existing: ${c.existingValue}", style = MaterialTheme.typography.bodyMedium)
                        Text("Incoming: ${c.incomingValue}", style = MaterialTheme.typography.bodyMedium, color = AmberWarn)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.resolveConflict(c, true) }) { Text("Use New") }
                            OutlinedButton(onClick = { viewModel.resolveConflict(c, false) }) { Text("Keep Old") }
                        }
                    }
                }
            }
        }

        item { Text("Stored Records (${memories.size})", style = MaterialTheme.typography.titleMedium) }
        if (memories.isEmpty()) {
            item {
                Text("No local memories saved yet. Add a preference, project, or fact above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(memories, key = { it.id }) { rec ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${rec.key} • v${rec.version}${if (rec.isPrivate) " • PRIVATE" else ""}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(rec.content, style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = { editingRecord = rec }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit memory", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { viewModel.deleteMemory(rec.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete memory", tint = RoseDanger)
                    }
                }
            }
        }
    }

    val editing = editingRecord
    if (editing != null) {
        var newText by remember(editing.id) { mutableStateOf(editing.content) }
        AlertDialog(
            onDismissRequest = { editingRecord = null },
            title = { Text("Edit: ${editing.key}") },
            text = {
                OutlinedTextField(
                    value = newText,
                    onValueChange = { newText = it },
                    label = { Text("Updated content") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.editMemory(editing.id, newText)
                    editingRecord = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingRecord = null }) { Text("Cancel") }
            },
        )
    }

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Memory Backup JSON") },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text("Paste exported JSON here") },
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importBackupJson(jsonInput)
                        showImportDialog = false
                    },
                    enabled = jsonInput.isNotBlank(),
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            title = { Text("Forget All Local Memories?") },
            text = { Text("This permanently deletes all local Room memories and short-term conversation turns. Consider exporting a JSON backup first.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.purgeAllMemories()
                        showPurgeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                ) { Text("Delete All") }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun FinanceTradingTab(viewModel: BrainViewModel) {
    val snapshot by viewModel.technicalSnapshot.collectAsStateWithLifecycle()
    val analytics by viewModel.tradingAnalytics.collectAsStateWithLifecycle()
    val journal by viewModel.tradeJournal.collectAsStateWithLifecycle()
    val businessEntries by viewModel.businessEntries.collectAsStateWithLifecycle()
    val rev = businessEntries.filter { it.entryType == "REVENUE" }.sumOf { it.amount }
    val exp = businessEntries.filter { it.entryType == "EXPENSE" }.sumOf { it.amount }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(18.dp))
                        Text("Real-Money Trading HARD LOCKED", fontWeight = FontWeight.Bold, color = RoseDanger)
                    }
                    Text("Broker execution is disabled by policy. Paper trading, risk sizing, indicators & journal are fully active.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = { viewModel.testLiveTradeLock() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseDanger),
                        modifier = Modifier.testTag("test_live_lock_button"),
                    ) {
                        Text("Verify Live Trade Safety Lock")
                    }
                }
            }
        }

        val tech = snapshot
        if (tech != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Technical Indicators (${tech.symbol} — Formula Demo)", fontWeight = FontWeight.Bold)
                        Text("RSI-14: ${"%.2f".format(tech.rsi14)} | MACD: ${"%.2f".format(tech.macd)} | Signal: ${tech.signal}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text("SMA-5: ${"%.2f".format(tech.sma5)} | Support: ${"%.2f".format(tech.support)} | Resistance: ${"%.2f".format(tech.resistance)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Paper Trading Analytics", fontWeight = FontWeight.Bold)
                    Text("Total: ${analytics.totalTrades} | Open: ${analytics.openTrades} | WinRate: ${"%.1f".format(analytics.winRatePct)}% | P&L: ₹${"%.2f".format(analytics.totalPnl)}", style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = { viewModel.openPaperTrade("SAMPLE_IDX", "BUY", 10, 22740.0, 22600.0, 23000.0) },
                        modifier = Modifier.fillMaxWidth().testTag("open_paper_trade_button"),
                    ) { Text("Log Sample Paper BUY (10 qty)") }
                }
            }
        }

        items(journal.take(5), key = { it.id }) { trade ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${trade.mode} ${trade.side} ${trade.symbol} x${trade.quantity} [${trade.status}]", style = MaterialTheme.typography.labelMedium)
                        Text("Entry ₹${trade.entryPrice} | SL ₹${trade.stopLoss} | Target ₹${trade.targetPrice} | P&L ₹${"%.2f".format(trade.pnl)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (trade.status == "OPEN") {
                        OutlinedButton(onClick = { viewModel.closePaperTrade(trade.id, trade.targetPrice) }) {
                            Text("Close")
                        }
                    }
                }
            }
        }

        item { HorizontalDivider(color = MaterialTheme.colorScheme.outline) }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Business Ledger & P&L", fontWeight = FontWeight.Bold)
                    Text("Revenue: ₹${"%.2f".format(rev)} | Expenses: ₹${"%.2f".format(exp)} | Net: ₹${"%.2f".format(rev - exp)}", style = MaterialTheme.typography.bodyMedium, color = EmeraldOk)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.addBusinessEntry("REVENUE", "Client Invoice", 15000.0) }, modifier = Modifier.weight(1f)) { Text("+ ₹15k Rev") }
                        OutlinedButton(onClick = { viewModel.addBusinessEntry("EXPENSE", "Cloud / Ops", 4500.0) }, modifier = Modifier.weight(1f)) { Text("- ₹4.5k Exp") }
                    }
                }
            }
        }
    }
}

@Composable
fun SystemHealthTab(
    viewModel: BrainViewModel,
    isSignedIn: Boolean = false,
    onSignInSuccess: () -> Unit = {},
    onOpenFutureCenter: () -> Unit = {},
    onOpenMasterHub: () -> Unit = {},
) {
    val onlineState by viewModel.isOnline.collectAsStateWithLifecycle()
    val queueState by viewModel.syncQueue.collectAsStateWithLifecycle()
    val report = remember(onlineState, queueState.size) { viewModel.buildHealthReport() }
    val proposals by viewModel.proposals.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val logs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val futureFeatures by viewModel.futureFeatures.collectAsStateWithLifecycle()
    val addLaterCount = remember(futureFeatures) { futureFeatures.count { it.addLaterQueued } }
    val pendingUpgradeCount = remember(futureFeatures) {
        futureFeatures.count { it.status != FeatureStatus.IMPLEMENTED && it.status != FeatureStatus.UNAVAILABLE }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ConnectionSetupCard(
                isSignedIn = isSignedIn,
                onSignInSuccess = onSignInSuccess,
                onNotify = viewModel::showBanner,
            )
        }

        item {
            FutureExpansionEntryCard(
                totalCount = futureFeatures.size,
                addLaterCount = addLaterCount,
                pendingCount = pendingUpgradeCount,
                onOpenCenter = onOpenFutureCenter,
            )
        }

        item {
            OutlinedButton(
                onClick = onOpenMasterHub,
                modifier = Modifier.fillMaxWidth().testTag("open_master_hub_button"),
            ) {
                Text("Open Holographic Avatar, Voice, Studio, API & Security Hub")
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("DHANNO AI Brain v${report.version}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Requests: ${report.totalRequests} | Failed: ${report.failedRequests} | Avg Latency: ${"%.1f".format(report.averageLatencyMs)} ms", style = MaterialTheme.typography.labelMedium)
                    Text("Pending Sync: ${report.pendingSyncTasks} | Backend Contract: ${DhannoConfig.API_CONTRACT_VERSION}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Self-Improvement (Owner Approved Only)", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { viewModel.runSelfImprovementScan() }, modifier = Modifier.testTag("run_improvement_scan")) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Scan")
                }
            }
        }
        items(proposals, key = { it.id }) { prop ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${prop.title} (${prop.approvalStatus.name})", fontWeight = FontWeight.SemiBold)
                    Text(prop.detectedIssue, style = MaterialTheme.typography.bodyMedium)
                    if (prop.approvalStatus == ApprovalStatus.PENDING) {
                        Button(onClick = { viewModel.approveProposal(prop.id) }) { Text("Run Check & Approve") }
                    }
                }
            }
        }

        item { Text("21-Module Readiness Matrix", style = MaterialTheme.typography.titleMedium) }
        items(report.modules, key = { it.moduleNumber }) { mod ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${mod.moduleNumber}. ${mod.name}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val icon = if (mod.status == ServiceStatus.OPERATIONAL) Icons.Filled.CheckCircle else Icons.Filled.Warning
                        val tint = if (mod.status == ServiceStatus.OPERATIONAL) EmeraldOk else AmberWarn
                        Icon(icon, contentDescription = mod.status.label, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    Text(mod.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatusPill(mod.status)
                }
            }
        }

        item { Text("Extension Plugins (${plugins.size})", style = MaterialTheme.typography.titleMedium) }
        items(plugins, key = { it.id }) { p ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("${p.name} • ${p.category.name}", fontWeight = FontWeight.SemiBold)
                    Text(p.description, style = MaterialTheme.typography.bodyMedium)
                    Text("Required: ${p.requiredConfigKeys.joinToString(", ")}", style = MaterialTheme.typography.labelMedium, color = AmberWarn)
                }
            }
        }

        item { Text("Recent Audit Logs (${logs.size})", style = MaterialTheme.typography.titleMedium) }
        items(logs.take(10), key = { it.id }) { entry ->
            Text("[${entry.outcome}] ${entry.action} → ${entry.resource}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
