package com.example.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiPickItem
import com.example.ai.AiRecommendationsState
import com.example.data.AdBanner
import com.example.data.AdPlacement
import com.example.data.DramaSeries
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.SampleDramaSeries
import com.example.data.SampleLiveChannels
import com.example.data.UiState
import com.example.data.WatchProgress
import com.example.ui.components.AiPicksSection
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LiveChannelCard
import com.example.ui.components.LivePulseBadge
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.MoviePosterCard
import com.example.ui.components.PillBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.ScreenVerticalScrollbar
import com.example.ui.components.SeriesPosterCard
import com.example.ui.components.SocialProofBadgeRow
import com.example.ui.components.SponsoredBannerCard
import com.example.ui.components.VerifiedTestimonialsSection
import com.example.ui.components.VibeTopBar
import com.example.util.UrlSecurity

private sealed interface HeroSlide {
    val id: String
    data class Series(val series: DramaSeries) : HeroSlide {
        override val id: String = "hero_s_${series.id}"
    }
    data class Media(val item: MediaItem) : HeroSlide {
        override val id: String = "hero_m_${item.id}"
    }
}

@Composable
fun HomeScreen(
    channelName: String,
    viewerName: String = "Viewer",
    mediaState: UiState<List<MediaItem>>,
    allSeries: List<DramaSeries>,
    watchProgress: List<WatchProgress>,
    adBanners: List<AdBanner>,
    savedIds: Set<String>,
    coins: Long,
    isAdmin: Boolean,
    aiRecommendationsState: AiRecommendationsState = AiRecommendationsState.Idle,
    onGenerateAiRecommendations: (preferredGenre: String, catalogSeries: List<DramaSeries>, catalogMedia: List<MediaItem>) -> Unit = { _, _, _ -> },
    onOpenAiPick: (AiPickItem) -> Unit = {},
    onOpenSeries: (String) -> Unit,
    onResumeSeries: (seriesId: String, episodeNumber: Int, positionMs: Long) -> Unit,
    onToggleSaveSeries: (DramaSeries) -> Unit,
    onShareSeries: (DramaSeries) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onQuickPlayLink: (String) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onOpenRewards: () -> Unit,
    onShareApp: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenAdvertise: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onSeeAllShows: () -> Unit,
    onSeeAllLive: () -> Unit,
    onSeeAllMovies: () -> Unit,
    scrollToTopTrigger: Int = 0,
    onUpcomingAdminClick: () -> Unit = onOpenAdmin,
) {
    var quickLink by rememberSaveable { mutableStateOf("") }
    var selectedGenre by rememberSaveable { mutableStateOf("All") }
    val listState = rememberLazyListState()

    androidx.compose.runtime.LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            listState.animateScrollToItem(0)
        }
    }

    val homeBanners = adBanners.filter {
        it.parsedPlacement == AdPlacement.HOME || it.parsedPlacement == AdPlacement.ALL
    }
    val publishedMedia = (mediaState as? UiState.Success)?.data.orEmpty().filter { it.isSupportedMediaType }
    val liveChannels = remember(publishedMedia) {
        val pubLive = publishedMedia.filter { it.parsedType == MediaType.LIVE_TV }
        if (pubLive.isNotEmpty()) pubLive else SampleLiveChannels.channels.take(6)
    }
    val movies = remember(publishedMedia) { publishedMedia.filter { it.isMovieCatalogItem } }

    val heroSlides = remember(allSeries, movies) {
        buildList {
            allSeries.filter { it.featured }.take(4).forEach { add(HeroSlide.Series(it)) }
            movies.firstOrNull { it.featured }?.let { add(HeroSlide.Media(it)) }
            if (isEmpty() && allSeries.isNotEmpty()) add(HeroSlide.Series(allSeries.first()))
        }
    }

    val filteredSeries = remember(allSeries, selectedGenre) {
        if (selectedGenre == "All") allSeries
        else allSeries.filter { it.genre.equals(selectedGenre, ignoreCase = true) }
    }
    val hasExtraSeries = allSeries.size > 4
    val trendingSeries = remember(filteredSeries) {
        filteredSeries.filter { it.trending }.ifEmpty { filteredSeries }
    }
    val newReleases = remember(filteredSeries) {
        filteredSeries.filter { it.badge.equals("NEW", true) || !it.isSample() }.ifEmpty { filteredSeries.reversed() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 82.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Swipeable Featured Hero Carousel
            if (heroSlides.isNotEmpty()) {
                item(key = "hero_carousel") {
                    val pagerState = rememberPagerState(pageCount = { heroSlides.size })
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_hero_carousel"),
                        ) { page ->
                            when (val slide = heroSlides[page]) {
                                is HeroSlide.Series -> HeroSeriesCard(
                                    series = slide.series,
                                    saved = slide.series.id in savedIds,
                                    onWatchClick = { onOpenSeries(slide.series.id) },
                                    onToggleSave = { onToggleSaveSeries(slide.series) },
                                    onShare = { onShareSeries(slide.series) },
                                )
                                is HeroSlide.Media -> HeroMediaCard(
                                    item = slide.item,
                                    saved = slide.item.id in savedIds,
                                    onWatchClick = { onPlayItem(slide.item) },
                                    onToggleSave = { onToggleWatchlist(slide.item) },
                                    onShare = { onShareItem(slide.item) },
                                )
                            }
                        }
                        if (heroSlides.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(heroSlides.size) { idx ->
                                    val active = pagerState.currentPage == idx
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(6.dp)
                                            .width(if (active) 20.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Social Proof Trust Strip
            item(key = "social_proof_strip") {
                SocialProofBadgeRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
            }

            // Genre filter chips + Upcoming (Admin Panel entry) at the end
            item(key = "genre_chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SampleDramaSeries.preferredGenres, key = { it }) { genre ->
                        FilterChip(
                            selected = selectedGenre == genre,
                            onClick = { selectedGenre = genre },
                            label = { Text(genre) },
                            modifier = Modifier.testTag("home_genre_${genre.lowercase()}"),
                        )
                    }
                    item(key = "upcoming_admin_chip") {
                        FilterChip(
                            selected = false,
                            onClick = onUpcomingAdminClick,
                            label = { Text(stringResource(R.string.nav_upcoming)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("home_genre_upcoming"),
                        )
                    }
                    item(key = "control_center_chip") {
                        FilterChip(
                            selected = false,
                            onClick = onUpcomingAdminClick,
                            label = { Text(stringResource(R.string.nav_control_center)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Filled.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("home_control_center_button"),
                        )
                    }
                }
            }

            // Personalized AI Picks (Firebase AI Logic)
            item(key = "ai_picks_section") {
                AiPicksSection(
                    state = aiRecommendationsState,
                    viewerName = viewerName,
                    preferredGenre = selectedGenre,
                    onGenerate = {
                        onGenerateAiRecommendations(selectedGenre, allSeries, movies + liveChannels)
                    },
                    onOpenPick = onOpenAiPick,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            // Continue Watching rail
            if (watchProgress.isNotEmpty()) {
                item(key = "continue_watching") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(title = stringResource(R.string.section_continue_watching))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(watchProgress, key = { it.seriesId }) { prog ->
                                ContinueWatchingCard(
                                    progress = prog,
                                    onClick = { onResumeSeries(prog.seriesId, prog.episodeNumber, prog.positionMs) },
                                    modifier = Modifier.width(204.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Featured Originals 2x2 showcase grid (all 4 AI-cast stories visible on front theme)
            if (filteredSeries.isNotEmpty()) {
                item(key = "featured_stories_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SectionHeader(
                                title = stringResource(R.string.section_featured_stories),
                                actionLabel = stringResource(R.string.action_see_all),
                                onActionClick = onSeeAllShows,
                            )
                            Text(
                                text = stringResource(R.string.section_featured_stories_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                        val spotlight = filteredSeries.take(4)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            spotlight.chunked(2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowItems.forEach { show ->
                                        FeaturedStoryGridCard(
                                            series = show,
                                            onClick = { onOpenSeries(show.id) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Additional Trending rail only when catalog grows beyond the 4 spotlight originals
            if (hasExtraSeries && trendingSeries.isNotEmpty()) {
                item(key = "trending_dramas") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_trending_dramas),
                            actionLabel = stringResource(R.string.action_see_all),
                            onActionClick = onSeeAllShows,
                        )
                        val visibleTrending = remember(trendingSeries) { trendingSeries.take(10) }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visibleTrending, key = { it.id }) { show ->
                                SeriesPosterCard(
                                    series = show,
                                    onClick = { onOpenSeries(show.id) },
                                    modifier = Modifier.width(134.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Top Picks numbered rail
            if (allSeries.isNotEmpty() && selectedGenre == "All") {
                item(key = "top_picks") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_top_ten),
                            actionLabel = stringResource(R.string.action_see_all),
                            onActionClick = onSeeAllShows,
                        )
                        val visibleTopPicks = remember(allSeries) { allSeries.take(10) }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(visibleTopPicks, key = { _, s -> "top_${s.id}" }) { idx, show ->
                                SeriesPosterCard(
                                    series = show,
                                    rankNumber = idx + 1,
                                    onClick = { onOpenSeries(show.id) },
                                    modifier = Modifier.width(134.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Quick stream link bar
            item(key = "quick_link") {
                QuickLinkBar(
                    value = quickLink,
                    onValueChange = { quickLink = it },
                    onSubmit = {
                        val normalized = UrlSecurity.normalizeHttpUrl(quickLink)
                        if (UrlSecurity.isSyntacticallySafeHttpUrl(normalized)) {
                            onQuickPlayLink(normalized)
                            quickLink = ""
                        } else {
                            onQuickPlayLink(quickLink)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            if (homeBanners.isNotEmpty()) {
                item(key = "home_ad_banner") {
                    SponsoredBannerCard(
                        banner = homeBanners.first(),
                        onClick = { onOpenBanner(homeBanners.first()) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            // New Releases micro-dramas (shown when catalog has extra titles beyond the 4 originals)
            if (hasExtraSeries && newReleases.isNotEmpty()) {
                item(key = "new_releases") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_new_releases),
                            actionLabel = stringResource(R.string.action_see_all),
                            onActionClick = onSeeAllShows,
                        )
                        val visibleNewReleases = remember(newReleases) { newReleases.take(10) }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visibleNewReleases, key = { "new_${it.id}" }) { show ->
                                SeriesPosterCard(
                                    series = show,
                                    onClick = { onOpenSeries(show.id) },
                                    modifier = Modifier.width(130.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Live TV Channels
            if (liveChannels.isNotEmpty()) {
                item(key = "live_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_live_now),
                            actionLabel = stringResource(R.string.action_see_all),
                            onActionClick = onSeeAllLive,
                        )
                        val visibleLive = remember(liveChannels) { liveChannels.take(10) }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visibleLive, key = { it.id }) { channel ->
                                LiveChannelCard(
                                    item = channel,
                                    onClick = { onPlayItem(channel) },
                                    modifier = Modifier.width(228.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Movies (or loading indicator for cloud catalog)
            when (mediaState) {
                is UiState.Loading -> {
                    item(key = "media_loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        }
                    }
                }
                is UiState.Error -> {
                    item(key = "media_error") {
                        EmptyStateCard(
                            icon = Icons.Filled.LiveTv,
                            title = "Could not sync cloud catalog",
                            body = mediaState.message,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                is UiState.Success -> {
                    if (movies.isNotEmpty()) {
                        item(key = "movies_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionHeader(
                                    title = stringResource(R.string.section_movies),
                                    actionLabel = stringResource(R.string.action_see_all),
                                    onActionClick = onSeeAllMovies,
                                )
                                val visibleMovies = remember(movies) { movies.take(12) }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(visibleMovies, key = { it.id }) { movie ->
                                        MoviePosterCard(
                                            item = movie,
                                            onClick = { onPlayItem(movie) },
                                            modifier = Modifier.width(134.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Verified User & Critic Testimonials
            item(key = "verified_testimonials") {
                VerifiedTestimonialsSection()
            }

            // Share & Earn Coins promo card
            item(key = "share_promo") {
                SharePromoCard(
                    onShareClick = onShareApp,
                    onRewardsClick = onOpenRewards,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        VibeTopBar(
            title = channelName,
            isAdmin = isAdmin,
            coinBalance = coins,
            onCoinsClick = onOpenRewards,
            onShareClick = onShareApp,
            onAdvertiseClick = onOpenAdvertise,
            onAdminClick = onOpenAdmin,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        ScreenVerticalScrollbar(
            listState = listState,
            topPadding = 86.dp,
            bottomPadding = 84.dp,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun FeaturedStoryGridCard(
    series: DramaSeries,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val castNames = SampleDramaSeries.castNamesFor(series.id)
    Box(
        modifier = modifier
            .aspectRatio(3f / 4f)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("featured_story_card_${series.id}"),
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
                            0.0f to Color.Black.copy(alpha = 0.38f),
                            0.42f to Color.Transparent,
                            0.68f to Color.Black.copy(alpha = 0.55f),
                            1.0f to Color.Black.copy(alpha = 0.94f),
                        )
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (!series.badge.isNullOrBlank()) {
                val isHot = series.badge.equals("HOT", true) || series.badge.equals("TOP", true)
                PillBadge(
                    text = series.badge.uppercase(),
                    containerColor = if (isHot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                    contentColor = if (isHot) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onTertiary,
                )
            } else {
                Spacer(Modifier.width(1.dp))
            }
            PillBadge(
                text = if (castNames != null) stringResource(R.string.badge_ai_cast) else "${series.episodeCount} EPS",
                containerColor = Color.Black.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (castNames != null) {
                Text(
                    text = castNames,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${series.genre} • ${series.episodeCount} Eps",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!series.rating.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = series.rating,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSeriesCard(
    series: DramaSeries,
    saved: Boolean,
    onWatchClick: () -> Unit,
    onToggleSave: () -> Unit,
    onShare: () -> Unit,
) {
    val castLabel = SampleDramaSeries.castLabelFor(series.id)
    HeroFrame(
        imageUrl = series.posterUrl,
        mediaType = MediaType.SERIES,
        title = series.title,
        subtitle = "${series.genre} • ${series.language} • ${series.episodeCount} Episodes (${series.freeEpisodeCount} Free)",
        castLine = castLabel,
        ctaLabel = stringResource(R.string.action_watch_now),
        saved = saved,
        localRes = SampleDramaSeries.localPosterResFor(series.id),
        imageAlignment = BiasAlignment(0f, SampleDramaSeries.posterBiasYFor(series.id)),
        aspectRatio = 16f / 14f,
        badgeContent = {
            PillBadge(
                text = (series.badge ?: "ORIGINAL").uppercase(),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
            PillBadge(
                text = if (castLabel != null) stringResource(R.string.badge_ai_cast) else "REELS",
                containerColor = Color.Black.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        },
        onWatchClick = onWatchClick,
        onToggleSave = onToggleSave,
        onShare = onShare,
    )
}

@Composable
private fun HeroMediaCard(
    item: MediaItem,
    saved: Boolean,
    onWatchClick: () -> Unit,
    onToggleSave: () -> Unit,
    onShare: () -> Unit,
) {
    HeroFrame(
        imageUrl = item.thumbnailUrl,
        mediaType = item.parsedType,
        title = item.title,
        subtitle = listOfNotNull(item.category, item.durationLabel, item.language).joinToString(" • "),
        castLine = null,
        ctaLabel = stringResource(R.string.action_watch_now),
        saved = saved,
        badgeContent = {
            if (item.parsedType == MediaType.LIVE_TV) {
                LivePulseBadge()
            } else {
                PillBadge(
                    text = stringResource(R.string.badge_featured),
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                )
            }
            if (!item.qualityLabel.isNullOrBlank()) {
                PillBadge(
                    text = item.qualityLabel.uppercase(),
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                )
            }
        },
        onWatchClick = onWatchClick,
        onToggleSave = onToggleSave,
        onShare = onShare,
    )
}

@Composable
private fun HeroFrame(
    imageUrl: String?,
    mediaType: MediaType,
    title: String,
    subtitle: String,
    castLine: String?,
    ctaLabel: String,
    saved: Boolean,
    badgeContent: @Composable () -> Unit,
    onWatchClick: () -> Unit,
    onToggleSave: () -> Unit,
    onShare: () -> Unit,
    @DrawableRes localRes: Int? = null,
    imageAlignment: Alignment = Alignment.Center,
    aspectRatio: Float = 16f / 11f,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onWatchClick)
            .testTag("hero_showcase_card"),
    ) {
        MediaPosterImage(
            url = imageUrl,
            mediaType = mediaType,
            contentDescription = title,
            localRes = localRes,
            alignment = imageAlignment,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.18f),
                            0.46f to Color.Black.copy(alpha = 0.25f),
                            0.74f to Color.Black.copy(alpha = 0.72f),
                            1.0f to Color.Black.copy(alpha = 0.95f),
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                badgeContent()
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!castLine.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = castLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.84f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onWatchClick,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.testTag("hero_watch_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(ctaLabel, fontWeight = FontWeight.Bold)
                }
                Surface(color = Color.White.copy(alpha = 0.14f), shape = RoundedCornerShape(14.dp)) {
                    IconButton(onClick = onToggleSave, modifier = Modifier.testTag("hero_save_button")) {
                        Icon(
                            imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = stringResource(R.string.cd_toggle_watchlist),
                            tint = if (saved) MaterialTheme.colorScheme.secondary else Color.White,
                        )
                    }
                }
                Surface(color = Color.White.copy(alpha = 0.14f), shape = RoundedCornerShape(14.dp)) {
                    IconButton(onClick = onShare, modifier = Modifier.testTag("hero_share_button")) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.cd_share_item), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLinkBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 2000) onValueChange(it) },
            placeholder = {
                Text(
                    stringResource(R.string.quick_link_placeholder),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (value.isNotBlank()) onSubmit() }),
            modifier = Modifier
                .weight(1f)
                .testTag("quick_link_input"),
        )
        Button(
            onClick = onSubmit,
            enabled = value.isNotBlank(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .height(54.dp)
                .testTag("quick_link_play_button"),
        ) {
            Text(stringResource(R.string.quick_link_play), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SharePromoCard(
    onShareClick: () -> Unit,
    onRewardsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surfaceContainer,
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.share_banner_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        PillBadge(
                            text = "+30 COINS",
                            containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                            contentColor = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.share_banner_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onShareClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_share_promo_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_share))
                }
                Surface(
                    onClick = onRewardsClick,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("home_open_rewards_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.MonetizationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Text("Rewards", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
