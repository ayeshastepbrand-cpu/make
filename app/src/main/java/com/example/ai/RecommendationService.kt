package com.example.ai

import android.util.Log
import com.example.data.DramaSeries
import com.example.data.MediaItem
import com.example.data.WatchHistoryEntry
import com.example.data.WatchProgress
import com.example.data.WatchlistEntry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "RecommendationService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class RecommendedKind {
    SERIES,
    MEDIA;

    companion object {
        fun fromRaw(raw: String?): RecommendedKind =
            if (raw.equals("MEDIA", ignoreCase = true)) MEDIA else SERIES
    }
}

data class AiPickItem(
    val id: String,
    val title: String,
    val kind: RecommendedKind,
    val hook: String,
    val matchReason: String,
    val moodTag: String,
)

data class AiRecommendationBundle(
    val headline: String,
    val summary: String,
    val topGenres: List<String>,
    val picks: List<AiPickItem>,
)

data class RecommendationContext(
    val viewerName: String,
    val preferredGenre: String,
    val catalogSeries: List<DramaSeries>,
    val catalogMedia: List<MediaItem>,
    val watchHistory: List<WatchHistoryEntry>,
    val watchlist: List<WatchlistEntry>,
    val watchProgress: List<WatchProgress>,
)

sealed interface AiRecommendationsState {
    data object Idle : AiRecommendationsState
    data object Loading : AiRecommendationsState
    data class Success(val bundle: AiRecommendationBundle) : AiRecommendationsState
    data class Error(val message: String) : AiRecommendationsState
}

class RecommendationService {

    private val recommendationSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(
                description = "Short, cinematic greeting headline tailored to the viewer (max 8 words)"
            ),
            "summary" to Schema.string(
                description = "Welcoming 1-2 sentence recommendation summary referencing viewing taste and Make My TV's 4.5-star / 100,000+ community trust"
            ),
            "topGenres" to Schema.array(
                items = Schema.string(),
                description = "Up to 3 genre affinity labels tailored to the viewer"
            ),
            "picks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact catalog ID from the provided catalog list"),
                        "title" to Schema.string(description = "Exact title from the provided catalog list"),
                        "kind" to Schema.enumeration(
                            values = listOf("SERIES", "MEDIA"),
                            description = "Whether the pick is a SERIES or MEDIA item from the catalog"
                        ),
                        "hook" to Schema.string(
                            description = "Engaging cinematic one-line media description (max 16 words)"
                        ),
                        "matchReason" to Schema.string(
                            description = "Short reason this fits the viewer's history or genre preference (max 12 words)"
                        ),
                        "moodTag" to Schema.string(
                            description = "1-2 word vibe tag such as Late-Night Mystery or Feel-Good Pick"
                        ),
                    ),
                ),
                description = "3 personalized recommendations strictly chosen from the provided catalog IDs"
            ),
        ),
    )

    private val systemPrompt = content("system") {
        text(
            "You are the lead curator for Make My TV, a premium OTT streaming platform proudly trusted by " +
                "over 100,000+ active users worldwide with a stellar 4.5-star rating. " +
                "Your tone is cinematic, warm, welcoming, and trust-building. " +
                "Only recommend titles whose exact id, title, and kind appear in the provided catalog. " +
                "Tailor picks to the viewer's watch history, watchlist, continue-watching progress, and selected genre affinity. " +
                "Never invent titles or IDs that are not listed in the catalog."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = recommendationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateRecommendations(ctx: RecommendationContext): AiRecommendationBundle {
        val validSeriesIds = ctx.catalogSeries.associateBy { it.id }
        val validMediaIds = ctx.catalogMedia.associateBy { it.id }
        require(validSeriesIds.isNotEmpty() || validMediaIds.isNotEmpty()) {
            "Catalog is still loading. Please try again in a moment."
        }

        val prompt = buildPrompt(ctx)
        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI returned an empty recommendation response.")
        }

        return parseBundle(rawJson, validSeriesIds, validMediaIds)
    }

    private fun buildPrompt(ctx: RecommendationContext): String = buildString {
        appendLine("Viewer first name: ${ctx.viewerName.take(40)}")
        appendLine("Active genre filter: ${ctx.preferredGenre}")
        appendLine()

        val historySummary = ctx.watchHistory.take(8).joinToString("; ") {
            "${it.title} (${it.category ?: it.mediaType})"
        }.ifBlank { "No watch history yet — new viewer." }
        appendLine("Recently watched: $historySummary")

        val progressSummary = ctx.watchProgress.take(6).joinToString("; ") {
            "${it.seriesTitle} Ep ${it.episodeNumber}"
        }.ifBlank { "None" }
        appendLine("In progress: $progressSummary")

        val savedSummary = ctx.watchlist.take(8).joinToString("; ") {
            "${it.title} (${it.category ?: it.mediaType})"
        }.ifBlank { "None" }
        appendLine("Watchlist: $savedSummary")

        appendLine()
        appendLine("Available catalog (pick ONLY from these exact IDs):")
        ctx.catalogSeries.take(15).forEach { s ->
            appendLine(
                "- kind=SERIES | id=${s.id} | title=${s.title} | genre=${s.genre} | lang=${s.language} | " +
                    "rating=${s.rating ?: "4.5"} | synopsis=${s.synopsis.take(140)}"
            )
        }
        ctx.catalogMedia.take(15).forEach { m ->
            appendLine(
                "- kind=MEDIA | id=${m.id} | title=${m.title} | genre=${m.category} | lang=${m.language ?: "Hindi"} | " +
                    "type=${m.mediaType} | desc=${m.description.orEmpty().take(140)}"
            )
        }
        appendLine()
        appendLine("Return 3 personalized picks with engaging, high-conversion copy tailored for this viewer.")
    }

    private fun parseBundle(
        rawJson: String,
        validSeries: Map<String, DramaSeries>,
        validMedia: Map<String, MediaItem>,
    ): AiRecommendationBundle {
        val json = JSONObject(rawJson)
        val headline = json.optString("headline").trim().ifBlank { "Curated Just For You" }
        val summary = json.optString("summary").trim().ifBlank {
            "Personalized picks from Make My TV — trusted by 100,000+ active users with a 4.5-star rating."
        }

        val genresJson = json.optJSONArray("topGenres")
        val topGenres = buildList {
            if (genresJson != null) {
                for (i in 0 until genresJson.length().coerceAtMost(3)) {
                    genresJson.optString(i).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
        }

        val picksJson = json.optJSONArray("picks")
        val picks = buildList {
            if (picksJson != null) {
                val seen = mutableSetOf<String>()
                for (i in 0 until picksJson.length()) {
                    val obj = picksJson.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty() || !seen.add(id)) continue

                    val kind = RecommendedKind.fromRaw(obj.optString("kind"))
                    val verifiedPair: Pair<RecommendedKind, String>? = when {
                        kind == RecommendedKind.SERIES && id in validSeries -> RecommendedKind.SERIES to validSeries.getValue(id).title
                        kind == RecommendedKind.MEDIA && id in validMedia -> RecommendedKind.MEDIA to validMedia.getValue(id).title
                        id in validSeries -> RecommendedKind.SERIES to validSeries.getValue(id).title
                        id in validMedia -> RecommendedKind.MEDIA to validMedia.getValue(id).title
                        else -> null
                    }
                    if (verifiedPair == null) continue

                    add(
                        AiPickItem(
                            id = id,
                            title = verifiedPair.second,
                            kind = verifiedPair.first,
                            hook = obj.optString("hook").trim().ifBlank { "A top-rated favorite on Make My TV." },
                            matchReason = obj.optString("matchReason").trim().ifBlank { "Matches your viewing mood." },
                            moodTag = obj.optString("moodTag").trim().ifBlank { "Top Pick" },
                        )
                    )
                }
            }
        }

        if (picks.isEmpty()) {
            throw IllegalStateException("AI did not return matching catalog titles. Please refresh to retry.")
        }

        return AiRecommendationBundle(
            headline = headline,
            summary = summary,
            topGenres = topGenres,
            picks = picks.take(3),
        )
    }
}
