package com.example.dhanno.api

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

// ── Moshi Request / Response DTOs (Shared API Contract v1) ────────────────────

@JsonClass(generateAdapter = true)
data class ChatRequestDto(
    @Json(name = "message") val message: String,
    @Json(name = "sessionId") val sessionId: String = "default",
    @Json(name = "language") val language: String = "hi-IN",
    @Json(name = "modelTier") val modelTier: String = "GENERAL",
    @Json(name = "includeMemory") val includeMemory: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class ChatResponseDto(
    @Json(name = "reply") val reply: String,
    @Json(name = "language") val language: String,
    @Json(name = "emotion") val emotion: String,
    @Json(name = "modelUsed") val modelUsed: String,
    @Json(name = "isPlaceholder") val isPlaceholder: Boolean = false,
    @Json(name = "verificationNotes") val verificationNotes: List<String> = emptyList(),
    @Json(name = "latencyMs") val latencyMs: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class MemorySyncItemDto(
    @Json(name = "id") val id: String,
    @Json(name = "type") val type: String,
    @Json(name = "key") val key: String,
    @Json(name = "content") val content: String,
    @Json(name = "version") val version: Int,
    @Json(name = "updatedAtMs") val updatedAtMs: Long,
)

@JsonClass(generateAdapter = true)
data class MemorySyncRequestDto(
    @Json(name = "deviceId") val deviceId: String,
    @Json(name = "lastSyncMs") val lastSyncMs: Long,
    @Json(name = "items") val items: List<MemorySyncItemDto>,
)

@JsonClass(generateAdapter = true)
data class MemorySyncResponseDto(
    @Json(name = "acceptedCount") val acceptedCount: Int,
    @Json(name = "conflicts") val conflicts: List<String> = emptyList(),
    @Json(name = "serverItems") val serverItems: List<MemorySyncItemDto> = emptyList(),
    @Json(name = "serverTimeMs") val serverTimeMs: Long,
)

@JsonClass(generateAdapter = true)
data class AgentRunRequestDto(
    @Json(name = "objective") val objective: String,
    @Json(name = "agents") val agents: List<String> = emptyList(),
    @Json(name = "params") val params: Map<String, String> = emptyMap(),
)

@JsonClass(generateAdapter = true)
data class AgentRunResponseDto(
    @Json(name = "planId") val planId: String,
    @Json(name = "status") val status: String,
    @Json(name = "summary") val summary: String,
    @Json(name = "missingResources") val missingResources: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ToolInvokeRequestDto(
    @Json(name = "toolId") val toolId: String,
    @Json(name = "params") val params: Map<String, String> = emptyMap(),
    @Json(name = "ownerApproved") val ownerApproved: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class ToolInvokeResponseDto(
    @Json(name = "toolId") val toolId: String,
    @Json(name = "success") val success: Boolean,
    @Json(name = "output") val output: String,
    @Json(name = "requiresApproval") val requiresApproval: Boolean = false,
    @Json(name = "approvalRequestId") val approvalRequestId: String? = null,
)

@JsonClass(generateAdapter = true)
data class HealthResponseDto(
    @Json(name = "status") val status: String,
    @Json(name = "version") val version: String,
    @Json(name = "uptimeMs") val uptimeMs: Long,
    @Json(name = "geminiConfigured") val geminiConfigured: Boolean,
    @Json(name = "firestoreConfigured") val firestoreConfigured: Boolean,
)

// ── Retrofit Contract ─────────────────────────────────────────────────────────

interface DhannoApiService {
    @GET("health")
    suspend fun health(): HealthResponseDto

    @POST("chat")
    suspend fun chat(@Body request: ChatRequestDto): ChatResponseDto

    @POST("memory/sync")
    suspend fun syncMemory(@Body request: MemorySyncRequestDto): MemorySyncResponseDto

    @POST("agents/run")
    suspend fun runAgentPlan(@Body request: AgentRunRequestDto): AgentRunResponseDto

    @POST("tools/invoke")
    suspend fun invokeTool(@Body request: ToolInvokeRequestDto): ToolInvokeResponseDto

    @POST("approvals/{id}/decision")
    suspend fun resolveApproval(@Path("id") approvalId: String, @Body decision: Map<String, Boolean>): Map<String, String>
}

// ── OkHttp Auth Interceptor ───────────────────────────────────────────────────

class DhannoAuthInterceptor(private val tokenProvider: () -> String?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = tokenProvider()
        val reqBuilder = original.newBuilder()
            .header("X-Dhanno-Contract", DhannoConfig.API_CONTRACT_VERSION)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        return chain.proceed(reqBuilder.build())
    }
}

/**
 * Drop-in Android Kotlin integration client for your existing DHANNO AI Android application.
 * Supports REST, auth bearer injection, structured error mapping, and SSE streaming contract.
 */
class DhannoClient(
    private val baseUrl: String = DhannoConfig.DEFAULT_BACKEND_BASE_URL,
    private val tokenProvider: () -> String? = { null },
    private val debugLogging: Boolean = false,
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(DhannoAuthInterceptor(tokenProvider))
        .apply {
            if (debugLogging) {
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }
        .build()

    val api: DhannoApiService by lazy {
        Retrofit.Builder()
            .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(DhannoApiService::class.java)
    }

    suspend fun safeHealthCheck(): BrainResult<HealthResponseDto> = safeCall { api.health() }
    suspend fun safeChat(request: ChatRequestDto): BrainResult<ChatResponseDto> = safeCall { api.chat(request) }
    suspend fun safeSyncMemory(request: MemorySyncRequestDto): BrainResult<MemorySyncResponseDto> = safeCall { api.syncMemory(request) }
    suspend fun safeRunAgent(request: AgentRunRequestDto): BrainResult<AgentRunResponseDto> = safeCall { api.runAgentPlan(request) }
    suspend fun safeInvokeTool(request: ToolInvokeRequestDto): BrainResult<ToolInvokeResponseDto> = safeCall { api.invokeTool(request) }

    /**
     * Server-Sent Events (SSE) streaming helper targeting `POST chat/stream`.
     */
    fun streamChat(sessionId: String, message: String, language: String = "hi-IN"): Flow<String> = flow {
        val bodyJson = moshi.adapter(ChatRequestDto::class.java)
            .toJson(ChatRequestDto(message = message, sessionId = sessionId, language = language))
        val request = Request.Builder()
            .url("${if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"}chat/stream")
            .header("Accept", "text/event-stream")
            .post(okhttp3.RequestBody.create(null, bodyJson.toByteArray(Charsets.UTF_8)))
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("SSE stream failed with HTTP ${response.code}")
            }
            val stream = response.body?.byteStream() ?: return@use
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (line.startsWith("data:")) {
                        val payload = line.removePrefix("data:").trim()
                        if (payload == "[DONE]") break
                        if (payload.isNotEmpty()) emit(payload)
                    }
                    line = reader.readLine()
                }
            }
        }
    }

    private suspend fun <T> safeCall(block: suspend () -> T): BrainResult<T> = try {
        BrainResult.Success(block())
    } catch (e: retrofit2.HttpException) {
        val code = when (e.code()) {
            401 -> BrainErrorCode.UNAUTHORIZED
            403 -> BrainErrorCode.FORBIDDEN
            404 -> BrainErrorCode.NOT_FOUND
            429 -> BrainErrorCode.RATE_LIMITED
            else -> BrainErrorCode.EXECUTION_FAILED
        }
        BrainResult.Failure(code, "HTTP ${e.code()}: ${e.message()}", cause = e)
    } catch (e: java.io.IOException) {
        BrainResult.Failure(BrainErrorCode.OFFLINE, "Network unavailable: ${e.message}", cause = e)
    } catch (e: Exception) {
        BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Unexpected API error: ${e.message}", cause = e)
    }
}
