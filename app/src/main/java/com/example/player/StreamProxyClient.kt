package com.example.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AdViewProvider
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ads.AdsLoader
import com.example.data.StreamProxyConfig
import com.example.util.UrlSecurity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "StreamProxyClient"
const val MAX_PROXY_BASE_URL_LENGTH = 500
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

data class ProxyOriginScope(
    val scheme: String,
    val host: String,
    val port: Int,
) {
    fun matches(uri: Uri): Boolean {
        val uScheme = uri.scheme?.lowercase(Locale.US) ?: return false
        val uHost = uri.host?.lowercase(Locale.US) ?: return false
        val uPort = if (uri.port != -1) uri.port else defaultPortFor(uScheme)
        return uScheme == scheme && uHost == host && uPort == port
    }

    companion object {
        fun fromUrl(url: String): ProxyOriginScope? = try {
            val parsed = URI(url)
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
            val host = parsed.host?.lowercase(Locale.US) ?: return null
            val port = if (parsed.port != -1) parsed.port else defaultPortFor(scheme)
            ProxyOriginScope(scheme, host, port)
        } catch (_: Exception) {
            null
        }

        private fun defaultPortFor(scheme: String): Int = if (scheme == "https") 443 else 80
    }
}

data class ResolvedStreamSource(
    val playbackUrl: String,
    val authHeader: String? = null,
    val proxyScope: ProxyOriginScope? = null,
    val mimeTypeHint: String? = null,
    val isProxied: Boolean = false,
)

/**
 * Holds active proxy auth credentials in memory for a single player instance.
 * The Authorization header is attached ONLY when the request URI matches [proxyScope]
 * so Firebase ID tokens are never sent to third-party ad servers or direct media hosts.
 */
class ProxyAuthState {
    @Volatile
    private var authHeader: String? = null

    @Volatile
    private var scope: ProxyOriginScope? = null

    fun update(resolved: ResolvedStreamSource?) {
        if (resolved != null && resolved.isProxied && resolved.authHeader != null && resolved.proxyScope != null) {
            authHeader = resolved.authHeader
            scope = resolved.proxyScope
        } else {
            clear()
        }
    }

    fun clear() {
        authHeader = null
        scope = null
    }

    fun headerFor(uri: Uri): String? {
        val currentScope = scope ?: return null
        val currentHeader = authHeader ?: return null
        return if (currentScope.matches(uri)) currentHeader else null
    }
}

object StreamProxyClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun normalizeProxyBaseUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        var normalized = UrlSecurity.normalizeHttpUrl(trimmed).trimEnd('/')
        val lower = normalized.lowercase(Locale.US)
        normalized = when {
            lower.endsWith("/api/stream/session") -> normalized.dropLast("/api/stream/session".length)
            lower.endsWith("/api/stream") -> normalized.dropLast("/api/stream".length)
            else -> normalized
        }.trimEnd('/')
        return normalized.ifEmpty { null }
    }

    fun isValidProxyBaseUrl(raw: String?): Boolean {
        val normalized = normalizeProxyBaseUrl(raw) ?: return false
        return UrlSecurity.isSyntacticallySafeHttpUrl(normalized, maxLen = MAX_PROXY_BASE_URL_LENGTH)
    }

    fun detectMimeTypeHint(streamUrl: String): String? {
        val path = streamUrl.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return when {
            path.endsWith(".m3u8") || path.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    /**
     * Resolves a playback source. When the stream proxy is enabled with a configured base URL,
     * requests a short-lived encrypted session URL from POST /api/stream/session using the
     * signed-in user's Firebase ID token so the origin URL stays masked during playback.
     */
    suspend fun resolvePlaybackSource(
        safeStreamUrl: String,
        config: StreamProxyConfig,
    ): Result<ResolvedStreamSource> {
        val mimeHint = detectMimeTypeHint(safeStreamUrl)
        val baseUrl = normalizeProxyBaseUrl(config.proxyBaseUrl)
        if (!config.enabled || baseUrl == null) {
            return Result.success(
                ResolvedStreamSource(
                    playbackUrl = safeStreamUrl,
                    mimeTypeHint = mimeHint,
                    isProxied = false,
                )
            )
        }
        if (!isValidProxyBaseUrl(baseUrl)) {
            return Result.failure(IllegalStateException("Configured stream proxy URL is invalid."))
        }
        val expectedScope = ProxyOriginScope.fromUrl(baseUrl)
            ?: return Result.failure(IllegalStateException("Configured stream proxy URL is invalid."))

        return try {
            val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                ?: return Result.failure(IllegalStateException("Sign in required to play proxied streams."))

            val maskedUrl = withContext(Dispatchers.IO) {
                val payload = JSONObject().put("url", safeStreamUrl).toString()
                val req = Request.Builder()
                    .url("$baseUrl/api/stream/session")
                    .header("Authorization", "Bearer $idToken")
                    .header("Accept", "application/json")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                httpClient.newCall(req).execute().use { res ->
                    val rawBody = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        val serverMsg = runCatching { JSONObject(rawBody).optString("error") }
                            .getOrNull()
                            .orEmpty()
                        throw IllegalStateException(
                            serverMsg.ifBlank { "Stream proxy returned HTTP ${res.code}." }
                        )
                    }
                    val returned = JSONObject(rawBody).optString("streamUrl", "").trim()
                    if (returned.isEmpty()) {
                        throw IllegalStateException("Stream proxy did not return a playback URL.")
                    }
                    val resolved = URI(baseUrl).resolve(returned).toString()
                    if (!UrlSecurity.isSyntacticallySafeHttpUrl(resolved, maxLen = 8000)) {
                        throw IllegalStateException("Stream proxy returned an invalid playback URL.")
                    }
                    val returnedScope = ProxyOriginScope.fromUrl(resolved)
                    if (returnedScope != expectedScope) {
                        throw IllegalStateException("Stream proxy redirected to an unexpected host.")
                    }
                    resolved
                }
            }

            Result.success(
                ResolvedStreamSource(
                    playbackUrl = maskedUrl,
                    authHeader = "Bearer $idToken",
                    proxyScope = expectedScope,
                    mimeTypeHint = mimeHint,
                    isProxied = true,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Stream proxy resolution failed: ${e.message}")
            Result.failure(e)
        }
    }

    @OptIn(UnstableApi::class)
    fun createMediaSourceFactory(
        context: Context,
        proxyAuthState: ProxyAuthState,
        adsLoaderProvider: () -> AdsLoader?,
        adViewProvider: AdViewProvider,
    ): DefaultMediaSourceFactory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val upstreamFactory = DefaultDataSource.Factory(context, httpFactory)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val header = proxyAuthState.headerFor(dataSpec.uri)
            if (header != null) {
                val headers = dataSpec.httpRequestHeaders.toMutableMap()
                headers["Authorization"] = header
                dataSpec.buildUpon().setHttpRequestHeaders(headers).build()
            } else {
                dataSpec
            }
        }
        return DefaultMediaSourceFactory(resolvingFactory)
            .setLocalAdInsertionComponents({ adsLoaderProvider() }, adViewProvider)
    }
}
