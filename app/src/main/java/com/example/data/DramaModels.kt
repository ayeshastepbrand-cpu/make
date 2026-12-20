package com.example.data

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

const val WELCOME_COINS = 50L
const val SAMPLE_SERIES_PREFIX = "sample_series_"
const val SAMPLE_EP_PREFIX = "sample_ep_"
const val DEFAULT_EPISODE_COST = 15L

val CHECK_IN_REWARDS: List<Long> = listOf(10L, 15L, 20L, 25L, 30L, 40L, 80L)

fun todayDateKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)

fun yesterdayDateKey(): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, -1)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

enum class PlaybackSpeed(val multiplier: Float, val label: String) {
    SLOW(0.75f, "0.75x"),
    NORMAL(1.0f, "1x"),
    FAST_125(1.25f, "1.25x"),
    FAST_150(1.5f, "1.5x"),
    DOUBLE(2.0f, "2x"),
}

enum class SleepTimerOption(val minutes: Int, val label: String) {
    OFF(0, "Off"),
    MIN_15(15, "15 min"),
    MIN_30(30, "30 min"),
    MIN_60(60, "60 min"),
}

enum class RewardTaskType(
    val id: String,
    val title: String,
    val subtitle: String,
    val reward: Long,
) {
    SHARE("share", "Share MakeMyTV", "Send a show or app link to a friend", 30L),
    SAVE("save", "Save a Show", "Bookmark any micro-drama or movie", 20L),
    WATCH("watch", "Watch an Episode", "Stream any short-drama episode today", 25L),
    PROMO("promo", "Watch 5s Showcase", "View a short sponsored preview", 15L);

    fun dailyKey(dateKey: String = todayDateKey()): String = "$id:$dateKey"
}

@Keep
@IgnoreExtraProperties
data class UserWallet(
    @DocumentId val id: String = "main",
    val coins: Long = WELCOME_COINS,
    val streak: Long = 0L,
    val lastCheckInDate: String? = null,
    val completedTasks: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun checkedInToday(today: String = todayDateKey()): Boolean = lastCheckInDate == today

    fun nextCheckInDayIndex(today: String = todayDateKey(), yesterday: String = yesterdayDateKey()): Int {
        if (lastCheckInDate == today) {
            return ((streak - 1L).coerceAtLeast(0L) % 7L).toInt()
        }
        val upcoming = if (lastCheckInDate == yesterday) streak + 1L else 1L
        return ((upcoming - 1L) % 7L).toInt()
    }

    fun isTaskClaimedToday(task: RewardTaskType, today: String = todayDateKey()): Boolean =
        completedTasks.contains(task.dailyKey(today))
}

@Keep
@IgnoreExtraProperties
data class UnlockedEpisode(
    @DocumentId val id: String = "",
    val seriesId: String = "",
    val episodeId: String = "",
    val method: String = "COINS",
    val coinsSpent: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LikedEpisode(
    @DocumentId val id: String = "",
    val seriesId: String = "",
    val episodeId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WatchProgress(
    @DocumentId val id: String = "",
    val seriesId: String = "",
    val seriesTitle: String = "",
    val posterUrl: String? = null,
    val episodeId: String = "",
    val episodeNumber: Int = 1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun progressFraction(): Float =
        if (durationMs <= 0L) 0.1f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0.05f, 1f)

    fun remainingLabel(): String {
        val remainingSec = ((durationMs - positionMs).coerceAtLeast(0L) / 1000L).toInt()
        if (durationMs <= 0L || remainingSec <= 0) return "Resume"
        val mins = remainingSec / 60
        val secs = remainingSec % 60
        return if (mins > 0) "${mins}m ${secs}s left" else "${secs}s left"
    }
}

@Keep
@IgnoreExtraProperties
data class DramaSeries(
    @DocumentId val id: String = "",
    val title: String = "",
    val genre: String = "Drama",
    val language: String = "Hindi",
    val synopsis: String = "",
    val posterUrl: String? = null,
    val rating: String? = null,
    val viewsLabel: String? = null,
    val badge: String? = null,
    val freeEpisodeCount: Int = 2,
    val episodeCost: Long = DEFAULT_EPISODE_COST,
    val episodeCount: Int = 0,
    val featured: Boolean = false,
    val trending: Boolean = false,
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isSample(): Boolean = id.startsWith(SAMPLE_SERIES_PREFIX)

    fun isEpisodeUnlocked(episode: DramaEpisode, unlockedIds: Set<String>): Boolean =
        episode.episodeNumber <= freeEpisodeCount || episodeCost <= 0L || episode.id in unlockedIds

    fun bundleUnlockCost(lockedCount: Int): Long {
        if (lockedCount <= 0 || episodeCost <= 0L) return 0L
        val raw = lockedCount * episodeCost
        return if (lockedCount >= 2) ((raw * 85L) / 100L).coerceAtLeast(1L) else raw
    }

    fun toWatchlistMediaItem(): MediaItem = MediaItem(
        id = id,
        title = title,
        description = synopsis,
        mediaType = MediaType.SERIES.name,
        category = genre,
        streamUrl = "https://makemytv.app",
        thumbnailUrl = posterUrl,
        durationLabel = "$episodeCount eps",
        language = language,
        published = published,
    )
}

@Keep
@IgnoreExtraProperties
data class DramaEpisode(
    @DocumentId val id: String = "",
    val seriesId: String = "",
    val episodeNumber: Int = 1,
    val title: String = "",
    val synopsis: String? = null,
    val streamUrl: String = "",
    val thumbnailUrl: String? = null,
    val durationLabel: String = "1:00",
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isSample(): Boolean = id.startsWith(SAMPLE_EP_PREFIX)
}

data class DramaSeriesDraftInput(
    val id: String? = null,
    val title: String,
    val genre: String,
    val language: String,
    val synopsis: String,
    val posterUrl: String?,
    val rating: String?,
    val badge: String?,
    val freeEpisodeCount: Int,
    val episodeCost: Long,
    val featured: Boolean,
    val trending: Boolean,
    val published: Boolean,
)

data class DramaEpisodeDraftInput(
    val id: String? = null,
    val seriesId: String,
    val episodeNumber: Int,
    val title: String,
    val synopsis: String?,
    val streamUrl: String,
    val thumbnailUrl: String?,
    val durationLabel: String,
)

data class ReelFeedEntry(
    val series: DramaSeries,
    val episode: DramaEpisode,
    val totalEpisodes: Int,
)

object SampleDramaSeries {
    const val ID_ISHQ_EXPRESS = "${SAMPLE_SERIES_PREFIX}ishq_express"
    const val ID_RAAT_RAAZ = "${SAMPLE_SERIES_PREFIX}raat_raaz"
    const val ID_SHAHI_KARZ = "${SAMPLE_SERIES_PREFIX}shahi_karz"
    const val ID_KALA_SIGNAL = "${SAMPLE_SERIES_PREFIX}kala_signal"

    val preferredGenres: List<String> = listOf(
        "All",
        "Romance",
        "Thriller",
        "Drama",
        "Action",
    )

    private const val BASE = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample"

    val series: List<DramaSeries> = listOf(
        DramaSeries(
            id = ID_ISHQ_EXPRESS,
            title = "Ishq Express",
            genre = "Romance",
            language = "Hindi",
            synopsis = "Two strangers cross paths on a rain-soaked midnight train and share one unforgettable journey filled with hidden letters, missed platforms, and second chances.",
            posterUrl = null,
            rating = "4.9",
            viewsLabel = "3.4M",
            badge = "HOT",
            freeEpisodeCount = 2,
            episodeCost = 15L,
            episodeCount = 5,
            featured = true,
            trending = true,
            published = true,
            createdBy = "sample",
        ),
        DramaSeries(
            id = ID_RAAT_RAAZ,
            title = "Raat Ka Raaz",
            genre = "Thriller",
            language = "Hindi",
            synopsis = "A sharp late-night investigative reporter tracks a coded tip across the city skyline, only to realize the anonymous caller has been watching from the same room.",
            posterUrl = null,
            rating = "4.8",
            viewsLabel = "2.9M",
            badge = "HOT",
            freeEpisodeCount = 2,
            episodeCost = 15L,
            episodeCount = 5,
            featured = true,
            trending = true,
            published = true,
            createdBy = "sample",
        ),
        DramaSeries(
            id = ID_SHAHI_KARZ,
            title = "Shahi Karz",
            genre = "Drama",
            language = "Hindi",
            synopsis = "Behind candlelit palace arches, a reluctant royal heir and a fierce heritage lawyer battle a generations-old family debt before the estate falls into rival hands.",
            posterUrl = null,
            rating = "4.9",
            viewsLabel = "4.1M",
            badge = "TOP",
            freeEpisodeCount = 2,
            episodeCost = 20L,
            episodeCount = 5,
            featured = true,
            trending = true,
            published = true,
            createdBy = "sample",
        ),
        DramaSeries(
            id = ID_KALA_SIGNAL,
            title = "Kala Signal",
            genre = "Action",
            language = "Hindi",
            synopsis = "During a relentless monsoon blackout, an undercover agent and a rogue cipher analyst race against a ticking encrypted signal set to wipe every truth off the grid.",
            posterUrl = null,
            rating = "4.7",
            viewsLabel = "2.2M",
            badge = "NEW",
            freeEpisodeCount = 2,
            episodeCost = 15L,
            episodeCount = 4,
            featured = true,
            trending = true,
            published = true,
            createdBy = "sample",
        ),
    )

    @DrawableRes
    fun localPosterResFor(seriesId: String): Int? = when (seriesId) {
        ID_ISHQ_EXPRESS -> R.drawable.img_story_ishq_1797607248054
        ID_RAAT_RAAZ -> R.drawable.img_story_raaz_1797607250962
        ID_SHAHI_KARZ -> R.drawable.img_story_shahi_1797607252835
        ID_KALA_SIGNAL -> R.drawable.img_story_signal_1797607250166
        else -> null
    }

    fun posterBiasYFor(seriesId: String): Float = when (seriesId) {
        ID_ISHQ_EXPRESS -> 0.02f
        ID_RAAT_RAAZ -> -0.12f
        ID_SHAHI_KARZ -> -0.22f
        ID_KALA_SIGNAL -> -0.22f
        else -> -0.25f
    }

    fun castNamesFor(seriesId: String): String? = when (seriesId) {
        ID_ISHQ_EXPRESS -> "Aarav & Meera"
        ID_RAAT_RAAZ -> "Naina & Kabir"
        ID_SHAHI_KARZ -> "Devansh & Ira"
        ID_KALA_SIGNAL -> "Rohan & Zoya"
        else -> null
    }

    fun castLabelFor(seriesId: String): String? =
        castNamesFor(seriesId)?.let { "$it • AI Cast" }

    private val episodeMap: Map<String, List<DramaEpisode>> = mapOf(
        ID_ISHQ_EXPRESS to buildEpisodes(
            seriesId = ID_ISHQ_EXPRESS,
            specs = listOf(
                "Platform Nine Rain" to "$BASE/ForBiggerEscapes.mp4",
                "Anjaani Chitthi" to "$BASE/ForBiggerFun.mp4",
                "Ajmer Ka Safar" to "$BASE/ForBiggerJoyrides.mp4",
                "Peeli Roshni" to "$BASE/ForBiggerBlazes.mp4",
                "Subah Se Pehle" to "$BASE/ForBiggerMeltdowns.mp4",
            ),
        ),
        ID_RAAT_RAAZ to buildEpisodes(
            seriesId = ID_RAAT_RAAZ,
            specs = listOf(
                "Barah Baje Ki Call" to "$BASE/ForBiggerBlazes.mp4",
                "Sheeshe Mein Saya" to "$BASE/ForBiggerMeltdowns.mp4",
                "Band Pul Ka Raasta" to "$BASE/ForBiggerJoyrides.mp4",
                "Gumshuda File" to "$BASE/ForBiggerEscapes.mp4",
                "Aakhiri Sach" to "$BASE/ForBiggerFun.mp4",
            ),
        ),
        ID_SHAHI_KARZ to buildEpisodes(
            seriesId = ID_SHAHI_KARZ,
            specs = listOf(
                "Haveli Ki Wasiyat" to "$BASE/Sintel.mp4",
                "Purana Hisaab" to "$BASE/ForBiggerBlazes.mp4",
                "Rajwade Ka Faisla" to "$BASE/ForBiggerEscapes.mp4",
                "Shahi Mohar" to "$BASE/ForBiggerFun.mp4",
                "Aakhiri Daav" to "$BASE/ForBiggerMeltdowns.mp4",
            ),
        ),
        ID_KALA_SIGNAL to buildEpisodes(
            seriesId = ID_KALA_SIGNAL,
            specs = listOf(
                "Zero Hour Code" to "$BASE/TearsOfSteel.mp4",
                "Sector Char Mein Barish" to "$BASE/ForBiggerMeltdowns.mp4",
                "Encrypted Key" to "$BASE/ForBiggerJoyrides.mp4",
                "Final Transmission" to "$BASE/ForBiggerBlazes.mp4",
            ),
        ),
    )

    private fun buildEpisodes(
        seriesId: String,
        specs: List<Pair<String, String>>,
    ): List<DramaEpisode> {
        val shortKey = seriesId.removePrefix(SAMPLE_SERIES_PREFIX)
        val durations = listOf("0:15", "0:45", "1:00", "0:30", "1:15")
        return specs.mapIndexed { idx, (title, url) ->
            DramaEpisode(
                id = "${SAMPLE_EP_PREFIX}${shortKey}_${idx + 1}",
                seriesId = seriesId,
                episodeNumber = idx + 1,
                title = title,
                synopsis = "Episode ${idx + 1} — Streamed directly to your phone.",
                streamUrl = url,
                thumbnailUrl = null,
                durationLabel = durations[idx % durations.size],
                published = true,
                createdBy = "sample",
            )
        }
    }

    fun episodesForSeries(seriesId: String): List<DramaEpisode> =
        episodeMap[seriesId].orEmpty()

    fun mergeWithPublished(
        published: List<DramaSeries>,
        includeSamples: Boolean,
    ): List<DramaSeries> {
        if (!includeSamples && published.isNotEmpty()) return published
        val titles = published.mapTo(mutableSetOf()) { it.title.trim().lowercase() }
        return published + series.filter { it.title.trim().lowercase() !in titles }
    }

    fun defaultReelsFeed(): List<ReelFeedEntry> {
        val result = mutableListOf<ReelFeedEntry>()
        for (epIdx in 0..4) {
            for (show in series) {
                val eps = episodesForSeries(show.id)
                val ep = eps.getOrNull(epIdx) ?: continue
                result.add(ReelFeedEntry(series = show, episode = ep, totalEpisodes = eps.size))
            }
        }
        return result
    }
}
