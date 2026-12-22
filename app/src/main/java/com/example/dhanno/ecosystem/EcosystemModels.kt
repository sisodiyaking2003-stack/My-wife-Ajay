package com.example.dhanno.ecosystem

import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.ServiceStatus

// ── 1. Owner Control Ecosystem Toggles & Restore Points ──────────────────────

data class OwnerEcosystemToggles(
    val autonomousModeEnabled: Boolean = true,
    val selfUpgradeEnabled: Boolean = true,
    val apiDiscoveryEnabled: Boolean = true,
    val pluginInstallEnabled: Boolean = true,
    val agentCreationEnabled: Boolean = true,
    val autoMaintenanceEnabled: Boolean = true,
    val cloudSyncEnabled: Boolean = true,
    val localMemoryEnabled: Boolean = true,
    val requireApprovalForUpdates: Boolean = true,
    val requireApprovalForPaidApis: Boolean = true,
    val emergencyStopActive: Boolean = false,
)

data class VersionRestorePoint(
    val id: String,
    val version: String,
    val label: String,
    val togglesSnapshot: OwnerEcosystemToggles,
    val schedule: UpgradeSchedule,
    val budgetUsd: Double,
    val customAgentCount: Int,
    val customApiCount: Int,
    val createdAtMs: Long = System.currentTimeMillis(),
)

// ── 2. Self-Upgrade Center & Self-Code Improvement ───────────────────────────

enum class UpgradeJobStatus(val label: String) {
    IDLE("Ready"),
    RUNNING("Running"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

enum class UpgradeSchedule(val label: String) {
    MANUAL("Manual Only"),
    DAILY("Daily Check"),
    WEEKLY("Weekly Check"),
}

data class UpgradeTask(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val recommendedAction: String,
    val status: UpgradeJobStatus = UpgradeJobStatus.IDLE,
    val priority: Int = 3,
    val progressPct: Int = 0,
    val requiresNewApk: Boolean = false,
    val requiresOwnerApproval: Boolean = true,
    val logs: List<String> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class CapabilityAuditSummary(
    val totalModules: Int,
    val operationalModules: Int,
    val builtInAgents: Int,
    val customActiveAgents: Int,
    val totalPlugins: Int,
    val unconfiguredApis: Int,
    val pendingFutureFeatures: Int,
    val loggedErrorCount: Int,
    val recommendations: List<String>,
    val auditedAtMs: Long = System.currentTimeMillis(),
)

data class SelfCodeBranch(
    val id: String,
    val branchName: String,
    val title: String,
    val issueSummary: String,
    val filesTargeted: List<String>,
    val proposedDiff: String,
    val unitTestStatus: String = "PENDING",
    val integrationTestStatus: String = "PENDING",
    val securityTestStatus: String = "PENDING",
    val candidateBuildStatus: String = "NOT_BUILT",
    val approvalStatus: ApprovalStatus = ApprovalStatus.PENDING,
    val changeReport: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

// ── 3. API Marketplace & Cost Management ─────────────────────────────────────

enum class ApiPricingTier(val label: String) {
    FREE("Free"),
    FREEMIUM("Freemium"),
    PAID("Paid"),
}

data class ApiProviderEntry(
    val id: String,
    val name: String,
    val category: String,
    val baseUrl: String,
    val docsUrl: String,
    val pricingTier: ApiPricingTier,
    val estimatedMonthlyCostUsd: Double,
    val freeQuotaSummary: String,
    val privacyPolicySummary: String,
    val featureSummary: String,
    val requiresApiKey: Boolean,
    val requiredEnvKeyName: String? = null,
    val isCustom: Boolean = false,
    val safetyLocked: Boolean = false,
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val usageCount: Int = 0,
    val failureCount: Int = 0,
    val lastLatencyMs: Long = 0L,
    val lastTestResult: String? = null,
    val fallbackProviderId: String? = null,
    val status: ServiceStatus = ServiceStatus.UNCONFIGURED_EXTERNAL,
)

data class ApiComparisonResult(
    val providerA: String,
    val providerB: String,
    val costComparison: String,
    val privacyComparison: String,
    val recommendation: String,
)

data class CostBudgetConfig(
    val monthlyBudgetUsd: Double = 25.0,
    val alertThresholdPct: Int = 80,
    val estimatedMonthlySpendUsd: Double = 0.0,
    val preferFreeAlternatives: Boolean = true,
    val authorizedPaidApiIds: Set<String> = emptySet(),
    val alerts: List<String> = emptyList(),
)

// ── 4. Agent Builder (Custom Specialist Agents) ──────────────────────────────

data class CustomSpecialistAgent(
    val id: String,
    val name: String,
    val hindiName: String,
    val domain: String,
    val instructions: String,
    val allowedTools: List<String> = emptyList(),
    val sensitiveCapability: Boolean = false,
    val ownerApproved: Boolean = false,
    val testStatus: String = "UNTESTED", // UNTESTED | PASSED | FAILED
    val testSummary: String = "",
    val active: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

// ── 5. Self-Maintenance & Repair ─────────────────────────────────────────────

enum class CheckSeverity(val label: String) {
    PASS("PASS"),
    WARN("WARN"),
    FAIL("FAIL"),
}

data class MaintenanceCheckResult(
    val id: String,
    val checkName: String,
    val severity: CheckSeverity,
    val detail: String,
    val suggestedSafeFix: String? = null,
    val autoFixable: Boolean = false,
)

data class MaintenanceAuditReport(
    val checks: List<MaintenanceCheckResult>,
    val overallStatus: CheckSeverity,
    val backupSnapshotId: String? = null,
    val repairsApplied: List<String> = emptyList(),
    val generatedAtMs: Long = System.currentTimeMillis(),
)
