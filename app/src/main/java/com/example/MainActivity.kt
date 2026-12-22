package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.RecommendedKind
import com.example.ai.configureAppCheck
import com.example.auth.OAuthProfileHint
import com.example.auth.PasswordAuthClient
import com.example.auth.PasswordSession
import com.example.auth.authStateFlow
import com.example.auth.performSignOut
import com.example.auth.resolvedEmail
import com.example.auth.resolvedExplicitDisplayName
import com.example.auth.resolvedPhotoUrl
import com.example.ui.screens.PasswordAccountShell
import kotlinx.coroutines.launch
import com.example.data.DramaEpisode
import com.example.data.DramaRepository
import com.example.data.DramaSeries
import com.example.data.LinkMetadataFetcher
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.RewardTaskType
import com.example.data.SampleDramaSeries
import com.example.data.SampleLiveChannels
import com.example.data.UiState
import com.example.data.VibeRepository
import com.example.ui.components.AdminAccessGateDialog
import com.example.ui.components.AdvertiseBottomSheet
import com.example.ui.components.RewardsBottomSheet
import com.example.ui.components.ShareBottomSheet
import com.example.ui.components.ShareRequest
import com.example.ui.components.SponsoredRewardDialog
import com.example.ui.components.UnlockEpisodeSheet
import com.example.ui.components.WelcomeShareDialog
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BrowseHubScreen
import com.example.ui.screens.BrowseSegment
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LiveTvScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ReelsScreen
import com.example.ui.screens.SeriesDetailScreen
import com.example.ui.theme.VibeTVTheme
import com.example.util.AppDeepLink
import com.example.util.UrlSecurity
import com.example.util.parseAppDeepLink
import com.example.util.rememberIsTvDevice
import com.example.util.tvFocusOutline
import com.example.viewmodel.VibeViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private var pendingDeepLink by mutableStateOf<AppDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Must run before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        if (savedInstanceState == null) {
            pendingDeepLink = parseAppDeepLink(intent?.data)
        }
        setContent {
            VibeTVTheme {
                AppRoot(
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = { pendingDeepLink = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseAppDeepLink(intent.data)?.let { link ->
            pendingDeepLink = link
        }
    }
}

private enum class MainTab(
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    REELS(R.string.nav_reels, Icons.Filled.PlayCircle, Icons.Outlined.PlayCircle),
    LIVE(R.string.nav_live_tv, Icons.Filled.LiveTv, Icons.Outlined.LiveTv),
    BROWSE(R.string.nav_browse, Icons.Filled.Explore, Icons.Outlined.Explore),
    LIBRARY(R.string.nav_library, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
}

private sealed interface AppOverlay {
    data class Player(val item: MediaItem) : AppOverlay
    data class SeriesDetail(val seriesId: String) : AppOverlay
    data class Reels(val seriesId: String, val episodeNumber: Int = 1, val startPositionMs: Long = 0L) : AppOverlay
    data class Admin(val initialTab: Int = 0) : AppOverlay
}

private data class PendingUnlock(
    val series: DramaSeries,
    val episode: DramaEpisode,
    val lockedEpisodes: List<DramaEpisode>,
)

private sealed interface PendingPromo {
    data object DailyTaskCoins : PendingPromo
    data class UnlockEpisode(val episode: DramaEpisode) : PendingPromo
}

@Composable
private fun AppRoot(
    pendingDeepLink: AppDeepLink?,
    onConsumeDeepLink: () -> Unit,
) {
    val auth = Firebase.auth
    val scope = rememberCoroutineScope()
    val passwordAuthClient = remember { PasswordAuthClient() }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var pendingOAuthHint by remember { mutableStateOf<OAuthProfileHint?>(null) }
    var passwordSession by remember { mutableStateOf<PasswordSession?>(null) }
    var isGuestMode by rememberSaveable { mutableStateOf(false) }
    val user = currentUser

    if (user != null && user.uid.isNotBlank()) {
        // Clear any temporary custom session when a Firebase Google Sign-In session is active.
        val activeHint = remember(user.uid, pendingOAuthHint) {
            pendingOAuthHint?.takeIf { it.matchesEmail(user.resolvedEmail()) }
        }
        key(user.uid) {
            VibeMainShell(
                currentUserId = user.uid,
                userEmail = user.resolvedEmail() ?: activeHint?.email,
                userDisplayName = user.resolvedExplicitDisplayName() ?: activeHint?.displayName,
                userPhotoUrl = user.resolvedPhotoUrl() ?: activeHint?.photoUrl,
                userEmailVerified = user.isEmailVerified,
                signInHint = activeHint,
                pendingDeepLink = pendingDeepLink,
                onConsumeDeepLink = onConsumeDeepLink,
            )
        }
    } else if (passwordSession != null) {
        val activeSession = passwordSession!!
        PasswordAccountShell(
            session = activeSession,
            onSignOut = {
                val tokenToRevoke = activeSession.token
                val isOtpAdmin = activeSession.authMethod == "email_otp"
                val isUserOtp = activeSession.authMethod == "user_email_otp"
                passwordSession = null
                scope.launch {
                    passwordAuthClient.logout(
                        tokenToRevoke,
                        isOtpAdminSession = isOtpAdmin,
                        isUserOtpSession = isUserOtp,
                    )
                }
            },
            onSwitchToGoogle = {
                val tokenToRevoke = activeSession.token
                val isOtpAdmin = activeSession.authMethod == "email_otp"
                val isUserOtp = activeSession.authMethod == "user_email_otp"
                passwordSession = null
                scope.launch {
                    passwordAuthClient.logout(
                        tokenToRevoke,
                        isOtpAdminSession = isOtpAdmin,
                        isUserOtpSession = isUserOtp,
                    )
                }
            },
        )
    } else if (isGuestMode) {
        val guestSession = remember {
            PasswordSession(
                uid = "guest_viewer",
                displayName = "Viewer",
                email = "Guest Mode",
                token = "",
                expiresInSec = 0,
                role = "guest",
                authMethod = "guest",
            )
        }
        PasswordAccountShell(
            session = guestSession,
            onSignOut = { isGuestMode = false },
            onSwitchToGoogle = { isGuestMode = false },
        )
    } else {
        AuthScreen(
            passwordAuthClient = passwordAuthClient,
            onProfileHintReady = { pendingOAuthHint = it },
            onClearProfileHint = { pendingOAuthHint = null },
            onPasswordAuthSuccess = { session ->
                isGuestMode = false
                passwordSession = session
            },
            onContinueAsGuest = { isGuestMode = true },
            onAuthSuccess = { isGuestMode = false },
        )
    }
}

@Composable
private fun VibeMainShell(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
    userPhotoUrl: String?,
    userEmailVerified: Boolean,
    signInHint: OAuthProfileHint?,
    pendingDeepLink: AppDeepLink?,
    onConsumeDeepLink: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Lazily created only on sign-out so frame-1 Home startup skips Play Services binder setup.
    var credentialManagerRef by remember(context) { mutableStateOf<CredentialManager?>(null) }
    fun getCredentialManager(): CredentialManager =
        credentialManagerRef ?: CredentialManager.create(context).also { credentialManagerRef = it }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: VibeViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VibeViewModel(
                    repository = VibeRepository(db),
                    dramaRepository = DramaRepository(db),
                    linkFetcher = LinkMetadataFetcher(),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName,
                    userEmailVerified = userEmailVerified,
                    userPhotoUrl = userPhotoUrl,
                    signInHint = signInHint,
                )
            }
        },
    )

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val profileSyncError by viewModel.profileSyncError.collectAsStateWithLifecycle()
    val aiRecommendationsState by viewModel.aiRecommendations.collectAsStateWithLifecycle()
    val adminAccess by viewModel.adminAccess.collectAsStateWithLifecycle()
    val publishedMediaState by viewModel.publishedMedia.collectAsStateWithLifecycle()
    val publishedSeries by viewModel.publishedSeries.collectAsStateWithLifecycle()
    val activeBanners by viewModel.activeAdBanners.collectAsStateWithLifecycle()
    val videoAdConfig by viewModel.videoAdConfig.collectAsStateWithLifecycle()
    val streamProxyConfig by viewModel.streamProxyConfig.collectAsStateWithLifecycle()
    val visibleBanners = remember(videoAdConfig.enabled, activeBanners) {
        if (videoAdConfig.enabled) activeBanners else emptyList()
    }
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val streamQuality by viewModel.streamQuality.collectAsStateWithLifecycle()
    val showWelcomeShare by viewModel.showWelcomeShareDialog.collectAsStateWithLifecycle()
    val fetchingLink by viewModel.fetchingLink.collectAsStateWithLifecycle()
    val extractedLink by viewModel.extractedLink.collectAsStateWithLifecycle()
    val busyAction by viewModel.busyAction.collectAsStateWithLifecycle()

    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val unlockedEpisodeIds by viewModel.unlockedEpisodeIds.collectAsStateWithLifecycle()
    val likedEpisodeIds by viewModel.likedEpisodeIds.collectAsStateWithLifecycle()
    val watchProgress by viewModel.watchProgress.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val autoPlayNext by viewModel.autoPlayNext.collectAsStateWithLifecycle()
    val reelsMuted by viewModel.reelsMuted.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val sleepTimerExpired by viewModel.sleepTimerExpired.collectAsStateWithLifecycle()

    val adminMediaState by viewModel.adminMedia.collectAsStateWithLifecycle()
    val adminBannersState by viewModel.adminAdBanners.collectAsStateWithLifecycle()
    val adminInquiriesState by viewModel.adminInquiries.collectAsStateWithLifecycle()
    val adminSeries by viewModel.adminSeries.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var browseSegment by rememberSaveable { mutableStateOf(BrowseSegment.SHOWS) }
    var homeScrollToTopTrigger by remember { mutableStateOf(0) }
    val overlayStack = remember { mutableStateListOf<AppOverlay>() }
    var showAdvertiseSheet by rememberSaveable { mutableStateOf(false) }
    var showRewardsSheet by rememberSaveable { mutableStateOf(false) }
    var showAdminGateDialog by rememberSaveable { mutableStateOf(false) }
    var pendingUnlock by remember { mutableStateOf<PendingUnlock?>(null) }
    var pendingPromo by remember { mutableStateOf<PendingPromo?>(null) }
    var pendingShare by remember { mutableStateOf<ShareRequest?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(adminAccess.granted) {
        if (!adminAccess.granted) {
            overlayStack.removeAll { it is AppOverlay.Admin }
        }
    }

    val savedIds = remember(watchlist) {
        watchlist.flatMap { listOf(it.id, it.mediaId) }.filter { it.isNotBlank() }.toSet()
    }
    val publishedItems = remember(publishedMediaState) {
        (publishedMediaState as? UiState.Success)?.data.orEmpty().filter { it.isSupportedMediaType }
    }
    val allSeries = remember(publishedSeries) {
        SampleDramaSeries.mergeWithPublished(publishedSeries, includeSamples = true)
    }

    fun shareApp() {
        val payload = viewModel.buildAppSharePayload()
        pendingShare = ShareRequest(
            title = context.getString(R.string.welcome_share_title),
            subject = appConfig.channelName,
            text = payload,
            copyText = payload.substringAfterLast('\n', payload),
        )
    }

    fun shareItem(item: MediaItem) {
        val payload = viewModel.buildItemSharePayload(item)
        pendingShare = ShareRequest(
            title = "Share ${item.title}",
            subject = item.title,
            text = payload,
            copyText = payload.substringAfterLast(' ', payload),
        )
    }

    fun shareSeries(series: DramaSeries, episodeNumber: Int? = null) {
        val payload = viewModel.buildSeriesSharePayload(series, episodeNumber)
        pendingShare = ShareRequest(
            title = "Share ${series.title}",
            subject = series.title,
            text = payload,
            copyText = payload.substringAfterLast(' ', payload),
        )
    }

    fun openPlayer(item: MediaItem) {
        viewModel.recordWatched(item)
        overlayStack.removeAll { it is AppOverlay.Player }
        overlayStack.add(AppOverlay.Player(item))
    }

    fun openSeriesDetail(seriesId: String) {
        overlayStack.add(AppOverlay.SeriesDetail(seriesId))
    }

    fun openSeriesReels(seriesId: String, episodeNumber: Int = 1, startPositionMs: Long = 0L) {
        overlayStack.removeAll { it is AppOverlay.Reels }
        overlayStack.add(AppOverlay.Reels(seriesId, episodeNumber, startPositionMs))
    }

    fun openAdmin(initialTab: Int = 0) {
        if (!adminAccess.granted) return
        overlayStack.removeAll { it is AppOverlay.Admin }
        overlayStack.add(AppOverlay.Admin(initialTab))
    }

    fun popOverlay() {
        if (overlayStack.isNotEmpty()) {
            overlayStack.removeAt(overlayStack.lastIndex)
        }
    }

    fun handleQuickPlayLink(rawUrl: String) {
        val normalized = UrlSecurity.normalizeHttpUrl(rawUrl)
        if (!UrlSecurity.isSyntacticallySafeHttpUrl(normalized)) {
            viewModel.emitMessage("Please paste a valid public http:// or https:// stream link.")
            return
        }
        val inferredType = if (normalized.lowercase().contains(".m3u8")) MediaType.LIVE_TV else MediaType.MOVIE
        val quickItem = MediaItem(
            id = "",
            title = "Direct Stream",
            mediaType = inferredType.name,
            category = "Direct Link",
            streamUrl = normalized,
            qualityLabel = if (inferredType == MediaType.LIVE_TV) "Adaptive" else "Direct",
        )
        openPlayer(quickItem)
    }

    val topOverlay = overlayStack.lastOrNull()

    LaunchedEffect(pendingDeepLink, publishedMediaState, allSeries) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        val catalogLoaded = publishedMediaState !is UiState.Loading
        when (link) {
            AppDeepLink.OpenHome -> {
                overlayStack.clear()
                selectedTab = MainTab.HOME
                onConsumeDeepLink()
            }
            AppDeepLink.OpenLive -> {
                overlayStack.clear()
                selectedTab = MainTab.LIVE
                onConsumeDeepLink()
            }
            AppDeepLink.OpenMovies -> {
                overlayStack.clear()
                browseSegment = BrowseSegment.MOVIES
                selectedTab = MainTab.BROWSE
                onConsumeDeepLink()
            }
            is AppDeepLink.OpenReels -> {
                val targetId = link.seriesId
                if (targetId == null) {
                    overlayStack.clear()
                    selectedTab = MainTab.REELS
                    onConsumeDeepLink()
                } else if (allSeries.any { it.id == targetId }) {
                    openSeriesReels(targetId, link.episodeNumber)
                    onConsumeDeepLink()
                } else if (catalogLoaded) {
                    selectedTab = MainTab.REELS
                    onConsumeDeepLink()
                }
            }
            is AppDeepLink.OpenSeries -> {
                if (allSeries.any { it.id == link.seriesId }) {
                    val ep = link.episodeNumber
                    if (ep != null && ep > 0) {
                        openSeriesReels(link.seriesId, ep)
                    } else {
                        openSeriesDetail(link.seriesId)
                    }
                    onConsumeDeepLink()
                } else if (catalogLoaded) {
                    onConsumeDeepLink()
                }
            }
            is AppDeepLink.OpenWatch -> {
                val pool = publishedItems + SampleLiveChannels.channels
                val match = link.mediaId?.let { id -> pool.firstOrNull { it.id == id } }
                when {
                    match != null -> {
                        openPlayer(match)
                        onConsumeDeepLink()
                    }
                    !link.streamUrl.isNullOrBlank() &&
                        UrlSecurity.isSyntacticallySafeHttpUrl(link.streamUrl) &&
                        (link.mediaId == null || catalogLoaded) -> {
                        val inferred = if (link.streamUrl.lowercase().contains(".m3u8")) {
                            MediaType.LIVE_TV
                        } else {
                            MediaType.MOVIE
                        }
                        openPlayer(
                            MediaItem(
                                id = link.mediaId.orEmpty(),
                                title = link.title ?: "Shared Stream",
                                mediaType = inferred.name,
                                category = "Shared",
                                streamUrl = link.streamUrl,
                                qualityLabel = if (inferred == MediaType.LIVE_TV) "Adaptive" else "Direct",
                                published = true,
                            )
                        )
                        onConsumeDeepLink()
                    }
                    catalogLoaded -> onConsumeDeepLink()
                }
            }
        }
    }

    BackHandler(enabled = topOverlay == null && selectedTab != MainTab.HOME) {
        selectedTab = MainTab.HOME
    }

    val isTv = rememberIsTvDevice()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = isTv || maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (topOverlay == null && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (topOverlay == null && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = if (isTv) {
                            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp)
                        } else {
                            Modifier
                        },
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier
                                    .tvFocusOutline(enabled = isTv)
                                    .testTag("nav_rail_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (topOverlay) {
                        is AppOverlay.Player -> {
                            val currentItem = topOverlay.item
                            val related = if (currentItem.parsedType == MediaType.LIVE_TV) {
                                val publishedLive = publishedItems.filter { it.parsedType == MediaType.LIVE_TV }
                                SampleLiveChannels.mergeWithPublished(publishedLive, includeSamples = publishedLive.size < 3)
                                    .filter { it.id != currentItem.id }
                            } else {
                                publishedItems.filter {
                                    it.id != currentItem.id && it.parsedType == currentItem.parsedType
                                }.ifEmpty { publishedItems.filter { it.id != currentItem.id } }
                            }
                            PlayerScreen(
                                item = currentItem,
                                relatedItems = related,
                                saved = viewModel.isInWatchlist(currentItem, watchlist),
                                streamQuality = streamQuality,
                                videoAdConfig = videoAdConfig,
                                streamProxyConfig = streamProxyConfig,
                                onSelectQuality = viewModel::setStreamQuality,
                                onToggleWatchlist = viewModel::toggleWatchlist,
                                onShare = ::shareItem,
                                onSelectRelated = ::openPlayer,
                                onBack = ::popOverlay,
                            )
                        }

                        is AppOverlay.SeriesDetail -> {
                            val series = allSeries.firstOrNull { it.id == topOverlay.seriesId }
                            if (series == null) {
                                LaunchedEffect(topOverlay.seriesId) { popOverlay() }
                            } else {
                                val similar = remember(series.id, allSeries) {
                                    allSeries.filter { it.id != series.id }
                                        .sortedByDescending { it.genre.equals(series.genre, true) }
                                }
                                SeriesDetailScreen(
                                    series = series,
                                    similarSeries = similar,
                                    observeEpisodesFor = { id -> viewModel.observeEpisodesFor(id) },
                                    progress = watchProgress.firstOrNull { it.seriesId == series.id },
                                    unlockedEpisodeIds = unlockedEpisodeIds,
                                    saved = series.id in savedIds,
                                    coins = wallet.coins,
                                    onPlayEpisode = ::openSeriesReels,
                                    onRequestUnlockEpisode = { s, ep, lockedEps ->
                                        pendingUnlock = PendingUnlock(s, ep, lockedEps)
                                    },
                                    onUnlockAllRemaining = { s, eps -> viewModel.unlockAllRemaining(s, eps) },
                                    onToggleSave = viewModel::toggleSeriesWatchlist,
                                    onShare = { shareSeries(it) },
                                    onOpenRewards = { showRewardsSheet = true },
                                    onOpenSimilar = ::openSeriesDetail,
                                    onBack = ::popOverlay,
                                )
                            }
                        }

                        is AppOverlay.Reels -> {
                            ReelsScreen(
                                allSeries = allSeries,
                                observeEpisodesFor = { id -> viewModel.observeEpisodesFor(id) },
                                unlockedEpisodeIds = unlockedEpisodeIds,
                                likedEpisodeIds = likedEpisodeIds,
                                savedIds = savedIds,
                                coins = wallet.coins,
                                streamQuality = streamQuality,
                                playbackSpeed = playbackSpeed,
                                autoPlayNext = autoPlayNext,
                                muted = reelsMuted,
                                sleepTimer = sleepTimer,
                                sleepTimerExpired = sleepTimerExpired,
                                onAcknowledgeSleepTimer = viewModel::acknowledgeSleepTimer,
                                onSelectSpeed = viewModel::setPlaybackSpeed,
                                onToggleAutoNext = viewModel::toggleAutoPlayNext,
                                onToggleMute = viewModel::toggleReelsMuted,
                                onSelectSleepTimer = viewModel::setSleepTimer,
                                onToggleLike = viewModel::toggleEpisodeLike,
                                onToggleSaveSeries = viewModel::toggleSeriesWatchlist,
                                onShareSeries = { s, ep -> shareSeries(s, ep) },
                                onSaveProgress = viewModel::saveWatchProgress,
                                onEpisodeWatched = viewModel::notifyEpisodeWatched,
                                onRequestUnlockCoins = { s, ep ->
                                    if (wallet.coins >= s.episodeCost) {
                                        viewModel.unlockEpisodeWithCoins(ep, s.episodeCost)
                                    } else {
                                        pendingUnlock = PendingUnlock(s, ep, listOf(ep))
                                    }
                                },
                                onRequestUnlockPromo = { _, ep ->
                                    pendingPromo = PendingPromo.UnlockEpisode(ep)
                                },
                                onOpenRewards = { showRewardsSheet = true },
                                onOpenSeriesDetail = ::openSeriesDetail,
                                focusedSeriesId = topOverlay.seriesId,
                                initialEpisodeNumber = topOverlay.episodeNumber,
                                initialPositionMs = topOverlay.startPositionMs,
                                videoAdConfig = videoAdConfig,
                                streamProxyConfig = streamProxyConfig,
                                onBack = ::popOverlay,
                            )
                        }

                        is AppOverlay.Admin -> {
                            if (!adminAccess.granted) {
                                LaunchedEffect(Unit) {
                                    overlayStack.removeAll { it is AppOverlay.Admin }
                                }
                            } else {
                                AdminScreen(
                                    isAdmin = true,
                                    initialTab = topOverlay.initialTab,
                                    allMedia = (adminMediaState as? UiState.Success)?.data.orEmpty().filter { it.isSupportedMediaType },
                                    allBanners = (adminBannersState as? UiState.Success)?.data.orEmpty(),
                                    inquiries = (adminInquiriesState as? UiState.Success)?.data.orEmpty(),
                                    appConfig = appConfig,
                                    fetchingLink = fetchingLink,
                                    extractedLink = extractedLink,
                                    busy = busyAction,
                                    onFetchLink = viewModel::fetchLinkMetadata,
                                    onClearExtracted = viewModel::clearExtractedLink,
                                    onSaveMedia = viewModel::saveMediaItem,
                                    onTogglePublished = viewModel::toggleMediaPublished,
                                    onToggleFeatured = viewModel::toggleMediaFeatured,
                                    onDeleteMedia = viewModel::deleteMediaItem,
                                    onImportM3u = viewModel::importM3uChannels,
                                    onLoadStarterStreams = viewModel::loadStarterStreams,
                                    onSaveBanner = viewModel::saveAdBanner,
                                    onToggleBanner = viewModel::toggleAdBannerActive,
                                    onDeleteBanner = viewModel::deleteAdBanner,
                                    onUpdateInquiryStatus = viewModel::updateInquiryStatus,
                                    onSaveConfig = viewModel::saveAppConfig,
                                    onTestShare = ::shareApp,
                                    videoAdConfig = videoAdConfig,
                                    onToggleAdsEnabled = viewModel::setAdsEnabled,
                                    onSaveVideoAdConfig = viewModel::saveVideoAdConfig,
                                    streamProxyConfig = streamProxyConfig,
                                    onToggleStreamProxyEnabled = viewModel::setStreamProxyEnabled,
                                    onSaveStreamProxyConfig = viewModel::saveStreamProxyConfig,
                                    allSeries = adminSeries,
                                    observeEpisodesFor = { id -> viewModel.observeEpisodesFor(id, adminMode = true) },
                                    onSaveSeries = viewModel::saveSeries,
                                    onToggleSeriesPublished = viewModel::toggleSeriesPublished,
                                    onDeleteSeries = viewModel::deleteSeries,
                                    onSaveEpisode = viewModel::saveEpisode,
                                    onDeleteEpisode = viewModel::deleteEpisode,
                                    onBack = ::popOverlay,
                                )
                            }
                        }

                        null -> {
                            when (selectedTab) {
                                MainTab.HOME -> HomeScreen(
                                    channelName = appConfig.channelName,
                                    viewerName = userProfile.displayName.substringBefore(' ').ifBlank { "Viewer" },
                                    mediaState = publishedMediaState,
                                    allSeries = allSeries,
                                    watchProgress = watchProgress,
                                    adBanners = visibleBanners,
                                    savedIds = savedIds,
                                    coins = wallet.coins,
                                    isAdmin = adminAccess.granted,
                                    aiRecommendationsState = aiRecommendationsState,
                                    onGenerateAiRecommendations = viewModel::generatePersonalizedRecommendations,
                                    onOpenAiPick = { pick ->
                                        if (pick.kind == RecommendedKind.SERIES) {
                                            openSeriesDetail(pick.id)
                                        } else {
                                            val matched = (publishedItems + SampleLiveChannels.channels)
                                                .firstOrNull { it.id == pick.id }
                                            if (matched != null) openPlayer(matched)
                                        }
                                    },
                                    onOpenSeries = ::openSeriesDetail,
                                    onResumeSeries = ::openSeriesReels,
                                    onToggleSaveSeries = viewModel::toggleSeriesWatchlist,
                                    onShareSeries = { shareSeries(it) },
                                    onPlayItem = ::openPlayer,
                                    onQuickPlayLink = ::handleQuickPlayLink,
                                    onToggleWatchlist = viewModel::toggleWatchlist,
                                    onOpenRewards = { showRewardsSheet = true },
                                    onShareApp = ::shareApp,
                                    onShareItem = ::shareItem,
                                    onOpenAdvertise = { showAdvertiseSheet = true },
                                    onOpenAdmin = { openAdmin(0) },
                                    onOpenBanner = { UrlSecurity.openExternalUrl(context, it.targetUrl) },
                                    onSeeAllShows = {
                                        browseSegment = BrowseSegment.SHOWS
                                        selectedTab = MainTab.BROWSE
                                    },
                                    onSeeAllLive = { selectedTab = MainTab.LIVE },
                                    onSeeAllMovies = {
                                        browseSegment = BrowseSegment.MOVIES
                                        selectedTab = MainTab.BROWSE
                                    },
                                    scrollToTopTrigger = homeScrollToTopTrigger,
                                    onUpcomingAdminClick = {
                                        if (adminAccess.granted) {
                                            openAdmin(0)
                                        } else {
                                            showAdminGateDialog = true
                                        }
                                    },
                                )

                                MainTab.REELS -> ReelsScreen(
                                    allSeries = allSeries,
                                    observeEpisodesFor = { id -> viewModel.observeEpisodesFor(id) },
                                    unlockedEpisodeIds = unlockedEpisodeIds,
                                    likedEpisodeIds = likedEpisodeIds,
                                    savedIds = savedIds,
                                    coins = wallet.coins,
                                    streamQuality = streamQuality,
                                    playbackSpeed = playbackSpeed,
                                    autoPlayNext = autoPlayNext,
                                    muted = reelsMuted,
                                    sleepTimer = sleepTimer,
                                    sleepTimerExpired = sleepTimerExpired,
                                    onAcknowledgeSleepTimer = viewModel::acknowledgeSleepTimer,
                                    onSelectSpeed = viewModel::setPlaybackSpeed,
                                    onToggleAutoNext = viewModel::toggleAutoPlayNext,
                                    onToggleMute = viewModel::toggleReelsMuted,
                                    onSelectSleepTimer = viewModel::setSleepTimer,
                                    onToggleLike = viewModel::toggleEpisodeLike,
                                    onToggleSaveSeries = viewModel::toggleSeriesWatchlist,
                                    onShareSeries = { s, ep -> shareSeries(s, ep) },
                                    onSaveProgress = viewModel::saveWatchProgress,
                                    onEpisodeWatched = viewModel::notifyEpisodeWatched,
                                    onRequestUnlockCoins = { s, ep ->
                                        if (wallet.coins >= s.episodeCost) {
                                            viewModel.unlockEpisodeWithCoins(ep, s.episodeCost)
                                        } else {
                                            pendingUnlock = PendingUnlock(s, ep, listOf(ep))
                                        }
                                    },
                                    onRequestUnlockPromo = { _, ep ->
                                        pendingPromo = PendingPromo.UnlockEpisode(ep)
                                    },
                                    onOpenRewards = { showRewardsSheet = true },
                                    onOpenSeriesDetail = ::openSeriesDetail,
                                    videoAdConfig = videoAdConfig,
                                    streamProxyConfig = streamProxyConfig,
                                )

                                MainTab.LIVE -> LiveTvScreen(
                                    mediaState = publishedMediaState,
                                    adBanners = visibleBanners,
                                    savedIds = savedIds,
                                    streamQuality = streamQuality,
                                    isAdmin = adminAccess.granted,
                                    videoAdConfig = videoAdConfig,
                                    streamProxyConfig = streamProxyConfig,
                                    onSelectQuality = viewModel::setStreamQuality,
                                    onPlayItem = ::openPlayer,
                                    onToggleWatchlist = viewModel::toggleWatchlist,
                                    onShareItem = ::shareItem,
                                    onOpenBanner = { UrlSecurity.openExternalUrl(context, it.targetUrl) },
                                    onShareApp = ::shareApp,
                                    onOpenAdvertise = { showAdvertiseSheet = true },
                                    onOpenAdmin = { openAdmin(0) },
                                    onRecordWatched = viewModel::recordWatched,
                                )

                                MainTab.BROWSE -> BrowseHubScreen(
                                    selectedSegment = browseSegment,
                                    onSelectSegment = { browseSegment = it },
                                    publishedSeries = publishedSeries,
                                    mediaState = publishedMediaState,
                                    adBanners = visibleBanners,
                                    coins = wallet.coins,
                                    isAdmin = adminAccess.granted,
                                    onOpenSeries = ::openSeriesDetail,
                                    onPlayItem = ::openPlayer,
                                    onOpenBanner = { UrlSecurity.openExternalUrl(context, it.targetUrl) },
                                    onOpenRewards = { showRewardsSheet = true },
                                    onShareApp = ::shareApp,
                                    onOpenAdvertise = { showAdvertiseSheet = true },
                                    onOpenAdmin = { openAdmin(0) },
                                )

                                MainTab.LIBRARY -> LibraryScreen(
                                    displayName = userProfile.displayName,
                                    email = userProfile.email ?: userEmail,
                                    photoUrl = userProfile.photoUrl ?: userPhotoUrl,
                                    profileSyncError = profileSyncError,
                                    onRetryProfileSync = viewModel::retryProfileSync,
                                    isAdmin = adminAccess.granted,
                                    wallet = wallet,
                                    unlockedCount = unlockedEpisodeIds.size,
                                    streamQuality = streamQuality,
                                    watchlist = watchlist,
                                    history = history,
                                    onSelectQuality = viewModel::setStreamQuality,
                                    onPlayItem = ::openPlayer,
                                    onOpenSeries = ::openSeriesDetail,
                                    onOpenRewards = { showRewardsSheet = true },
                                    onOpenAdmin = { openAdmin(0) },
                                    onShareApp = ::shareApp,
                                    onOpenAdvertise = { showAdvertiseSheet = true },
                                    onSignOut = {
                                        overlayStack.clear()
                                        performSignOut(getCredentialManager(), scope)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdminGateDialog) {
        AdminAccessGateDialog(
            isCustomPasswordSession = false,
            onSwitchToGoogleAdmin = {
                showAdminGateDialog = false
                overlayStack.clear()
                performSignOut(getCredentialManager(), scope)
            },
            onOpenCustomUserIdPin = {
                showAdminGateDialog = false
                overlayStack.clear()
                performSignOut(getCredentialManager(), scope)
            },
            onDismiss = { showAdminGateDialog = false },
        )
    }

    if (showRewardsSheet) {
        RewardsBottomSheet(
            wallet = wallet,
            onClaimCheckIn = viewModel::claimDailyCheckIn,
            onShareForCoins = ::shareApp,
            onStartPromoTask = {
                showRewardsSheet = false
                pendingPromo = PendingPromo.DailyTaskCoins
            },
            onGoWatchReels = {
                overlayStack.clear()
                selectedTab = MainTab.REELS
            },
            onDismiss = { showRewardsSheet = false },
        )
    }

    pendingUnlock?.let { unlock ->
        UnlockEpisodeSheet(
            series = unlock.series,
            episode = unlock.episode,
            coins = wallet.coins,
            lockedRemainingCount = unlock.lockedEpisodes.size,
            onUnlockWithCoins = {
                pendingUnlock = null
                viewModel.unlockEpisodeWithCoins(unlock.episode, unlock.series.episodeCost) {
                    openSeriesReels(unlock.series.id, unlock.episode.episodeNumber)
                }
            },
            onWatchPromo = {
                val ep = unlock.episode
                pendingUnlock = null
                pendingPromo = PendingPromo.UnlockEpisode(ep)
            },
            onUnlockAll = {
                val series = unlock.series
                val locked = unlock.lockedEpisodes
                pendingUnlock = null
                if (locked.size >= 2) {
                    viewModel.unlockAllRemaining(series, locked)
                }
            },
            onOpenRewards = {
                pendingUnlock = null
                showRewardsSheet = true
            },
            onDismiss = { pendingUnlock = null },
        )
    }

    pendingPromo?.let { promo ->
        SponsoredRewardDialog(
            banner = visibleBanners.firstOrNull(),
            rewardLabel = when (promo) {
                PendingPromo.DailyTaskCoins -> "+${RewardTaskType.PROMO.reward} reward coins"
                is PendingPromo.UnlockEpisode -> "Unlock Ep ${promo.episode.episodeNumber} free"
            },
            onCompleted = {
                when (promo) {
                    PendingPromo.DailyTaskCoins -> viewModel.claimRewardTask(RewardTaskType.PROMO)
                    is PendingPromo.UnlockEpisode -> viewModel.unlockEpisodeWithPromo(promo.episode)
                }
                pendingPromo = null
            },
            onDismiss = { pendingPromo = null },
        )
    }

    if (showAdvertiseSheet) {
        AdvertiseBottomSheet(
            defaultEmail = userEmail.orEmpty(),
            advertiseContact = appConfig.advertiseContact,
            isAdmin = adminAccess.granted,
            busy = busyAction,
            onDismiss = { showAdvertiseSheet = false },
            onOpenAdminAds = { openAdmin(2) },
            onSubmitInquiry = { brand, email, message, budget ->
                viewModel.submitAdInquiry(brand, email, message, budget) {
                    showAdvertiseSheet = false
                }
            },
        )
    }

    pendingShare?.let { request ->
        ShareBottomSheet(
            request = request,
            onDismiss = { pendingShare = null },
            onShared = viewModel::notifyAppShared,
        )
    }

    if (showWelcomeShare && topOverlay == null) {
        WelcomeShareDialog(
            onShareNow = {
                viewModel.dismissWelcomeShareDialog()
                shareApp()
            },
            onDismiss = viewModel::dismissWelcomeShareDialog,
        )
    }
}
