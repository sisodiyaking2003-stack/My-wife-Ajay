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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dhanno.ecosystem.UpgradeJobStatus
import com.example.dhanno.ecosystem.UpgradeSchedule
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

enum class EcosystemTab(val label: String) {
    UPGRADE("Self-Upgrade"),
    API_MARKET("API Market"),
    PLUGINS("Plugins"),
    AGENT_BUILDER("Agent Builder"),
    REPAIR("Repair & Health"),
    CODE_LAB("Code Lab"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpansionEcosystemScreen(
    viewModel: BrainViewModel,
    onOpenFutureCenter: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var activeTab by remember { mutableStateOf(EcosystemTab.UPGRADE) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EcosystemTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("eco_tab_${tab.name.lowercase()}"),
                )
            }
        }

        when (activeTab) {
            EcosystemTab.UPGRADE -> SelfUpgradeTabContent(viewModel, onOpenFutureCenter)
            EcosystemTab.API_MARKET -> ApiMarketplaceTabContent(viewModel)
            EcosystemTab.PLUGINS -> PluginManagerTabContent(viewModel)
            EcosystemTab.AGENT_BUILDER -> AgentBuilderTabContent(viewModel)
            EcosystemTab.REPAIR -> MaintenanceRepairTabContent(viewModel)
            EcosystemTab.CODE_LAB -> SelfCodeLabTabContent(viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelfUpgradeTabContent(
    viewModel: BrainViewModel,
    onOpenFutureCenter: () -> Unit,
) {
    val schedule by viewModel.upgradeSchedule.collectAsStateWithLifecycle()
    val tasks by viewModel.upgradeTasks.collectAsStateWithLifecycle()
    val audit by viewModel.capabilityAudit.collectAsStateWithLifecycle()
    val logs by viewModel.upgradeLogs.collectAsStateWithLifecycle()
    val restorePoints by viewModel.restorePoints.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Self-Upgrade Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Automatic capability audit, recommendations, dependency tracking & rollback. Production code is never replaced silently.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Update Schedule:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UpgradeSchedule.entries.forEach { sched ->
                            FilterChip(
                                selected = schedule == sched,
                                onClick = { viewModel.setUpgradeSchedule(sched) },
                                label = { Text(sched.label) },
                                modifier = Modifier.testTag("sched_${sched.name.lowercase()}"),
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::runCapabilityAudit, modifier = Modifier.testTag("run_capability_audit_button")) {
                            Text("Run Capability Audit")
                        }
                        OutlinedButton(onClick = { viewModel.captureRestorePoint("Owner backup snapshot") }) {
                            Text("Save Restore Point")
                        }
                        OutlinedButton(onClick = onOpenFutureCenter) {
                            Text("9-Status Registry")
                        }
                    }
                }
            }
        }

        audit?.let { a ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Latest Audit Snapshot", fontWeight = FontWeight.Bold)
                        Text(
                            "Modules: ${a.operationalModules}/${a.totalModules} operational • Agents: ${a.builtInAgents} core + ${a.customActiveAgents} custom • Plugins: ${a.totalPlugins}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            "Unconfigured APIs: ${a.unconfiguredApis} • Pending Future Items: ${a.pendingFutureFeatures} • Errors: ${a.loggedErrorCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                        )
                        a.recommendations.forEach { rec ->
                            Text("• $rec", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Version & Dependency Status", fontWeight = FontWeight.Bold)
                    viewModel.brain.selfUpgradeEngine.dependencyReport().forEach { (k, v) ->
                        Text("$k: $v", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        item { Text("Upgrade Queue (${tasks.size})", style = MaterialTheme.typography.titleMedium) }
        if (tasks.isEmpty()) {
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Tap 'Run Capability Audit' above to detect missing features and populate recommended upgrades.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        } else {
            items(tasks, key = { it.id }) { t ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${t.title} [${t.status.label}]", fontWeight = FontWeight.Bold)
                        Text(t.description, style = MaterialTheme.typography.bodySmall)
                        Text("Action: ${t.recommendedAction}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        LinearProgressIndicator(progress = { t.progressPct / 100f }, modifier = Modifier.fillMaxWidth())
                        if (t.requiresNewApk) {
                            Text("Requires authorized new APK build & OS install approval.", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (t.status != UpgradeJobStatus.COMPLETED && t.status != UpgradeJobStatus.CANCELLED) {
                                Button(onClick = { viewModel.startOrResumeUpgradeTask(t.id) }) {
                                    Text(if (t.status == UpgradeJobStatus.PAUSED) "Resume" else "Run / Step")
                                }
                            }
                            if (t.status == UpgradeJobStatus.RUNNING) {
                                OutlinedButton(onClick = { viewModel.pauseUpgradeTask(t.id) }) { Text("Pause") }
                            }
                            if (t.status != UpgradeJobStatus.COMPLETED && t.status != UpgradeJobStatus.CANCELLED) {
                                OutlinedButton(onClick = { viewModel.cancelTaskSafe(t.id) }) { Text("Cancel") }
                            }
                            OutlinedButton(onClick = { viewModel.retryUpgradeTask(t.id) }) { Text("Retry") }
                        }
                        t.logs.takeLast(2).forEach { line ->
                            Text("› $line", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        item { Text("Restore Points & Rollback (${restorePoints.size})", style = MaterialTheme.typography.titleMedium) }
        items(restorePoints.take(6), key = { it.id }) { rp ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${rp.version} • ${rp.label}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text("Budget: $${"%.2f".format(rp.budgetUsd)} • ${rp.schedule.label}", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { viewModel.restoreVersionPoint(rp.id) }) { Text("Rollback") }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Upgrade History Logs (${logs.size})", fontWeight = FontWeight.Bold)
                    logs.take(8).forEach { entry ->
                        Text(entry, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

private fun BrainViewModel.cancelTaskSafe(id: String) = cancelUpgradeTask(id)
