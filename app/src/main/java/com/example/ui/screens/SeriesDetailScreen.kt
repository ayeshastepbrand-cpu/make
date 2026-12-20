package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DramaEpisode
import com.example.data.DramaSeries
import com.example.data.MediaType
import com.example.data.SampleDramaSeries
import com.example.data.WatchProgress
import com.example.ui.components.CoinBalancePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EpisodeGridTile
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.PillBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SeriesPosterCard
import kotlinx.coroutines.flow.Flow

@Composable
fun SeriesDetailScreen(
    series: DramaSeries,
    similarSeries: List<DramaSeries>,
    observeEpisodesFor: (String) -> Flow<List<DramaEpisode>>,
    progress: WatchProgress?,
    unlockedEpisodeIds: Set<String>,
    saved: Boolean,
    coins: Long,
    onPlayEpisode: (seriesId: String, episodeNumber: Int, positionMs: Long) -> Unit,
    onRequestUnlockEpisode: (DramaSeries, DramaEpisode, List<DramaEpisode>) -> Unit,
    onUnlockAllRemaining: (DramaSeries, List<DramaEpisode>) -> Unit,
    onToggleSave: (DramaSeries) -> Unit,
    onShare: (DramaSeries) -> Unit,
    onOpenRewards: () -> Unit,
    onOpenSimilar: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val episodesFlow = remember(series.id) { observeEpisodesFor(series.id) }
    val episodes by episodesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val lockedEpisodes = remember(episodes, unlockedEpisodeIds, series.freeEpisodeCount, series.episodeCost) {
        episodes.filterNot { series.isEpisodeUnlocked(it, unlockedEpisodeIds) }
    }
    val resumeEp = progress?.episodeNumber ?: 1
    val resumePos = progress?.positionMs ?: 0L

    val listState = rememberLazyListState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Full-bleed poster header
            item(key = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 15f)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    MediaPosterImage(
                        url = series.posterUrl,
                        mediaType = MediaType.SERIES,
                        contentDescription = series.title,
                        localRes = SampleDramaSeries.localPosterResFor(series.id),
                        alignment = BiasAlignment(0f, SampleDramaSeries.posterBiasYFor(series.id)),
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.6f),
                                        0.4f to Color.Black.copy(alpha = 0.25f),
                                        0.8f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                        1.0f to MaterialTheme.colorScheme.background,
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PillBadge(
                                text = series.genre.uppercase(),
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                            PillBadge(
                                text = series.language.uppercase(),
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White,
                            )
                            val castLabel = SampleDramaSeries.castLabelFor(series.id)
                            if (castLabel != null) {
                                PillBadge(
                                    text = stringResource(R.string.badge_ai_cast),
                                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                                    contentColor = MaterialTheme.colorScheme.secondary,
                                )
                            } else if (series.isSample()) {
                                PillBadge(
                                    text = stringResource(R.string.live_badge_sample),
                                    containerColor = Color.Black.copy(alpha = 0.65f),
                                    contentColor = Color.White,
                                )
                            }
                            if (!series.rating.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp))
                                    Text(series.rating, style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text(
                            text = series.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        val meta = buildList {
                            val total = episodes.size.coerceAtLeast(series.episodeCount)
                            add("$total Episodes")
                            add("${series.freeEpisodeCount} Free")
                            if (!series.viewsLabel.isNullOrBlank()) add("${series.viewsLabel} views")
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        SampleDramaSeries.castLabelFor(series.id)?.let { castText ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = castText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = {
                                    if (episodes.isNotEmpty()) {
                                        onPlayEpisode(series.id, resumeEp, resumePos)
                                    }
                                },
                                enabled = episodes.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("series_play_button"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (progress != null) "Resume Ep $resumeEp" else "Play Ep 1",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                IconButton(
                                    onClick = { onToggleSave(series) },
                                    modifier = Modifier.testTag("series_save_button"),
                                ) {
                                    Icon(
                                        imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        contentDescription = stringResource(R.string.cd_toggle_watchlist),
                                        tint = if (saved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                IconButton(
                                    onClick = { onShare(series) },
                                    modifier = Modifier.testTag("series_share_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = stringResource(R.string.cd_share_item),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Synopsis
            if (series.synopsis.isNotBlank()) {
                item(key = "synopsis") {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(stringResource(R.string.section_synopsis), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = series.synopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Episodes grid
            item(key = "episodes") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${stringResource(R.string.section_episodes)} (${episodes.size})",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (series.episodeCost > 0L) {
                            Text(
                                text = "${series.episodeCost} coins / locked",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    if (episodes.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Movie,
                            title = "Episodes coming soon",
                            body = "No published episodes are attached to this show yet.",
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            episodes.chunked(4).forEach { rowEps ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowEps.forEach { ep ->
                                        val isFree = ep.episodeNumber <= series.freeEpisodeCount || series.episodeCost <= 0L
                                        val unlocked = series.isEpisodeUnlocked(ep, unlockedEpisodeIds)
                                        val isCurrent = progress?.episodeNumber == ep.episodeNumber
                                        EpisodeGridTile(
                                            episode = ep,
                                            unlocked = unlocked,
                                            isFree = isFree,
                                            isCurrent = isCurrent,
                                            cost = series.episodeCost,
                                            onClick = {
                                                if (unlocked) {
                                                    onPlayEpisode(series.id, ep.episodeNumber, if (isCurrent) resumePos else 0L)
                                                } else {
                                                    onRequestUnlockEpisode(series, ep, lockedEpisodes)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(4 - rowEps.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if (lockedEpisodes.size >= 2) {
                            val bundleCost = series.bundleUnlockCost(lockedEpisodes.size)
                            val canAfford = coins >= bundleCost
                            OutlinedButton(
                                onClick = {
                                    if (canAfford) onUnlockAllRemaining(series, lockedEpisodes)
                                    else onOpenRewards()
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("series_unlock_all_button"),
                            ) {
                                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.reels_unlock_all, lockedEpisodes.size, bundleCost),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // More like this
            if (similarSeries.isNotEmpty()) {
                item(key = "similar") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(title = stringResource(R.string.section_more_like_this))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(similarSeries.take(8), key = { it.id }) { show ->
                                SeriesPosterCard(
                                    series = show,
                                    onClick = { onOpenSimilar(show.id) },
                                    modifier = Modifier.width(128.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating top bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .testTag("series_detail_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_navigate_back), tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            CoinBalancePill(coins = coins, onClick = onOpenRewards)
        }

        com.example.ui.components.ScreenVerticalScrollbar(
            listState = listState,
            topPadding = 96.dp,
            bottomPadding = 96.dp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .navigationBarsPadding(),
        )
    }
}
