package com.example.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.StreamProxyConfig
import com.example.data.StreamQuality
import com.example.data.VideoAdConfig
import com.example.data.isSampleChannel
import com.example.player.ManagedImaAdsLoader
import com.example.player.ProxyAuthState
import com.example.player.ResolvedStreamSource
import com.example.player.StreamProxyClient
import com.example.player.VideoAdSupport
import com.example.util.UrlSecurity
import kotlinx.coroutines.delay
import java.util.Locale

private const val CONTROLS_HIDE_DELAY_MS = 3_800L

@OptIn(UnstableApi::class)
@Composable
fun LiveTvPlayerViewport(
    channel: MediaItem,
    channelNumber: Int,
    streamQuality: StreamQuality,
    hasMultipleChannels: Boolean,
    videoAdConfig: VideoAdConfig = VideoAdConfig(),
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentAdConfig by rememberUpdatedState(videoAdConfig)
    val currentProxyConfig by rememberUpdatedState(streamProxyConfig)
    val currentChannel by rememberUpdatedState(channel)

    var muted by rememberSaveable { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isPlayingAd by remember { mutableStateOf(false) }
    var isBuffering by remember(channel.streamUrl) { mutableStateOf(!isPreview) }
    var playbackError by remember(channel.streamUrl) { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    var activeResolvedSource by remember(channel.streamUrl) { mutableStateOf<ResolvedStreamSource?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var wasPlayingBeforePause by remember { mutableStateOf(false) }

    val adsLoaderHolder = remember(context, isPreview) {
        if (isPreview) null else ManagedImaAdsLoader(context)
    }
    val proxyAuthState = remember(context, isPreview) {
        if (isPreview) null else ProxyAuthState()
    }
    val playerView = remember(context, isPreview) {
        if (isPreview) {
            null
        } else {
            PlayerView(context).apply {
                useController = false
                keepScreenOn = true
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        }
    }

    val isMeteredNetwork = com.example.media.rememberIsMeteredNetwork()

    val exoPlayer = remember(context, isPreview, playerView, adsLoaderHolder, proxyAuthState) {
        if (isPreview || playerView == null || adsLoaderHolder == null || proxyAuthState == null) {
            null
        } else {
            val mediaSourceFactory = StreamProxyClient.createMediaSourceFactory(
                context = context,
                proxyAuthState = proxyAuthState,
                adsLoaderProvider = { adsLoaderHolder.current() },
                adViewProvider = playerView,
            )
            com.example.media.MediaPlaybackDefaults.createOptimizedExoPlayer(
                context = context,
                mediaSourceFactory = mediaSourceFactory,
            )
        }
    }

    LaunchedEffect(exoPlayer, streamQuality, isMeteredNetwork) {
        exoPlayer ?: return@LaunchedEffect
        com.example.media.MediaPlaybackDefaults.applyQualityAndNetworkConstraints(
            context = context,
            exoPlayer = exoPlayer,
            streamQuality = streamQuality,
            isMeteredNetwork = isMeteredNetwork,
        )
    }

    LaunchedEffect(exoPlayer, muted) {
        exoPlayer?.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(exoPlayer, channel.streamUrl, retryTick, streamProxyConfig.enabled, streamProxyConfig.proxyBaseUrl) {
        exoPlayer ?: return@LaunchedEffect
        playbackError = null
        isBuffering = true
        isPlayingAd = false
        activeResolvedSource = null
        controlsVisible = true
        interactionTick++
        val safeUrl = UrlSecurity.normalizeHttpUrl(channel.streamUrl)
        if (!UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
            proxyAuthState?.clear()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isBuffering = false
            isPlaying = false
            playbackError = "This channel link is not a valid public HTTP/HTTPS stream."
            return@LaunchedEffect
        }
        exoPlayer.stop()
        val resolved = StreamProxyClient.resolvePlaybackSource(safeUrl, currentProxyConfig).getOrElse { err ->
            proxyAuthState?.clear()
            exoPlayer.clearMediaItems()
            isBuffering = false
            isPlaying = false
            playbackError = err.message ?: context.getString(R.string.player_proxy_error)
            controlsVisible = true
            return@LaunchedEffect
        }
        proxyAuthState?.update(resolved)
        activeResolvedSource = resolved
        val adTagUri = VideoAdSupport.buildAdTagUri(currentAdConfig, isLive = true)
        if (adTagUri != null) {
            adsLoaderHolder?.ensureReady(exoPlayer, currentAdConfig.vpaidEnabled)
        }
        val adsId = "live_${channel.id.ifBlank { safeUrl.hashCode().toString() }}_${adTagUri?.toString().orEmpty().hashCode()}_${resolved.isProxied}"
        val mediaItem = VideoAdSupport.buildMediaItem(
            streamUrl = resolved.playbackUrl,
            adsId = adsId,
            adTagUri = adTagUri,
            mimeTypeHint = resolved.mimeTypeHint,
        )
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        exoPlayer.volume = if (muted) 0f else 1f
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(exoPlayer, videoAdConfig.enabled) {
        val player = exoPlayer ?: return@LaunchedEffect
        val hasAds = player.currentMediaItem?.localConfiguration?.adsConfiguration != null
        if (!videoAdConfig.enabled && (player.isPlayingAd || hasAds)) {
            val resolved = activeResolvedSource
            if (resolved != null) {
                isPlayingAd = false
                player.stop()
                player.setMediaItem(
                    VideoAdSupport.buildMediaItem(
                        streamUrl = resolved.playbackUrl,
                        adsId = "",
                        adTagUri = null,
                        mimeTypeHint = resolved.mimeTypeHint,
                    )
                )
                player.repeatMode = Player.REPEAT_MODE_ONE
                player.prepare()
                player.playWhenReady = true
            } else if (!currentProxyConfig.isActive) {
                val safeUrl = UrlSecurity.normalizeHttpUrl(channel.streamUrl)
                if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                    isPlayingAd = false
                    player.stop()
                    player.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                    player.repeatMode = Player.REPEAT_MODE_ONE
                    player.prepare()
                    player.playWhenReady = true
                }
            } else {
                retryTick++
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, isBuffering, playbackError, interactionTick) {
        if (controlsVisible && isPlaying && !isBuffering && playbackError == null && !isPreview) {
            delay(CONTROLS_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner, playerView, adsLoaderHolder, proxyAuthState) {
        if (exoPlayer == null) {
            onDispose {}
        } else {
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    isPlayingAd = exoPlayer.isPlayingAd
                    isBuffering = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_READY) {
                        playbackError = null
                    }
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlayingAd = exoPlayer.isPlayingAd
                    isPlaying = playing
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    isPlayingAd = exoPlayer.isPlayingAd
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (exoPlayer.isPlayingAd) {
                        val resolved = activeResolvedSource
                        if (resolved != null) {
                            isPlayingAd = false
                            isBuffering = true
                            exoPlayer.stop()
                            exoPlayer.setMediaItem(
                                VideoAdSupport.buildMediaItem(
                                    streamUrl = resolved.playbackUrl,
                                    adsId = "",
                                    adTagUri = null,
                                    mimeTypeHint = resolved.mimeTypeHint,
                                )
                            )
                            exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                            return
                        } else if (!currentProxyConfig.isActive) {
                            val safeUrl = UrlSecurity.normalizeHttpUrl(currentChannel.streamUrl)
                            if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                                isPlayingAd = false
                                isBuffering = true
                                exoPlayer.stop()
                                exoPlayer.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                                return
                            }
                        }
                    }
                    isPlayingAd = false
                    isBuffering = false
                    isPlaying = false
                    playbackError = error.localizedMessage ?: "Stream playback failed."
                    controlsVisible = true
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        wasPlayingBeforePause = exoPlayer.playWhenReady
                        exoPlayer.pause()
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        if (wasPlayingBeforePause && playbackError == null) {
                            exoPlayer.play()
                        }
                    }
                    else -> Unit
                }
            }
            exoPlayer.addListener(listener)
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                exoPlayer.removeListener(listener)
                playerView?.player = null
                adsLoaderHolder?.detachPlayer()
                exoPlayer.release()
                adsLoaderHolder?.release()
                proxyAuthState?.clear()
            }
        }
    }

    val formattedNumber = String.format(Locale.US, "CH %02d", channelNumber)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black)
            .clickable(
                enabled = !isPlayingAd,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    controlsVisible = !controlsVisible
                    if (controlsVisible) interactionTick++
                },
            )
            .testTag("live_player_viewport"),
    ) {
        // Backdrop poster shown during preview or before first frame renders
        MediaPosterImage(
            url = channel.thumbnailUrl,
            mediaType = MediaType.LIVE_TV,
            contentDescription = channel.title,
            modifier = Modifier.fillMaxSize(),
        )

        if (exoPlayer != null && playerView != null) {
            AndroidView(
                factory = {
                    (playerView.parent as? ViewGroup)?.removeView(playerView)
                    playerView.apply { player = exoPlayer }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Persistent subtle top badges (AD during ad break, LIVE + CH number during stream)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isPlayingAd) {
                PillBadge(
                    text = stringResource(R.string.player_ad_badge),
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                )
            } else {
                LivePulseBadge()
                PillBadge(
                    text = formattedNumber,
                    containerColor = Color.Black.copy(alpha = 0.68f),
                    contentColor = Color.White,
                )
                if (channel.isSampleChannel()) {
                    PillBadge(
                        text = stringResource(R.string.live_badge_sample),
                        containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f),
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    )
                }
            }
        }

        // Buffering indicator
        if (isBuffering && playbackError == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(if (isPlayingAd) R.string.player_loading_ad else R.string.live_tuning_channel),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }

        // Playback error overlay
        if (playbackError != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.86f))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.player_error_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                if (currentProxyConfig.isActive && !playbackError.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = playbackError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            playbackError = null
                            isBuffering = true
                            retryTick++
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("live_retry_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_retry))
                    }
                    if (hasMultipleChannels) {
                        OutlinedButton(
                            onClick = onNextChannel,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                            modifier = Modifier.testTag("live_error_next_button"),
                        ) {
                            Text(stringResource(R.string.live_next_channel), color = Color.White)
                        }
                    } else if (!currentProxyConfig.isActive) {
                        OutlinedButton(
                            onClick = { UrlSecurity.openExternalUrl(context, channel.sourcePageUrl ?: channel.streamUrl) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_open_browser), color = Color.White)
                        }
                    }
                }
            }
        }

        // Animated broadcast controls overlay (hidden during ads so IMA UI stays clickable)
        AnimatedVisibility(
            visible = controlsVisible && playbackError == null && !isBuffering && !isPlayingAd,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.55f),
                                0.45f to Color.Black.copy(alpha = 0.18f),
                                1.0f to Color.Black.copy(alpha = 0.78f),
                            )
                        )
                    )
            ) {
                // Top-right mute toggle
                IconButton(
                    onClick = {
                        muted = !muted
                        interactionTick++
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .testTag("live_mute_toggle"),
                ) {
                    Icon(
                        imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.cd_toggle_mute),
                        tint = Color.White,
                    )
                }

                // Center zapping + play/pause controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    IconButton(
                        onClick = {
                            interactionTick++
                            onPreviousChannel()
                        },
                        enabled = hasMultipleChannels,
                        modifier = Modifier.testTag("live_prev_channel"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous_channel),
                                tint = if (hasMultipleChannels) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            exoPlayer?.let { player ->
                                if (player.isPlaying) player.pause() else player.play()
                            } ?: run { isPlaying = !isPlaying }
                        },
                        modifier = Modifier.testTag("live_play_pause"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            onNextChannel()
                        },
                        enabled = hasMultipleChannels,
                        modifier = Modifier.testTag("live_next_channel"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_channel),
                                tint = if (hasMultipleChannels) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                // Bottom bar: stream format + fullscreen button
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = UrlSecurity.platformCompatibilityLabel(channel.streamUrl),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onOpenFullscreen,
                        modifier = Modifier.testTag("live_fullscreen_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fullscreen,
                            contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LiveNowPlayingBar(
    channel: MediaItem,
    saved: Boolean,
    streamQuality: StreamQuality,
    onCycleQuality: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = channel.description?.takeIf { it.isNotBlank() }
                        ?: listOfNotNull(channel.category, channel.language)
                            .joinToString(" • ")
                            .ifBlank { stringResource(R.string.live_now_playing_fallback) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Compact quality cycle pill with 48dp accessible touch target
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    .clickable(onClick = onCycleQuality)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("live_quality_chip"),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Hd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = streamQuality.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            IconButton(
                onClick = onToggleWatchlist,
                modifier = Modifier.testTag("live_save_button"),
            ) {
                Icon(
                    imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = stringResource(R.string.cd_toggle_watchlist),
                    tint = if (saved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                onClick = onShare,
                modifier = Modifier.testTag("live_share_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.cd_share_item),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EqualizerIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(540, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq3",
    )
    Row(
        modifier = modifier.height(14.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((14f * fraction).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}
