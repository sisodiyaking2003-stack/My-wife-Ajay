package com.example.dhanno.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dhanno.expansion.FeatureCategory
import com.example.dhanno.expansion.FeatureStatus
import com.example.dhanno.expansion.FutureFeatureRecord
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseDanger

private enum class ExpansionFilter(val label: String) {
    ALL("All"),
    ADD_LATER("Add Later Queue"),
    PROPOSALS("Proposals"),
    IMPLEMENTED("Implemented"),
    PARTIALLY_IMPLEMENTED("Partially Implemented"),
    PLANNED("Planned"),
    PENDING("Pending"),
    UNAVAILABLE("Unavailable"),
    REQUIRES_API_KEY("Requires API Key"),
    REQUIRES_PERMISSION("Requires Permission"),
    REQUIRES_EXTERNAL_SERVICE("External Service"),
    REQUIRES_NEW_APK_BUILD("New APK Build"),
}

@Composable
fun FutureExpansionScreen(
    viewModel: BrainViewModel,
    isSignedIn: Boolean,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val features by viewModel.futureFeatures.collectAsStateWithLifecycle()
    var selectedFilter by remember { mutableStateOf(ExpansionFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var configuringFeature by remember { mutableStateOf<FutureFeatureRecord?>(null) }
    var showProposeDialog by remember { mutableStateOf(false) }

    val filtered = remember(features, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        features.filter { item ->
            val matchesFilter = when (selectedFilter) {
                ExpansionFilter.ALL -> true
                ExpansionFilter.ADD_LATER -> item.addLaterQueued
                ExpansionFilter.PROPOSALS -> item.proposedBy == "USER" || item.proposedBy == "DHANNO"
                ExpansionFilter.IMPLEMENTED -> item.status == FeatureStatus.IMPLEMENTED
                ExpansionFilter.PARTIALLY_IMPLEMENTED -> item.status == FeatureStatus.PARTIALLY_IMPLEMENTED
                ExpansionFilter.PLANNED -> item.status == FeatureStatus.PLANNED
                ExpansionFilter.PENDING -> item.status == FeatureStatus.PENDING
                ExpansionFilter.UNAVAILABLE -> item.status == FeatureStatus.UNAVAILABLE
                ExpansionFilter.REQUIRES_API_KEY -> item.status == FeatureStatus.REQUIRES_API_KEY
                ExpansionFilter.REQUIRES_PERMISSION -> item.status == FeatureStatus.REQUIRES_PERMISSION
                ExpansionFilter.REQUIRES_EXTERNAL_SERVICE -> item.status == FeatureStatus.REQUIRES_EXTERNAL_SERVICE
                ExpansionFilter.REQUIRES_NEW_APK_BUILD -> item.status == FeatureStatus.REQUIRES_NEW_APK_BUILD
            }
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.hindiName.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.requirements.lowercase().contains(q) ||
                item.dependencies.lowercase().contains(q)
            matchesFilter && matchesQuery
        }.sortedWith(compareByDescending<FutureFeatureRecord> { it.addLaterQueued }.thenByDescending { it.priority }.thenBy { it.name })
    }

    val implementedCount = features.count { it.status == FeatureStatus.IMPLEMENTED }
    val addLaterCount = features.count { it.addLaterQueued }
    val proposalCount = features.count { it.proposedBy == "USER" || it.proposedBy == "DHANNO" }
    val pendingSetupCount = features.count { it.status != FeatureStatus.IMPLEMENTED && it.status != FeatureStatus.UNAVAILABLE }
    val syncedCount = features.count { it.syncedToCloud }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .testTag("future_expansion_list"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Future Upgrade Center",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "भविष्य विस्तार केंद्र • कुछ भी हटाया या नकली नहीं दिखाया जाता",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                        Icon(
                            imageVector = if (isSignedIn && viewModel.isFutureCloudLive) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                            contentDescription = if (isSignedIn) "Cloud Firestore sync available" else "Local Room storage mode",
                            tint = if (isSignedIn && viewModel.isFutureCloudLive) EmeraldOk else AmberWarn,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricTile("Total", "${features.size}", MaterialTheme.colorScheme.primary)
                        MetricTile("Live", "$implementedCount", EmeraldOk)
                        MetricTile("Add Later", "$addLaterCount", AmberWarn)
                        MetricTile("Pending", "$pendingSetupCount", MaterialTheme.colorScheme.secondary)
                        MetricTile("Proposals", "$proposalCount", MaterialTheme.colorScheme.tertiary)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isSignedIn && viewModel.isFutureCloudLive) {
                                "Cloud Firestore: $syncedCount/${features.size} synced across devices"
                            } else {
                                "Local Room mode: Plans saved safely. Sign in to sync to Firebase."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.syncFutureFeatures() },
                            modifier = Modifier.testTag("future_sync_cloud_button"),
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showProposeDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("propose_feature_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Propose Feature")
                }
                OutlinedButton(
                    onClick = { viewModel.runDhannoFeatureProposals() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dhanno_suggest_features_button"),
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("DHANNO Suggest")
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search features") },
                placeholder = { Text("Search features, requirements, dependencies…") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("future_search_input"),
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ExpansionFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        ExpansionFilter.ALL -> features.size
                        ExpansionFilter.ADD_LATER -> addLaterCount
                        ExpansionFilter.PROPOSALS -> proposalCount
                        ExpansionFilter.IMPLEMENTED -> features.count { it.status == FeatureStatus.IMPLEMENTED }
                        ExpansionFilter.PARTIALLY_IMPLEMENTED -> features.count { it.status == FeatureStatus.PARTIALLY_IMPLEMENTED }
                        ExpansionFilter.PLANNED -> features.count { it.status == FeatureStatus.PLANNED }
                        ExpansionFilter.PENDING -> features.count { it.status == FeatureStatus.PENDING }
                        ExpansionFilter.UNAVAILABLE -> features.count { it.status == FeatureStatus.UNAVAILABLE }
                        ExpansionFilter.REQUIRES_API_KEY -> features.count { it.status == FeatureStatus.REQUIRES_API_KEY }
                        ExpansionFilter.REQUIRES_PERMISSION -> features.count { it.status == FeatureStatus.REQUIRES_PERMISSION }
                        ExpansionFilter.REQUIRES_EXTERNAL_SERVICE -> features.count { it.status == FeatureStatus.REQUIRES_EXTERNAL_SERVICE }
                        ExpansionFilter.REQUIRES_NEW_APK_BUILD -> features.count { it.status == FeatureStatus.REQUIRES_NEW_APK_BUILD }
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text("${filter.label} ($count)") },
                        modifier = Modifier.testTag("future_filter_${filter.name.lowercase()}"),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("No features match this filter.", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Switch filter to 'All' or propose a new future capability above.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { feature ->
            FutureFeatureCard(
                feature = feature,
                hasRollback = viewModel.hasRollbackSnapshot(feature.id),
                onAddNow = { viewModel.addFeatureNow(feature.id) },
                onToggleAddLater = { viewModel.toggleAddLater(feature.id, !feature.addLaterQueued) },
                onConfigure = { configuringFeature = feature },
                onToggleEnabled = { enabled -> viewModel.toggleFeatureEnabled(feature.id, enabled) },
                onTest = { viewModel.testFeature(feature.id) },
                onUpdate = { viewModel.updateFeature(feature.id) },
                onRollback = { viewModel.rollbackFeature(feature.id) },
                onRemove = { viewModel.removeFeature(feature.id) },
            )
        }
    }

    val editing = configuringFeature
    if (editing != null) {
        ConfigureFeatureDialog(
            feature = editing,
            onDismiss = { configuringFeature = null },
            onSave = { endpoint, notes, priority ->
                viewModel.configureFeature(editing.id, endpoint, notes, priority)
                configuringFeature = null
            },
        )
    }

    if (showProposeDialog) {
        ProposeFeatureDialog(
            onDismiss = { showProposeDialog = false },
            onSubmit = { name, desc, category, status, req, deps, priority ->
                viewModel.proposeUserFeature(name, desc, category, status, req, deps, priority)
                showProposeDialog = false
            },
        )
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun FutureFeatureStatusBadge(status: FeatureStatus) {
    val color = when (status) {
        FeatureStatus.IMPLEMENTED -> EmeraldOk
        FeatureStatus.PARTIALLY_IMPLEMENTED -> MaterialTheme.colorScheme.primary
        FeatureStatus.PLANNED -> MaterialTheme.colorScheme.secondary
        FeatureStatus.PENDING -> AmberWarn
        FeatureStatus.REQUIRES_API_KEY -> AmberWarn
        FeatureStatus.REQUIRES_PERMISSION -> MaterialTheme.colorScheme.secondary
        FeatureStatus.REQUIRES_EXTERNAL_SERVICE -> AmberWarn
        FeatureStatus.REQUIRES_NEW_APK_BUILD -> MaterialTheme.colorScheme.tertiary
        FeatureStatus.UNAVAILABLE -> RoseDanger
    }
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FutureFeatureCard(
    feature: FutureFeatureRecord,
    hasRollback: Boolean,
    onAddNow: () -> Unit,
    onToggleAddLater: () -> Unit,
    onConfigure: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onUpdate: () -> Unit,
    onRollback: () -> Unit,
    onRemove: () -> Unit,
) {
    val canToggleOn = !feature.safetyLocked && (
        feature.canAddNow ||
            feature.enabled ||
            feature.status == FeatureStatus.IMPLEMENTED ||
            feature.status == FeatureStatus.PARTIALLY_IMPLEMENTED
        )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("feature_card_${feature.id}"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(feature.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (feature.hindiName.isNotBlank() && feature.hindiName != feature.name) {
                        Text(
                            feature.hindiName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = feature.enabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = canToggleOn || feature.enabled,
                    modifier = Modifier.testTag("feature_switch_${feature.id}"),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FutureFeatureStatusBadge(feature.status)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = "${feature.category.label} • P${feature.priority}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = "${feature.proposedBy} • v${feature.configVersion}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (feature.syncedToCloud) {
                    Surface(color = EmeraldOk.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
                        Text(
                            text = "Cloud Synced",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldOk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Text(feature.description, style = MaterialTheme.typography.bodyMedium)

            if (feature.safetyLocked) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Lock, contentDescription = "Safety locked", tint = RoseDanger, modifier = Modifier.size(16.dp))
                    Text(
                        "Hard-locked disabled by owner safety policy.",
                        style = MaterialTheme.typography.labelMedium,
                        color = RoseDanger,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text("Requirements: ${feature.requirements}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Dependencies: ${feature.dependencies}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (feature.configEndpoint.isNotBlank() || feature.configNotes.isNotBlank()) {
                Text(
                    buildString {
                        if (feature.configEndpoint.isNotBlank()) append("Endpoint: ${feature.configEndpoint}")
                        if (feature.configEndpoint.isNotBlank() && feature.configNotes.isNotBlank()) append(" • ")
                        if (feature.configNotes.isNotBlank()) append("Notes: ${feature.configNotes}")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onAddNow,
                    enabled = !feature.safetyLocked && !feature.requiresNewApk &&
                        (feature.canAddNow || feature.status == FeatureStatus.IMPLEMENTED || feature.status == FeatureStatus.PARTIALLY_IMPLEMENTED),
                    modifier = Modifier.testTag("feature_add_now_${feature.id}"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (feature.enabled) "Active" else "Add Now")
                }

                OutlinedButton(
                    onClick = onToggleAddLater,
                    modifier = Modifier.testTag("feature_add_later_${feature.id}"),
                ) {
                    Icon(
                        if (feature.addLaterQueued) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (feature.addLaterQueued) "Queued" else "Add Later")
                }

                OutlinedButton(
                    onClick = onConfigure,
                    modifier = Modifier.testTag("feature_configure_${feature.id}"),
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Configure")
                }

                TextButton(
                    onClick = onTest,
                    modifier = Modifier.testTag("feature_test_${feature.id}"),
                ) { Text("Test") }

                TextButton(
                    onClick = onUpdate,
                    enabled = !feature.safetyLocked,
                    modifier = Modifier.testTag("feature_update_${feature.id}"),
                ) { Text("Update") }

                if (hasRollback) {
                    TextButton(
                        onClick = onRollback,
                        modifier = Modifier.testTag("feature_rollback_${feature.id}"),
                    ) { Text("Rollback") }
                }

                if (!feature.safetyLocked && feature.proposedBy != "SYSTEM") {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("feature_remove_${feature.id}"),
                    ) { Text("Remove", color = RoseDanger) }
                }
            }
        }
    }
}

@Composable
private fun ConfigureFeatureDialog(
    feature: FutureFeatureRecord,
    onDismiss: () -> Unit,
    onSave: (endpoint: String, notes: String, priority: Int) -> Unit,
) {
    var endpoint by remember(feature.id) { mutableStateOf(feature.configEndpoint) }
    var notes by remember(feature.id) { mutableStateOf(feature.configNotes) }
    var priority by remember(feature.id) { mutableFloatStateOf(feature.priority.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure: ${feature.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Do NOT paste secret API keys here. Put keys in AI Studio Secrets / backend .env. Use this for non-secret endpoint URLs and upgrade notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarn,
                )
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text("Service Endpoint / Adapter URL (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("config_endpoint_input"),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Upgrade Plan Notes") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("config_notes_input"),
                )
                Text("Priority: P${priority.toInt()} (1 Low – 5 Critical)", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = priority,
                    onValueChange = { priority = it },
                    valueRange = 1f..5f,
                    steps = 3,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(endpoint, notes, priority.toInt()) },
                modifier = Modifier.testTag("config_save_button"),
            ) { Text("Save v${feature.configVersion + 1}") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposeFeatureDialog(
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        description: String,
        category: FeatureCategory,
        status: FeatureStatus,
        requirements: String,
        dependencies: String,
        priority: Int,
    ) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var requirements by remember { mutableStateOf("") }
    var dependencies by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FeatureCategory.AUTOMATION_PLUGIN) }
    var selectedStatus by remember { mutableStateOf(FeatureStatus.PLANNED) }
    var priority by remember { mutableFloatStateOf(3f) }

    val selectableStatuses = remember {
        listOf(
            FeatureStatus.PLANNED,
            FeatureStatus.REQUIRES_API_KEY,
            FeatureStatus.REQUIRES_EXTERNAL_SERVICE,
            FeatureStatus.REQUIRES_NEW_APK_BUILD,
            FeatureStatus.UNAVAILABLE,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Propose New Future Feature") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Feature Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("propose_name_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("What should it do?") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("propose_desc_input"),
                )
                Text("Status", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectableStatuses.forEach { st ->
                        FilterChip(
                            selected = selectedStatus == st,
                            onClick = { selectedStatus = st },
                            label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Text("Category", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeatureCategory.entries.take(6).forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value = requirements,
                    onValueChange = { requirements = it },
                    label = { Text("Requirements (API key, permission, etc.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dependencies,
                    onValueChange = { dependencies = it },
                    label = { Text("Dependencies (engines / modules)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Priority: P${priority.toInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = priority,
                    onValueChange = { priority = it },
                    valueRange = 1f..5f,
                    steps = 3,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && description.isNotBlank()) {
                        onSubmit(name, description, selectedCategory, selectedStatus, requirements, dependencies, priority.toInt())
                    }
                },
                enabled = name.isNotBlank() && description.isNotBlank(),
                modifier = Modifier.testTag("propose_submit_button"),
            ) { Text("Save Plan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun FutureExpansionEntryCard(
    totalCount: Int,
    addLaterCount: Int,
    pendingCount: Int,
    onOpenCenter: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("future_expansion_entry_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Future Features & Expansion",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "$totalCount tracked • $addLaterCount in Add Later queue • $pendingCount pending upgrade",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Text(
                "View Implemented, Partially Implemented, Planned, API-Key, External Service, New-APK & Locked features. Propose new ideas anytime and sync plans to Firebase.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = onOpenCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_future_center_button"),
            ) {
                Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Future Upgrade Center")
            }
        }
    }
}
