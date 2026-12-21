package com.example.dhanno.integrations

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// ── 1. Web Search API Adapter ─────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class SearchResultItem(
    @Json(name = "title") val title: String,
    @Json(name = "url") val url: String,
    @Json(name = "snippet") val snippet: String,
    @Json(name = "publishedAt") val publishedAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class WebSearchResponse(
    @Json(name = "query") val query: String,
    @Json(name = "results") val results: List<SearchResultItem> = emptyList(),
)

interface WebSearchRetrofitApi {
    @GET("search")
    suspend fun search(
        @Header("X-API-Key") apiKey: String,
        @Query("q") query: String,
        @Query("lang") language: String = "hi",
        @Query("limit") limit: Int = 5,
    ): WebSearchResponse
}

class WebSearchIntegrationAdapter(
    private val baseUrl: String? = null,
    private val apiKeyProvider: () -> String? = { null },
) {
    val isConfigured: Boolean
        get() = !baseUrl.isNullOrBlank() && !apiKeyProvider().isNullOrBlank()

    suspend fun search(query: String, language: String = "hi"): BrainResult<WebSearchResponse> {
        val url = baseUrl?.trim().orEmpty()
        val key = apiKeyProvider()?.trim().orEmpty()
        if (url.isEmpty() || key.isEmpty()) {
            return BrainResult.Failure(
                code = BrainErrorCode.UNCONFIGURED_SERVICE,
                message = "Web Search API is not configured. Configure SEARCH_API_BASE_URL & SEARCH_API_KEY on backend (or enable Firebase Search Grounding).",
            )
        }
        return runCatching {
            val api = buildRetrofit(url).create(WebSearchRetrofitApi::class.java)
            BrainResult.Success(api.search(key, query, language), ServiceStatus.OPERATIONAL)
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Web search failed: ${ex.message}", cause = ex)
        }
    }
}

// ── 2. Google Maps Places / Directions Adapter ────────────────────────────────

@JsonClass(generateAdapter = true)
data class MapPlaceResult(
    @Json(name = "name") val name: String,
    @Json(name = "address") val address: String,
    @Json(name = "latitude") val latitude: Double,
    @Json(name = "longitude") val longitude: Double,
    @Json(name = "rating") val rating: Double? = null,
)

@JsonClass(generateAdapter = true)
data class MapsSearchResponse(
    @Json(name = "places") val places: List<MapPlaceResult> = emptyList(),
)

interface MapsProxyRetrofitApi {
    @GET("maps/places")
    suspend fun findPlaces(
        @Header("X-API-Key") apiKey: String,
        @Query("query") query: String,
        @Query("lat") latitude: Double? = null,
        @Query("lng") longitude: Double? = null,
    ): MapsSearchResponse
}

class MapsIntegrationAdapter(
    private val proxyBaseUrl: String? = null,
    private val apiKeyProvider: () -> String? = { null },
) {
    val isConfigured: Boolean
        get() = !proxyBaseUrl.isNullOrBlank() && !apiKeyProvider().isNullOrBlank()

    suspend fun searchPlaces(query: String, lat: Double? = null, lng: Double? = null): BrainResult<MapsSearchResponse> {
        val url = proxyBaseUrl?.trim().orEmpty()
        val key = apiKeyProvider()?.trim().orEmpty()
        if (url.isEmpty() || key.isEmpty()) {
            return BrainResult.Failure(
                code = BrainErrorCode.UNCONFIGURED_SERVICE,
                message = "Maps API is not configured. Configure MAPS_API_KEY on backend proxy or enable Firebase Maps Grounding.",
            )
        }
        return runCatching {
            val api = buildRetrofit(url).create(MapsProxyRetrofitApi::class.java)
            BrainResult.Success(api.findPlaces(key, query, lat, lng), ServiceStatus.OPERATIONAL)
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Maps lookup failed: ${ex.message}", cause = ex)
        }
    }
}

// ── 3. Image Generation API Adapter (Backend Proxy) ───────────────────────────

@JsonClass(generateAdapter = true)
data class ImageGenRequest(
    @Json(name = "prompt") val prompt: String,
    @Json(name = "aspectRatio") val aspectRatio: String = "1:1",
    @Json(name = "resolution") val resolution: String = "1K",
)

@JsonClass(generateAdapter = true)
data class ImageGenResponse(
    @Json(name = "imageUrl") val imageUrl: String?,
    @Json(name = "mimeType") val mimeType: String = "image/png",
    @Json(name = "modelUsed") val modelUsed: String = "gemini-nano-banana-3",
)

interface ImageApiRetrofit {
    @POST("media/image/generate")
    suspend fun generateImage(
        @Header("Authorization") bearer: String,
        @Body request: ImageGenRequest,
    ): ImageGenResponse
}

class ImageApiIntegrationAdapter(
    private val backendBaseUrl: String? = null,
    private val authTokenProvider: () -> String? = { null },
) {
    val allowedRatios = setOf("1:1", "2:3", "3:2", "3:4", "4:3", "9:16", "16:9", "21:9")
    val allowedResolutions = setOf("1K", "2K", "4K")

    suspend fun generate(request: ImageGenRequest): BrainResult<ImageGenResponse> {
        if (request.aspectRatio !in allowedRatios || request.resolution !in allowedResolutions) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Invalid aspectRatio or resolution (use 1K/2K/4K and 1:1..21:9).")
        }
        val url = backendBaseUrl?.trim().orEmpty()
        val token = authTokenProvider()?.trim().orEmpty()
        if (url.isEmpty() || token.isEmpty()) {
            return BrainResult.Failure(
                code = BrainErrorCode.UNCONFIGURED_SERVICE,
                message = "Image Generation API requires backend URL + auth token (or Firebase AI Logic with Blaze billing).",
            )
        }
        return runCatching {
            val api = buildRetrofit(url).create(ImageApiRetrofit::class.java)
            BrainResult.Success(api.generateImage("Bearer $token", request), ServiceStatus.OPERATIONAL)
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Image API failed: ${ex.message}", cause = ex)
        }
    }
}

// ── 4. Video Generation API Adapter (Backend Proxy) ───────────────────────────

@JsonClass(generateAdapter = true)
data class VideoGenRequest(
    @Json(name = "prompt") val prompt: String,
    @Json(name = "aspectRatio") val aspectRatio: String = "16:9",
    @Json(name = "sourceImageBase64") val sourceImageBase64: String? = null,
)

@JsonClass(generateAdapter = true)
data class VideoGenResponse(
    @Json(name = "jobId") val jobId: String,
    @Json(name = "status") val status: String,
    @Json(name = "videoUrl") val videoUrl: String? = null,
    @Json(name = "modelUsed") val modelUsed: String = "gemini-omni-1.2-flash",
)

interface VideoApiRetrofit {
    @POST("media/video/generate")
    suspend fun generateVideo(
        @Header("Authorization") bearer: String,
        @Body request: VideoGenRequest,
    ): VideoGenResponse
}

class VideoApiIntegrationAdapter(
    private val backendBaseUrl: String? = null,
    private val authTokenProvider: () -> String? = { null },
) {
    suspend fun generate(request: VideoGenRequest): BrainResult<VideoGenResponse> {
        if (request.aspectRatio != "16:9" && request.aspectRatio != "9:16") {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Video aspect ratio must be 16:9 or 9:16.")
        }
        val url = backendBaseUrl?.trim().orEmpty()
        val token = authTokenProvider()?.trim().orEmpty()
        if (url.isEmpty() || token.isEmpty()) {
            return BrainResult.Failure(
                code = BrainErrorCode.UNCONFIGURED_SERVICE,
                message = "Video Generation API requires backend Interactions API proxy + auth token.",
            )
        }
        return runCatching {
            val api = buildRetrofit(url).create(VideoApiRetrofit::class.java)
            BrainResult.Success(api.generateVideo("Bearer $token", request), ServiceStatus.OPERATIONAL)
        }.getOrElse { ex ->
            BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Video API failed: ${ex.message}", cause = ex)
        }
    }
}

private fun buildRetrofit(baseUrl: String): Retrofit {
    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    return Retrofit.Builder()
        .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
}
