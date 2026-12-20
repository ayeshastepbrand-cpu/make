package com.example.util

import android.net.Uri
import java.util.Locale

const val APP_DEEP_LINK_SCHEME = "makemytv"
const val DEFAULT_WEB_APP_URL = "https://makemytv.app"
const val FIREBASE_HOSTING_WEB_URL = "https://gen-lang-client-0531953026.web.app"

private val VALID_DOC_ID_REGEX = Regex("""^[a-zA-Z0-9_\-]{1,128}$""")

sealed interface AppDeepLink {
    data object OpenHome : AppDeepLink
    data object OpenLive : AppDeepLink
    data object OpenMovies : AppDeepLink
    data class OpenReels(val seriesId: String? = null, val episodeNumber: Int = 1) : AppDeepLink
    data class OpenSeries(val seriesId: String, val episodeNumber: Int? = null) : AppDeepLink
    data class OpenWatch(
        val mediaId: String? = null,
        val streamUrl: String? = null,
        val title: String? = null,
    ) : AppDeepLink
}

private fun sanitizeId(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    return trimmed.takeIf { VALID_DOC_ID_REGEX.matches(it) }
}

private fun sanitizePositiveInt(raw: String?): Int? =
    raw?.trim()?.toIntOrNull()?.takeIf { it in 1..2000 }

private fun sanitizeStreamUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return trimmed.takeIf { UrlSecurity.isSyntacticallySafeHttpUrl(it, maxLen = 2000) }
}

private fun sanitizeTitle(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }?.take(120)

fun parseAppDeepLink(uri: Uri?): AppDeepLink? {
    if (uri == null) return null
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
    if (scheme != APP_DEEP_LINK_SCHEME && scheme != "https" && scheme != "http") return null

    // Query-parameter routing (used by universal smart redirect links: /?series=... or /open?watch=...)
    val querySeries = sanitizeId(uri.getQueryParameter("series"))
    val queryEp = sanitizePositiveInt(uri.getQueryParameter("ep"))
    val queryWatch = sanitizeId(uri.getQueryParameter("watch")) ?: sanitizeId(uri.getQueryParameter("media"))
    val queryStream = sanitizeStreamUrl(uri.getQueryParameter("stream"))
    val queryTitle = sanitizeTitle(uri.getQueryParameter("title"))
    val queryTab = uri.getQueryParameter("tab")?.trim()?.lowercase(Locale.US)

    if (querySeries != null) {
        return AppDeepLink.OpenSeries(seriesId = querySeries, episodeNumber = queryEp)
    }
    if (queryWatch != null || queryStream != null) {
        return AppDeepLink.OpenWatch(mediaId = queryWatch, streamUrl = queryStream, title = queryTitle)
    }
    when (queryTab) {
        "live", "livetv", "live_tv" -> return AppDeepLink.OpenLive
        "movies", "movie" -> return AppDeepLink.OpenMovies
        "reels" -> return AppDeepLink.OpenReels(episodeNumber = queryEp ?: 1)
        "home" -> return AppDeepLink.OpenHome
    }

    // Normalize segments for custom scheme (makemytv://<host>/<segments>) vs HTTPS (https://<domain>/<segments>)
    val host = uri.host?.lowercase(Locale.US).orEmpty()
    val rawSegments = uri.pathSegments.orEmpty().filter { it.isNotBlank() }
    val segments = if (scheme == APP_DEEP_LINK_SCHEME && host.isNotEmpty()) {
        listOf(host) + rawSegments
    } else {
        rawSegments
    }

    val first = segments.firstOrNull()?.lowercase(Locale.US)
        ?: return if (scheme == APP_DEEP_LINK_SCHEME) AppDeepLink.OpenHome else null

    return when (first) {
        "open", "pwa", "home", "index.html", "app.html" -> AppDeepLink.OpenHome
        "live", "livetv" -> AppDeepLink.OpenLive
        "movies", "movie" -> AppDeepLink.OpenMovies
        "reels" -> {
            val seriesId = sanitizeId(segments.getOrNull(1))
            val ep = sanitizePositiveInt(segments.getOrNull(2)) ?: queryEp ?: 1
            AppDeepLink.OpenReels(seriesId = seriesId, episodeNumber = ep)
        }
        "series", "show" -> {
            val seriesId = sanitizeId(segments.getOrNull(1)) ?: return AppDeepLink.OpenHome
            val ep = sanitizePositiveInt(segments.getOrNull(2)) ?: queryEp
            AppDeepLink.OpenSeries(seriesId = seriesId, episodeNumber = ep)
        }
        "watch", "play" -> {
            val mediaId = sanitizeId(segments.getOrNull(1))
            if (mediaId != null) {
                AppDeepLink.OpenWatch(mediaId = mediaId, streamUrl = queryStream, title = queryTitle)
            } else {
                AppDeepLink.OpenHome
            }
        }
        else -> null
    }
}

fun buildSmartShareUrl(
    baseUrl: String,
    params: Map<String, String> = emptyMap(),
): String {
    val normalized = UrlSecurity.normalizeHttpUrl(baseUrl).trimEnd('/')
    val safeBase = if (UrlSecurity.isSyntacticallySafeHttpUrl(normalized, maxLen = 1000)) {
        normalized
    } else {
        DEFAULT_WEB_APP_URL
    }
    if (params.isEmpty()) return safeBase
    val builder = Uri.parse(safeBase).buildUpon()
    params.forEach { (key, value) ->
        val cleanKey = key.trim()
        val cleanVal = value.trim()
        if (cleanKey.isNotEmpty() && cleanVal.isNotEmpty()) {
            builder.appendQueryParameter(cleanKey, cleanVal)
        }
    }
    return builder.build().toString()
}
