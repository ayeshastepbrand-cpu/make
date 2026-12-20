package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdBanner
import com.example.data.AdPlacement
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.SampleLiveChannels
import com.example.data.StreamProxyConfig
import com.example.data.StreamQuality
import com.example.data.UiState
import com.example.data.VideoAdConfig
import com.example.data.isSampleChannel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EqualizerIndicator
import com.example.ui.components.LiveNowPlayingBar
import com.example.ui.components.LivePulseBadge
import com.example.ui.components.LiveTvPlayerViewport
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.PillBadge
import com.example.ui.components.SponsoredBannerCard
import com.example.ui.components.VibeTopBar
import com.example.ui.theme.VibeTVTheme
import java.util.Locale

@Composable
fun LiveTvScreen(
    mediaState: UiState<List<MediaItem>>,
    adBanners: List<AdBanner>,
    savedIds: Set<String>,
    streamQuality: StreamQuality,
    isAdmin: Boolean,
    videoAdConfig: VideoAdConfig = VideoAdConfig(),
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onSelectQuality: (StreamQuality) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onShareApp: () -> Unit,
    onOpenAdvertise: () -> Unit,
    onOpenAdmin: () -> Unit,
    onRecordWatched: (MediaItem) -> Unit = {},
) {
    val publishedLive = remember(mediaState) {
        (mediaState as? UiState.Success)?.data
            ?.filter { it.parsedType == MediaType.LIVE_TV }
            .orEmpty()
    }
    var includeSamplesOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val showSamples = when {
        publishedLive.isEmpty() -> true
        includeSamplesOverride != null -> includeSamplesOverride == true
        else -> publishedLive.size < 3
    }

    val allChannels = remember(publishedLive, showSamples) {
        SampleLiveChannels.mergeWithPublished(publishedLive, includeSamples = showSamples)
    }
    val channelNumbers = remember(allChannels) {
        allChannels.mapIndexed { index, item -> item.id to (index + 1) }.toMap()
    }
    val categories = remember(allChannels) {
        SampleLiveChannels.orderedCategories(allChannels)
    }
    val categoryCounts = remember(allChannels) {
        val counts = mutableMapOf("All" to allChannels.size)
        allChannels.forEach { item ->
            val key = item.category.trim().ifBlank { "General" }
            counts[key] = (counts[key] ?: 0) + 1
        }
        counts
    }

    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var gridMode by rememberSaveable { mutableStateOf(false) }
    var activeChannelId by rememberSaveable { mutableStateOf(allChannels.firstOrNull()?.id.orEmpty()) }

    // Keep selectedCategory valid when toggling samples off
    LaunchedEffect(categories) {
        if (categories.none { it.equals(selectedCategory, ignoreCase = true) }) {
            selectedCategory = "All"
        }
    }

    val filteredChannels = remember(allChannels, selectedCategory, query) {
        val q = query.trim().lowercase(Locale.US)
        allChannels.filter { item ->
            val matchesCategory = selectedCategory.equals("All", ignoreCase = true) ||
                item.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase(Locale.US).contains(q) ||
                item.category.lowercase(Locale.US).contains(q) ||
                (item.language?.lowercase(Locale.US)?.contains(q) == true) ||
                (item.description?.lowercase(Locale.US)?.contains(q) == true)
            matchesCategory && matchesQuery
        }
    }

    val activeChannel = remember(allChannels, activeChannelId) {
        allChannels.firstOrNull { it.id == activeChannelId } ?: allChannels.firstOrNull()
    }

    LaunchedEffect(activeChannel?.id) {
        val resolved = activeChannel ?: return@LaunchedEffect
        if (activeChannelId != resolved.id) {
            activeChannelId = resolved.id
        }
    }

    val liveBanner = remember(adBanners) {
        adBanners.firstOrNull { it.parsedPlacement == AdPlacement.LIVE_TV || it.parsedPlacement == AdPlacement.ALL }
    }

    fun selectChannel(channel: MediaItem) {
        if (activeChannel?.id == channel.id) {
            onPlayItem(channel)
        } else {
            activeChannelId = channel.id
            onRecordWatched(channel)
        }
    }

    fun zapChannel(delta: Int) {
        val list = if (filteredChannels.size > 1) filteredChannels else allChannels
        if (list.size <= 1) return
        val currentIdx = list.indexOfFirst { it.id == activeChannel?.id }.takeIf { it >= 0 } ?: 0
        val nextIdx = (currentIdx + delta).mod(list.size)
        val next = list[nextIdx]
        activeChannelId = next.id
        onRecordWatched(next)
    }

    fun cycleQuality() {
        val entries = StreamQuality.entries
        val next = entries[(entries.indexOf(streamQuality) + 1) % entries.size]
        onSelectQuality(next)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        VibeTopBar(
            title = stringResource(R.string.nav_live_tv),
            showBrandLogo = false,
            isAdmin = isAdmin,
            onShareClick = onShareApp,
            onAdvertiseClick = onOpenAdvertise,
            onAdminClick = onOpenAdmin,
        )

        if (mediaState is UiState.Loading) {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val useSplitLayout = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxHeight < 500.dp)

            if (useSplitLayout) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                            .padding(start = 16.dp, top = 8.dp, bottom = 16.dp, end = 8.dp),
                    ) {
                        if (activeChannel != null) {
                            LiveTvPlayerViewport(
                                channel = activeChannel,
                                channelNumber = channelNumbers[activeChannel.id] ?: 1,
                                streamQuality = streamQuality,
                                hasMultipleChannels = allChannels.size > 1,
                                videoAdConfig = videoAdConfig,
                                streamProxyConfig = streamProxyConfig,
                                onPreviousChannel = { zapChannel(-1) },
                                onNextChannel = { zapChannel(1) },
                                onOpenFullscreen = { onPlayItem(activeChannel) },
                                modifier = Modifier.clip(MaterialTheme.shapes.medium),
                            )
                            Spacer(Modifier.height(10.dp))
                            LiveNowPlayingBar(
                                channel = activeChannel,
                                saved = activeChannel.id in savedIds,
                                streamQuality = streamQuality,
                                onCycleQuality = ::cycleQuality,
                                onToggleWatchlist = { onToggleWatchlist(activeChannel) },
                                onShare = { onShareItem(activeChannel) },
                                modifier = Modifier.clip(MaterialTheme.shapes.medium),
                            )
                        }
                    }

                    LiveChannelGuidePane(
                        filteredChannels = filteredChannels,
                        channelNumbers = channelNumbers,
                        activeChannelId = activeChannel?.id.orEmpty(),
                        savedIds = savedIds,
                        categories = categories,
                        categoryCounts = categoryCounts,
                        selectedCategory = selectedCategory,
                        searchExpanded = searchExpanded,
                        query = query,
                        gridMode = gridMode,
                        hasPublishedChannels = publishedLive.isNotEmpty(),
                        showingSamples = showSamples,
                        hasCatalogError = mediaState is UiState.Error,
                        isAdmin = isAdmin,
                        banner = liveBanner,
                        onSelectCategory = { selectedCategory = it },
                        onToggleSearch = {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) query = ""
                        },
                        onQueryChange = { query = it },
                        onToggleGridMode = { gridMode = !gridMode },
                        onToggleSamples = { includeSamplesOverride = !showSamples },
                        onResetFilters = {
                            selectedCategory = "All"
                            query = ""
                        },
                        onSelectChannel = ::selectChannel,
                        onToggleWatchlist = onToggleWatchlist,
                        onOpenBanner = onOpenBanner,
                        onOpenAdmin = onOpenAdmin,
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (activeChannel != null) {
                        LiveTvPlayerViewport(
                            channel = activeChannel,
                            channelNumber = channelNumbers[activeChannel.id] ?: 1,
                            streamQuality = streamQuality,
                            hasMultipleChannels = allChannels.size > 1,
                            videoAdConfig = videoAdConfig,
                            streamProxyConfig = streamProxyConfig,
                            onPreviousChannel = { zapChannel(-1) },
                            onNextChannel = { zapChannel(1) },
                            onOpenFullscreen = { onPlayItem(activeChannel) },
                        )
                        LiveNowPlayingBar(
                            channel = activeChannel,
                            saved = activeChannel.id in savedIds,
                            streamQuality = streamQuality,
                            onCycleQuality = ::cycleQuality,
                            onToggleWatchlist = { onToggleWatchlist(activeChannel) },
                            onShare = { onShareItem(activeChannel) },
                        )
                    }

                    LiveChannelGuidePane(
                        filteredChannels = filteredChannels,
                        channelNumbers = channelNumbers,
                        activeChannelId = activeChannel?.id.orEmpty(),
                        savedIds = savedIds,
                        categories = categories,
                        categoryCounts = categoryCounts,
                        selectedCategory = selectedCategory,
                        searchExpanded = searchExpanded,
                        query = query,
                        gridMode = gridMode,
                        hasPublishedChannels = publishedLive.isNotEmpty(),
                        showingSamples = showSamples,
                        hasCatalogError = mediaState is UiState.Error,
                        isAdmin = isAdmin,
                        banner = liveBanner,
                        onSelectCategory = { selectedCategory = it },
                        onToggleSearch = {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) query = ""
                        },
                        onQueryChange = { query = it },
                        onToggleGridMode = { gridMode = !gridMode },
                        onToggleSamples = { includeSamplesOverride = !showSamples },
                        onResetFilters = {
                            selectedCategory = "All"
                            query = ""
                        },
                        onSelectChannel = ::selectChannel,
                        onToggleWatchlist = onToggleWatchlist,
                        onOpenBanner = onOpenBanner,
                        onOpenAdmin = onOpenAdmin,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveChannelGuidePane(
    filteredChannels: List<MediaItem>,
    channelNumbers: Map<String, Int>,
    activeChannelId: String,
    savedIds: Set<String>,
    categories: List<String>,
    categoryCounts: Map<String, Int>,
    selectedCategory: String,
    searchExpanded: Boolean,
    query: String,
    gridMode: Boolean,
    hasPublishedChannels: Boolean,
    showingSamples: Boolean,
    hasCatalogError: Boolean,
    isAdmin: Boolean,
    banner: AdBanner?,
    onSelectCategory: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleGridMode: () -> Unit,
    onToggleSamples: () -> Unit,
    onResetFilters: () -> Unit,
    onSelectChannel: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onOpenAdmin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // Category filter chip strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(categories, key = { it }) { category ->
                val selected = selectedCategory.equals(category, ignoreCase = true)
                val count = categoryCounts[category] ?: categoryCounts.entries
                    .firstOrNull { it.key.equals(category, ignoreCase = true) }?.value ?: 0
                val slug = category.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    leadingIcon = {
                        Icon(
                            imageVector = categoryIconFor(category),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = if (category == "All") "$category ($count)" else category,
                            maxLines = 1,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    ),
                    modifier = Modifier.testTag("live_category_chip_$slug"),
                )
            }
        }

        // Channel Guide header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.live_channel_guide),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            PillBadge(
                text = stringResource(R.string.live_on_air_count, filteredChannels.size),
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.weight(1f))
            if (hasPublishedChannels) {
                FilterChip(
                    selected = showingSamples,
                    onClick = onToggleSamples,
                    label = { Text(stringResource(R.string.live_badge_samples_chip), style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("live_samples_toggle"),
                )
            }
            IconButton(
                onClick = onToggleSearch,
                modifier = Modifier.testTag("live_search_toggle"),
            ) {
                Icon(
                    imageVector = if (searchExpanded) Icons.Filled.Clear else Icons.Filled.Search,
                    contentDescription = stringResource(R.string.cd_toggle_search),
                    tint = if (searchExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onToggleGridMode,
                modifier = Modifier.testTag("live_view_mode_toggle"),
            ) {
                Icon(
                    imageVector = if (gridMode) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                    contentDescription = stringResource(R.string.cd_toggle_view_mode),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AnimatedVisibility(visible = searchExpanded) {
            OutlinedTextField(
                value = query,
                onValueChange = { if (it.length <= 80) onQueryChange(it) },
                placeholder = { Text(stringResource(R.string.live_search_placeholder), style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("live_search_input"),
            )
        }

        val columns = if (gridMode) GridCells.Adaptive(minSize = 172.dp) else GridCells.Fixed(1)
        val gridState = rememberLazyGridState()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = columns,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
            if (hasCatalogError) {
                item(key = "catalog_error_note", span = { GridItemSpan(maxLineSpan) }) {
                    InfoStrip(
                        text = stringResource(R.string.live_catalog_error_fallback),
                        accent = MaterialTheme.colorScheme.secondary,
                    )
                }
            } else if (!hasPublishedChannels && isAdmin) {
                item(key = "admin_sample_note", span = { GridItemSpan(maxLineSpan) }) {
                    InfoStrip(
                        text = stringResource(R.string.live_sample_banner_admin),
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenAdmin,
                    )
                }
            }

            if (banner != null) {
                item(key = "live_banner_${banner.id}", span = { GridItemSpan(maxLineSpan) }) {
                    SponsoredBannerCard(banner = banner, onClick = { onOpenBanner(banner) })
                }
            }

            if (filteredChannels.isEmpty()) {
                item(key = "empty_filtered", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyStateCard(
                        icon = Icons.Filled.LiveTv,
                        title = stringResource(R.string.live_empty_filter_title),
                        body = stringResource(R.string.live_empty_filter_body),
                        actionLabel = stringResource(R.string.live_reset_filters),
                        onActionClick = onResetFilters,
                        modifier = Modifier.testTag("live_reset_filters_button"),
                    )
                }
            } else if (gridMode) {
                items(filteredChannels, key = { it.id }) { channel ->
                    LiveGuideGridCard(
                        channel = channel,
                        channelNumber = channelNumbers[channel.id] ?: 1,
                        selected = channel.id == activeChannelId,
                        onClick = { onSelectChannel(channel) },
                    )
                }
            } else {
                items(filteredChannels, key = { it.id }) { channel ->
                    LiveGuideRowCard(
                        channel = channel,
                        channelNumber = channelNumbers[channel.id] ?: 1,
                        selected = channel.id == activeChannelId,
                        saved = channel.id in savedIds,
                        onClick = { onSelectChannel(channel) },
                        onToggleWatchlist = { onToggleWatchlist(channel) },
                    )
                }
            }
            }

            com.example.ui.components.ScreenVerticalScrollbar(
                gridState = gridState,
                topPadding = 12.dp,
                bottomPadding = 78.dp,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun LiveGuideRowCard(
    channel: MediaItem,
    channelNumber: Int,
    selected: Boolean,
    saved: Boolean,
    onClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(180),
        label = "row_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(180),
        label = "row_border",
    )

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("live_guide_row_${channel.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = String.format(Locale.US, "%02d", channelNumber),
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(24.dp),
            )

            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                MediaPosterImage(
                    url = channel.thumbnailUrl,
                    mediaType = MediaType.LIVE_TV,
                    contentDescription = channel.title,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        EqualizerIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = channel.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        PillBadge(
                            text = stringResource(R.string.live_badge_watching),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        channel.category,
                        channel.language,
                        channel.qualityLabel,
                        if (channel.isSampleChannel()) stringResource(R.string.live_badge_sample) else null,
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onToggleWatchlist,
                modifier = Modifier.testTag("live_row_save_${channel.id}"),
            ) {
                Icon(
                    imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = stringResource(R.string.cd_toggle_watchlist),
                    tint = if (saved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveGuideGridCard(
    channel: MediaItem,
    channelNumber: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("live_guide_grid_${channel.id}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f),
            ) {
                MediaPosterImage(
                    url = channel.thumbnailUrl,
                    mediaType = MediaType.LIVE_TV,
                    contentDescription = channel.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected) {
                        LivePulseBadge()
                    } else {
                        PillBadge(
                            text = String.format(Locale.US, "CH %02d", channelNumber),
                            containerColor = Color.Black.copy(alpha = 0.7f),
                            contentColor = Color.White,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        EqualizerIndicator(color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = channel.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(channel.category, channel.language).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun InfoStrip(
    text: String,
    accent: Color,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun categoryIconFor(category: String): ImageVector = when (category.lowercase(Locale.US)) {
    "all" -> Icons.Filled.GridView
    "entertainment" -> Icons.Filled.AutoAwesome
    "news" -> Icons.Filled.Newspaper
    "movies" -> Icons.Filled.Movie
    "sports" -> Icons.Filled.SportsSoccer
    "documentary" -> Icons.Filled.Public
    "kids" -> Icons.Filled.ChildCare
    "music" -> Icons.Filled.MusicNote
    else -> Icons.Filled.LiveTv
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C10, widthDp = 390, heightDp = 844)
@Composable
private fun LiveTvScreenPreview() {
    VibeTVTheme {
        LiveTvScreen(
            mediaState = UiState.Success(emptyList()),
            adBanners = emptyList(),
            savedIds = setOf(SampleLiveChannels.channels.first().id),
            streamQuality = StreamQuality.AUTO,
            isAdmin = false,
            onSelectQuality = {},
            onPlayItem = {},
            onToggleWatchlist = {},
            onShareItem = {},
            onOpenBanner = {},
            onShareApp = {},
            onOpenAdvertise = {},
            onOpenAdmin = {},
        )
    }
}
