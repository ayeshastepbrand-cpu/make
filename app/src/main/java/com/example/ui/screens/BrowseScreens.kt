package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.AdBanner
import com.example.data.AdPlacement
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.SampleDramaSeries
import com.example.data.StreamQuality
import com.example.data.UiState
import com.example.data.UserWallet
import com.example.data.WatchHistoryEntry
import com.example.data.WatchlistEntry
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.MoviePosterCard
import com.example.ui.components.PillBadge
import com.example.ui.components.SponsoredBannerCard
import com.example.ui.components.VibeTopBar

@Composable
fun MoviesScreen(
    mediaState: UiState<List<MediaItem>>,
    adBanners: List<AdBanner>,
    isAdmin: Boolean,
    onPlayItem: (MediaItem) -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onShareApp: () -> Unit,
    onOpenAdvertise: () -> Unit,
    onOpenAdmin: () -> Unit,
) {
    MediaCatalogGridScreen(
        screenTitle = stringResource(R.string.nav_movies),
        mediaType = MediaType.MOVIE,
        mediaState = mediaState,
        banner = adBanners.firstOrNull { it.parsedPlacement == AdPlacement.MOVIES || it.parsedPlacement == AdPlacement.ALL },
        isAdmin = isAdmin,
        minColumnWidth = 148,
        emptyIcon = Icons.Filled.Movie,
        emptyTitle = stringResource(R.string.empty_movies_title),
        emptyBody = if (isAdmin) "Paste a movie link in Admin Studio and tap Auto-Fetch to add it instantly." else "Movies and shows will appear here once published.",
        onItemClick = onPlayItem,
        onOpenBanner = onOpenBanner,
        onShareApp = onShareApp,
        onOpenAdvertise = onOpenAdvertise,
        onOpenAdmin = onOpenAdmin,
    )
}

@Composable
private fun MediaCatalogGridScreen(
    screenTitle: String,
    mediaType: MediaType,
    mediaState: UiState<List<MediaItem>>,
    banner: AdBanner?,
    isAdmin: Boolean,
    minColumnWidth: Int,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyBody: String,
    headerNote: String? = null,
    onItemClick: (MediaItem) -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onShareApp: () -> Unit,
    onOpenAdvertise: () -> Unit,
    onOpenAdmin: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }

    Box(modifier = Modifier.fillMaxSize()) {
        when (mediaState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            is UiState.Error -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = 96.dp, start = 16.dp, end = 16.dp)
                ) {
                    EmptyStateCard(icon = emptyIcon, title = "Unable to load", body = mediaState.message)
                }
            }

            is UiState.Success -> {
                val typed = mediaState.data.filter { it.isSupportedMediaType && it.parsedType == mediaType }
                val categories = remember(typed) {
                    listOf("All") + typed.map { it.category }.distinct().sorted()
                }
                val filtered = remember(typed, query, selectedCategory) {
                    val q = query.trim().lowercase()
                    typed.filter { item ->
                        (selectedCategory == "All" || item.category.equals(selectedCategory, ignoreCase = true)) &&
                            (q.isEmpty() || item.title.lowercase().contains(q) || item.category.lowercase().contains(q))
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = minColumnWidth.dp),
                    contentPadding = PaddingValues(top = 86.dp, start = 16.dp, end = 16.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { if (it.length <= 80) query = it },
                                placeholder = { Text("Search $screenTitle…", style = MaterialTheme.typography.bodyMedium) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { query = "" }) {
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
                                    .testTag("search_${mediaType.name.lowercase()}"),
                            )

                            if (categories.size > 1) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(categories) { cat ->
                                        FilterChip(
                                            selected = selectedCategory == cat,
                                            onClick = { selectedCategory = cat },
                                            label = { Text(cat) },
                                        )
                                    }
                                }
                            }

                            if (!headerNote.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = headerNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }

                            if (banner != null) {
                                SponsoredBannerCard(banner = banner, onClick = { onOpenBanner(banner) })
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyStateCard(
                                icon = emptyIcon,
                                title = emptyTitle,
                                body = emptyBody,
                                actionLabel = if (isAdmin && typed.isEmpty()) stringResource(R.string.admin_title) else null,
                                onActionClick = if (isAdmin && typed.isEmpty()) onOpenAdmin else null,
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { item ->
                            MoviePosterCard(item = item, onClick = { onItemClick(item) })
                        }
                    }
                }
            }
        }

        VibeTopBar(
            title = screenTitle,
            showBrandLogo = false,
            isAdmin = isAdmin,
            onShareClick = onShareApp,
            onAdvertiseClick = onOpenAdvertise,
            onAdminClick = onOpenAdmin,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
fun LibraryScreen(
    displayName: String?,
    email: String?,
    photoUrl: String? = null,
    profileSyncError: String? = null,
    onRetryProfileSync: () -> Unit = {},
    isAdmin: Boolean,
    wallet: UserWallet,
    unlockedCount: Int,
    streamQuality: StreamQuality,
    watchlist: List<WatchlistEntry>,
    history: List<WatchHistoryEntry>,
    onSelectQuality: (StreamQuality) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onOpenSeries: (String) -> Unit,
    onOpenRewards: () -> Unit,
    onOpenAdmin: () -> Unit,
    onShareApp: () -> Unit,
    onOpenAdvertise: () -> Unit,
    onSignOut: () -> Unit,
) {
    val listState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 86.dp, start = 16.dp, end = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Profile card
            item(key = "profile") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp),
                                )
                                if (!photoUrl.isNullOrBlank()) {
                                    val avatarContext = LocalContext.current
                                    val avatarRequest = remember(avatarContext, photoUrl) {
                                        ImageRequest.Builder(avatarContext)
                                            .data(photoUrl)
                                            .size(168)
                                            .precision(coil.size.Precision.INEXACT)
                                            .crossfade(false)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = avatarRequest,
                                        contentDescription = displayName ?: "Profile picture",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = displayName?.ifBlank { "Viewer" } ?: "Viewer",
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isAdmin) {
                                        PillBadge(
                                            text = "ADMIN",
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary,
                                        )
                                    }
                                }
                                if (!email.isNullOrBlank()) {
                                    Text(
                                        text = email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.profile_google_verified),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        if (profileSyncError != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = profileSyncError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedButton(
                                        onClick = onRetryProfileSync,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("profile_retry_sync_button"),
                                    ) {
                                        Text(stringResource(R.string.profile_sync_retry))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Coins & Daily Check-In card
            item(key = "wallet_card") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable(onClick = onOpenRewards)
                        .testTag("library_rewards_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.MonetizationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(26.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "${wallet.coins} Reward Coins",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (wallet.streak > 0L) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        Text("${wallet.streak}d", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Text(
                                text = "$unlockedCount episodes unlocked • Tap for daily check-in & bonus tasks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            // Admin Studio launch card
            if (isAdmin) {
                item(key = "admin_card") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .clickable(onClick = onOpenAdmin)
                            .testTag("library_admin_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(30.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.admin_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Auto-import movie & TV links, manage ads, and edit share copy.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }

            // Data Saver / Stream quality selector
            item(key = "quality") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                            Text("Streaming Quality", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Videos load directly on your phone. Choose Data Saver on mobile networks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }

            // Quick Share & Advertise actions
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onShareApp,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("library_share_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share))
                    }
                    OutlinedButton(
                        onClick = onOpenAdvertise,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("library_advertise_button"),
                    ) {
                        Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Advertise")
                    }
                }
            }

            // Watchlist
            item(key = "watchlist") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.section_watchlist), style = MaterialTheme.typography.titleLarge)
                    }
                    val visibleWatchlist = watchlist.filter { MediaType.isSupportedRaw(it.mediaType) }
                    if (visibleWatchlist.isEmpty()) {
                        Text(
                            text = stringResource(R.string.empty_watchlist_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(visibleWatchlist, key = { it.id }) { entry ->
                                val item = entry.toPlayableMediaItem()
                                val localPoster = if (item.parsedType == MediaType.SERIES) {
                                    SampleDramaSeries.localPosterResFor(item.id)
                                } else null
                                CompactMediaRowCard(
                                    title = entry.title,
                                    subtitle = entry.category ?: item.parsedType.label,
                                    thumbnailUrl = entry.thumbnailUrl,
                                    mediaType = item.parsedType,
                                    localPosterRes = localPoster,
                                    posterAlignment = if (item.parsedType == MediaType.SERIES) {
                                        BiasAlignment(0f, SampleDramaSeries.posterBiasYFor(item.id))
                                    } else Alignment.Center,
                                    onClick = {
                                        if (item.parsedType == MediaType.SERIES) onOpenSeries(item.id)
                                        else onPlayItem(item)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Recently watched
            item(key = "history") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.section_recent), style = MaterialTheme.typography.titleLarge)
                    }
                    val visibleHistory = history.filter { MediaType.isSupportedRaw(it.mediaType) }
                    if (visibleHistory.isEmpty()) {
                        Text(
                            text = stringResource(R.string.empty_history_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            visibleHistory.take(8).forEach { entry ->
                                val item = entry.toPlayableMediaItem()
                                val localPoster = if (item.parsedType == MediaType.SERIES) {
                                    SampleDramaSeries.localPosterResFor(item.id)
                                } else null
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable {
                                            if (item.parsedType == MediaType.SERIES) onOpenSeries(item.id)
                                            else onPlayItem(item)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        MediaPosterImage(
                                            url = entry.thumbnailUrl,
                                            mediaType = item.parsedType,
                                            contentDescription = entry.title,
                                            localRes = localPoster,
                                            alignment = if (item.parsedType == MediaType.SERIES) {
                                                BiasAlignment(0f, SampleDramaSeries.posterBiasYFor(item.id))
                                            } else Alignment.Center,
                                            modifier = Modifier
                                                .size(width = 72.dp, height = 44.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                entry.category ?: item.parsedType.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sign out
            item(key = "sign_out") {
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_sign_out),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        VibeTopBar(
            title = stringResource(R.string.nav_library),
            showBrandLogo = false,
            isAdmin = isAdmin,
            onShareClick = onShareApp,
            onAdvertiseClick = onOpenAdvertise,
            onAdminClick = onOpenAdmin,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        com.example.ui.components.ScreenVerticalScrollbar(
            listState = listState,
            topPadding = 86.dp,
            bottomPadding = 84.dp,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun CompactMediaRowCard(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    mediaType: MediaType,
    onClick: () -> Unit,
    @androidx.annotation.DrawableRes localPosterRes: Int? = null,
    posterAlignment: Alignment = Alignment.Center,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(164.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Column {
            MediaPosterImage(
                url = thumbnailUrl,
                mediaType = mediaType,
                contentDescription = title,
                localRes = localPosterRes,
                alignment = posterAlignment,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(94.dp),
            )
            Column(modifier = Modifier.padding(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
