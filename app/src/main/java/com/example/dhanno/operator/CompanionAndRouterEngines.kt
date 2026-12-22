package com.example.dhanno.operator

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

// ── 1. Always-Available Companion Settings & Live Status Narrator ─────────────

enum class NotificationFrequency(val label: String) {
    QUIET("Quiet (Only Critical)"),
    IMPORTANT_ONLY("Important Milestones"),
    FREQUENT("Frequent Updates"),
}

enum class CompanionStyle(val label: String) {
    WARM_COMPANION("Warm Hindi Companion"),
    CONCISE_OPERATOR("Concise Operator"),
    MENTOR_EXPLAINER("Mentor & Explainer"),
}

data class CompanionState(
    val quietMode: Boolean = false,
    val muted: Boolean = false,
    val paused: Boolean = false,
    val notificationFrequency: NotificationFrequency = NotificationFrequency.IMPORTANT_ONLY,
    val style: CompanionStyle = CompanionStyle.WARM_COMPANION,
    val speakingRate: Float = 1.0f,
    val currentActivity: String = "Standing by for owner goals",
    val currentReason: String = "Ready in local-first workspace",
    val blockedReason: String? = null,
    val approvalNeeded: Boolean = false,
)

class CompanionController {
    private val _state = MutableStateFlow(CompanionState())
    val state: StateFlow<CompanionState> = _state.asStateFlow()

    fun setQuietMode(enabled: Boolean) {
        _state.value = _state.value.copy(
            quietMode = enabled,
            notificationFrequency = if (enabled) NotificationFrequency.QUIET else NotificationFrequency.IMPORTANT_ONLY,
        )
    }

    fun setMuted(muted: Boolean) { _state.value = _state.value.copy(muted = muted) }
    fun setPaused(paused: Boolean) { _state.value = _state.value.copy(paused = paused, currentActivity = if (paused) "Paused by owner" else "Active") }
    fun setNotificationFrequency(freq: NotificationFrequency) { _state.value = _state.value.copy(notificationFrequency = freq) }
    fun setStyle(style: CompanionStyle) { _state.value = _state.value.copy(style = style) }
    fun setSpeakingRate(rate: Float) { _state.value = _state.value.copy(speakingRate = rate.coerceIn(0.6f, 1.6f)) }

    fun updateNarrative(activity: String, reason: String, blocked: String? = null, approvalNeeded: Boolean = false) {
        _state.value = _state.value.copy(
            currentActivity = activity,
            currentReason = reason,
            blockedReason = blocked,
            approvalNeeded = approvalNeeded,
        )
    }

    fun emergencyStop() {
        _state.value = _state.value.copy(
            paused = true,
            muted = true,
            currentActivity = "EMERGENCY STOP ACTIVE",
            currentReason = "Halted by Ajay Sisodiya",
            approvalNeeded = false,
        )
    }
}

// ── 2. Provider-Independent Model Router & Cost Matrix ────────────────────────

data class ModelRouteEntry(
    val taskCategory: String,
    val primaryModel: String,
    val fallbackModel: String,
    val localOfflineOption: String,
    val estimatedCostLabel: String,
    val isCloudRequired: Boolean,
    val status: ServiceStatus,
)

class ModelRouterEngine {
    private val _routes = MutableStateFlow(defaultRoutes())
    val routes: StateFlow<List<ModelRouteEntry>> = _routes.asStateFlow()

    fun resolveBestModel(taskCategory: String, isOnline: Boolean, aiLive: Boolean, preferLowCost: Boolean = true): ModelRouteEntry {
        val base = _routes.value.firstOrNull { it.taskCategory.equals(taskCategory, true) }
            ?: _routes.value.first()
        return when {
            !isOnline || !aiLive -> base.copy(
                primaryModel = base.localOfflineOption,
                status = ServiceStatus.OPERATIONAL,
            )
            preferLowCost -> base.copy(primaryModel = base.fallbackModel, status = ServiceStatus.OPERATIONAL)
            else -> base.copy(status = ServiceStatus.OPERATIONAL)
        }
    }

    fun updatePrimaryModel(taskCategory: String, modelId: String) {
        _routes.value = _routes.value.map {
            if (it.taskCategory.equals(taskCategory, true)) it.copy(primaryModel = modelId) else it
        }
    }

    companion object {
        fun defaultRoutes(): List<ModelRouteEntry> = listOf(
            ModelRouteEntry("General Chat (Hindi/English)", "gemini-4-hydrogen", "gemini-3.5-flash-lite", "Offline Local Hindi Router", "Low / Free Tier", true, ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED),
            ModelRouteEntry("Deep Reasoning & Planning", "gemini-4-carbon", "gemini-4-hydrogen", "Deterministic Multi-Step Planner", "Medium (Budget Guarded)", true, ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED),
            ModelRouteEntry("Code & Architecture", "gemini-helium", "gemini-4-hydrogen", "Software Factory Local Templates", "Low-Medium", true, ServiceStatus.PLACEHOLDER_FIREBASE_REQUIRED),
            ModelRouteEntry("Fast Summarization", "gemini-3.5-flash-lite", "gemini-3.5-flash-lite", "Extractive Local Summarizer", "Very Low / Free Tier", false, ServiceStatus.OPERATIONAL),
            ModelRouteEntry("Voice & Hindi TTS", "gemini-3.8-flash-tts", "Android Device TTS (hi-IN)", "Android Device TTS (hi-IN)", "Free (On-Device)", false, ServiceStatus.OPERATIONAL),
            ModelRouteEntry("Image Generation", "gemini-nano-banana-3", "Local Prompt & Spec Builder", "Prompt Builder Only", "Paid / Blaze Required", true, ServiceStatus.UNCONFIGURED_EXTERNAL),
            ModelRouteEntry("Video Generation", "gemini-omni-1.2-flash", "Local Storyboard & SRT Builder", "Storyboard + SRT Only", "Paid API Required", true, ServiceStatus.UNCONFIGURED_EXTERNAL),
        )
    }
}

// ── 3. Software Factory Workspace Blueprint Generator ─────────────────────────

enum class SoftwareProjectType(val label: String) {
    BUSINESS_WEBSITE("Business Website"),
    WEB_APP("Full-Stack Web App"),
    ANDROID_APP("Android App (Kotlin/Compose)"),
    BACKEND_API("Backend REST API"),
    AUTOMATION_SCRIPT("Automation Workflow"),
}

data class SoftwareProjectBlueprint(
    val id: String,
    val name: String,
    val type: SoftwareProjectType,
    val stackSummary: String,
    val fileTree: List<String>,
    val testChecklist: List<String>,
    val securityChecklist: List<String>,
    val deploymentNote: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

class SoftwareFactoryEngine {
    private val _workspaces = MutableStateFlow<List<SoftwareProjectBlueprint>>(emptyList())
    val workspaces: StateFlow<List<SoftwareProjectBlueprint>> = _workspaces.asStateFlow()

    fun generateBlueprint(name: String, type: SoftwareProjectType): BrainResult<SoftwareProjectBlueprint> {
        val clean = name.trim()
        if (clean.isEmpty()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Enter a project name to generate blueprint.")
        }
        val (stack, files, tests) = when (type) {
            SoftwareProjectType.BUSINESS_WEBSITE -> Triple(
                "Responsive HTML/CSS/JS or React + Tailwind + Free static hosting",
                listOf("index.html", "src/pages/Home.tsx", "src/pages/Services.tsx", "src/pages/Contact.tsx", "src/components/Navbar.tsx", "public/manifest.json", "README.md"),
                listOf("Mobile & desktop responsiveness", "SEO meta tags & accessibility", "Contact form input validation", "Broken link check"),
            )
            SoftwareProjectType.WEB_APP -> Triple(
                "React/TypeScript frontend + Node/Express API + PostgreSQL/Firestore",
                listOf("frontend/src/App.tsx", "frontend/src/api.ts", "backend/src/server.ts", "backend/src/routes.ts", "db/schema.sql", "tests/integration.test.ts", ".env.example"),
                listOf("API schema validation", "Auth token verification", "Unit & integration test suite", "Zero leaked secrets check"),
            )
            SoftwareProjectType.ANDROID_APP -> Triple(
                "Kotlin + Jetpack Compose + Material 3 + Room + MVVM",
                listOf("app/src/main/java/ui/MainScreen.kt", "app/src/main/java/viewmodel/MainViewModel.kt", "app/src/main/java/data/AppDatabase.kt", "app/src/test/AppRobolectricTest.kt", "AndroidManifest.xml"),
                listOf("compile_applet / Gradle build", "Robolectric CUJ tests", "Edge-to-edge & 48dp targets", "Runtime permission denial path"),
            )
            SoftwareProjectType.BACKEND_API -> Triple(
                "Node.js/TypeScript REST API + OpenAPI spec + Rate limiting",
                listOf("src/index.ts", "src/controllers/", "src/middleware/auth.ts", "src/middleware/rateLimit.ts", "openapi.yaml", "tests/api.test.ts", ".env.example"),
                listOf("Contract validation", "Rate limit enforcement", "Error code normalization", "Secret env audit"),
            )
            SoftwareProjectType.AUTOMATION_SCRIPT -> Triple(
                "Rule-based workflow spec + Retry policy + Owner approval gates",
                listOf("workflows/pipeline.json", "workflows/triggers.md", "scripts/validate.js", "logs/audit-schema.json"),
                listOf("Dry-run test", "Retry cap enforcement", "Idempotency check", "Approval pause check"),
            )
        }
        val bp = SoftwareProjectBlueprint(
            id = "sf_${UUID.randomUUID().toString().take(8)}",
            name = clean,
            type = type,
            stackSummary = stack,
            fileTree = files,
            testChecklist = tests,
            securityChecklist = listOf(
                "No hardcoded API keys, tokens, OTPs, or passwords",
                "Least-privilege permissions & auth checks",
                "Isolated branch/workspace before modifying stable code",
                "Owner approval required before production deployment",
            ),
            deploymentNote = "Blueprint generated locally. Production deployment requires owner approval and connected hosting/CI credentials.",
        )
        _workspaces.value = (listOf(bp) + _workspaces.value).take(20)
        return BrainResult.Success(bp)
    }

    fun deleteBlueprint(id: String) {
        _workspaces.value = _workspaces.value.filterNot { it.id == id }
    }

    /**
     * Generates real starter project files on disk inside an isolated subdirectory of workspaceRoot,
     * computes exact file/byte counts, and runs a static zero-secret security verification scan.
     */
    fun generateAndVerifyProjectFiles(
        workspaceRoot: java.io.File,
        name: String,
        type: SoftwareProjectType,
    ): BrainResult<GeneratedProjectReport> {
        val clean = name.trim()
        if (clean.isEmpty()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Enter a project name before generating files.")
        }
        val slug = clean.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "dhanno_project" }
        val projectDir = java.io.File(workspaceRoot, "software_factory/$slug")
        return runCatching {
            val filesToWrite: Map<String, String> = when (type) {
                SoftwareProjectType.BUSINESS_WEBSITE -> mapOf(
                    "index.html" to """<!doctype html>
<html lang="hi">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>$clean</title>
  <link rel="stylesheet" href="styles.css" />
</head>
<body>
  <header><h1>$clean</h1><p>Created by DHANNO AI Software Factory</p></header>
  <main id="app"><section><h2>Services</h2><p>Ready for customization.</p></section></main>
  <script src="app.js"></script>
</body>
</html>
""",
                    "styles.css" to """body { font-family: system-ui, sans-serif; margin: 0; padding: 24px; background: #0f172a; color: #f8fafc; }
header { border-bottom: 1px solid #334155; padding-bottom: 16px; margin-bottom: 24px; }
""",
                    "app.js" to """export function getProjectBanner() { return "$clean — Ready"; }
if (typeof document !== "undefined") { console.log(getProjectBanner()); }
""",
                    "tests/smoke.test.js" to """import assert from "node:assert/strict";
import { getProjectBanner } from "../app.js";
assert.ok(getProjectBanner().includes("$clean"));
console.log("SMOKE_TEST_PASS");
""",
                    ".env.example" to "API_BASE_URL=https://example.com/api\n",
                    "README.md" to "# $clean\n\nGenerated by DHANNO AI Software Factory.\n\n## Verify\nRun `node tests/smoke.test.js`.\n",
                )
                SoftwareProjectType.WEB_APP, SoftwareProjectType.BACKEND_API -> mapOf(
                    "src/server.js" to """export function createHealthResponse() {
  return { service: "$clean", status: "OK", mode: "isolated_workspace" };
}
""",
                    "tests/health.test.js" to """import assert from "node:assert/strict";
import { createHealthResponse } from "../src/server.js";
const res = createHealthResponse();
assert.equal(res.status, "OK");
console.log("HEALTH_TEST_PASS");
""",
                    "package.json" to """{ "name": "$slug", "version": "0.1.0", "type": "module", "scripts": { "test": "node tests/health.test.js" } }
""",
                    ".env.example" to "PORT=3000\nSERVICE_API_KEY=\n",
                    "README.md" to "# $clean\n\nRun `npm test` in an isolated Node 20+ environment.\n",
                )
                SoftwareProjectType.ANDROID_APP -> mapOf(
                    "app/src/main/kotlin/MainScreen.kt" to """package com.example.$slug

fun projectTitle(): String = "$clean"
""",
                    "app/src/test/kotlin/MainScreenTest.kt" to """package com.example.$slug

// Verification checklist stub generated by DHANNO AI Software Factory
// Assert projectTitle() == "$clean"
""",
                    ".env.example" to "BACKEND_BASE_URL=\n",
                    "README.md" to "# $clean (Android Kotlin/Compose Starter)\n\nImport into an isolated Android Studio module and run Gradle unit tests.\n",
                )
                SoftwareProjectType.AUTOMATION_SCRIPT -> mapOf(
                    "workflows/pipeline.json" to """{ "name": "$clean", "requiresOwnerApproval": true, "maxRetries": 3, "steps": ["validate", "execute", "verify"] }
""",
                    "scripts/validate.js" to """import fs from "node:fs";
const cfg = JSON.parse(fs.readFileSync("./workflows/pipeline.json", "utf8"));
if (!cfg.requiresOwnerApproval) throw new Error("Approval gate required");
console.log("PIPELINE_VALID");
""",
                    "README.md" to "# $clean (Automation Pipeline)\n\nRun `node scripts/validate.js` before enabling.\n",
                )
            }

            var totalBytes = 0L
            val createdPaths = mutableListOf<String>()
            val secretPattern = Regex("(?i)(AIza[0-9A-Za-z\\-_]{20,}|sk-[0-9A-Za-z]{20,}|ghp_[0-9A-Za-z]{20,}|AKIA[0-9A-Z]{16})")
            var secretScanClean = true

            filesToWrite.forEach { (relPath, content) ->
                val target = java.io.File(projectDir, relPath)
                target.parentFile?.mkdirs()
                target.writeText(content, Charsets.UTF_8)
                totalBytes += target.length()
                createdPaths.add(relPath)
                if (secretPattern.containsMatchIn(content)) {
                    secretScanClean = false
                }
            }

            val report = GeneratedProjectReport(
                projectName = clean,
                type = type,
                outputDirectory = projectDir.absolutePath,
                filesCreated = createdPaths,
                fileCount = createdPaths.size,
                totalBytes = totalBytes,
                secretScanPassed = secretScanClean,
                verificationSummary = if (secretScanClean) {
                    "PASS: ${createdPaths.size} file(s) written ($totalBytes bytes). Zero hardcoded secrets detected. Ready for isolated test/build."
                } else {
                    "WARN: Potential secret pattern detected inside generated output!"
                },
            )
            generateBlueprint(clean, type)
            BrainResult.Success(report)
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Software Factory write failed: ${ex.message}", cause = ex)
        }
    }
}

data class GeneratedProjectReport(
    val projectName: String,
    val type: SoftwareProjectType,
    val outputDirectory: String,
    val filesCreated: List<String>,
    val fileCount: Int,
    val totalBytes: Long,
    val secretScanPassed: Boolean,
    val verificationSummary: String,
    val generatedAtMs: Long = System.currentTimeMillis(),
)
