package com.example.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.MediaType
import com.example.data.ReelFeedEntry
import com.example.data.SampleDramaSeries
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun ReelsPlayerPage(
    entry: ReelFeedEntry,
    isActive: Boolean,
    locked: Boolean,
    exoPlayer: ExoPlayer?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    playbackError: String?,
    positionMs: Long,
    durationMs: Long,
    liked: Boolean,
    saved: Boolean,
    muted: Boolean,
    speedLabel: String,
    cleanMode: Boolean,
    autoNextCountdownSec: Int?,
    extraBottomInset: Boolean,
    onTogglePlayPause: () -> Unit,
    onDoubleTapLike: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetry: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onToggleSave: () -> Unit,
    onShare: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenControls: () -> Unit,
    onExitCleanMode: () -> Unit,
    onOpenSeriesDetail: () -> Unit,
    onUnlockWithCoins: () -> Unit,
    onUnlockWithPromo: () -> Unit,
    onOpenRewards: () -> Unit,
    onSkipNextNow: () -> Unit,
    onCancelAutoNext: () -> Unit,
    isPlayingAd: Boolean = false,
    onAdViewReady: (PlayerView) -> Unit = {},
    onAdViewReleased: (PlayerView) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val series = entry.series
    val episode = entry.episode
    var showHeartBurst by remember { mutableStateOf(false) }
    var draggingSlider by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(650L)
            showHeartBurst = false
        }
    }

    val heartScale by animateFloatAsState(
        targetValue = if (showHeartBurst) 1.25f else 0.4f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "heart_burst_scale",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(
                if (isPlayingAd) {
                    Modifier
                } else {
                    Modifier.pointerInput(isActive, locked, cleanMode) {
                        detectTapGestures(
                            onTap = {
                                if (!locked && isActive) {
                                    onTogglePlayPause()
                                }
                            },
                            onDoubleTap = {
                                showHeartBurst = true
                                onDoubleTapLike()
                            },
                        )
                    }
                }
            ),
    ) {
        // Poster backdrop (visible while buffering, inactive, or locked)
        MediaPosterImage(
            url = episode.thumbnailUrl ?: series.posterUrl,
            mediaType = MediaType.SERIES,
            contentDescription = "${series.title} episode ${episode.episodeNumber}",
            localRes = if (episode.thumbnailUrl.isNullOrBlank()) SampleDramaSeries.localPosterResFor(series.id) else null,
            alignment = BiasAlignment(0f, SampleDramaSeries.posterBiasYFor(series.id)),
            modifier = Modifier.fillMaxSize(),
        )

        // Attach shared ExoPlayer only to the active unlocked page
        if (isActive && !locked && exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        player = exoPlayer
                        onAdViewReady(this)
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    onAdViewReady(view)
                },
                onRelease = { view ->
                    onAdViewReleased(view)
                    view.player = null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top & bottom cinematic gradient scrims (hidden while an ad is playing)
        if ((!cleanMode || locked) && !isPlayingAd) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.65f),
                                0.22f to Color.Transparent,
                                0.58f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.92f),
                            )
                        )
                    )
            )
        }

        // Buffering spinner
        if (isActive && !locked && isBuffering && playbackError == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
            )
        }

        // Paused indicator
        AnimatedVisibility(
            visible = isActive && !locked && !isPlaying && !isBuffering && !isPlayingAd && playbackError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_pause),
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        // Double-tap heart burst
        AnimatedVisibility(
            visible = showHeartBurst,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(96.dp)
                    .scale(heartScale),
            )
        }

        // Error overlay
        if (isActive && !locked && playbackError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(34.dp))
                Text(
                    text = playbackError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onRetry) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_retry))
                }
            }
        }

        // Locked episode gate
        if (locked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(28.dp))
                        }
                        Text(
                            text = "${series.title} • Ep ${episode.episodeNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.reels_locked_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = onUnlockWithCoins,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reel_unlock_coins_${episode.episodeNumber}"),
                        ) {
                            Icon(Icons.Filled.MonetizationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.reels_unlock_coins, series.episodeCost), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onUnlockWithPromo,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reel_unlock_promo_${episode.episodeNumber}"),
                        ) {
                            Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.reels_unlock_promo))
                        }
                        TextButton(onClick = onOpenRewards) {
                            Text(stringResource(R.string.reels_earn_coins), color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }

        // Clean mode exit toggle
        if (cleanMode && !locked && !isPlayingAd) {
            IconButton(
                onClick = onExitCleanMode,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(if (extraBottomInset) Modifier.navigationBarsPadding() else Modifier)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Icon(
                    imageVector = Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.cd_exit_clean_mode),
                    tint = Color.White,
                )
            }
        }

        // Right rail + bottom info + scrubber (hidden during ads so IMA UI is clickable)
        if (!cleanMode && !isPlayingAd) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .then(if (extraBottomInset) Modifier.navigationBarsPadding() else Modifier)
                    .padding(start = 14.dp, end = 6.dp, bottom = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    // Bottom-left metadata
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (autoNextCountdownSec != null && isActive && !locked) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.reels_next_in, autoNextCountdownSec),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    TextButton(onClick = onSkipNextNow) {
                                        Text("Next", color = MaterialTheme.colorScheme.secondary)
                                    }
                                    TextButton(onClick = onCancelAutoNext) {
                                        Text("Stay", color = Color.White.copy(alpha = 0.8f))
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PillBadge(
                                text = "EP ${episode.episodeNumber}/${entry.totalEpisodes}",
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                            PillBadge(
                                text = series.genre.uppercase(),
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White,
                            )
                            if (series.isSample()) {
                                PillBadge(
                                    text = stringResource(R.string.live_badge_sample),
                                    containerColor = Color.Black.copy(alpha = 0.6f),
                                    contentColor = Color.White.copy(alpha = 0.9f),
                                )
                            }
                        }

                        Text(
                            text = series.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenSeriesDetail)
                                .testTag("reel_series_title_${series.id}"),
                        )
                        Text(
                            text = episode.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!episode.synopsis.isNullOrBlank()) {
                            Text(
                                text = episode.synopsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Right-side vertical action rail (48.dp touch targets on every IconButton)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        ReelRailAction(
                            icon = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            label = stringResource(R.string.reels_like),
                            contentDescription = stringResource(R.string.cd_like_episode),
                            tint = if (liked) MaterialTheme.colorScheme.primary else Color.White,
                            onClick = onToggleLike,
                            testTag = "reel_like_button",
                        )
                        ReelRailAction(
                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            label = "${episode.episodeNumber}/${entry.totalEpisodes}",
                            contentDescription = stringResource(R.string.cd_episode_list),
                            tint = Color.White,
                            onClick = onOpenEpisodes,
                            testTag = "reel_episodes_button",
                        )
                        ReelRailAction(
                            icon = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            label = stringResource(R.string.reels_list),
                            contentDescription = stringResource(R.string.cd_toggle_watchlist),
                            tint = if (saved) MaterialTheme.colorScheme.secondary else Color.White,
                            onClick = onToggleSave,
                            testTag = "reel_save_button",
                        )
                        ReelRailAction(
                            icon = Icons.Filled.Share,
                            label = stringResource(R.string.action_share),
                            contentDescription = stringResource(R.string.cd_share_item),
                            tint = Color.White,
                            onClick = onShare,
                            testTag = "reel_share_button",
                        )
                        ReelRailAction(
                            icon = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            label = if (muted) "Muted" else "Sound",
                            contentDescription = stringResource(R.string.cd_toggle_mute),
                            tint = Color.White,
                            onClick = onToggleMute,
                            testTag = "reel_mute_button",
                        )
                        ReelRailAction(
                            icon = Icons.Filled.Tune,
                            label = speedLabel,
                            contentDescription = stringResource(R.string.cd_more_controls),
                            tint = Color.White,
                            onClick = onOpenControls,
                            testTag = "reel_controls_button",
                        )
                    }
                }

                // Scrubber bar
                if (!locked) {
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val fraction = if (draggingSlider) {
                        sliderValue
                    } else {
                        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = formatDurationMs(if (draggingSlider) (sliderValue * safeDuration).toLong() else positionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                        Slider(
                            value = fraction,
                            onValueChange = {
                                draggingSlider = true
                                sliderValue = it
                            },
                            onValueChangeFinished = {
                                onSeekTo((sliderValue * safeDuration).toLong())
                                draggingSlider = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reel_scrubber"),
                        )
                        Text(
                            text = if (durationMs > 0L) formatDurationMs(durationMs) else episode.durationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReelRailAction(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(testTag),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1,
        )
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
