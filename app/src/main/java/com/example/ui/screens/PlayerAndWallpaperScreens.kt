package com.example.ui.screens

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import com.example.player.ManagedImaAdsLoader
import com.example.player.ProxyAuthState
import com.example.player.ResolvedStreamSource
import com.example.player.StreamProxyClient
import com.example.player.VideoAdSupport
import com.example.ui.components.LivePulseBadge
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.PillBadge
import com.example.util.UrlSecurity
import com.example.util.findActivity

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    item: MediaItem,
    relatedItems: List<MediaItem>,
    saved: Boolean,
    streamQuality: StreamQuality,
    videoAdConfig: VideoAdConfig = VideoAdConfig(),
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onSelectQuality: (StreamQuality) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onShare: (MediaItem) -> Unit,
    onSelectRelated: (MediaItem) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val currentAdConfig by rememberUpdatedState(videoAdConfig)
    val currentProxyConfig by rememberUpdatedState(streamProxyConfig)
    val currentItem by rememberUpdatedState(item)

    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isPlayingAd by remember { mutableStateOf(false) }
    var playbackError by remember(item.streamUrl) { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    var activeResolvedSource by remember(item.streamUrl) { mutableStateOf<ResolvedStreamSource?>(null) }

    BackHandler {
        if (isFullscreen) isFullscreen = false else onBack()
    }

    // Manage fullscreen orientation and system bars cleanly
    DisposableEffect(isFullscreen, activity) {
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val adsLoaderHolder = remember(context) { ManagedImaAdsLoader(context) }
    val proxyAuthState = remember(context) { ProxyAuthState() }
    val playerView = remember(context) {
        PlayerView(context).apply {
            useController = true
            setControllerHideDuringAds(true)
            keepScreenOn = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    val isMeteredNetwork = com.example.media.rememberIsMeteredNetwork()

    val exoPlayer = remember(context, playerView, adsLoaderHolder, proxyAuthState) {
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

    // Apply adaptive quality, viewport capping, and metered-network data-saving constraints.
    LaunchedEffect(exoPlayer, streamQuality, isMeteredNetwork) {
        com.example.media.MediaPlaybackDefaults.applyQualityAndNetworkConstraints(
            context = context,
            exoPlayer = exoPlayer,
            streamQuality = streamQuality,
            isMeteredNetwork = isMeteredNetwork,
        )
    }

    LaunchedEffect(exoPlayer, item.streamUrl, retryTick, streamProxyConfig.enabled, streamProxyConfig.proxyBaseUrl) {
        playbackError = null
        isBuffering = true
        isPlayingAd = false
        activeResolvedSource = null
        val safeUrl = UrlSecurity.normalizeHttpUrl(item.streamUrl)
        if (!UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
            proxyAuthState.clear()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isBuffering = false
            playbackError = "This link is not a valid public HTTP/HTTPS stream."
            return@LaunchedEffect
        }
        exoPlayer.stop()
        val resolved = StreamProxyClient.resolvePlaybackSource(safeUrl, currentProxyConfig).getOrElse { err ->
            proxyAuthState.clear()
            exoPlayer.clearMediaItems()
            isBuffering = false
            playbackError = err.message ?: context.getString(R.string.player_proxy_error)
            return@LaunchedEffect
        }
        proxyAuthState.update(resolved)
        activeResolvedSource = resolved
        val isLive = item.parsedType == MediaType.LIVE_TV
        val adTagUri = VideoAdSupport.buildAdTagUri(currentAdConfig, isLive = isLive)
        if (adTagUri != null) {
            adsLoaderHolder.ensureReady(exoPlayer, currentAdConfig.vpaidEnabled)
        }
        val adsId = "${item.id.ifBlank { safeUrl.hashCode().toString() }}_${adTagUri?.toString().orEmpty().hashCode()}_${resolved.isProxied}"
        val mediaItem = VideoAdSupport.buildMediaItem(
            streamUrl = resolved.playbackUrl,
            adsId = adsId,
            adTagUri = adTagUri,
            mimeTypeHint = resolved.mimeTypeHint,
        )
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Immediately skip active/scheduled ads if admin switches Enable Ads to No
    LaunchedEffect(exoPlayer, videoAdConfig.enabled) {
        val hasAds = exoPlayer.currentMediaItem?.localConfiguration?.adsConfiguration != null
        if (!videoAdConfig.enabled && (exoPlayer.isPlayingAd || hasAds)) {
            val resolved = activeResolvedSource
            if (resolved != null) {
                val resumePos = exoPlayer.contentPosition.coerceAtLeast(0L)
                isPlayingAd = false
                exoPlayer.stop()
                exoPlayer.setMediaItem(
                    VideoAdSupport.buildMediaItem(
                        streamUrl = resolved.playbackUrl,
                        adsId = "",
                        adTagUri = null,
                        mimeTypeHint = resolved.mimeTypeHint,
                    )
                )
                if (item.parsedType != MediaType.LIVE_TV && resumePos > 0L) {
                    exoPlayer.seekTo(resumePos)
                }
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            } else if (!currentProxyConfig.isActive) {
                val safeUrl = UrlSecurity.normalizeHttpUrl(item.streamUrl)
                if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                    val resumePos = exoPlayer.contentPosition.coerceAtLeast(0L)
                    isPlayingAd = false
                    exoPlayer.stop()
                    exoPlayer.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                    if (item.parsedType != MediaType.LIVE_TV && resumePos > 0L) {
                        exoPlayer.seekTo(resumePos)
                    }
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }
            } else {
                retryTick++
            }
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner, playerView, adsLoaderHolder, proxyAuthState) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isPlayingAd = exoPlayer.isPlayingAd
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) playbackError = null
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingAd = exoPlayer.isPlayingAd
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
                        val resumePos = exoPlayer.contentPosition.coerceAtLeast(0L)
                        exoPlayer.stop()
                        exoPlayer.setMediaItem(
                            VideoAdSupport.buildMediaItem(
                                streamUrl = resolved.playbackUrl,
                                adsId = "",
                                adTagUri = null,
                                mimeTypeHint = resolved.mimeTypeHint,
                            )
                        )
                        if (currentItem.parsedType != MediaType.LIVE_TV && resumePos > 0L) {
                            exoPlayer.seekTo(resumePos)
                        }
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                        return
                    } else if (!currentProxyConfig.isActive) {
                        val safeUrl = UrlSecurity.normalizeHttpUrl(currentItem.streamUrl)
                        if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                            isPlayingAd = false
                            isBuffering = true
                            val resumePos = exoPlayer.contentPosition.coerceAtLeast(0L)
                            exoPlayer.stop()
                            exoPlayer.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                            if (currentItem.parsedType != MediaType.LIVE_TV && resumePos > 0L) {
                                exoPlayer.seekTo(resumePos)
                            }
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                            return
                        }
                    }
                }
                isPlayingAd = false
                isBuffering = false
                playbackError = error.localizedMessage ?: "Stream playback failed."
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.removeListener(listener)
            playerView.player = null
            adsLoaderHolder.detachPlayer()
            exoPlayer.release()
            adsLoaderHolder.release()
            proxyAuthState.clear()
        }
    }

    val playerBoxModifier = if (isFullscreen) {
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    } else {
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .aspectRatio(16f / 9f)
            .background(Color.Black)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(modifier = playerBoxModifier) {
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

            if (isBuffering && playbackError == null) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (playbackError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.86f))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (currentProxyConfig.isActive) {
                            playbackError.orEmpty()
                        } else {
                            stringResource(R.string.player_error_hint)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                playbackError = null
                                isBuffering = true
                                retryTick++
                            },
                            modifier = Modifier.testTag("player_retry_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_retry))
                        }
                        if (!currentProxyConfig.isActive) {
                            OutlinedButton(
                                onClick = {
                                    UrlSecurity.openExternalUrl(context, item.sourcePageUrl ?: item.streamUrl)
                                },
                                modifier = Modifier.testTag("player_open_browser_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_open_browser), color = Color.White)
                            }
                        }
                    }
                }
            }

            // Floating Back + Fullscreen controls (compact during ads so IMA Skip/Learn More stay unobstructed)
            if (isPlayingAd) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = { if (isFullscreen) isFullscreen = false else onBack() },
                        modifier = Modifier.testTag("player_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = Color.White,
                        )
                    }
                    PillBadge(
                        text = stringResource(R.string.player_ad_badge),
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.testTag("player_ad_badge"),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { if (isFullscreen) isFullscreen = false else onBack() },
                        modifier = Modifier.testTag("player_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = Color.White,
                        )
                    }
                    if (isFullscreen) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(
                        onClick = { isFullscreen = !isFullscreen },
                        modifier = Modifier.testTag("player_fullscreen_button"),
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        if (!isFullscreen) {
            val listState = rememberLazyListState()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                item(key = "meta") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (item.parsedType == MediaType.LIVE_TV) LivePulseBadge()
                            PillBadge(
                                text = item.category.uppercase(),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!item.qualityLabel.isNullOrBlank()) {
                                PillBadge(
                                    text = item.qualityLabel.uppercase(),
                                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
                                    contentColor = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }

                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                                Text(
                                    text = stringResource(R.string.player_direct_stream_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                            Text(
                                text = UrlSecurity.platformCompatibilityLabel(item.streamUrl),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (!item.description.isNullOrBlank()) {
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onShare(item) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("player_share_button"),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_share))
                            }
                            OutlinedButton(
                                onClick = { onToggleWatchlist(item) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("player_watchlist_button"),
                            ) {
                                Icon(
                                    imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = null,
                                    tint = if (saved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(if (saved) R.string.action_saved else R.string.action_save))
                            }
                        }

                        if (!currentProxyConfig.isActive) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { UrlSecurity.openExternalUrl(context, item.sourcePageUrl ?: item.streamUrl) },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Browser")
                                }
                            }
                        }

                        // Quality selector chips
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StreamQuality.entries.forEach { q ->
                                FilterChip(
                                    selected = streamQuality == q,
                                    onClick = { onSelectQuality(q) },
                                    label = { Text(q.label) },
                                )
                            }
                        }
                    }
                }

                if (relatedItems.isNotEmpty()) {
                    item(key = "related_header") {
                        Text(
                            text = if (item.parsedType == MediaType.LIVE_TV) "More Live Channels" else "More to Watch",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    items(relatedItems.take(8), key = { it.id }) { related ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelectRelated(related) },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                MediaPosterImage(
                                    url = related.thumbnailUrl,
                                    mediaType = related.parsedType,
                                    contentDescription = related.title,
                                    modifier = Modifier
                                        .size(width = 104.dp, height = 62.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(related.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(related.category, related.qualityLabel, related.durationLabel).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                }

                com.example.ui.components.ScreenVerticalScrollbar(
                    listState = listState,
                    topPadding = 16.dp,
                    bottomPadding = 88.dp,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .navigationBarsPadding(),
                )
            }
        }
    }
}
