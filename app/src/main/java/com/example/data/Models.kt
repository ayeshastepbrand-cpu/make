package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Locale

const val BOOTSTRAP_ADMIN_EMAIL = "delhi.stepbrand@gmail.com"
val BOOTSTRAP_ADMIN_EMAILS: Set<String> = setOf(
    "delhi.stepbrand@gmail.com",
    "ayesha.stepbrand@gmail.com",
)

fun isBootstrapAdminEmail(email: String?): Boolean =
    email?.trim()?.lowercase(Locale.US) in BOOTSTRAP_ADMIN_EMAILS

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MediaType(val label: String) {
    MOVIE("Movie"),
    LIVE_TV("Live TV"),
    SERIES("Series");

    companion object {
        val catalogTypes: List<MediaType> = listOf(MOVIE, LIVE_TV)

        fun isSupportedRaw(raw: String?): Boolean =
            entries.any { it.name.equals(raw, ignoreCase = true) }

        fun fromRaw(raw: String?): MediaType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MOVIE
    }
}

enum class AdPlacement(val label: String) {
    HOME("Home"),
    LIVE_TV("Live TV"),
    MOVIES("Movies"),
    ALL("All Tabs");

    companion object {
        fun fromRaw(raw: String?): AdPlacement =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HOME
    }
}

enum class InquiryStatus(val label: String) {
    NEW("New"),
    REVIEWED("Reviewed"),
    CLOSED("Closed");

    companion object {
        fun fromRaw(raw: String?): InquiryStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEW
    }
}

enum class StreamQuality(val label: String, val maxWidth: Int, val maxHeight: Int, val maxBitrate: Int) {
    AUTO("Auto", Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE),
    DATA_SAVER("Data Saver", 640, 360, 800_000),
    HD("HD", 1920, 1080, 6_000_000),
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val sharePromptSeen: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MediaItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String? = null,
    val mediaType: String = MediaType.MOVIE.name,
    val category: String = "General",
    val streamUrl: String = "",
    val sourcePageUrl: String? = null,
    val thumbnailUrl: String? = null,
    val durationLabel: String? = null,
    val qualityLabel: String? = null,
    val language: String? = null,
    val featured: Boolean = false,
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedType: MediaType get() = MediaType.fromRaw(mediaType)
    val isSupportedMediaType: Boolean get() = MediaType.isSupportedRaw(mediaType)
    val isMovieCatalogItem: Boolean get() = mediaType.equals(MediaType.MOVIE.name, ignoreCase = true)
}

@Keep
@IgnoreExtraProperties
data class WatchlistEntry(
    @DocumentId val id: String = "",
    val mediaId: String = "",
    val title: String = "",
    val mediaType: String = MediaType.MOVIE.name,
    val thumbnailUrl: String? = null,
    val streamUrl: String = "",
    val category: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toPlayableMediaItem(): MediaItem = MediaItem(
        id = mediaId.ifBlank { id },
        title = title,
        mediaType = mediaType,
        thumbnailUrl = thumbnailUrl,
        streamUrl = streamUrl,
        category = category ?: "Saved",
        published = true,
    )
}

@Keep
@IgnoreExtraProperties
data class WatchHistoryEntry(
    @DocumentId val id: String = "",
    val mediaId: String = "",
    val title: String = "",
    val mediaType: String = MediaType.MOVIE.name,
    val thumbnailUrl: String? = null,
    val streamUrl: String = "",
    val category: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toPlayableMediaItem(): MediaItem = MediaItem(
        id = mediaId.ifBlank { id },
        title = title,
        mediaType = mediaType,
        thumbnailUrl = thumbnailUrl,
        streamUrl = streamUrl,
        category = category ?: "Recent",
        published = true,
    )
}

@Keep
@IgnoreExtraProperties
data class AdBanner(
    @DocumentId val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val ctaLabel: String = "Learn More",
    val imageUrl: String? = null,
    val targetUrl: String = "",
    val placement: String = AdPlacement.HOME.name,
    val active: Boolean = true,
    val priority: Long = 10L,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedPlacement: AdPlacement get() = AdPlacement.fromRaw(placement)
}

@Keep
@IgnoreExtraProperties
data class AdInquiry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val brandName: String = "",
    val contactEmail: String = "",
    val message: String = "",
    val budgetLabel: String? = null,
    val status: String = InquiryStatus.NEW.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: InquiryStatus get() = InquiryStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AppConfig(
    @DocumentId val id: String = "",
    val channelName: String = "MakeMyTV",
    val shareMessage: String = "Watch Live TV, movies, and original short dramas on MakeMyTV!",
    val promoUrl: String = "https://makemytv.app",
    val advertiseContact: String? = BOOTSTRAP_ADMIN_EMAIL,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VideoAdConfig(
    @DocumentId val id: String = "",
    val enabled: Boolean = false,
    val vpaidEnabled: Boolean = true,
    val livePreRollEnabled: Boolean = true,
    val vmapTagUrl: String? = null,
    val preRollTagUrl: String? = null,
    val midRollTagUrl: String? = null,
    val postRollTagUrl: String? = null,
    val midRollIntervalSec: Long = 300L,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val hasAnyAdTag: Boolean
        get() = !vmapTagUrl.isNullOrBlank() ||
            !preRollTagUrl.isNullOrBlank() ||
            !midRollTagUrl.isNullOrBlank() ||
            !postRollTagUrl.isNullOrBlank()
}

@Keep
@IgnoreExtraProperties
data class StreamProxyConfig(
    @DocumentId val id: String = "",
    val enabled: Boolean = false,
    val proxyBaseUrl: String? = null,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val isActive: Boolean
        get() = enabled && !proxyBaseUrl.isNullOrBlank()
}

data class ExtractedLinkMetadata(
    val sourceUrl: String,
    val streamUrl: String,
    val title: String,
    val description: String = "",
    val thumbnailUrl: String = "",
    val suggestedType: MediaType = MediaType.MOVIE,
    val suggestedCategory: String = "General",
    val qualityLabel: String = "HD",
    val isDirectStream: Boolean = false,
    val isCleartextHttp: Boolean = false,
    val playlistEntries: List<ParsedM3uChannel> = emptyList(),
)

data class ParsedM3uChannel(
    val title: String,
    val streamUrl: String,
    val thumbnailUrl: String? = null,
    val category: String = "Live TV",
)

data class MediaDraftInput(
    val id: String? = null,
    val title: String,
    val description: String?,
    val mediaType: MediaType,
    val category: String,
    val streamUrl: String,
    val sourcePageUrl: String?,
    val thumbnailUrl: String?,
    val durationLabel: String?,
    val qualityLabel: String?,
    val language: String?,
    val featured: Boolean,
    val published: Boolean,
)

data class AdBannerDraftInput(
    val id: String? = null,
    val title: String,
    val subtitle: String?,
    val ctaLabel: String,
    val imageUrl: String?,
    val targetUrl: String,
    val placement: AdPlacement,
    val active: Boolean,
    val priority: Long,
)

object StarterStreams {
    // Open-source / Creative Commons test streams hosted on public CDNs (0 bytes stored on app server)
    val items: List<MediaDraftInput> = listOf(
        MediaDraftInput(
            title = "Big Buck Bunny",
            description = "A giant, gentle rabbit faces three mischievous rodents in this beloved open-source animated classic.",
            mediaType = MediaType.MOVIE,
            category = "Animation",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            sourcePageUrl = null,
            thumbnailUrl = null,
            durationLabel = "10 min",
            qualityLabel = "HD",
            language = "English",
            featured = true,
            published = true,
        ),
        MediaDraftInput(
            title = "Sintel",
            description = "A young wanderer travels across perilous lands searching for a baby dragon she once rescued.",
            mediaType = MediaType.MOVIE,
            category = "Fantasy",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            sourcePageUrl = null,
            thumbnailUrl = null,
            durationLabel = "15 min",
            qualityLabel = "HD",
            language = "English",
            featured = false,
            published = true,
        ),
        MediaDraftInput(
            title = "Tears of Steel",
            description = "Sci-fi warriors and scientists gather in Amsterdam to stop a swarm of robots from ending civilization.",
            mediaType = MediaType.MOVIE,
            category = "Sci-Fi",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            sourcePageUrl = null,
            thumbnailUrl = null,
            durationLabel = "12 min",
            qualityLabel = "HD",
            language = "English",
            featured = false,
            published = true,
        ),
        MediaDraftInput(
            title = "Mux HLS Live Showcase",
            description = "Adaptive multi-bitrate HLS broadcast test channel compatible with Android, iPhone, and web browsers.",
            mediaType = MediaType.LIVE_TV,
            category = "Showcase",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            sourcePageUrl = null,
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "Adaptive",
            language = "Global",
            featured = true,
            published = true,
        ),
    )
}

const val SAMPLE_CHANNEL_PREFIX = "sample_live_"

fun MediaItem.isSampleChannel(): Boolean = id.startsWith(SAMPLE_CHANNEL_PREFIX)

object SampleLiveChannels {
    val preferredCategoryOrder: List<String> = listOf(
        "All",
        "Entertainment",
        "News",
        "Movies",
        "Sports",
        "Documentary",
        "Kids",
        "Music",
    )

    // Public, open-source / CDN-hosted HLS & MP4 sample streams loaded directly on the viewer's device.
    val channels: List<MediaItem> = listOf(
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}showcase",
            title = "MakeMyTV Showcase HD",
            description = "Now On: Multi-bitrate HLS broadcast showcase",
            mediaType = MediaType.LIVE_TV.name,
            category = "Entertainment",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "Adaptive",
            language = "English",
            featured = true,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}news",
            title = "Pulse Global News",
            description = "Now On: 24/7 Headlines & Live Signal Feed",
            mediaType = MediaType.LIVE_TV.name,
            category = "News",
            streamUrl = "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "Adaptive",
            language = "English",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}scifi",
            title = "CineSci-Fi Live",
            description = "Now On: Tears of Steel — Sci-Fi Feature Broadcast",
            mediaType = MediaType.LIVE_TV.name,
            category = "Movies",
            streamUrl = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "Adaptive",
            language = "English",
            featured = true,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}cinema",
            title = "Starlight Cinema",
            description = "Now On: Sintel — Fantasy Feature & Indie Shorts",
            mediaType = MediaType.LIVE_TV.name,
            category = "Movies",
            streamUrl = "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "Adaptive",
            language = "English",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}sports",
            title = "Arena Sports 1",
            description = "Now On: High-Octane Highlights & Action Loop",
            mediaType = MediaType.LIVE_TV.name,
            category = "Sports",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "HD",
            language = "Global",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}motors",
            title = "Velocity Motor TV",
            description = "Now On: Street & Track Reels — Continuous Feed",
            mediaType = MediaType.LIVE_TV.name,
            category = "Sports",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerJoyrides.mp4",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "HD",
            language = "Global",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}docs",
            title = "Terra World Docs",
            description = "Now On: Great Escapes — Landscapes & Discovery",
            mediaType = MediaType.LIVE_TV.name,
            category = "Documentary",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerEscapes.mp4",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "HD",
            language = "English",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}kids",
            title = "Spark Kids & Toons",
            description = "Now On: Family Fun & Animated Adventures",
            mediaType = MediaType.LIVE_TV.name,
            category = "Kids",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerFun.mp4",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "HD",
            language = "Global",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
        MediaItem(
            id = "${SAMPLE_CHANNEL_PREFIX}music",
            title = "Studio Pulse Music",
            description = "Now On: Visual Sessions & Ambient Cinema",
            mediaType = MediaType.LIVE_TV.name,
            category = "Music",
            streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
            thumbnailUrl = null,
            durationLabel = "LIVE",
            qualityLabel = "HD",
            language = "Global",
            featured = false,
            published = true,
            createdBy = "sample",
        ),
    )

    fun localThumbnailResFor(url: String?, idOrTitle: String? = null): Int? {
        val rawUrl = url?.trim()?.lowercase(Locale.US).orEmpty()
        if (rawUrl.contains("gtv-videos-bucket/sample/images/")) {
            return when {
                rawUrl.contains("forbiggermeltdowns") -> com.example.R.drawable.img_thumb_news
                rawUrl.contains("tearsofsteel") -> com.example.R.drawable.img_thumb_scifi
                rawUrl.contains("forbiggerblazes") -> com.example.R.drawable.img_thumb_sports
                rawUrl.contains("forbiggerjoyrides") -> com.example.R.drawable.img_thumb_sports
                rawUrl.contains("forbiggerescapes") -> com.example.R.drawable.img_thumb_docs
                rawUrl.contains("bigbuckbunny") -> com.example.R.drawable.img_thumb_docs
                rawUrl.contains("sintel") -> com.example.R.drawable.img_thumb_music
                rawUrl.contains("forbiggerfun") -> com.example.R.drawable.img_thumb_music
                rawUrl.contains("elephantsdream") -> com.example.R.drawable.img_thumb_music
                else -> com.example.R.drawable.img_live_tv_banner_1797602279582
            }
        }
        val key = idOrTitle?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            key.contains("showcase") || key.contains("mux hls") -> com.example.R.drawable.img_thumb_music
            key.contains("news") -> com.example.R.drawable.img_thumb_news
            key.contains("scifi") || key.contains("sci-fi") || key.contains("tears of steel") -> com.example.R.drawable.img_thumb_scifi
            key.contains("cinema") || key.contains("sintel") -> com.example.R.drawable.img_thumb_music
            key.contains("sports") || key.contains("motors") || key.contains("arena") || key.contains("velocity") -> com.example.R.drawable.img_thumb_sports
            key.contains("docs") || key.contains("terra") || key.contains("big buck bunny") -> com.example.R.drawable.img_thumb_docs
            key.contains("kids") || key.contains("music") || key.contains("studio pulse") -> com.example.R.drawable.img_thumb_music
            else -> null
        }
    }

    fun mergeWithPublished(
        publishedLive: List<MediaItem>,
        includeSamples: Boolean,
    ): List<MediaItem> {
        if (!includeSamples && publishedLive.isNotEmpty()) return publishedLive
        val existingUrls = publishedLive.mapTo(mutableSetOf()) { it.streamUrl.trim().lowercase() }
        val uniqueSamples = channels.filter { it.streamUrl.trim().lowercase() !in existingUrls }
        return publishedLive + uniqueSamples
    }

    fun orderedCategories(items: List<MediaItem>): List<String> {
        val dynamic = items.map { it.category.trim().ifBlank { "General" } }.distinct()
        val ordered = preferredCategoryOrder.filter { pref ->
            pref == "All" || dynamic.any { it.equals(pref, ignoreCase = true) }
        }
        val extras = dynamic.filter { cat ->
            ordered.none { it.equals(cat, ignoreCase = true) }
        }.sorted()
        return ordered + extras
    }
}
