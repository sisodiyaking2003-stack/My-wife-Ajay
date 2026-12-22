package com.example.dhanno.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.operator.OperatorEnvironment
import com.example.dhanno.operator.OperatorStepStatus
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

enum class OperatorScreenTab(val label: String) {
    OPERATOR("Operator"),
    FLEET_25("25 Agents"),
    COMPANION("Companion"),
    SCREEN_GUARD("Screen Guard"),
    FACTORY("Software Factory"),
    MODEL_ROUTER("Model Router"),
    LIVE_SETUP("Live Setup"),
}

@Composable
fun UniversalOperatorScreen(
    viewModel: BrainViewModel,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var activeTab by remember { mutableStateOf(OperatorScreenTab.OPERATOR) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OperatorScreenTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("operator_tab_${tab.name.lowercase()}"),
                )
            }
        }

        when (activeTab) {
            OperatorScreenTab.OPERATOR -> OperatorGoalTabContent(viewModel)
            OperatorScreenTab.FLEET_25 -> Fleet25AgentsTabContent(viewModel)
            OperatorScreenTab.COMPANION -> CompanionControlsTabContent(viewModel)
            OperatorScreenTab.SCREEN_GUARD -> ScreenGuardTabContent(viewModel)
            OperatorScreenTab.FACTORY -> SoftwareFactoryTabContent(viewModel)
            OperatorScreenTab.MODEL_ROUTER -> ModelRouterTabContent(viewModel)
            OperatorScreenTab.LIVE_SETUP -> LiveIntegrationsTabContent(viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OperatorGoalTabContent(viewModel: BrainViewModel) {
    val tasks by viewModel.operatorTasks.collectAsStateWithLifecycle()
    var goalInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Universal AI Operator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Give DHANNO a complete goal in Hindi or English. It plans dependencies, matches from 25 agents, checks permissions & reports honest COMPLETED / PENDING / BLOCKED outcomes.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it },
                        label = { Text("Goal (e.g. Create a website for my business)") },
                        modifier = Modifier.fillMaxWidth().testTag("operator_goal_input"),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { goalInput = "Create a website for my business" }) { Text("Business Website") }
                        OutlinedButton(onClick = { goalInput = "Build an Android billing app" }) { Text("Android App") }
                        OutlinedButton(onClick = { goalInput = "Analyze trading risk in paper mode" }) { Text("Trading Risk") }
                    }
                    Button(
                        onClick = {
                            viewModel.runOperatorGoal(goalInput)
                            goalInput = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("operator_run_goal_button"),
                    ) { Text("Plan & Execute Goal") }
                }
            }
        }

        items(tasks, key = { it.id }) { cp ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${cp.goal} [${cp.overallStatus.name}]", fontWeight = FontWeight.Bold)
                    Text(cp.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    if (cp.clarifyingQuestions.isNotEmpty()) {
                        Text("Optional Clarifications: ${cp.clarifyingQuestions.joinToString(" • ")}", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                    }
                    cp.subtasks.forEach { st ->
                        val c = when (st.status) {
                            OperatorStepStatus.COMPLETED -> EmeraldOk
                            OperatorStepStatus.PENDING -> MaterialTheme.colorScheme.secondary
                            OperatorStepStatus.AWAITING_APPROVAL, OperatorStepStatus.BLOCKED -> AmberWarn
                            OperatorStepStatus.FAILED -> RoseDanger
                        }
                        Text("${st.order}. [${st.status.name}] ${st.title} (${st.assignedAgentName})", style = MaterialTheme.typography.labelMedium, color = c)
                        Text("   ${st.outputSummary}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (cp.requiresOwnerApproval) {
                        Button(onClick = { viewModel.approveOperatorCheckpoint(cp.id) }) {
                            Text("Approve Consequential Steps")
                        }
                    }
                }
            }
        }

        item { Text("Execution Environments (${OperatorEnvironment.entries.size})", style = MaterialTheme.typography.titleMedium) }
        items(OperatorEnvironment.entries, key = { it.name }) { env ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(env.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text(env.requirement, style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        env.status.label.substringBefore(" "),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (env.status == ServiceStatus.OPERATIONAL) EmeraldOk else AmberWarn,
                    )
                }
            }
        }
    }
}

@Composable
private fun Fleet25AgentsTabContent(viewModel: BrainViewModel) {
    val fleet by viewModel.operatorFleet.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("25-Specialist Agent Fleet", fontWeight = FontWeight.Bold)
                    Text("All 12 existing core agents preserved + 13 Universal Operator specialists. Security Manager stays permanently locked ON.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(fleet, key = { it.id }) { a ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${a.number}. ${a.name} (${a.hindiName})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text("${a.category} • Cap: $${"%.2f".format(a.costLimitUsdPerDay)}/day • Done: ${a.completedTasks} • ${a.lastStatus}", style = MaterialTheme.typography.labelSmall)
                        Text("Perms: ${a.permissions.joinToString(", ")} • Tools: ${a.tools.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = a.enabled,
                        onCheckedChange = { viewModel.setFleetAgentEnabled(a.id, it) },
                        modifier = Modifier.testTag("fleet_switch_${a.id}"),
                    )
                }
            }
        }
    }
}
