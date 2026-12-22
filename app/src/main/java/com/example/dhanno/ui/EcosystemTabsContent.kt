package com.example.dhanno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.ecosystem.ApiPricingTier
import com.example.dhanno.ecosystem.ApiProviderEntry
import com.example.dhanno.ecosystem.CheckSeverity
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiMarketplaceTabContent(viewModel: BrainViewModel) {
    val providers by viewModel.apiProviders.collectAsStateWithLifecycle()
    val budget by viewModel.costBudget.collectAsStateWithLifecycle()
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var authPaidTarget by remember { mutableStateOf<ApiProviderEntry?>(null) }
    var budgetText by remember(budget.monthlyBudgetUsd) { mutableStateOf(budget.monthlyBudgetUsd.toInt().toString()) }

    val filtered = remember(providers, search) {
        if (search.isBlank()) providers else providers.filter {
            it.name.contains(search, true) || it.category.contains(search, true) || it.pricingTier.label.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cost & Budget Manager", fontWeight = FontWeight.Bold)
                    Text(
                        "Est. Spend: $${"%.2f".format(budget.estimatedMonthlySpendUsd)} / Budget: $${"%.2f".format(budget.monthlyBudgetUsd)} (alert at ${budget.alertThresholdPct}%)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = budgetText,
                            onValueChange = { budgetText = it.filter(Char::isDigit) },
                            label = { Text("Monthly Cap (USD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = {
                            viewModel.updateBudgetConfig(budgetText.toDoubleOrNull() ?: 25.0, budget.alertThresholdPct, budget.preferFreeAlternatives)
                        }) { Text("Save") }
                    }
                    budget.alerts.forEach { alert ->
                        Text(alert, style = MaterialTheme.typography.labelSmall, color = RoseDanger, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search APIs (Free, Weather, Maps…)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("api_market_search"),
                )
                Button(onClick = { showAddDialog = true }, modifier = Modifier.testTag("api_add_custom_button")) {
                    Text("+ Custom")
                }
            }
        }

        items(filtered, key = { it.id }) { p ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${p.name} [${p.pricingTier.label}]", fontWeight = FontWeight.Bold)
                            Text("${p.category} • ~$${"%.2f".format(p.estimatedMonthlyCostUsd)}/mo • ${p.freeQuotaSummary}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (!p.safetyLocked) {
                            Switch(
                                checked = p.enabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable && p.pricingTier == ApiPricingTier.PAID) {
                                        authPaidTarget = p
                                    } else {
                                        viewModel.toggleApiProvider(p.id, wantEnable)
                                    }
                                },
                            )
                        }
                    }
                    Text(p.featureSummary, style = MaterialTheme.typography.bodySmall)
                    Text("Privacy: ${p.privacyPolicySummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.requiresApiKey && !p.configured) {
                        Text("Requires: ${p.requiredEnvKeyName ?: "Backend API Key"}", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                    }
                    p.lastTestResult?.let {
                        Text("Test: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.testApiProvider(p.id) }) { Text("Test") }
                        if (p.fallbackProviderId != null) {
                            OutlinedButton(onClick = { viewModel.switchApiToFreeAlternative(p.id) }) { Text("Use Free Alt") }
                        }
                        if (p.isCustom) {
                            TextButton(onClick = { viewModel.removeCustomApi(p.id) }) { Text("Remove", color = RoseDanger) }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("Custom") }
        var url by remember { mutableStateOf("https://") }
        var privacy by remember { mutableStateOf("") }
        var tier by remember { mutableStateOf(ApiPricingTier.FREE) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Custom API Endpoint") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("API Name") }, singleLine = true)
                    OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text("Category") }, singleLine = true)
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("HTTPS Base URL (no keys!)") }, singleLine = true)
                    OutlinedTextField(value = privacy, onValueChange = { privacy = it }, label = { Text("Privacy Notes") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApiPricingTier.entries.forEach { t ->
                            FilterChip(selected = tier == t, onClick = { tier = t }, label = { Text(t.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addCustomApi(name, cat, url, tier, if (tier == ApiPricingTier.PAID) 5.0 else 0.0, privacy, requiresKey = tier != ApiPricingTier.FREE)
                    showAddDialog = false
                }) { Text("Save Endpoint") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } },
        )
    }

    authPaidTarget?.let { paid ->
        AlertDialog(
            onDismissRequest = { authPaidTarget = null },
            title = { Text("Authorize Paid API?") },
            text = { Text("Enable '${paid.name}' (~$${"%.2f".format(paid.estimatedMonthlyCostUsd)}/mo)? No paid API is ever enabled without your explicit approval.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.toggleApiProvider(paid.id, enabled = true, ownerAuthorizedPaid = true)
                    authPaidTarget = null
                }) { Text("Approve & Enable") }
            },
            dismissButton = { TextButton(onClick = { authPaidTarget = null }) { Text("Keep Disabled") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginManagerTabContent(viewModel: BrainViewModel) {
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val metaMap by viewModel.pluginMeta.collectAsStateWithLifecycle()
    var showInstall by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Plugin & Tool Manager (${plugins.size})", fontWeight = FontWeight.Bold)
                    Text("Approved sources only • Sandboxed descriptors • Version history & automatic rollback on failed updates.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showInstall = true }, modifier = Modifier.testTag("install_plugin_button")) {
                        Text("+ Install Approved Plugin")
                    }
                }
            }
        }
        items(plugins, key = { it.id }) { p ->
            val meta = metaMap[p.id]
            val locked = p.id == "plugin.trading.broker_bridge"
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${p.name} (v${p.version})", fontWeight = FontWeight.Bold)
                            Text("Health: ${meta?.healthStatus ?: "READY"} • Trust: ${meta?.sourceTrust ?: "OFFICIAL"}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (!locked) {
                            Switch(checked = p.enabled, onCheckedChange = { viewModel.togglePluginEnabled(p.id, it) })
                        }
                    }
                    Text(p.description, style = MaterialTheme.typography.bodySmall)
                    Text("Permissions: ${meta?.permissionScopes?.joinToString(", ").orEmpty()} • History: ${meta?.versionHistory?.joinToString(" → ").orEmpty()}", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.checkPluginHealth(p.id) }) { Text("Health Check") }
                        if (!locked) {
                            OutlinedButton(onClick = { viewModel.updatePluginDemo(p.id, "${p.version}.1", simulateFailure = false) }) { Text("Update") }
                            OutlinedButton(onClick = { viewModel.updatePluginDemo(p.id, "bad-9.9", simulateFailure = true) }) { Text("Test Fail-Rollback") }
                            if (meta?.previousVersion != null) {
                                OutlinedButton(onClick = { viewModel.rollbackPlugin(p.id) }) { Text("Rollback") }
                            }
                            if (meta?.isCustom == true) {
                                TextButton(onClick = { viewModel.uninstallPlugin(p.id) }) { Text("Uninstall", color = RoseDanger) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInstall) {
        var name by remember { mutableStateOf("") }
        var version by remember { mutableStateOf("1.0.0") }
        var source by remember { mutableStateOf("OFFICIAL_VERIFIED") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInstall = false },
            title = { Text("Install Approved Plugin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Plugin Name") }, singleLine = true)
                    OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text("Version") }, singleLine = true)
                    OutlinedTextField(value = source, onValueChange = { source = it }, label = { Text("Verified Source") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.installApprovedPlugin(name, version, source, desc)
                    showInstall = false
                }) { Text("Approve & Install") }
            },
            dismissButton = { TextButton(onClick = { showInstall = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentBuilderTabContent(viewModel: BrainViewModel) {
    val customAgents by viewModel.customAgents.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Autonomous Agent Builder", fontWeight = FontWeight.Bold)
                    Text("All 12 built-in agents are preserved. Create, sandbox-test, approve & manage custom specialist helper agents.", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showCreate = true }, modifier = Modifier.testTag("create_custom_agent_button")) {
                            Text("+ New Agent")
                        }
                        OutlinedButton(onClick = viewModel::proposeSpecialistAgents) {
                            Text("Suggest Missing Helpers")
                        }
                    }
                }
            }
        }
        items(customAgents, key = { it.id }) { a ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${a.name} (${a.hindiName})", fontWeight = FontWeight.Bold)
                            Text("${a.domain} • Sandbox: ${a.testStatus} • ${if (a.active) "ACTIVE" else "INACTIVE"}", style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(checked = a.active, onCheckedChange = { viewModel.toggleCustomAgentActive(a.id, it, approved = true) })
                    }
                    Text(a.instructions, style = MaterialTheme.typography.bodySmall)
                    if (a.testSummary.isNotBlank()) {
                        Text(a.testSummary, style = MaterialTheme.typography.labelSmall, color = if (a.testStatus == "PASSED") EmeraldOk else AmberWarn)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.testCustomAgent(a.id) }) { Text("Test in Sandbox") }
                        TextButton(onClick = { viewModel.deleteCustomAgent(a.id) }) { Text("Delete", color = RoseDanger) }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var hindi by remember { mutableStateOf("") }
        var domain by remember { mutableStateOf("Productivity") }
        var instr by remember { mutableStateOf("") }
        var sensitive by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Create Specialist Helper Agent") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Agent Name") }, singleLine = true)
                    OutlinedTextField(value = hindi, onValueChange = { hindi = it }, label = { Text("Hindi Label") }, singleLine = true)
                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("Domain") }, singleLine = true)
                    OutlinedTextField(value = instr, onValueChange = { instr = it }, label = { Text("Role Instructions (no OTP/PIN!)") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = sensitive, onCheckedChange = { sensitive = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Requires Owner Approval", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createCustomAgent(name, hindi, domain, instr, sensitive)
                    showCreate = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaintenanceRepairTabContent(viewModel: BrainViewModel) {
    val report by viewModel.maintenanceReport.collectAsStateWithLifecycle()
    val backups by viewModel.backupHistory.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Self-Maintenance & Repair", fontWeight = FontWeight.Bold)
                    Text("Runs real SQLite PRAGMA integrity_check, heap usage, Firebase, crash & plugin lock checks. Always backs up before safe repairs — never deletes user data.", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::runFullMaintenanceAudit, modifier = Modifier.testTag("run_maintenance_audit")) {
                            Text("Run Health Audit")
                        }
                        OutlinedButton(onClick = viewModel::runSafeMaintenanceRepairs, modifier = Modifier.testTag("run_safe_repair")) {
                            Text("Backup & Safe Repair")
                        }
                    }
                }
            }
        }
        report?.let { rep ->
            item {
                Text("Overall Status: ${rep.overallStatus.label}", fontWeight = FontWeight.Bold, color = when (rep.overallStatus) {
                    CheckSeverity.PASS -> EmeraldOk
                    CheckSeverity.WARN -> AmberWarn
                    CheckSeverity.FAIL -> RoseDanger
                })
            }
            items(rep.checks, key = { it.id }) { c ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("[${c.severity.label}] ${c.checkName}", fontWeight = FontWeight.Bold, color = when (c.severity) {
                            CheckSeverity.PASS -> EmeraldOk
                            CheckSeverity.WARN -> AmberWarn
                            CheckSeverity.FAIL -> RoseDanger
                        })
                        Text(c.detail, style = MaterialTheme.typography.bodySmall)
                        c.suggestedSafeFix?.let {
                            Text("Suggested Fix: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
            if (rep.repairsApplied.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Repairs Applied (Backup: ${rep.backupSnapshotId})", fontWeight = FontWeight.Bold)
                            rep.repairsApplied.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
        if (backups.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Pre-Repair Backups (${backups.size})", fontWeight = FontWeight.Bold)
                        backups.forEach { (id, _) -> Text("Snapshot: $id", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelfCodeLabTabContent(viewModel: BrainViewModel) {
    val branches by viewModel.codeBranches.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Self-Code Improvement Lab", fontWeight = FontWeight.Bold)
                    Text("Create isolated branch proposals, verify diffs (unit/integration/security), review change reports & request owner approval. Never bypasses Android signing or OS install security.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showCreate = true }, modifier = Modifier.testTag("create_code_branch_button")) {
                        Text("+ Propose Code Improvement")
                    }
                }
            }
        }
        items(branches, key = { it.id }) { b ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("${b.title} [${b.approvalStatus.name}]", fontWeight = FontWeight.Bold)
                    Text("Branch: ${b.branchName} • Candidate: ${b.candidateBuildStatus}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text("Tests → Unit:${b.unitTestStatus} • Int:${b.integrationTestStatus} • Sec:${b.securityTestStatus}", style = MaterialTheme.typography.labelSmall)
                    Text(b.proposedDiff, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(b.changeReport, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.verifyCodeBranch(b.id) }) { Text("Run Verification") }
                        if (b.approvalStatus == ApprovalStatus.PENDING) {
                            Button(onClick = { viewModel.decideCodeBranch(b.id, approve = true) }) { Text("Approve") }
                            TextButton(onClick = { viewModel.decideCodeBranch(b.id, approve = false) }) { Text("Reject", color = RoseDanger) }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("Improve offline retry note") }
        var issue by remember { mutableStateOf("Show clearer Hindi retry timestamp on queued messages") }
        var file by remember { mutableStateOf("app/src/main/java/com/example/dhanno/engines/OfflineEngine.kt") }
        var diff by remember { mutableStateOf("--- a/OfflineEngine.kt\n+++ b/OfflineEngine.kt\n+// Clear Hindi retry status message") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Isolated Improvement Branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = issue, onValueChange = { issue = it }, label = { Text("Issue Summary") })
                    OutlinedTextField(value = file, onValueChange = { file = it }, label = { Text("Target File") }, singleLine = true)
                    OutlinedTextField(value = diff, onValueChange = { diff = it }, label = { Text("Proposed Diff") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createCodeBranch(title, issue, file, diff)
                    showCreate = false
                }) { Text("Create Branch") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}
