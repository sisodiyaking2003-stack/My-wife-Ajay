package com.example.dhanno.integrations

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class VerifiedResearchResult(
    val query: String,
    val title: String,
    val summary: String,
    val sourceName: String,
    val sourceUrl: String,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val isVerifiedPublicSource: Boolean = true,
)

data class EndpointProbeResult(
    val url: String,
    val httpCode: Int,
    val latencyMs: Long,
    val reachable: Boolean,
    val message: String,
)

/**
 * Live Web Research & Real Network Verification Client:
 * - Queries genuine free zero-key public APIs (Wikipedia REST Hindi/English & Open-Meteo Weather)
 * - Performs real HTTPS connectivity probes returning actual HTTP code & latency
 * - Checks real Android ConnectivityManager capabilities
 * - Never invents facts when offline!
 */
class LiveWebResearchClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
) {
    fun checkRealInternetAvailable(context: Context?): Boolean {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun searchWikipedia(query: String, hindiFirst: Boolean = true): BrainResult<VerifiedResearchResult> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) {
                return@withContext BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Search query cannot be empty.")
            }
            val encoded = URLEncoder.encode(clean.replace(" ", "_"), "UTF-8")
            val host = if (hindiFirst) "hi.wikipedia.org" else "en.wikipedia.org"
            val url = "https://$host/api/rest_v1/page/summary/$encoded"
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DHANNO-AI-Android/2.0 (owner-personal-assistant)")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext BrainResult.Failure(
                            BrainErrorCode.EXECUTION_FAILED,
                            "Wikipedia returned HTTP ${resp.code} for '$clean' ($host). Try English query or add SEARCH_API_KEY.",
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val title = json.optString("title", clean)
                    val extract = json.optString("extract", "").ifBlank { "No summary extract returned." }
                    val pageUrl = json.optJSONObject("content_urls")
                        ?.optJSONObject("desktop")
                        ?.optString("page", url)
                        ?: url
                    BrainResult.Success(
                        VerifiedResearchResult(
                            query = clean,
                            title = title,
                            summary = extract,
                            sourceName = if (hindiFirst) "Hindi Wikipedia (REST API)" else "English Wikipedia (REST API)",
                            sourceUrl = pageUrl,
                        ),
                        status = ServiceStatus.OPERATIONAL,
                    )
                }
            }.getOrElse { ex ->
                BrainResult.Failure(
                    BrainErrorCode.OFFLINE,
                    "Live research failed (${ex.javaClass.simpleName}: ${ex.message}). Verify internet connectivity.",
                    cause = ex,
                )
            }
        }

    suspend fun fetchLiveWeather(latitude: Double = 26.9124, longitude: Double = 75.7873): BrainResult<VerifiedResearchResult> =
        withContext(Dispatchers.IO) {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,relative_humidity_2m,wind_speed_10m"
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DHANNO-AI-Android/2.0")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext BrainResult.Failure(BrainErrorCode.EXECUTION_FAILED, "Open-Meteo HTTP ${resp.code}.")
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val current = json.getJSONObject("current")
                    val temp = current.optDouble("temperature_2m", 0.0)
                    val hum = current.optInt("relative_humidity_2m", 0)
                    val wind = current.optDouble("wind_speed_10m", 0.0)
                    BrainResult.Success(
                        VerifiedResearchResult(
                            query = "Live Weather ($latitude, $longitude)",
                            title = "Live Weather Telemetry",
                            summary = "Temp: ${temp}°C • Humidity: ${hum}% • Wind: ${wind} km/h",
                            sourceName = "Open-Meteo (Free Public API)",
                            sourceUrl = "https://open-meteo.com/",
                        ),
                        status = ServiceStatus.OPERATIONAL,
                    )
                }
            }.getOrElse { ex ->
                BrainResult.Failure(BrainErrorCode.OFFLINE, "Weather fetch failed: ${ex.message}", cause = ex)
            }
        }

    suspend fun probeHttpsEndpoint(url: String): BrainResult<EndpointProbeResult> =
        withContext(Dispatchers.IO) {
            val clean = url.trim()
            if (!clean.startsWith("https://")) {
                return@withContext BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Only https:// endpoints allowed for safe connectivity probes.")
            }
            val start = System.currentTimeMillis()
            runCatching {
                val req = Request.Builder()
                    .url(clean)
                    .header("User-Agent", "DHANNO-AI-Probe/2.0")
                    .head()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    BrainResult.Success(
                        EndpointProbeResult(
                            url = clean,
                            httpCode = resp.code,
                            latencyMs = latency,
                            reachable = resp.code in 200..499,
                            message = "HTTP ${resp.code} in ${latency}ms",
                        ),
                    )
                }
            }.getOrElse { ex ->
                BrainResult.Failure(BrainErrorCode.OFFLINE, "Unreachable: ${ex.message}", cause = ex)
            }
        }
}
