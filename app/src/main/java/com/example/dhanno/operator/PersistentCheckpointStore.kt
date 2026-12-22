package com.example.dhanno.operator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Durable local persistence for Operator Task Checkpoints & Automatic Resume queue.
 * Ensures tasks, pending approvals, and project blueprints survive app restarts
 * and cleanly prepares non-private cross-device sync bundles.
 */
class PersistentCheckpointStore(appContext: Context? = null) {
    private val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveCheckpoints(items: List<OperatorTaskCheckpoint>) {
        val arr = JSONArray()
        items.take(25).forEach { cp ->
            val subArr = JSONArray()
            cp.subtasks.forEach { st ->
                subArr.put(
                    JSONObject()
                        .put("order", st.order)
                        .put("title", st.title)
                        .put("assignedAgentId", st.assignedAgentId)
                        .put("assignedAgentName", st.assignedAgentName)
                        .put("environment", st.environment.name)
                        .put("status", st.status.name)
                        .put("outputSummary", st.outputSummary)
                        .put("requiresApproval", st.requiresApproval),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", cp.id)
                    .put("goal", cp.goal)
                    .put("domain", cp.domain)
                    .put("overallStatus", cp.overallStatus.name)
                    .put("completedCount", cp.completedCount)
                    .put("pendingCount", cp.pendingCount)
                    .put("blockedCount", cp.blockedCount)
                    .put("failedCount", cp.failedCount)
                    .put("explanation", cp.explanation)
                    .put("requiresOwnerApproval", cp.requiresOwnerApproval)
                    .put("createdAtMs", cp.createdAtMs)
                    .put("subtasks", subArr),
            )
        }
        prefs?.edit()?.putString(KEY_CHECKPOINTS, arr.toString())?.apply()
    }

    fun loadCheckpoints(): List<OperatorTaskCheckpoint> {
        val raw = prefs?.getString(KEY_CHECKPOINTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val subArr = o.optJSONArray("subtasks") ?: JSONArray()
                    val subs = buildList {
                        for (j in 0 until subArr.length()) {
                            val s = subArr.getJSONObject(j)
                            add(
                                OperatorSubtask(
                                    order = s.getInt("order"),
                                    title = s.getString("title"),
                                    assignedAgentId = s.getString("assignedAgentId"),
                                    assignedAgentName = s.getString("assignedAgentName"),
                                    environment = OperatorEnvironment.entries.firstOrNull { it.name == s.optString("environment") }
                                        ?: OperatorEnvironment.BUSINESS_APPS,
                                    status = OperatorStepStatus.entries.firstOrNull { it.name == s.optString("status") }
                                        ?: OperatorStepStatus.PENDING,
                                    outputSummary = s.optString("outputSummary", ""),
                                    requiresApproval = s.optBoolean("requiresApproval", false),
                                ),
                            )
                        }
                    }
                    add(
                        OperatorTaskCheckpoint(
                            id = o.getString("id"),
                            goal = o.getString("goal"),
                            domain = o.getString("domain"),
                            clarifyingQuestions = emptyList(),
                            subtasks = subs,
                            overallStatus = OperatorStepStatus.entries.firstOrNull { it.name == o.optString("overallStatus") }
                                ?: OperatorStepStatus.PENDING,
                            completedCount = o.optInt("completedCount", 0),
                            pendingCount = o.optInt("pendingCount", 0),
                            blockedCount = o.optInt("blockedCount", 0),
                            failedCount = o.optInt("failedCount", 0),
                            explanation = o.optString("explanation", ""),
                            requiresOwnerApproval = o.optBoolean("requiresOwnerApproval", false),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun buildCrossDeviceSyncSummary(
        nonPrivateMemoryCount: Int,
        blueprintCount: Int,
        checkpointCount: Int,
        cloudSignedIn: Boolean,
    ): String {
        val status = if (cloudSignedIn) "READY_FOR_FIRESTORE_SYNC" else "LOCAL_ONLY (Google Sign-In required)"
        return "Sync Bundle [$status]: $nonPrivateMemoryCount non-private memories • $blueprintCount project blueprints • $checkpointCount task checkpoints (OTPs/private records strictly excluded)."
    }

    companion object {
        private const val PREFS_NAME = "dhanno_checkpoints_v1"
        private const val KEY_CHECKPOINTS = "operator_checkpoints_json"
    }
}
