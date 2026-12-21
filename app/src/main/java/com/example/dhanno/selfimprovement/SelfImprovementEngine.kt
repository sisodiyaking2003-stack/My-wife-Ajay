package com.example.dhanno.selfimprovement

import com.example.dhanno.core.ApprovalStatus
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainLogger
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ImprovementProposal(
    val id: String,
    val title: String,
    val detectedIssue: String,
    val proposedPatchDiff: String,
    val targetVersion: String,
    val baseVersion: String,
    val testStatus: String, // PENDING | PASSED | FAILED
    val approvalStatus: ApprovalStatus = ApprovalStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class VersionSnapshot(
    val version: String,
    val note: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Self-Improvement engine with strict owner governance:
 * - Analyzes runtime errors & detects missing capabilities
 * - Generates proposals & unified diff patches
 * - Runs automated validation checks
 * - Compares versions & supports rollback snapshots
 * - NEVER silently modifies application code — always requires owner approval!
 */
class SelfImprovementEngine {
    private val _proposals = MutableStateFlow<List<ImprovementProposal>>(emptyList())
    val proposals: StateFlow<List<ImprovementProposal>> = _proposals.asStateFlow()

    private val _snapshots = MutableStateFlow(
        listOf(VersionSnapshot(DhannoConfig.BRAIN_VERSION, "Initial master brain baseline")),
    )
    val snapshots: StateFlow<List<VersionSnapshot>> = _snapshots.asStateFlow()

    fun analyzeErrorsAndGenerateProposals(): List<ImprovementProposal> {
        val errors = BrainLogger.getAll().filter { it.level == LogLevel.ERROR }
        val generated = mutableListOf<ImprovementProposal>()

        if (errors.isNotEmpty()) {
            val topError = errors.last()
            val proposal = ImprovementProposal(
                id = UUID.randomUUID().toString(),
                title = "Guard error in ${topError.tag}",
                detectedIssue = "${errors.size} error(s) logged. Latest: ${topError.message}",
                proposedPatchDiff = """
                    --- a/dhanno/${topError.tag.lowercase()}.kt
                    +++ b/dhanno/${topError.tag.lowercase()}.kt
                    @@ -1,3 +1,5 @@
                    +// Proposal: add explicit fallback & structured validation
                    +// Issue: ${topError.message.take(80)}
                """.trimIndent(),
                baseVersion = _snapshots.value.last().version,
                targetVersion = bumpPatch(_snapshots.value.last().version),
                testStatus = "PENDING",
            )
            generated += proposal
        }

        val firebaseMissing = ImprovementProposal(
            id = UUID.randomUUID().toString(),
            title = "Enable Firebase AI Logic & Firestore Sync",
            detectedIssue = "Missing capability: live Gemini inference and multi-device Firestore sync are unconfigured (Firebase setup was declined).",
            proposedPatchDiff = """
                --- a/app/build.gradle.kts
                +++ b/app/build.gradle.kts
                @@ -86,3 +86,3 @@
                - // implementation(platform(libs.firebase.bom))
                + implementation(platform(libs.firebase.bom))
                - // implementation(libs.firebase.ai)
                + implementation(libs.firebase.ai)
            """.trimIndent(),
            baseVersion = _snapshots.value.last().version,
            targetVersion = bumpPatch(_snapshots.value.last().version),
            testStatus = "PENDING",
        )
        if (_proposals.value.none { it.title == firebaseMissing.title }) {
            generated += firebaseMissing
        }

        _proposals.value = generated + _proposals.value
        return generated
    }

    fun runAutomatedCheck(proposalId: String): BrainResult<ImprovementProposal> {
        val proposal = _proposals.value.firstOrNull { it.id == proposalId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Proposal $proposalId not found.")
        val validPatch = proposal.proposedPatchDiff.contains("---") && proposal.proposedPatchDiff.contains("+++")
        val updated = proposal.copy(testStatus = if (validPatch) "PASSED" else "FAILED")
        _proposals.value = _proposals.value.map { if (it.id == proposalId) updated else it }
        return BrainResult.Success(updated)
    }

    fun approveProposal(proposalId: String, ownerConfirmed: Boolean): BrainResult<ImprovementProposal> {
        if (!ownerConfirmed) {
            return BrainResult.Failure(
                BrainErrorCode.APPROVAL_REQUIRED,
                "Owner approval is mandatory. DHANNO AI never silently modifies application code.",
            )
        }
        val proposal = _proposals.value.firstOrNull { it.id == proposalId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Proposal $proposalId not found.")
        if (proposal.testStatus != "PASSED") {
            return BrainResult.Failure(
                BrainErrorCode.INVALID_INPUT,
                "Automated check must pass before approving proposal.",
            )
        }
        val approved = proposal.copy(approvalStatus = ApprovalStatus.APPROVED)
        _proposals.value = _proposals.value.map { if (it.id == proposalId) approved else it }
        _snapshots.value = _snapshots.value + VersionSnapshot(
            version = approved.targetVersion,
            note = "Owner-approved proposal: ${approved.title} (patch ready for manual CI/review)",
        )
        return BrainResult.Success(approved)
    }

    fun rejectProposal(proposalId: String): BrainResult<ImprovementProposal> {
        val proposal = _proposals.value.firstOrNull { it.id == proposalId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Proposal $proposalId not found.")
        val rejected = proposal.copy(approvalStatus = ApprovalStatus.REJECTED)
        _proposals.value = _proposals.value.map { if (it.id == proposalId) rejected else it }
        return BrainResult.Success(rejected)
    }

    fun rollbackTo(version: String): BrainResult<VersionSnapshot> {
        val target = _snapshots.value.firstOrNull { it.version == version }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Snapshot version $version not found.")
        val idx = _snapshots.value.indexOf(target)
        _snapshots.value = _snapshots.value.take(idx + 1)
        return BrainResult.Success(target)
    }

    fun compareVersions(fromVersion: String, toVersion: String): String =
        "Comparing $fromVersion → $toVersion | Silent modification policy: BLOCKED | Snapshots stored: ${_snapshots.value.size}"

    private fun bumpPatch(version: String): String {
        val parts = version.split(".")
        return if (parts.size == 3) {
            "${parts[0]}.${parts[1]}.${(parts[2].toIntOrNull() ?: 0) + 1}"
        } else "$version.1"
    }
}
