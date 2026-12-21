package com.dhanno.assistant

import android.content.Context
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.ProcessedMessageResponse
import com.example.dhanno.api.DhannoClient
import com.example.dhanno.core.AgentRole
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ExecutionPlan
import com.example.dhanno.core.MemoryType
import com.example.dhanno.core.ToolInvocationResult
import com.example.dhanno.core.UserRole
import com.example.dhanno.memory.DhannoDatabase
import kotlinx.coroutines.flow.Flow

import com.example.dhanno.ai.AiRepository
import com.example.dhanno.ai.PlaceholderAiRepository
import com.example.dhanno.engines.CloudSyncAdapter
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.expansion.FutureFeatureCloudStore
import com.example.dhanno.expansion.LocalOnlyFutureFeatureCloudStore
import com.example.dhanno.firebase.FirebaseAiLogicRepository
import com.example.dhanno.firebase.FirestoreCloudSyncAdapter
import com.example.dhanno.firebase.FutureFeatureFirestoreSync
import com.google.firebase.firestore.FirebaseFirestore
import com.example.R

/**
 * Compatibility bridge placed directly inside `com.dhanno.assistant` so Ajay Sisodiya's
 * existing DHANNO AI Android application can integrate the entire Master Brain without
 * renaming its existing package or changing existing UI screens.
 */
class DhannoAssistantBridge(
    context: Context,
    backendBaseUrl: String? = null,
    authTokenProvider: () -> String? = { null },
    aiRepository: AiRepository = PlaceholderAiRepository(),
    cloudSyncAdapter: CloudSyncAdapter = UnconfiguredFirebaseCloudSyncAdapter(),
    featureCloudStore: FutureFeatureCloudStore = LocalOnlyFutureFeatureCloudStore(),
) {
    private val database: DhannoDatabase = DhannoDatabase.getInstance(context.applicationContext)
    val brain: DhannoMasterBrain = DhannoMasterBrain(
        database = database,
        appContext = context.applicationContext,
        aiRepository = aiRepository,
        cloudSyncAdapter = cloudSyncAdapter,
        featureCloudStore = featureCloudStore,
    )
    val remoteClient: DhannoClient? = backendBaseUrl?.takeIf { it.isNotBlank() }?.let {
        DhannoClient(baseUrl = it, tokenProvider = authTokenProvider)
    }

    companion object {
        /**
         * Creates a bridge wired with live Firebase AI Logic + Cloud Firestore named database sync.
         * Call `configureAppCheck(activity, activity.intent)` in `MainActivity.onCreate()` first.
         */
        fun createWithFirebase(
            context: Context,
            backendBaseUrl: String? = null,
            authTokenProvider: () -> String? = { null },
        ): DhannoAssistantBridge {
            val appCtx = context.applicationContext
            val firestore = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
            return DhannoAssistantBridge(
                context = appCtx,
                backendBaseUrl = backendBaseUrl,
                authTokenProvider = authTokenProvider,
                aiRepository = FirebaseAiLogicRepository(),
                cloudSyncAdapter = FirestoreCloudSyncAdapter(firestore),
                featureCloudStore = FutureFeatureFirestoreSync(firestore),
            )
        }
    }

    suspend fun ask(message: String, role: UserRole = UserRole.OWNER): BrainResult<ProcessedMessageResponse> =
        brain.processMessage(message, role = role)

    suspend fun runAgents(objective: String, roles: List<AgentRole>? = null): BrainResult<ExecutionPlan> =
        brain.orchestrator.createAndRun(objective, roles)

    suspend fun runAll12AgentsCollaboration(objective: String): BrainResult<ExecutionPlan> =
        brain.orchestrator.createAndRun(objective, AgentRole.entries)

    suspend fun rememberFact(key: String, content: String, isPrivate: Boolean = false) =
        brain.memoryEngine.saveMemory(MemoryType.LONG_TERM, key, content, isPrivate = isPrivate)

    suspend fun invokeTool(
        toolId: String,
        params: Map<String, String> = emptyMap(),
        ownerApproved: Boolean = false,
    ): ToolInvocationResult = brain.toolRegistry.invoke(
        toolId = toolId,
        params = params,
        actor = "com.dhanno.assistant",
        role = UserRole.OWNER,
        ownerApproved = ownerApproved,
    )

    fun observeMemories() = brain.memoryEngine.allMemories
    fun observeEmotion() = brain.emotionEngine.currentMood
    fun observePlans(): Flow<List<ExecutionPlan>> = brain.orchestrator.plans
    fun observeFutureFeatures() = brain.featureRegistry.features
}
