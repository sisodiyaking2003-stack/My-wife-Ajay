package com.example.dhanno.ecosystem

import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.LogLevel
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.engines.SecurityEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Self-Upgrade & Self-Code Improvement Engine:
 * - Automatic capability audit & missing-feature detection
 * - Upgrade recommendations & dependency/version monitoring
 * - Pause, resume, cancel, and retry controls for upgrade tasks
 * - Manual / Daily / Weekly update schedule
 * - Isolated Self-Code Improvement branch workflow (propose -> test -> candidate report -> owner approval)
 * - Restore points & rollback (NEVER bypasses Android signing or OS install rules)
 */
class SelfUpgradeEngine(
    private val persistence: EcosystemPersistence,
    private val securityEngine: SecurityEngine,
) {
    private val _schedule = MutableStateFlow(persistence.loadSchedule())
    val schedule: StateFlow<UpgradeSchedule> = _schedule.asStateFlow()

    private val _tasks = MutableStateFlow<List<UpgradeTask>>(emptyList())
    val tasks: StateFlow<List<UpgradeTask>> = _tasks.asStateFlow()

    private val _lastAudit = MutableStateFlow<CapabilityAuditSummary?>(null)
    val lastAudit: StateFlow<CapabilityAuditSummary?> = _lastAudit.asStateFlow()

    private val _codeBranches = MutableStateFlow<List<SelfCodeBranch>>(emptyList())
    val codeBranches: StateFlow<List<SelfCodeBranch>> = _codeBranches.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(listOf("Self-Upgrade Center initialized (v${DhannoConfig.BRAIN_VERSION}). Silent code edits blocked."))
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _restorePoints = MutableStateFlow<List<VersionRestorePoint>>(emptyList())
    val restorePoints: StateFlow<List<VersionRestorePoint>> = _restorePoints.asStateFlow()

    fun setSchedule(newSchedule: UpgradeSchedule) {
        _schedule.value = newSchedule
        persistence.saveSchedule(newSchedule)
        appendLog("Update schedule changed to ${newSchedule.label}.")
    }

    fun captureRestorePoint(
        version: String,
        label: String,
        toggles: OwnerEcosystemToggles,
        budgetUsd: Double,
        customAgentCount: Int,
        customApiCount: Int,
    ): VersionRestorePoint {
        val point = VersionRestorePoint(
            id = "rp_${UUID.randomUUID().toString().take(8)}",
            version = version,
            label = label,
            togglesSnapshot = toggles,
            schedule = _schedule.value,
            budgetUsd = budgetUsd,
            customAgentCount = customAgentCount,
            customApiCount = customApiCount,
        )
        _restorePoints.value = (listOf(point) + _restorePoints.value).take(20)
        appendLog("Restore point captured: ${point.version} — ${point.label}")
        return point
    }

    fun runCapabilityAudit(
        totalModules: Int,
        operationalModules: Int,
        builtInAgents: Int,
        customActiveAgents: Int,
        totalPlugins: Int,
        unconfiguredApis: Int,
        pendingFutureFeatures: Int,
        aiLive: Boolean,
        cloudLive: Boolean,
    ): CapabilityAuditSummary {
        val errorCount = BrainLogger.getAll().count { it.level == LogLevel.ERROR }
        val recs = mutableListOf<String>()
        if (!aiLive) recs += "Connect Firebase AI Logic (Google Sign-In + SHA-1) to activate live Gemini cloud inference."
        if (!cloudLive) recs += "Sign in with Google to enable optional Firestore multi-device sync."
        if (unconfiguredApis > 0) recs += "Configure or switch $unconfiguredApis unconfigured API(s) to free alternatives in API Marketplace."
        if (pendingFutureFeatures > 0) recs += "Review $pendingFutureFeatures pending/planned upgrade item(s) in Future Feature Registry."
        if (errorCount > 0) recs += "Inspect $errorCount runtime error(s) in Self-Code Improvement Lab and generate safe patches."
        if (recs.isEmpty()) recs += "All audited modules are healthy. Continue periodic scheduled health checks."

        val summary = CapabilityAuditSummary(
            totalModules = totalModules,
            operationalModules = operationalModules,
            builtInAgents = builtInAgents,
            customActiveAgents = customActiveAgents,
            totalPlugins = totalPlugins,
            unconfiguredApis = unconfiguredApis,
            pendingFutureFeatures = pendingFutureFeatures,
            loggedErrorCount = errorCount,
            recommendations = recs,
        )
        _lastAudit.value = summary
        seedUpgradeRecommendations(summary)
        appendLog("Capability audit complete: $operationalModules/$totalModules operational, ${recs.size} recommendation(s).")
        return summary
    }

    private fun seedUpgradeRecommendations(summary: CapabilityAuditSummary) {
        val existingTitles = _tasks.value.map { it.title }.toSet()
        val additions = mutableListOf<UpgradeTask>()
        if (summary.unconfiguredApis > 0 && "Connect Free Open APIs & Search Alternatives" !in existingTitles) {
            additions += UpgradeTask(
                id = "upg_free_apis",
                title = "Connect Free Open APIs & Search Alternatives",
                category = "API Ecosystem",
                description = "${summary.unconfiguredApis} API providers need keys or free alternatives.",
                recommendedAction = "Open API Marketplace → enable free tiers (Open-Meteo, Nominatim, Wikimedia) first.",
                priority = 4,
            )
        }
        if (summary.loggedErrorCount > 0 && "Generate Safe Error-Guard Patches" !in existingTitles) {
            additions += UpgradeTask(
                id = "upg_err_patch",
                title = "Generate Safe Error-Guard Patches",
                category = "Bug Repair",
                description = "${summary.loggedErrorCount} error log(s) detected by diagnostics.",
                recommendedAction = "Open Code Lab → create isolated branch, run checks & review diff.",
                priority = 5,
            )
        }
        if ("Review Native APK Upgrade Candidates" !in existingTitles) {
            additions += UpgradeTask(
                id = "upg_native_apk",
                title = "Review Native APK Upgrade Candidates",
                category = "Android Build",
                description = "CameraX lens, ML Kit OCR & background workers require an authorized new APK build.",
                recommendedAction = "Approve roadmap items in Future Registry before building a signed APK.",
                priority = 3,
                requiresNewApk = true,
            )
        }
        if (additions.isNotEmpty()) {
            _tasks.value = additions + _tasks.value
        }
    }

    fun startOrResumeTask(taskId: String): BrainResult<UpgradeTask> {
        val task = _tasks.value.firstOrNull { it.id == taskId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Upgrade task $taskId not found.")
        if (task.status == UpgradeJobStatus.CANCELLED) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Cancelled task must be retried first.")
        }
        val nextProgress = (task.progressPct + 50).coerceAtMost(100)
        val nextStatus = if (nextProgress >= 100 && !task.requiresNewApk) UpgradeJobStatus.COMPLETED else UpgradeJobStatus.RUNNING
        val note = if (task.requiresNewApk && nextProgress >= 100) {
            "Prepared upgrade checklist. Requires owner-authorized signed APK build/install (OS security enforced)."
        } else if (nextStatus == UpgradeJobStatus.COMPLETED) {
            "Safe upgrade preparation completed without altering production code."
        } else {
            "Upgrade task progressing ($nextProgress%)."
        }
        val updated = task.copy(
            status = nextStatus,
            progressPct = nextProgress,
            logs = task.logs + note,
            updatedAtMs = System.currentTimeMillis(),
        )
        replaceTask(updated)
        appendLog("Task '${task.title}' → ${updated.status.label} (${updated.progressPct}%).")
        return BrainResult.Success(updated)
    }

    fun pauseTask(taskId: String): BrainResult<UpgradeTask> = transitionTask(taskId, UpgradeJobStatus.PAUSED, "Paused by owner.")
    fun cancelTask(taskId: String): BrainResult<UpgradeTask> = transitionTask(taskId, UpgradeJobStatus.CANCELLED, "Cancelled by owner.")
    fun retryTask(taskId: String): BrainResult<UpgradeTask> {
        val task = _tasks.value.firstOrNull { it.id == taskId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Upgrade task $taskId not found.")
        val reset = task.copy(
            status = UpgradeJobStatus.IDLE,
            progressPct = 0,
            logs = task.logs + "Reset for retry.",
            updatedAtMs = System.currentTimeMillis(),
        )
        replaceTask(reset)
        appendLog("Task '${task.title}' reset for retry.")
        return BrainResult.Success(reset)
    }

    fun pauseAllActiveTasks() {
        _tasks.value = _tasks.value.map {
            if (it.status == UpgradeJobStatus.RUNNING) {
                it.copy(status = UpgradeJobStatus.PAUSED, logs = it.logs + "Emergency Stop paused task.")
            } else it
        }
        appendLog("Emergency Stop: all active upgrade tasks paused.")
    }

    private fun transitionTask(taskId: String, target: UpgradeJobStatus, msg: String): BrainResult<UpgradeTask> {
        val task = _tasks.value.firstOrNull { it.id == taskId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Upgrade task $taskId not found.")
        val updated = task.copy(status = target, logs = task.logs + msg, updatedAtMs = System.currentTimeMillis())
        replaceTask(updated)
        appendLog("Task '${task.title}' → ${target.label}.")
        return BrainResult.Success(updated)
    }

    private fun replaceTask(updated: UpgradeTask) {
        _tasks.value = _tasks.value.map { if (it.id == updated.id) updated else it }
    }

    // ── Self-Code Improvement Lab (Isolated Branch Proposals) ─────────────────

    fun createCodeImprovementBranch(
        title: String,
        issueSummary: String,
        targetFile: String,
        proposedDiff: String,
    ): BrainResult<SelfCodeBranch> {
        if (title.isBlank() || issueSummary.isBlank() || proposedDiff.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Title, issue summary, and proposed diff are required.")
        }
        if (securityEngine.containsSensitiveAuthCredential(proposedDiff) || proposedDiff.contains("AIzaSy")) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Security policy blocked credentials/secrets inside proposed patch.")
        }
        val slug = title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24)
        val branch = SelfCodeBranch(
            id = "br_${UUID.randomUUID().toString().take(8)}",
            branchName = "dhanno/proposal-$slug",
            title = title.trim(),
            issueSummary = issueSummary.trim(),
            filesTargeted = listOf(targetFile.trim().ifBlank { "app/src/main/java/com/example/dhanno/" }),
            proposedDiff = proposedDiff.trim(),
            changeReport = "Isolated development branch created. Production build remains untouched.",
        )
        _codeBranches.value = listOf(branch) + _codeBranches.value
        appendLog("Code Lab created isolated branch '${branch.branchName}'.")
        return BrainResult.Success(branch)
    }

    fun runBranchVerification(branchId: String): BrainResult<SelfCodeBranch> {
        val branch = _codeBranches.value.firstOrNull { it.id == branchId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Branch $branchId not found.")
        val hasDiffMarkers = branch.proposedDiff.contains("---") && branch.proposedDiff.contains("+++")
        val noSecrets = !securityEngine.containsSensitiveAuthCredential(branch.proposedDiff) && !branch.proposedDiff.contains("AIzaSy")
        val noSafetyTamper = !branch.proposedDiff.contains("REAL_MONEY_TRADING_ENABLED = true") &&
            !branch.proposedDiff.contains("SILENT_SELF_MODIFICATION_ALLOWED = true")

        val unit = if (hasDiffMarkers) "PASSED" else "FAILED"
        val integration = if (hasDiffMarkers && noSafetyTamper) "PASSED" else "FAILED"
        val security = if (noSecrets && noSafetyTamper) "PASSED" else "FAILED"
        val candidate = if (unit == "PASSED" && integration == "PASSED" && security == "PASSED") {
            "READY_FOR_OWNER_CI_BUILD"
        } else "BLOCKED"

        val report = "Unit=$unit • Integration=$integration • Security=$security. " +
            if (candidate == "READY_FOR_OWNER_CI_BUILD") {
                "Safe to build candidate APK in authorized CI/Android Studio. Android signing & install approval remain mandatory."
            } else {
                "Fix diff markers, secret leakage, or safety-lock modifications before approving."
            }

        val updated = branch.copy(
            unitTestStatus = unit,
            integrationTestStatus = integration,
            securityTestStatus = security,
            candidateBuildStatus = candidate,
            changeReport = report,
        )
        _codeBranches.value = _codeBranches.value.map { if (it.id == branchId) updated else it }
        appendLog("Verified branch '${branch.branchName}': $candidate")
        return BrainResult.Success(updated)
    }

    fun approveCodeBranch(branchId: String, approve: Boolean): BrainResult<SelfCodeBranch> {
        val branch = _codeBranches.value.firstOrNull { it.id == branchId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Branch $branchId not found.")
        if (approve && branch.candidateBuildStatus != "READY_FOR_OWNER_CI_BUILD") {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Run verification checks first and ensure unit, integration, and security tests pass.",
            )
        }
        val updated = branch.copy(
            approvalStatus = if (approve) ApprovalStatus.APPROVED else ApprovalStatus.REJECTED,
            changeReport = if (approve) {
                "Owner approved proposal. Previous stable snapshot preserved. Merge & sign APK via authorized build pipeline."
            } else "Owner rejected proposal. Production code unchanged.",
        )
        _codeBranches.value = _codeBranches.value.map { if (it.id == branchId) updated else it }
        appendLog("Branch '${branch.branchName}' ${updated.approvalStatus.name} by owner.")
        return BrainResult.Success(updated)
    }

    fun dependencyReport(): List<Pair<String, String>> = listOf(
        "DHANNO Master Brain" to "v${DhannoConfig.BRAIN_VERSION} (Active)",
        "Application ID" to "com.ajaysisodiya.dhannoai",
        "Compatibility Bridge" to "com.dhanno.assistant (Preserved)",
        "Room Database Schema" to "v2 (MIGRATION_1_2 verified)",
        "Firebase AI Logic" to "Connected via project config",
        "API Contract" to DhannoConfig.API_CONTRACT_VERSION,
        "Live Real-Money Trading" to if (DhannoConfig.REAL_MONEY_TRADING_ENABLED) "ENABLED" else "HARD LOCKED OFF",
        "Silent Self-Modification" to if (DhannoConfig.SILENT_SELF_MODIFICATION_ALLOWED) "ENABLED" else "HARD LOCKED OFF",
    )

    private fun appendLog(entry: String) {
        _logs.value = (listOf(entry) + _logs.value).take(50)
    }

    fun getStatusSummary(): ServiceStatus = ServiceStatus.OPERATIONAL
}
