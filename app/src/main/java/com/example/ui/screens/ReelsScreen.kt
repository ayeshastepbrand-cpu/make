package com.example.ui.screens

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.data.DramaEpisode
import com.example.data.DramaSeries
import com.example.data.PlaybackSpeed
import com.example.data.ReelFeedEntry
import com.example.data.SampleDramaSeries
import com.example.data.SleepTimerOption
import com.example.data.StreamProxyConfig
import com.example.data.StreamQuality
import com.example.data.VideoAdConfig
import com.example.player.DelegatingAdViewProvider
import com.example.player.ManagedImaAdsLoader
import com.example.player.ProxyAuthState
import com.example.player.ResolvedStreamSource
import com.example.player.StreamProxyClient
import com.example.player.VideoAdSupport
import com.example.ui.components.CoinBalancePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EpisodeGridTile
import com.example.ui.components.PillBadge
import com.example.ui.components.ReelsPlayerPage
import com.example.util.UrlSecurity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsScreen(
    allSeries: List<DramaSeries>,
    observeEpisodesFor: (String) -> Flow<List<DramaEpisode>>,
    unlockedEpisodeIds: Set<String>,
    likedEpisodeIds: Set<String>,
    savedIds: Set<String>,
    coins: Long,
    streamQuality: StreamQuality,
    playbackSpeed: PlaybackSpeed,
    autoPlayNext: Boolean,
    muted: Boolean,
    sleepTimer: SleepTimerOption,
    sleepTimerExpired: Boolean,
    onAcknowledgeSleepTimer: () -> Unit,
    onSelectSpeed: (PlaybackSpeed) -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleMute: () -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onToggleLike: (seriesId: String, episodeId: String) -> Unit,
    onToggleSaveSeries: (DramaSeries) -> Unit,
    onShareSeries: (DramaSeries, Int) -> Unit,
    onSaveProgress: (DramaSeries, DramaEpisode, Long, Long) -> Unit,
    onEpisodeWatched: () -> Unit,
    onRequestUnlockCoins: (DramaSeries, DramaEpisode) -> Unit,
    onRequestUnlockPromo: (DramaSeries, DramaEpisode) -> Unit,
    onOpenRewards: () -> Unit,
    onOpenSeriesDetail: (String) -> Unit,
    focusedSeriesId: String? = null,
    initialEpisodeNumber: Int = 1,
    initialPositionMs: Long = 0L,
    videoAdConfig: VideoAdConfig = VideoAdConfig(),
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onBack: (() -> Unit)? = null,
) {
    val isOverlay = focusedSeriesId != null && onBack != null
    if (isOverlay && onBack != null) {
        BackHandler(onBack = onBack)
    }

    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val currentAdConfig by rememberUpdatedState(videoAdConfig)
    val currentProxyConfig by rememberUpdatedState(streamProxyConfig)

    var selectedGenre by rememberSaveable { mutableStateOf("For You") }
    var cleanMode by rememberSaveable { mutableStateOf(false) }
    var showEpisodesSheet by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }

    // Focused series episode loading
    val focusedSeries = remember(focusedSeriesId, allSeries) {
        if (focusedSeriesId == null) null else allSeries.firstOrNull { it.id == focusedSeriesId }
    }
    val focusedEpisodesFlow = remember(focusedSeriesId) {
        if (focusedSeriesId != null) observeEpisodesFor(focusedSeriesId) else null
    }
    val focusedEpisodes by if (focusedEpisodesFlow != null) {
        focusedEpisodesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    } else {
        remember { mutableStateOf(emptyList()) }
    }

    // Build feed
    val feed: List<ReelFeedEntry> = remember(focusedSeries, focusedEpisodes, selectedGenre) {
        if (focusedSeries != null) {
            focusedEpisodes.map { ep ->
                ReelFeedEntry(series = focusedSeries, episode = ep, totalEpisodes = focusedEpisodes.size.coerceAtLeast(1))
            }
        } else {
            val base = SampleDramaSeries.defaultReelsFeed()
            if (selectedGenre == "For You") base
            else base.filter { it.series.genre.equals(selectedGenre, ignoreCase = true) }
        }
    }

    val adsLoaderHolder = remember(context, isPreview) {
        if (isPreview) null else ManagedImaAdsLoader(context)
    }
    val proxyAuthState = remember(context, isPreview) {
        if (isPreview) null else ProxyAuthState()
    }
    val adViewProvider = remember(context, isPreview) {
        if (isPreview) null else DelegatingAdViewProvider(FrameLayout(context))
    }
    var attachedAdEpisodeId by remember { mutableStateOf<String?>(null) }

    val isMeteredNetwork = com.example.media.rememberIsMeteredNetwork()

    // Single shared ExoPlayer across all pages
    val exoPlayer = remember(context, isPreview, adsLoaderHolder, adViewProvider, proxyAuthState) {
        if (isPreview || adsLoaderHolder == null || adViewProvider == null || proxyAuthState == null) null
        else {
            val mediaSourceFactory = StreamProxyClient.createMediaSourceFactory(
                context = context,
                proxyAuthState = proxyAuthState,
                adsLoaderProvider = { adsLoaderHolder.current() },
                adViewProvider = adViewProvider,
            )
            com.example.media.MediaPlaybackDefaults.createOptimizedExoPlayer(
                context = context,
                mediaSourceFactory = mediaSourceFactory,
            )
        }
    }

    var lifecycleResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner, exoPlayer, adsLoaderHolder, adViewProvider, proxyAuthState) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> lifecycleResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    lifecycleResumed = false
                    exoPlayer?.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            adViewProvider?.delegate = null
            adsLoaderHolder?.detachPlayer()
            exoPlayer?.release()
            adsLoaderHolder?.release()
            proxyAuthState?.clear()
        }
    }

    if (feed.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (focusedSeriesId != null) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            } else {
                EmptyStateCard(
                    icon = Icons.Filled.Movie,
                    title = "No reels in $selectedGenre",
                    body = "Switch back to For You to browse all vertical micro-dramas.",
                    actionLabel = "Show For You",
                    onActionClick = { selectedGenre = "For You" },
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        return
    }

    val startPage = remember(focusedSeriesId, initialEpisodeNumber, feed.size) {
        if (focusedSeriesId != null) {
            feed.indexOfFirst { it.episode.episodeNumber == initialEpisodeNumber }.coerceAtLeast(0)
        } else 0
    }
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { feed.size })
    var consumedInitialSeek by remember(focusedSeriesId, initialEpisodeNumber) { mutableStateOf(false) }

    val activeIndex = pagerState.currentPage.coerceIn(0, feed.lastIndex)
    val activeEntry = feed[activeIndex]
    val activeUnlocked = activeEntry.series.isEpisodeUnlocked(activeEntry.episode, unlockedEpisodeIds)

    var pausedByUser by remember(activeEntry.episode.id) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isPlayingAd by remember { mutableStateOf(false) }
    var isBuffering by remember(activeEntry.episode.id) { mutableStateOf(true) }
    var playbackError by remember(activeEntry.episode.id) { mutableStateOf<String?>(null) }
    var positionMs by remember(activeEntry.episode.id) { mutableLongStateOf(0L) }
    var durationMs by remember(activeEntry.episode.id) { mutableLongStateOf(0L) }
    var retryTick by remember { mutableIntStateOf(0) }
    var activeResolvedSource by remember(activeEntry.episode.id) { mutableStateOf<ResolvedStreamSource?>(null) }
    var autoNextSec by remember(activeEntry.episode.id) { mutableStateOf<Int?>(null) }
    var notifiedWatchForEp by remember(activeEntry.episode.id) { mutableStateOf(false) }

    // Pause if sleep timer expired
    LaunchedEffect(sleepTimerExpired) {
        if (sleepTimerExpired) {
            pausedByUser = true
            exoPlayer?.pause()
            onAcknowledgeSleepTimer()
        }
    }

    // Apply adaptive quality, viewport capping, metered-network data saving, speed, and mute.
    LaunchedEffect(exoPlayer, streamQuality, isMeteredNetwork) {
        exoPlayer ?: return@LaunchedEffect
        com.example.media.MediaPlaybackDefaults.applyQualityAndNetworkConstraints(
            context = context,
            exoPlayer = exoPlayer,
            streamQuality = streamQuality,
            isMeteredNetwork = isMeteredNetwork,
        )
    }
    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer?.playbackParameters = PlaybackParameters(playbackSpeed.multiplier)
    }
    LaunchedEffect(exoPlayer, muted) {
        exoPlayer?.volume = if (muted) 0f else 1f
    }

    // Player listener
    DisposableEffect(exoPlayer, activeEntry.episode.id, autoPlayNext, activeIndex, feed.size) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isPlayingAd = player.isPlayingAd
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY && !player.isPlayingAd) {
                    durationMs = player.duration.coerceAtLeast(0L)
                }
                if (state == Player.STATE_ENDED) {
                    isPlaying = false
                    if (autoPlayNext && activeIndex < feed.lastIndex) {
                        autoNextSec = 3
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlayingAd = player.isPlayingAd
                isPlaying = playing
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                isPlayingAd = player.isPlayingAd
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player.isPlayingAd) {
                    val resolved = activeResolvedSource
                    if (resolved != null) {
                        isPlayingAd = false
                        isBuffering = true
                        val resumePos = player.contentPosition.coerceAtLeast(0L)
                        player.stop()
                        player.setMediaItem(
                            VideoAdSupport.buildMediaItem(
                                streamUrl = resolved.playbackUrl,
                                adsId = "",
                                adTagUri = null,
                                mimeTypeHint = resolved.mimeTypeHint,
                            )
                        )
                        player.repeatMode = if (autoPlayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                        if (resumePos > 0L) player.seekTo(resumePos)
                        player.prepare()
                        player.playWhenReady = lifecycleResumed && !pausedByUser
                        return
                    } else if (!currentProxyConfig.isActive) {
                        val safeUrl = UrlSecurity.normalizeHttpUrl(activeEntry.episode.streamUrl)
                        if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                            isPlayingAd = false
                            isBuffering = true
                            val resumePos = player.contentPosition.coerceAtLeast(0L)
                            player.stop()
                            player.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                            player.repeatMode = if (autoPlayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                            if (resumePos > 0L) player.seekTo(resumePos)
                            player.prepare()
                            player.playWhenReady = lifecycleResumed && !pausedByUser
                            return
                        }
                    }
                }
                isPlayingAd = false
                isBuffering = false
                isPlaying = false
                playbackError = "Unable to stream this episode right now. Tap Retry to try again."
            }
        }
        player.addListener(listener)
        onDispose {
            val pos = player.contentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            if (activeUnlocked && !player.isPlayingAd && pos > 2_000L) {
                onSaveProgress(activeEntry.series, activeEntry.episode, pos, dur)
            }
            player.removeListener(listener)
        }
    }

    // Load active episode URL (waits for active PlayerView only when an ad tag is configured)
    val needsAdViewForLoad = videoAdConfig.enabled && videoAdConfig.hasAnyAdTag
    val adViewReadyForActive = attachedAdEpisodeId == activeEntry.episode.id
    LaunchedEffect(
        exoPlayer,
        activeEntry.episode.id,
        activeUnlocked,
        retryTick,
        if (needsAdViewForLoad) adViewReadyForActive else true,
        streamProxyConfig.enabled,
        streamProxyConfig.proxyBaseUrl,
    ) {
        val player = exoPlayer ?: return@LaunchedEffect
        playbackError = null
        autoNextSec = null
        isPlayingAd = false
        if (!activeUnlocked) {
            activeResolvedSource = null
            proxyAuthState?.clear()
            player.pause()
            player.clearMediaItems()
            isPlaying = false
            isBuffering = false
            return@LaunchedEffect
        }
        val safeUrl = UrlSecurity.normalizeHttpUrl(activeEntry.episode.streamUrl)
        if (!UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
            activeResolvedSource = null
            proxyAuthState?.clear()
            player.stop()
            player.clearMediaItems()
            isBuffering = false
            playbackError = "Invalid episode stream link."
            return@LaunchedEffect
        }
        val adTagUri = VideoAdSupport.buildAdTagUri(currentAdConfig, isLive = false)
        if (adTagUri != null && !adViewReadyForActive) {
            return@LaunchedEffect
        }
        isBuffering = true
        activeResolvedSource = null
        player.stop()
        val resolved = StreamProxyClient.resolvePlaybackSource(safeUrl, currentProxyConfig).getOrElse { err ->
            proxyAuthState?.clear()
            player.clearMediaItems()
            isBuffering = false
            isPlaying = false
            playbackError = err.message ?: context.getString(R.string.player_proxy_error)
            return@LaunchedEffect
        }
        proxyAuthState?.update(resolved)
        activeResolvedSource = resolved
        if (adTagUri != null) {
            adsLoaderHolder?.ensureReady(player, currentAdConfig.vpaidEnabled)
        }
        val adsId = "reel_${activeEntry.episode.id}_${adTagUri?.toString().orEmpty().hashCode()}_${resolved.isProxied}"
        val mediaItem = VideoAdSupport.buildMediaItem(
            streamUrl = resolved.playbackUrl,
            adsId = adsId,
            adTagUri = adTagUri,
            mimeTypeHint = resolved.mimeTypeHint,
        )
        player.setMediaItem(mediaItem)
        player.repeatMode = if (autoPlayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
        player.volume = if (muted) 0f else 1f
        player.playbackParameters = PlaybackParameters(playbackSpeed.multiplier)
        if (!consumedInitialSeek && initialPositionMs > 0L && activeIndex == startPage) {
            player.seekTo(initialPositionMs)
            consumedInitialSeek = true
        }
        player.prepare()
        player.playWhenReady = lifecycleResumed && !pausedByUser
    }

    LaunchedEffect(exoPlayer, videoAdConfig.enabled) {
        val player = exoPlayer ?: return@LaunchedEffect
        val hasAds = player.currentMediaItem?.localConfiguration?.adsConfiguration != null
        if (!videoAdConfig.enabled && (player.isPlayingAd || hasAds)) {
            val resolved = activeResolvedSource
            if (resolved != null) {
                val resumePos = player.contentPosition.coerceAtLeast(0L)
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
                player.repeatMode = if (autoPlayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                if (resumePos > 0L) player.seekTo(resumePos)
                player.prepare()
                player.playWhenReady = lifecycleResumed && !pausedByUser
            } else if (!currentProxyConfig.isActive) {
                val safeUrl = UrlSecurity.normalizeHttpUrl(activeEntry.episode.streamUrl)
                if (UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl)) {
                    val resumePos = player.contentPosition.coerceAtLeast(0L)
                    isPlayingAd = false
                    player.stop()
                    player.setMediaItem(VideoAdSupport.buildMediaItem(safeUrl, adsId = "", adTagUri = null))
                    player.repeatMode = if (autoPlayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                    if (resumePos > 0L) player.seekTo(resumePos)
                    player.prepare()
                    player.playWhenReady = lifecycleResumed && !pausedByUser
                }
            } else {
                retryTick++
            }
        }
    }

    LaunchedEffect(exoPlayer, pausedByUser, lifecycleResumed, activeUnlocked) {
        val player = exoPlayer ?: return@LaunchedEffect
        if (activeUnlocked) {
            player.playWhenReady = lifecycleResumed && !pausedByUser
        }
    }

    // Progress ticker + periodic cloud save (paused while playing an ad)
    LaunchedEffect(exoPlayer, activeEntry.episode.id, activeUnlocked) {
        val player = exoPlayer ?: return@LaunchedEffect
        var ticks = 0
        while (activeUnlocked) {
            delay(500L)
            if (player.isPlayingAd) continue
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            positionMs = pos
            if (dur > 0L) durationMs = dur
            if (!notifiedWatchForEp && pos >= 3_000L) {
                notifiedWatchForEp = true
                onEpisodeWatched()
            }
            ticks++
            if (ticks % 10 == 0 && pos >= 2_000L && player.isPlaying) {
                onSaveProgress(activeEntry.series, activeEntry.episode, pos, dur)
            }
        }
    }

    // Auto-next countdown
    LaunchedEffect(autoNextSec) {
        val sec = autoNextSec ?: return@LaunchedEffect
        if (sec <= 0) {
            autoNextSec = null
            if (activeIndex < feed.lastIndex) {
                pagerState.animateScrollToPage(activeIndex + 1)
            }
        } else {
            delay(1_000L)
            autoNextSec = sec - 1
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .testTag("reels_vertical_pager"),
        ) { page ->
            val entry = feed[page]
            val isActive = page == activeIndex
            val unlocked = entry.series.isEpisodeUnlocked(entry.episode, unlockedEpisodeIds)
            val liked = entry.episode.id in likedEpisodeIds
            val saved = entry.series.id in savedIds

            ReelsPlayerPage(
                entry = entry,
                isActive = isActive,
                locked = !unlocked,
                exoPlayer = if (isActive && unlocked) exoPlayer else null,
                isPlaying = if (isActive) isPlaying else false,
                isBuffering = if (isActive) isBuffering else false,
                playbackError = if (isActive) playbackError else null,
                positionMs = if (isActive) positionMs else 0L,
                durationMs = if (isActive) durationMs else 0L,
                liked = liked,
                saved = saved,
                muted = muted,
                speedLabel = playbackSpeed.label,
                cleanMode = cleanMode,
                autoNextCountdownSec = if (isActive) autoNextSec else null,
                extraBottomInset = isOverlay,
                onTogglePlayPause = { pausedByUser = !pausedByUser },
                onDoubleTapLike = {
                    if (!liked) onToggleLike(entry.series.id, entry.episode.id)
                },
                onSeekTo = { ms -> exoPlayer?.seekTo(ms) },
                onRetry = { retryTick++ },
                onToggleLike = { onToggleLike(entry.series.id, entry.episode.id) },
                onOpenEpisodes = { showEpisodesSheet = true },
                onToggleSave = { onToggleSaveSeries(entry.series) },
                onShare = { onShareSeries(entry.series, entry.episode.episodeNumber) },
                onToggleMute = onToggleMute,
                onOpenControls = { showControlsSheet = true },
                onExitCleanMode = { cleanMode = false },
                onOpenSeriesDetail = { onOpenSeriesDetail(entry.series.id) },
                onUnlockWithCoins = { onRequestUnlockCoins(entry.series, entry.episode) },
                onUnlockWithPromo = { onRequestUnlockPromo(entry.series, entry.episode) },
                onOpenRewards = onOpenRewards,
                onSkipNextNow = {
                    autoNextSec = null
                    scope.launch {
                        if (activeIndex < feed.lastIndex) pagerState.animateScrollToPage(activeIndex + 1)
                    }
                },
                onCancelAutoNext = { autoNextSec = null },
                isPlayingAd = if (isActive) isPlayingAd else false,
                onAdViewReady = { view ->
                    if (isActive && adViewProvider != null) {
                        adViewProvider.delegate = view
                        if (attachedAdEpisodeId != entry.episode.id) attachedAdEpisodeId = entry.episode.id
                    }
                },
                onAdViewReleased = { view ->
                    if (adViewProvider != null && adViewProvider.delegate === view) {
                        adViewProvider.delegate = null
                        if (attachedAdEpisodeId == entry.episode.id) attachedAdEpisodeId = null
                    }
                },
            )
        }

        // Top overlay bar (compact during ads so IMA Skip/Learn More stay unobstructed)
        if (isPlayingAd) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isOverlay && onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("reels_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = Color.White,
                        )
                    }
                }
                PillBadge(
                    text = stringResource(R.string.player_ad_badge),
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                )
            }
        } else if (!cleanMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isOverlay && onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("reels_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = Color.White,
                        )
                    }
                    Text(
                        text = focusedSeries?.title ?: activeEntry.series.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val tabs = listOf("For You", "Romance", "Thriller", "Fantasy", "Sci-Fi", "Action", "Mystery")
                        tabs.forEach { genre ->
                            val selected = selectedGenre == genre
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedGenre = genre
                                    scope.launch { pagerState.scrollToPage(0) }
                                },
                                label = { Text(genre, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color.Black.copy(alpha = 0.42f),
                                    labelColor = Color.White.copy(alpha = 0.85f),
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                border = null,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                CoinBalancePill(coins = coins, onClick = onOpenRewards)
            }
        }
    }

    // Episode selector bottom sheet
    if (showEpisodesSheet) {
        val currentSeries = activeEntry.series
        val seriesEpisodesFlow = remember(currentSeries.id) { observeEpisodesFor(currentSeries.id) }
        val seriesEpisodes by seriesEpisodesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        ModalBottomSheet(
            onDismissRequest = { showEpisodesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "${currentSeries.title} • ${stringResource(R.string.section_episodes)}",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "First ${currentSeries.freeEpisodeCount} episodes free • ${currentSeries.episodeCost} coins each after",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    items(seriesEpisodes, key = { it.id }) { ep ->
                        val isFree = ep.episodeNumber <= currentSeries.freeEpisodeCount || currentSeries.episodeCost <= 0L
                        val unlocked = currentSeries.isEpisodeUnlocked(ep, unlockedEpisodeIds)
                        EpisodeGridTile(
                            episode = ep,
                            unlocked = unlocked,
                            isFree = isFree,
                            isCurrent = ep.id == activeEntry.episode.id,
                            cost = currentSeries.episodeCost,
                            onClick = {
                                showEpisodesSheet = false
                                val targetPage = feed.indexOfFirst {
                                    it.series.id == currentSeries.id && it.episode.episodeNumber == ep.episodeNumber
                                }
                                if (targetPage >= 0) {
                                    scope.launch { pagerState.scrollToPage(targetPage) }
                                } else {
                                    onOpenSeriesDetail(currentSeries.id)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // Playback controls bottom sheet (Speed, Auto-Next, Sleep Timer, Clean Mode)
    if (showControlsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showControlsSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.reels_controls), style = MaterialTheme.typography.titleLarge)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reels_speed), style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlaybackSpeed.entries.forEach { spd ->
                            FilterChip(
                                selected = playbackSpeed == spd,
                                onClick = { onSelectSpeed(spd) },
                                label = { Text(spd.label) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reels_sleep_timer), style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SleepTimerOption.entries.forEach { opt ->
                            FilterChip(
                                selected = sleepTimer == opt,
                                onClick = { onSelectSleepTimer(opt) },
                                label = { Text(opt.label) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.reels_auto_next), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(checked = autoPlayNext, onCheckedChange = { onToggleAutoNext() })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.reels_clean_mode), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = cleanMode,
                        onCheckedChange = {
                            cleanMode = it
                            if (it) showControlsSheet = false
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
