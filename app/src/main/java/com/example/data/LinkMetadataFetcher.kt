package com.example.data

import android.util.Log
import com.example.util.UrlSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "LinkMetadataFetcher"
private const val MAX_BODY_BYTES = 512 * 1024 // 512 KB cap to prevent OOM
private const val MAX_REDIRECTS = 3
private const val MAX_M3U_IMPORT = 25

object SafePublicHttpClient {
    val dns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = InetAddress.getAllByName(hostname)
            if (addresses.isEmpty() || addresses.any { !UrlSecurity.isPublicAddress(it) }) {
                throw IOException("Blocked non-public address for host")
            }
            return addresses.toList()
        }
    }

    val instance: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(dns)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}

class LinkMetadataFetcher(
    private val client: OkHttpClient = SafePublicHttpClient.instance,
) {
    suspend fun fetchMetadata(rawInput: String): Result<ExtractedLinkMetadata> = withContext(Dispatchers.IO) {
        val normalized = UrlSecurity.normalizeHttpUrl(rawInput)
        if (!UrlSecurity.isSyntacticallySafeHttpUrl(normalized)) {
            return@withContext Result.failure(
                IllegalArgumentException("Please enter a valid public http:// or https:// link.")
            )
        }
        if (!UrlSecurity.isPublicResolvableUrl(normalized)) {
            return@withContext Result.failure(
                IllegalArgumentException("That host could not be resolved to a public address.")
            )
        }

        val fallbackTitle = deriveTitleFromUrl(normalized)
        val isCleartext = normalized.lowercase(Locale.US).startsWith("http://")

        try {
            // Fast path: direct MP4 / video file (only issue a lightweight HEAD check)
            if (isDirectBinaryVideoUrl(normalized)) {
                return@withContext Result.success(
                    ExtractedLinkMetadata(
                        sourceUrl = normalized,
                        streamUrl = normalized,
                        title = fallbackTitle,
                        suggestedType = inferMediaType(normalized, fallbackTitle, ""),
                        suggestedCategory = inferCategory(fallbackTitle, ""),
                        qualityLabel = inferQuality(normalized),
                        isDirectStream = true,
                        isCleartextHttp = isCleartext,
                    )
                )
            }

            var currentUrl = normalized
            var responseBodyText = ""
            var contentType = ""
            var finalUrl = normalized

            for (hop in 0..MAX_REDIRECTS) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) VibeTV/1.0")
                    .header("Accept", "text/html,application/xhtml+xml,application/vnd.apple.mpegurl,audio/x-mpegurl,*/*")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isRedirect) {
                        val location = response.header("Location")
                        val nextUrl = location?.let { UrlSecurity.resolveRelativeUrl(currentUrl, it) }
                        if (nextUrl != null && UrlSecurity.isPublicResolvableUrl(nextUrl) && hop < MAX_REDIRECTS) {
                            currentUrl = nextUrl
                            finalUrl = nextUrl
                            return@use
                        }
                        throw IOException("Too many or unsafe redirects.")
                    }

                    contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                    finalUrl = currentUrl

                    if (contentType.startsWith("video/") || contentType.startsWith("audio/")) {
                        return@withContext Result.success(
                            ExtractedLinkMetadata(
                                sourceUrl = normalized,
                                streamUrl = finalUrl,
                                title = deriveTitleFromUrl(finalUrl),
                                suggestedType = inferMediaType(finalUrl, fallbackTitle, ""),
                                suggestedCategory = inferCategory(fallbackTitle, ""),
                                qualityLabel = inferQuality(finalUrl),
                                isDirectStream = true,
                                isCleartextHttp = finalUrl.lowercase(Locale.US).startsWith("http://"),
                            )
                        )
                    }

                    if (response.isSuccessful) {
                        responseBodyText = readBoundedText(response.body?.byteStream())
                    }
                    // Break out of redirect loop after handling non-redirect response
                    return@withContext Result.success(
                        parseFetchedPayload(
                            originalUrl = normalized,
                            finalUrl = finalUrl,
                            contentType = contentType,
                            body = responseBodyText,
                        )
                    )
                }
            }

            Result.success(
                ExtractedLinkMetadata(
                    sourceUrl = normalized,
                    streamUrl = finalUrl,
                    title = deriveTitleFromUrl(finalUrl),
                    suggestedType = inferMediaType(finalUrl, fallbackTitle, ""),
                    suggestedCategory = inferCategory(fallbackTitle, ""),
                    qualityLabel = inferQuality(finalUrl),
                    isDirectStream = UrlSecurity.isDirectPlayableStream(finalUrl),
                    isCleartextHttp = finalUrl.lowercase(Locale.US).startsWith("http://"),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Metadata fetch fallback for link: ${e.message}")
            // Even if remote page blocks scrapers, still pre-fill smart defaults from URL
            Result.success(
                ExtractedLinkMetadata(
                    sourceUrl = normalized,
                    streamUrl = normalized,
                    title = fallbackTitle,
                    suggestedType = inferMediaType(normalized, fallbackTitle, ""),
                    suggestedCategory = inferCategory(fallbackTitle, ""),
                    qualityLabel = inferQuality(normalized),
                    isDirectStream = UrlSecurity.isDirectPlayableStream(normalized),
                    isCleartextHttp = isCleartext,
                )
            )
        }
    }

    private fun parseFetchedPayload(
        originalUrl: String,
        finalUrl: String,
        contentType: String,
        body: String,
    ): ExtractedLinkMetadata {
        val lowerUrl = finalUrl.lowercase(Locale.US).substringBefore('?')
        val isCleartext = lowerUrl.startsWith("http://")

        // Check if M3U channel playlist (contains #EXTINF entries pointing to distinct stream URLs)
        val looksLikeM3u = lowerUrl.endsWith(".m3u") ||
            lowerUrl.endsWith(".m3u8") ||
            contentType.contains("mpegurl") ||
            body.trimStart().startsWith("#EXTM3U")

        if (looksLikeM3u) {
            val playlist = parseM3uPlaylist(finalUrl, body)
            if (playlist.size >= 2 && !body.contains("#EXT-X-TARGETDURATION")) {
                return ExtractedLinkMetadata(
                    sourceUrl = originalUrl,
                    streamUrl = playlist.first().streamUrl,
                    title = playlist.first().title,
                    thumbnailUrl = playlist.first().thumbnailUrl.orEmpty(),
                    suggestedType = MediaType.LIVE_TV,
                    suggestedCategory = playlist.first().category,
                    qualityLabel = "Adaptive",
                    isDirectStream = true,
                    isCleartextHttp = isCleartext,
                    playlistEntries = playlist,
                )
            }
            val title = playlist.firstOrNull()?.title ?: deriveTitleFromUrl(finalUrl)
            return ExtractedLinkMetadata(
                sourceUrl = originalUrl,
                streamUrl = finalUrl,
                title = title,
                thumbnailUrl = playlist.firstOrNull()?.thumbnailUrl.orEmpty(),
                suggestedType = MediaType.LIVE_TV,
                suggestedCategory = playlist.firstOrNull()?.category ?: "Live TV",
                qualityLabel = "Adaptive",
                isDirectStream = true,
                isCleartextHttp = isCleartext,
            )
        }

        // Parse HTML OpenGraph / Twitter / <title> / embedded <video> tags safely without executing HTML
        val ogTitle = extractMeta(body, "og:title")
            ?: extractMeta(body, "twitter:title")
            ?: extractHtmlTitle(body)
        val ogDesc = extractMeta(body, "og:description")
            ?: extractMeta(body, "description")
            ?: extractMeta(body, "twitter:description")
            ?: ""
        val ogImage = (extractMeta(body, "og:image:secure_url")
            ?: extractMeta(body, "og:image")
            ?: extractMeta(body, "twitter:image"))
            ?.let { UrlSecurity.resolveRelativeUrl(finalUrl, it) }
            .orEmpty()

        val embeddedVideo = findEmbeddedStreamUrl(finalUrl, body)
        val resolvedStream = embeddedVideo ?: finalUrl
        val cleanTitle = decodeHtmlEntities(ogTitle.orEmpty()).trim().ifBlank { deriveTitleFromUrl(finalUrl) }.take(120)
        val cleanDesc = decodeHtmlEntities(ogDesc).trim().take(1000)

        return ExtractedLinkMetadata(
            sourceUrl = originalUrl,
            streamUrl = resolvedStream,
            title = cleanTitle,
            description = cleanDesc,
            thumbnailUrl = ogImage.take(2000),
            suggestedType = inferMediaType(resolvedStream, cleanTitle, cleanDesc),
            suggestedCategory = inferCategory(cleanTitle, cleanDesc),
            qualityLabel = inferQuality(resolvedStream),
            isDirectStream = UrlSecurity.isDirectPlayableStream(resolvedStream),
            isCleartextHttp = resolvedStream.lowercase(Locale.US).startsWith("http://"),
        )
    }

    private fun parseM3uPlaylist(baseUrl: String, body: String): List<ParsedM3uChannel> {
        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val results = mutableListOf<ParsedM3uChannel>()
        var pendingTitle: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null

        val logoRegex = Regex("""tvg-logo=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val groupRegex = Regex("""group-title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        for (line in lines) {
            if (results.size >= MAX_M3U_IMPORT) break
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingLogo = logoRegex.find(line)?.groupValues?.getOrNull(1)
                pendingGroup = groupRegex.find(line)?.groupValues?.getOrNull(1)
                pendingTitle = line.substringAfter(',', "").trim().ifBlank { null }
            } else if (!line.startsWith("#")) {
                val resolved = UrlSecurity.resolveRelativeUrl(baseUrl, line)
                if (resolved != null && pendingTitle != null) {
                    val safeLogo = pendingLogo?.let { UrlSecurity.resolveRelativeUrl(baseUrl, it) }
                    results += ParsedM3uChannel(
                        title = pendingTitle.take(120),
                        streamUrl = resolved.take(2000),
                        thumbnailUrl = safeLogo?.take(2000),
                        category = pendingGroup?.trim()?.ifBlank { "Live TV" }?.take(40) ?: "Live TV",
                    )
                }
                pendingTitle = null
                pendingLogo = null
                pendingGroup = null
            }
        }
        return results
    }

    private fun findEmbeddedStreamUrl(baseUrl: String, html: String): String? {
        val metaCandidates = listOf("og:video:secure_url", "og:video:url", "og:video", "twitter:player:stream")
        for (key in metaCandidates) {
            val raw = extractMeta(html, key)?.let { decodeHtmlEntities(it) } ?: continue
            val resolved = UrlSecurity.resolveRelativeUrl(baseUrl, raw)
            if (resolved != null && UrlSecurity.isDirectPlayableStream(resolved)) return resolved
        }

        val sourceRegex = Regex("""<(?:video|source)\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        sourceRegex.findAll(html).forEach { match ->
            val raw = decodeHtmlEntities(match.groupValues[1])
            val resolved = UrlSecurity.resolveRelativeUrl(baseUrl, raw)
            if (resolved != null) return resolved
        }

        val directStreamRegex = Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mp4|mpd|webm)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
        directStreamRegex.find(html)?.value?.let { candidate ->
            val cleaned = decodeHtmlEntities(candidate)
            if (UrlSecurity.isSyntacticallySafeHttpUrl(cleaned)) return cleaned
        }
        return null
    }

    private fun extractMeta(html: String, name: String): String? {
        val escaped = Regex.escape(name)
        val metaTagRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
        val keyRegex = Regex("""\b(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        val contentRegex = Regex("""\bcontent=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        return metaTagRegex.findAll(html)
            .firstOrNull { keyRegex.containsMatchIn(it.value) }
            ?.let { contentRegex.find(it.value)?.groupValues?.getOrNull(1) }
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractHtmlTitle(html: String): String? {
        val regex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(html)?.groupValues?.getOrNull(1)?.replace(Regex("""\s+"""), " ")?.trim()
    }

    private fun decodeHtmlEntities(input: String): String = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")

    private fun readBoundedText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (total < MAX_BODY_BYTES) {
            val toRead = minOf(chunk.size, MAX_BODY_BYTES - total)
            val count = stream.read(chunk, 0, toRead)
            if (count <= 0) break
            buffer.write(chunk, 0, count)
            total += count
        }
        return buffer.toString(Charsets.UTF_8.name())
    }

    private fun isDirectBinaryVideoUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov") ||
            lower.endsWith(".webm") || lower.endsWith(".mkv")
    }

    private fun deriveTitleFromUrl(url: String): String {
        return try {
            val uri = URI(url)
            val segment = uri.path.orEmpty().trimEnd('/').substringAfterLast('/')
            val decoded = URLDecoder.decode(segment, Charsets.UTF_8.name())
            val withoutExt = decoded.substringBeforeLast('.')
            val cleaned = withoutExt
                .replace(Regex("""[_\-+.]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.length >= 2) {
                cleaned.split(" ").joinToString(" ") { word ->
                    word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                }.take(120)
            } else {
                (uri.host ?: "Untitled Stream").removePrefix("www.").take(120)
            }
        } catch (_: Exception) {
            "Untitled Stream"
        }
    }

    private fun inferMediaType(url: String, title: String, desc: String): MediaType {
        val hay = "$url $title $desc".lowercase(Locale.US)
        return when {
            url.lowercase(Locale.US).substringBefore('?').endsWith(".m3u8") ||
                hay.contains(" live") || hay.contains("live ") || hay.contains("channel") ||
                hay.contains("news tv") || hay.contains("iptv") -> MediaType.LIVE_TV
            else -> MediaType.MOVIE
        }
    }

    private fun inferCategory(title: String, desc: String): String {
        val hay = "$title $desc".lowercase(Locale.US)
        return when {
            hay.contains("news") -> "News"
            hay.contains("sport") || hay.contains("cricket") || hay.contains("football") -> "Sports"
            hay.contains("music") || hay.contains("song") -> "Music"
            hay.contains("action") || hay.contains("thriller") -> "Action"
            hay.contains("comedy") || hay.contains("funny") -> "Comedy"
            hay.contains("drama") || hay.contains("romance") -> "Drama"
            hay.contains("sci-fi") || hay.contains("space") || hay.contains("future") -> "Sci-Fi"
            hay.contains("nature") || hay.contains("mountain") || hay.contains("ocean") -> "Nature"
            hay.contains("anime") || hay.contains("animation") || hay.contains("cartoon") -> "Animation"
            hay.contains("abstract") || hay.contains("neon") -> "Abstract"
            hay.contains("live") || hay.contains("tv") -> "Entertainment"
            else -> "General"
        }
    }

    private fun inferQuality(url: String): String {
        val lower = url.lowercase(Locale.US)
        return when {
            lower.contains("2160") || lower.contains("4k") || lower.contains("uhd") -> "4K"
            lower.contains("1080") -> "1080p"
            lower.contains("720") -> "720p"
            lower.endsWith(".m3u8") || lower.contains(".m3u8") -> "Adaptive"
            else -> "HD"
        }
    }
}
