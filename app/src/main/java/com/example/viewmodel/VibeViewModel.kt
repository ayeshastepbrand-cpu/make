package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiRecommendationsState
import com.example.ai.RecommendationContext
import com.example.ai.RecommendationService
import com.example.auth.OAuthProfileHint
import com.example.data.AdBanner
import com.example.data.AdBannerDraftInput
import com.example.data.AdInquiry
import com.example.data.AppConfig
import com.example.data.isBootstrapAdminEmail
import com.example.data.DramaEpisode
import com.example.data.DramaEpisodeDraftInput
import com.example.data.DramaRepository
import com.example.data.DramaSeries
import com.example.data.DramaSeriesDraftInput
import com.example.data.ExtractedLinkMetadata
import com.example.data.InquiryStatus
import com.example.data.LinkMetadataFetcher
import com.example.data.MediaDraftInput
import com.example.data.MediaItem
import com.example.data.ParsedM3uChannel
import com.example.data.PlaybackSpeed
import com.example.data.RewardTaskType
import com.example.data.SleepTimerOption
import com.example.data.StreamProxyConfig
import com.example.data.StreamQuality
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserWallet
import com.example.data.VibeRepository
import com.example.data.VideoAdConfig
import com.example.data.WatchHistoryEntry
import com.example.data.WatchProgress
import com.example.data.WatchlistEntry
import com.example.util.UrlSecurity
import com.example.util.buildSmartShareUrl
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "VibeViewModel"
private const val STOP_TIMEOUT_MS = 5_000L

data class AdminAccessState(
    val checked: Boolean = false,
    val granted: Boolean = false,
    val bootstrapAdmin: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class VibeViewModel(
    private val repository: VibeRepository,
    private val dramaRepository: DramaRepository,
    private val linkFetcher: LinkMetadataFetcher,
    val currentUserId: String,
    val userEmail: String?,
    val userDisplayName: String?,
    val userEmailVerified: Boolean,
    val userPhotoUrl: String? = null,
    private val signInHint: OAuthProfileHint? = null,
    private val recommendationService: RecommendationService = RecommendationService(),
) : ViewModel() {

    private val initialProfile = UserProfile(
        id = currentUserId,
        userId = currentUserId,
        displayName = userDisplayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: userEmail?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Viewer",
        email = userEmail?.trim()?.takeIf { it.isNotEmpty() },
        photoUrl = userPhotoUrl?.trim()?.takeIf { it.isNotEmpty() },
    )

    private val _profileSyncError = MutableStateFlow<String?>(null)
    val profileSyncError: StateFlow<String?> = _profileSyncError.asStateFlow()

    val userProfile: StateFlow<UserProfile> = repository.observeUserProfile(currentUserId)
        .map { remote ->
            if (remote == null) {
                initialProfile
            } else {
                remote.copy(
                    displayName = remote.displayName.trim().ifBlank { initialProfile.displayName },
                    email = remote.email?.trim()?.ifBlank { null } ?: initialProfile.email,
                    photoUrl = remote.photoUrl?.trim()?.ifBlank { null } ?: initialProfile.photoUrl,
                )
            }
        }
        .safeFallbackList(initialProfile)

    private val isBootstrap = isBootstrapAdminEmail(userEmail) && userEmailVerified

    private val _adminAccess = MutableStateFlow(
        AdminAccessState(checked = isBootstrap, granted = isBootstrap, bootstrapAdmin = isBootstrap)
    )
    val adminAccess: StateFlow<AdminAccessState> = _adminAccess.asStateFlow()

    private val _showWelcomeShareDialog = MutableStateFlow(false)
    val showWelcomeShareDialog: StateFlow<Boolean> = _showWelcomeShareDialog.asStateFlow()

    private val _streamQuality = MutableStateFlow(StreamQuality.AUTO)
    val streamQuality: StateFlow<StreamQuality> = _streamQuality.asStateFlow()

    private val _fetchingLink = MutableStateFlow(false)
    val fetchingLink: StateFlow<Boolean> = _fetchingLink.asStateFlow()

    private val _extractedLink = MutableStateFlow<ExtractedLinkMetadata?>(null)
    val extractedLink: StateFlow<ExtractedLinkMetadata?> = _extractedLink.asStateFlow()

    private val _busyAction = MutableStateFlow(false)
    val busyAction: StateFlow<Boolean> = _busyAction.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(PlaybackSpeed.NORMAL)
    val playbackSpeed: StateFlow<PlaybackSpeed> = _playbackSpeed.asStateFlow()

    private val _autoPlayNext = MutableStateFlow(true)
    val autoPlayNext: StateFlow<Boolean> = _autoPlayNext.asStateFlow()

    private val _reelsMuted = MutableStateFlow(false)
    val reelsMuted: StateFlow<Boolean> = _reelsMuted.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerOption.OFF)
    val sleepTimer: StateFlow<SleepTimerOption> = _sleepTimer.asStateFlow()

    private val _sleepTimerExpired = MutableStateFlow(false)
    val sleepTimerExpired: StateFlow<Boolean> = _sleepTimerExpired.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var aiRecommendJob: Job? = null

    private val _aiRecommendations = MutableStateFlow<AiRecommendationsState>(AiRecommendationsState.Idle)
    val aiRecommendations: StateFlow<AiRecommendationsState> = _aiRecommendations.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // --- Public Streams (Auth-gated by root AppNavigation) ---

    val publishedMedia: StateFlow<UiState<List<MediaItem>>> = repository.observePublishedMedia()
        .asUiState("Failed to load catalog")

    val activeAdBanners: StateFlow<List<AdBanner>> = repository.observeActiveAdBanners()
        .safeFallbackList(emptyList())

    val watchlist: StateFlow<List<WatchlistEntry>> = repository.observeWatchlist(currentUserId)
        .safeFallbackList(emptyList())

    val history: StateFlow<List<WatchHistoryEntry>> = repository.observeHistory(currentUserId)
        .safeFallbackList(emptyList())

    val appConfig: StateFlow<AppConfig> = repository.observeAppConfig()
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Using default app config", firestoreError ?: error)
            emit(AppConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppConfig())

    val videoAdConfig: StateFlow<VideoAdConfig> = repository.observeVideoAdConfig()
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Using default video ad config", firestoreError ?: error)
            emit(VideoAdConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VideoAdConfig())

    val streamProxyConfig: StateFlow<StreamProxyConfig> = repository.observeStreamProxyConfig()
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Using default stream proxy config", firestoreError ?: error)
            emit(StreamProxyConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), StreamProxyConfig())

    val publishedSeries: StateFlow<List<DramaSeries>> = dramaRepository.observePublishedSeries()
        .safeFallbackList(emptyList())

    val wallet: StateFlow<UserWallet> = dramaRepository.observeWallet(currentUserId)
        .safeFallbackList(UserWallet())

    val unlockedEpisodeIds: StateFlow<Set<String>> = dramaRepository.observeUnlockedIds(currentUserId)
        .safeFallbackList(emptySet())

    val likedEpisodeIds: StateFlow<Set<String>> = dramaRepository.observeLikedIds(currentUserId)
        .safeFallbackList(emptySet())

    val watchProgress: StateFlow<List<WatchProgress>> = dramaRepository.observeWatchProgress(currentUserId)
        .safeFallbackList(emptyList())

    // --- Admin Streams (Activated only once admin access is verified) ---

    val adminMedia: StateFlow<UiState<List<MediaItem>>> = _adminAccess
        .flatMapLatest { access ->
            if (!access.granted) flowOf(emptyList())
            else repository.observeAdminMedia(currentUserId, access.bootstrapAdmin)
        }
        .asUiState("Failed to load admin catalog")

    val adminAdBanners: StateFlow<UiState<List<AdBanner>>> = _adminAccess
        .flatMapLatest { access ->
            if (!access.granted) flowOf(emptyList())
            else repository.observeAdminAdBanners(currentUserId, access.bootstrapAdmin)
        }
        .asUiState("Failed to load ad banners")

    val adminInquiries: StateFlow<UiState<List<AdInquiry>>> = _adminAccess
        .flatMapLatest { access ->
            if (!access.granted) flowOf(emptyList())
            else repository.observeAdminInquiries(currentUserId, access.bootstrapAdmin)
        }
        .asUiState("Failed to load ad inquiries")

    val adminSeries: StateFlow<List<DramaSeries>> = _adminAccess
        .flatMapLatest { access ->
            if (!access.granted) flowOf(emptyList())
            else dramaRepository.observeAdminSeries(currentUserId, access.bootstrapAdmin)
        }
        .safeFallbackList(emptyList())

    init {
        viewModelScope.launch {
            performProfileSync(announceWelcome = signInHint?.isInteractive == true)
            dramaRepository.ensureWallet()
            if (isBootstrap) {
                repository.ensureBootstrapAdminRole()
            } else {
                val granted = repository.checkIsAdmin()
                _adminAccess.value = AdminAccessState(checked = true, granted = granted, bootstrapAdmin = false)
            }
        }
    }

    fun retryProfileSync() {
        viewModelScope.launch {
            val synced = performProfileSync(announceWelcome = false)
            if (synced) {
                emitMessage("Account profile synced.")
            }
        }
    }

    fun generatePersonalizedRecommendations(
        preferredGenre: String,
        catalogSeries: List<DramaSeries>,
        catalogMedia: List<MediaItem>,
    ) {
        if (aiRecommendJob?.isActive == true) return
        aiRecommendJob = viewModelScope.launch {
            _aiRecommendations.value = AiRecommendationsState.Loading
            try {
                val viewerFirstName = userProfile.value.displayName
                    .trim()
                    .substringBefore(' ')
                    .ifBlank { "Viewer" }
                val bundle = recommendationService.generateRecommendations(
                    RecommendationContext(
                        viewerName = viewerFirstName,
                        preferredGenre = preferredGenre.ifBlank { "All" },
                        catalogSeries = catalogSeries,
                        catalogMedia = catalogMedia,
                        watchHistory = history.value,
                        watchlist = watchlist.value,
                        watchProgress = watchProgress.value,
                    )
                )
                _aiRecommendations.value = AiRecommendationsState.Success(bundle)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                Log.e(TAG, "AI recommendation request timed out", e)
                _aiRecommendations.value = AiRecommendationsState.Error(
                    "Personalized picks timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate personalized recommendations", e)
                _aiRecommendations.value = AiRecommendationsState.Error(
                    e.localizedMessage ?: "Could not load personalized picks right now."
                )
            }
        }
    }

    private suspend fun performProfileSync(announceWelcome: Boolean): Boolean {
        _profileSyncError.value = null
        val profileResult = repository.syncUserProfile(signInHint)
        var succeeded = false
        profileResult
            .onSuccess { outcome ->
                succeeded = true
                if (announceWelcome || outcome.isNewAccount) {
                    val name = outcome.profile.displayName.ifBlank { initialProfile.displayName }
                    val message = if (outcome.isNewAccount) {
                        "Welcome, $name! Your account is ready."
                    } else {
                        "Welcome back, $name!"
                    }
                    emitMessage(message)
                }
            }
            .onFailure {
                _profileSyncError.value = "Could not sync your account profile. Check your connection."
                emitMessage("Signed in, but couldn't sync your profile yet.")
            }
        return succeeded
    }

    fun dismissWelcomeShareDialog() {
        _showWelcomeShareDialog.value = false
        viewModelScope.launch {
            repository.markSharePromptSeen()
        }
    }

    fun setStreamQuality(quality: StreamQuality) {
        _streamQuality.value = quality
        emitMessage("Playback quality: ${quality.label}")
    }

    fun isInWatchlist(item: MediaItem, entries: List<WatchlistEntry>): Boolean {
        val docId = repository.watchlistDocIdFor(item)
        return entries.any { it.id == docId || it.mediaId == docId }
    }

    fun toggleWatchlist(item: MediaItem) {
        val currentlySaved = isInWatchlist(item, watchlist.value)
        viewModelScope.launch {
            repository.toggleWatchlist(item, currentlySaved)
                .onSuccess { saved ->
                    emitMessage(if (saved) "Added to My Watchlist" else "Removed from Watchlist")
                    if (saved) {
                        claimRewardTaskSilently(RewardTaskType.SAVE)
                    }
                }
                .onFailure { emitMessage(it.message ?: "Could not update watchlist") }
        }
    }

    fun toggleSeriesWatchlist(series: DramaSeries) {
        toggleWatchlist(series.toWatchlistMediaItem())
    }

    fun observeEpisodesFor(seriesId: String, adminMode: Boolean = false): Flow<List<DramaEpisode>> {
        val access = _adminAccess.value
        return dramaRepository.observeEpisodes(
            seriesId = seriesId,
            adminMode = adminMode && access.granted,
            adminUid = currentUserId,
            bootstrapAdmin = access.bootstrapAdmin,
        ).catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
    }

    // --- Micro-Drama Playback Controls & Rewards ---

    fun setPlaybackSpeed(speed: PlaybackSpeed) {
        _playbackSpeed.value = speed
    }

    fun toggleAutoPlayNext() {
        _autoPlayNext.value = !_autoPlayNext.value
    }

    fun toggleReelsMuted() {
        _reelsMuted.value = !_reelsMuted.value
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        _sleepTimer.value = option
        _sleepTimerExpired.value = false
        if (option == SleepTimerOption.OFF) {
            emitMessage("Sleep timer turned off")
            return
        }
        emitMessage("Sleep timer set for ${option.label}")
        sleepTimerJob = viewModelScope.launch {
            delay(option.minutes * 60_000L)
            _sleepTimerExpired.value = true
            _sleepTimer.value = SleepTimerOption.OFF
            emitMessage("Sleep timer reached — playback paused")
        }
    }

    fun acknowledgeSleepTimer() {
        _sleepTimerExpired.value = false
    }

    fun claimDailyCheckIn() {
        viewModelScope.launch {
            dramaRepository.claimDailyCheckIn()
                .onSuccess { earned ->
                    if (earned > 0L) emitMessage("Checked in! +$earned reward coins")
                    else emitMessage("You already checked in today. Come back tomorrow!")
                }
                .onFailure { emitMessage(it.message ?: "Could not claim daily check-in") }
        }
    }

    fun claimRewardTask(task: RewardTaskType) {
        viewModelScope.launch {
            dramaRepository.claimRewardTask(task)
                .onSuccess { earned ->
                    if (earned > 0L) emitMessage("+${earned} coins earned: ${task.title}")
                    else emitMessage("Already claimed today!")
                }
                .onFailure { emitMessage(it.message ?: "Could not claim reward") }
        }
    }

    private suspend fun claimRewardTaskSilently(task: RewardTaskType) {
        if (wallet.value.isTaskClaimedToday(task)) return
        dramaRepository.claimRewardTask(task).onSuccess { earned ->
            if (earned > 0L) emitMessage("Daily bonus unlocked: +$earned coins!")
        }
    }

    fun notifyAppShared() {
        viewModelScope.launch { claimRewardTaskSilently(RewardTaskType.SHARE) }
    }

    fun notifyEpisodeWatched() {
        viewModelScope.launch { claimRewardTaskSilently(RewardTaskType.WATCH) }
    }

    fun unlockEpisodeWithCoins(episode: DramaEpisode, cost: Long, onUnlocked: () -> Unit = {}) {
        viewModelScope.launch {
            dramaRepository.spendCoinsAndUnlock(episode, cost)
                .onSuccess {
                    emitMessage("Episode ${episode.episodeNumber} unlocked!")
                    onUnlocked()
                }
                .onFailure { emitMessage(it.message ?: "Could not unlock episode") }
        }
    }

    fun unlockEpisodeWithPromo(episode: DramaEpisode, onUnlocked: () -> Unit = {}) {
        viewModelScope.launch {
            dramaRepository.unlockWithPromo(episode)
                .onSuccess {
                    emitMessage("Episode ${episode.episodeNumber} unlocked free!")
                    onUnlocked()
                }
                .onFailure { emitMessage(it.message ?: "Could not unlock episode") }
        }
    }

    fun unlockAllRemaining(series: DramaSeries, lockedEpisodes: List<DramaEpisode>, onUnlocked: () -> Unit = {}) {
        val totalCost = series.bundleUnlockCost(lockedEpisodes.size)
        viewModelScope.launch {
            dramaRepository.unlockBundle(series.id, lockedEpisodes, totalCost)
                .onSuccess { count ->
                    emitMessage("Unlocked all $count remaining episodes!")
                    onUnlocked()
                }
                .onFailure { emitMessage(it.message ?: "Could not unlock bundle") }
        }
    }

    fun toggleEpisodeLike(seriesId: String, episodeId: String) {
        val currentlyLiked = episodeId in likedEpisodeIds.value
        viewModelScope.launch {
            dramaRepository.toggleEpisodeLike(seriesId, episodeId, currentlyLiked)
        }
    }

    fun saveWatchProgress(series: DramaSeries, episode: DramaEpisode, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            dramaRepository.saveWatchProgress(series, episode, positionMs, durationMs)
        }
    }

    // --- Admin Series & Episodes ---

    fun saveSeries(draft: DramaSeriesDraftInput, onSaved: (String) -> Unit = {}) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = dramaRepository.saveSeries(draft)
            _busyAction.value = false
            res.onSuccess { id ->
                emitMessage(if (draft.id.isNullOrBlank()) "Show created" else "Show updated")
                onSaved(id)
            }.onFailure { emitMessage(it.message ?: "Failed to save show") }
        }
    }

    fun toggleSeriesPublished(series: DramaSeries) {
        viewModelScope.launch {
            dramaRepository.toggleSeriesFlags(series.id, published = !series.published)
                .onSuccess { emitMessage(if (!series.published) "Show published" else "Show moved to drafts") }
                .onFailure { emitMessage(it.message ?: "Update failed") }
        }
    }

    fun deleteSeries(series: DramaSeries) {
        viewModelScope.launch {
            dramaRepository.deleteSeries(series.id)
                .onSuccess { emitMessage("Deleted \"${series.title}\"") }
                .onFailure { emitMessage(it.message ?: "Delete failed") }
        }
    }

    fun saveEpisode(draft: DramaEpisodeDraftInput, seriesPublished: Boolean, onSaved: () -> Unit = {}) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = dramaRepository.saveEpisode(draft, seriesPublished)
            _busyAction.value = false
            res.onSuccess {
                emitMessage(if (draft.id.isNullOrBlank()) "Episode ${draft.episodeNumber} added" else "Episode updated")
                onSaved()
            }.onFailure { emitMessage(it.message ?: "Failed to save episode") }
        }
    }

    fun deleteEpisode(episode: DramaEpisode) {
        viewModelScope.launch {
            dramaRepository.deleteEpisode(episode.seriesId, episode.id)
                .onSuccess { emitMessage("Removed Episode ${episode.episodeNumber}") }
                .onFailure { emitMessage(it.message ?: "Delete failed") }
        }
    }

    fun recordWatched(item: MediaItem) {
        viewModelScope.launch {
            repository.recordWatchHistory(item)
        }
    }

    // --- Link Metadata Auto-Fetch ---

    fun fetchLinkMetadata(rawUrl: String) {
        if (_fetchingLink.value) return
        viewModelScope.launch {
            _fetchingLink.value = true
            val result = linkFetcher.fetchMetadata(rawUrl)
            _fetchingLink.value = false
            result
                .onSuccess { meta ->
                    _extractedLink.value = meta
                    when {
                        meta.playlistEntries.isNotEmpty() ->
                            emitMessage("Found ${meta.playlistEntries.size} channels in playlist!")
                        meta.isDirectStream ->
                            emitMessage("Direct stream detected and auto-filled!")
                        else ->
                            emitMessage("Page details auto-filled. Verify the stream URL before saving.")
                    }
                }
                .onFailure { emitMessage(it.message ?: "Could not inspect link") }
        }
    }

    fun clearExtractedLink() {
        _extractedLink.value = null
    }

    // --- Admin Actions ---

    fun saveMediaItem(draft: MediaDraftInput, onSaved: () -> Unit = {}) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveMediaItem(draft)
            _busyAction.value = false
            res.onSuccess {
                emitMessage(if (draft.id.isNullOrBlank()) "Published to catalog" else "Item updated")
                _extractedLink.value = null
                onSaved()
            }.onFailure {
                emitMessage(it.message ?: "Failed to save item")
            }
        }
    }

    fun toggleMediaPublished(item: MediaItem) {
        viewModelScope.launch {
            repository.toggleMediaFlags(item.id, published = !item.published)
                .onSuccess { emitMessage(if (!item.published) "Item published" else "Moved to drafts") }
                .onFailure { emitMessage(it.message ?: "Update failed") }
        }
    }

    fun toggleMediaFeatured(item: MediaItem) {
        viewModelScope.launch {
            repository.toggleMediaFlags(item.id, featured = !item.featured)
                .onSuccess { emitMessage(if (!item.featured) "Pinned to hero" else "Unpinned from hero") }
                .onFailure { emitMessage(it.message ?: "Update failed") }
        }
    }

    fun deleteMediaItem(item: MediaItem) {
        viewModelScope.launch {
            repository.deleteMediaItem(item.id)
                .onSuccess { emitMessage("Deleted \"${item.title}\"") }
                .onFailure { emitMessage(it.message ?: "Delete failed") }
        }
    }

    fun importM3uChannels(channels: List<ParsedM3uChannel>, onDone: () -> Unit = {}) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.importMultipleChannels(channels)
            _busyAction.value = false
            res.onSuccess { count ->
                emitMessage("Imported $count live channels!")
                _extractedLink.value = null
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Playlist import failed")
            }
        }
    }

    fun loadStarterStreams() {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.seedStarterStreams()
            _busyAction.value = false
            res.onSuccess { count ->
                emitMessage("Added $count free open-source starter streams!")
            }.onFailure {
                emitMessage(it.message ?: "Could not add starter streams")
            }
        }
    }

    fun saveAdBanner(draft: AdBannerDraftInput, onSaved: () -> Unit = {}) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveAdBanner(draft)
            _busyAction.value = false
            res.onSuccess {
                emitMessage(if (draft.id.isNullOrBlank()) "Ad banner added" else "Ad banner updated")
                onSaved()
            }.onFailure {
                emitMessage(it.message ?: "Failed to save ad banner")
            }
        }
    }

    fun toggleAdBannerActive(banner: AdBanner) {
        viewModelScope.launch {
            repository.toggleAdBannerActive(banner.id, !banner.active)
                .onSuccess { emitMessage(if (!banner.active) "Banner activated" else "Banner paused") }
                .onFailure { emitMessage(it.message ?: "Update failed") }
        }
    }

    fun deleteAdBanner(banner: AdBanner) {
        viewModelScope.launch {
            repository.deleteAdBanner(banner.id)
                .onSuccess { emitMessage("Banner deleted") }
                .onFailure { emitMessage(it.message ?: "Delete failed") }
        }
    }

    fun submitAdInquiry(
        brandName: String,
        contactEmail: String,
        message: String,
        budgetLabel: String?,
        onSuccess: () -> Unit,
    ) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.submitAdInquiry(brandName, contactEmail, message, budgetLabel)
            _busyAction.value = false
            res.onSuccess {
                emitMessage("Inquiry sent! Our team will review it soon.")
                onSuccess()
            }.onFailure {
                emitMessage(it.message ?: "Could not send inquiry")
            }
        }
    }

    fun updateInquiryStatus(inquiryId: String, status: InquiryStatus) {
        viewModelScope.launch {
            repository.updateInquiryStatus(inquiryId, status)
                .onSuccess { emitMessage("Marked inquiry as ${status.label}") }
                .onFailure { emitMessage(it.message ?: "Update failed") }
        }
    }

    fun saveAppConfig(
        channelName: String,
        shareMessage: String,
        promoUrl: String,
        advertiseContact: String?,
    ) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveAppConfig(channelName, shareMessage, promoUrl, advertiseContact)
            _busyAction.value = false
            res.onSuccess { emitMessage("Promotion & share settings saved") }
                .onFailure { emitMessage(it.message ?: "Could not save settings") }
        }
    }

    fun setAdsEnabled(enabled: Boolean) {
        if (_busyAction.value) return
        val updated = videoAdConfig.value.copy(enabled = enabled)
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveVideoAdConfig(updated)
            _busyAction.value = false
            res.onSuccess {
                emitMessage(
                    if (enabled) "Ads enabled (Yes)" else "Ads disabled (No) — all ads are skipped"
                )
            }.onFailure {
                emitMessage(it.message ?: "Could not update ad toggle")
            }
        }
    }

    fun saveVideoAdConfig(config: VideoAdConfig) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveVideoAdConfig(config)
            _busyAction.value = false
            res.onSuccess { emitMessage("Video ad settings saved") }
                .onFailure { emitMessage(it.message ?: "Could not save video ad settings") }
        }
    }

    fun setStreamProxyEnabled(enabled: Boolean) {
        if (_busyAction.value) return
        val updated = streamProxyConfig.value.copy(enabled = enabled)
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveStreamProxyConfig(updated)
            _busyAction.value = false
            res.onSuccess {
                emitMessage(
                    if (enabled) "Stream proxy enabled (Yes)" else "Stream proxy disabled (No)"
                )
            }.onFailure {
                emitMessage(it.message ?: "Could not update stream proxy toggle")
            }
        }
    }

    fun saveStreamProxyConfig(config: StreamProxyConfig) {
        if (_busyAction.value) return
        viewModelScope.launch {
            _busyAction.value = true
            val res = repository.saveStreamProxyConfig(config)
            _busyAction.value = false
            res.onSuccess { emitMessage("Stream proxy settings saved") }
                .onFailure { emitMessage(it.message ?: "Could not save stream proxy settings") }
        }
    }

    fun buildAppSharePayload(): String {
        val cfg = appConfig.value
        val smartUrl = buildSmartShareUrl(cfg.promoUrl)
        return "${cfg.shareMessage}\n$smartUrl"
    }

    fun buildItemSharePayload(item: MediaItem): String {
        val cfg = appConfig.value
        val params = buildMap {
            if (item.id.isNotBlank()) put("watch", item.id)
            if (item.title.isNotBlank()) put("title", item.title.take(80))
            val stream = item.streamUrl.trim()
            val isSample = item.id.startsWith("sample_")
            if (item.published && !isSample && UrlSecurity.isSyntacticallySafeHttpUrl(stream, maxLen = 1000)) {
                put("stream", stream)
            }
        }
        val smartUrl = buildSmartShareUrl(cfg.promoUrl, params)
        return "Watch \"${item.title}\" on ${cfg.channelName}!\nOpen on Android or iPhone: $smartUrl"
    }

    fun buildSeriesSharePayload(series: DramaSeries, episodeNumber: Int? = null): String {
        val cfg = appConfig.value
        val epText = if (episodeNumber != null) " (Ep $episodeNumber)" else ""
        val params = buildMap {
            put("series", series.id)
            if (episodeNumber != null && episodeNumber > 0) put("ep", episodeNumber.toString())
        }
        val smartUrl = buildSmartShareUrl(cfg.promoUrl, params)
        return "Binge-watching \"${series.title}\"$epText on ${cfg.channelName}! ${series.genre} • ${series.episodeCount} episodes.\nWatch free: $smartUrl"
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun <T> Flow<T>.asUiState(fallbackMessage: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreError(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, fallbackMessage, root)
                emit(UiState.Error(root.localizedMessage ?: fallbackMessage))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private fun <T> Flow<T>.safeFallbackList(default: T): StateFlow<T> =
        catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Stream error, emitting fallback", firestoreError ?: error)
            emit(default)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), default)
}
