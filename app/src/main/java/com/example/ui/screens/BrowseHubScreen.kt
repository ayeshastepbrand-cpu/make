package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.ScreenVerticalScrollbar
import com.example.data.AdBanner
import com.example.data.AdPlacement
import com.example.data.DramaSeries
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.SampleDramaSeries
import com.example.data.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MoviePosterCard
import com.example.ui.components.SeriesPosterCard
import com.example.ui.components.SponsoredBannerCard
import com.example.ui.components.VibeTopBar

enum class BrowseSegment(val label: String) {
    SHOWS("Shows"),
    MOVIES("Movies"),
}

@Composable
fun BrowseHubScreen(
    selectedSegment: BrowseSegment,
    onSelectSegment: (BrowseSegment) -> Unit,
    publishedSeries: List<DramaSeries>,
    mediaState: UiState<List<MediaItem>>,
    adBanners: List<AdBanner>,
    coins: Long,
    isAdmin: Boolean,
    onOpenSeries: (String) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onOpenBanner: (AdBanner) -> Unit,
    onOpenRewards: () -> Unit,
    onShareApp: () -> Unit,
    onOpenAdvertise: () -> Unit,
    onOpenAdmin: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedGenre by rememberSaveable(selectedSegment) { mutableStateOf("All") }
    var includeSampleShows by rememberSaveable { mutableStateOf(true) }

    val mergedSeries = remember(publishedSeries, includeSampleShows) {
        SampleDramaSeries.mergeWithPublished(publishedSeries, includeSamples = includeSampleShows)
    }
    val moviesBanner = adBanners.firstOrNull {
        it.parsedPlacement == AdPlacement.MOVIES || it.parsedPlacement == AdPlacement.ALL
    }

    val gridState = rememberLazyGridState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 148.dp),
            contentPadding = PaddingValues(top = 84.dp, start = 16.dp, end = 16.dp, bottom = 84.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        BrowseSegment.entries.forEachIndexed { index, seg ->
                            SegmentedButton(
                                selected = selectedSegment == seg,
                                onClick = { onSelectSegment(seg) },
                                shape = SegmentedButtonDefaults.itemShape(index, BrowseSegment.entries.size),
                                modifier = Modifier.testTag("browse_segment_${seg.name.lowercase()}"),
                            ) {
                                Text(seg.label, maxLines = 1)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { if (it.length <= 80) query = it },
                        placeholder = { Text("Search ${selectedSegment.label.lowercase()}…", style = MaterialTheme.typography.bodyMedium) },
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
                            .testTag("browse_search_input"),
                    )

                    val categories = when (selectedSegment) {
                        BrowseSegment.SHOWS -> {
                            val dyn = mergedSeries.map { it.genre }.distinct()
                            SampleDramaSeries.preferredGenres.filter { p -> p == "All" || dyn.any { it.equals(p, true) } } +
                                dyn.filter { d -> SampleDramaSeries.preferredGenres.none { it.equals(d, true) } }.sorted()
                        }
                        BrowseSegment.MOVIES -> {
                            val list = (mediaState as? UiState.Success)?.data.orEmpty().filter { it.isMovieCatalogItem }
                            listOf("All") + list.map { it.category }.distinct().sorted()
                        }
                    }

                    if (categories.size > 1 || (selectedSegment == BrowseSegment.SHOWS && publishedSeries.isNotEmpty())) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categories) { cat ->
                                FilterChip(
                                    selected = selectedGenre == cat,
                                    onClick = { selectedGenre = cat },
                                    label = { Text(cat) },
                                )
                            }
                            if (selectedSegment == BrowseSegment.SHOWS && publishedSeries.isNotEmpty()) {
                                item {
                                    FilterChip(
                                        selected = includeSampleShows,
                                        onClick = { includeSampleShows = !includeSampleShows },
                                        label = { Text(stringResource(R.string.live_badge_samples_chip)) },
                                    )
                                }
                            }
                        }
                    }

                    if (selectedSegment == BrowseSegment.MOVIES && moviesBanner != null) {
                        SponsoredBannerCard(banner = moviesBanner, onClick = { onOpenBanner(moviesBanner) })
                    }
                }
            }

            val q = query.trim().lowercase()
            when (selectedSegment) {
                BrowseSegment.SHOWS -> {
                    val filtered = mergedSeries.filter { show ->
                        (selectedGenre == "All" || show.genre.equals(selectedGenre, true)) &&
                            (q.isEmpty() || show.title.lowercase().contains(q) || show.genre.lowercase().contains(q) || show.language.lowercase().contains(q))
                    }
                    if (filtered.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyStateCard(
                                icon = Icons.Filled.AutoAwesomeMotion,
                                title = "No matching shows",
                                body = "Try another genre or clear your search to explore all micro-dramas.",
                                actionLabel = "Reset Filters",
                                onActionClick = {
                                    query = ""
                                    selectedGenre = "All"
                                },
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { show ->
                            SeriesPosterCard(
                                series = show,
                                showSampleBadge = true,
                                onClick = { onOpenSeries(show.id) },
                            )
                        }
                    }
                }

                BrowseSegment.MOVIES -> {
                    when (mediaState) {
                        is UiState.Loading -> {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        is UiState.Error -> {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                EmptyStateCard(
                                    icon = Icons.Filled.Movie,
                                    title = "Unable to load",
                                    body = mediaState.message,
                                )
                            }
                        }
                        is UiState.Success -> {
                            val typed = mediaState.data.filter { it.isMovieCatalogItem }
                            val filtered = typed.filter { item ->
                                (selectedGenre == "All" || item.category.equals(selectedGenre, true)) &&
                                    (q.isEmpty() || item.title.lowercase().contains(q) || item.category.lowercase().contains(q))
                            }
                            if (filtered.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    EmptyStateCard(
                                        icon = Icons.Filled.Movie,
                                        title = stringResource(R.string.empty_movies_title),
                                        body = if (isAdmin) "Add links from Admin Studio to populate this section." else "New titles will appear here once published.",
                                        actionLabel = if (isAdmin && typed.isEmpty()) stringResource(R.string.admin_title) else null,
                                        onActionClick = if (isAdmin && typed.isEmpty()) onOpenAdmin else null,
                                    )
                                }
                            } else {
                                items(filtered, key = { it.id }) { item ->
                                    MoviePosterCard(item = item, onClick = { onPlayItem(item) })
                                }
                            }
                        }
                    }
                }
            }
        }

        VibeTopBar(
            title = stringResource(R.string.nav_browse),
            showBrandLogo = false,
            isAdmin = isAdmin,
            coinBalance = coins,
            onCoinsClick = onOpenRewards,
            onShareClick = onShareApp,
            onAdvertiseClick = onOpenAdvertise,
            onAdminClick = onOpenAdmin,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        ScreenVerticalScrollbar(
            gridState = gridState,
            topPadding = 86.dp,
            bottomPadding = 84.dp,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}
