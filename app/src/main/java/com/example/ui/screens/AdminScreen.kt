package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdBanner
import com.example.data.AdBannerDraftInput
import com.example.data.AdInquiry
import com.example.data.AppConfig
import com.example.data.DramaEpisode
import com.example.data.DramaEpisodeDraftInput
import com.example.data.DramaSeries
import com.example.data.DramaSeriesDraftInput
import com.example.data.ExtractedLinkMetadata
import com.example.data.InquiryStatus
import com.example.data.MediaDraftInput
import com.example.data.MediaItem
import com.example.data.MediaType
import com.example.data.ParsedM3uChannel
import com.example.data.StreamProxyConfig
import com.example.data.VideoAdConfig
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.PillBadge
import com.example.util.UrlSecurity
import kotlinx.coroutines.flow.Flow

@Composable
fun AdminScreen(
    isAdmin: Boolean,
    initialTab: Int,
    allMedia: List<MediaItem>,
    allBanners: List<AdBanner>,
    inquiries: List<AdInquiry>,
    appConfig: AppConfig,
    fetchingLink: Boolean,
    extractedLink: ExtractedLinkMetadata?,
    busy: Boolean,
    onFetchLink: (String) -> Unit,
    onClearExtracted: () -> Unit,
    onSaveMedia: (MediaDraftInput, () -> Unit) -> Unit,
    onTogglePublished: (MediaItem) -> Unit,
    onToggleFeatured: (MediaItem) -> Unit,
    onDeleteMedia: (MediaItem) -> Unit,
    onImportM3u: (List<ParsedM3uChannel>, () -> Unit) -> Unit,
    onLoadStarterStreams: () -> Unit,
    onSaveBanner: (AdBannerDraftInput, () -> Unit) -> Unit,
    onToggleBanner: (AdBanner) -> Unit,
    onDeleteBanner: (AdBanner) -> Unit,
    onUpdateInquiryStatus: (String, InquiryStatus) -> Unit,
    onSaveConfig: (String, String, String, String?) -> Unit,
    onTestShare: () -> Unit,
    videoAdConfig: VideoAdConfig = VideoAdConfig(),
    onToggleAdsEnabled: (Boolean) -> Unit = {},
    onSaveVideoAdConfig: (VideoAdConfig) -> Unit = {},
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onToggleStreamProxyEnabled: (Boolean) -> Unit = {},
    onSaveStreamProxyConfig: (StreamProxyConfig) -> Unit = {},
    allSeries: List<DramaSeries> = emptyList(),
    observeEpisodesFor: (String) -> Flow<List<DramaEpisode>> = { kotlinx.coroutines.flow.flowOf(emptyList()) },
    onSaveSeries: (DramaSeriesDraftInput, (String) -> Unit) -> Unit = { _, _ -> },
    onToggleSeriesPublished: (DramaSeries) -> Unit = {},
    onDeleteSeries: (DramaSeries) -> Unit = {},
    onSaveEpisode: (DramaEpisodeDraftInput, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
    onDeleteEpisode: (DramaEpisode) -> Unit = {},
    onBack: () -> Unit,
) {
    if (!isAdmin) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    BackHandler(onBack = onBack)

    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    var editingMedia by remember { mutableStateOf<MediaItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        // Top header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_navigate_back))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.admin_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${allMedia.size} items • Ads: ${if (videoAdConfig.enabled) "Yes" else "No"} • ${allBanners.count { it.active }} banners",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        val tabs = listOf(
            stringResource(R.string.admin_tab_import),
            stringResource(R.string.admin_tab_catalog),
            stringResource(R.string.admin_tab_ads),
            stringResource(R.string.admin_tab_promo),
            stringResource(R.string.admin_tab_series),
        )
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            edgePadding = 16.dp,
        ) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("admin_tab_$index"),
                )
            }
        }

        when (selectedTab) {
            0 -> AdminImportTab(
                editingItem = editingMedia,
                fetchingLink = fetchingLink,
                extractedLink = extractedLink,
                busy = busy,
                catalogEmpty = allMedia.isEmpty(),
                onFetchLink = onFetchLink,
                onClearEdit = {
                    editingMedia = null
                    onClearExtracted()
                },
                onSaveMedia = { draft, reset ->
                    onSaveMedia(draft) {
                        editingMedia = null
                        reset()
                    }
                },
                onImportM3u = onImportM3u,
                onLoadStarterStreams = onLoadStarterStreams,
            )

            1 -> AdminCatalogTab(
                items = allMedia,
                onEdit = { item ->
                    editingMedia = item
                    selectedTab = 0
                },
                onTogglePublished = onTogglePublished,
                onToggleFeatured = onToggleFeatured,
                onDelete = onDeleteMedia,
                onLoadStarterStreams = onLoadStarterStreams,
                busy = busy,
            )

            2 -> AdminAdsAndLeadsTab(
                banners = allBanners,
                inquiries = inquiries,
                videoAdConfig = videoAdConfig,
                busy = busy,
                onToggleAdsEnabled = onToggleAdsEnabled,
                onSaveVideoAdConfig = onSaveVideoAdConfig,
                onSaveBanner = onSaveBanner,
                onToggleBanner = onToggleBanner,
                onDeleteBanner = onDeleteBanner,
                onUpdateInquiryStatus = onUpdateInquiryStatus,
            )

            3 -> AdminPromoTab(
                config = appConfig,
                busy = busy,
                onSaveConfig = onSaveConfig,
                onTestShare = onTestShare,
                streamProxyConfig = streamProxyConfig,
                onToggleStreamProxyEnabled = onToggleStreamProxyEnabled,
                onSaveStreamProxyConfig = onSaveStreamProxyConfig,
            )

            4 -> AdminSeriesTab(
                seriesList = allSeries,
                observeEpisodesFor = observeEpisodesFor,
                busy = busy,
                onSaveSeries = onSaveSeries,
                onTogglePublished = onToggleSeriesPublished,
                onDeleteSeries = onDeleteSeries,
                onSaveEpisode = onSaveEpisode,
                onDeleteEpisode = onDeleteEpisode,
            )
        }
    }
}

@Composable
private fun AdminImportTab(
    editingItem: MediaItem?,
    fetchingLink: Boolean,
    extractedLink: ExtractedLinkMetadata?,
    busy: Boolean,
    catalogEmpty: Boolean,
    onFetchLink: (String) -> Unit,
    onClearEdit: () -> Unit,
    onSaveMedia: (MediaDraftInput, () -> Unit) -> Unit,
    onImportM3u: (List<ParsedM3uChannel>, () -> Unit) -> Unit,
    onLoadStarterStreams: () -> Unit,
) {
    var pasteUrl by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var mediaType by rememberSaveable { mutableStateOf(MediaType.MOVIE) }
    var category by rememberSaveable { mutableStateOf("General") }
    var streamUrl by rememberSaveable { mutableStateOf("") }
    var sourcePageUrl by rememberSaveable { mutableStateOf("") }
    var thumbnailUrl by rememberSaveable { mutableStateOf("") }
    var durationLabel by rememberSaveable { mutableStateOf("") }
    var qualityLabel by rememberSaveable { mutableStateOf("HD") }
    var language by rememberSaveable { mutableStateOf("") }
    var featured by rememberSaveable { mutableStateOf(false) }
    var published by rememberSaveable { mutableStateOf(true) }

    fun resetFields() {
        pasteUrl = ""
        title = ""
        description = ""
        mediaType = MediaType.MOVIE
        category = "General"
        streamUrl = ""
        sourcePageUrl = ""
        thumbnailUrl = ""
        durationLabel = ""
        qualityLabel = "HD"
        language = ""
        featured = false
        published = true
    }

    LaunchedEffect(editingItem?.id) {
        if (editingItem != null) {
            title = editingItem.title
            description = editingItem.description.orEmpty()
            mediaType = editingItem.parsedType
            category = editingItem.category
            streamUrl = editingItem.streamUrl
            sourcePageUrl = editingItem.sourcePageUrl.orEmpty()
            thumbnailUrl = editingItem.thumbnailUrl.orEmpty()
            durationLabel = editingItem.durationLabel.orEmpty()
            qualityLabel = editingItem.qualityLabel.orEmpty()
            language = editingItem.language.orEmpty()
            featured = editingItem.featured
            published = editingItem.published
        }
    }

    LaunchedEffect(extractedLink) {
        if (extractedLink != null) {
            title = extractedLink.title
            description = extractedLink.description
            mediaType = extractedLink.suggestedType
            category = extractedLink.suggestedCategory
            streamUrl = extractedLink.streamUrl
            sourcePageUrl = if (extractedLink.sourceUrl != extractedLink.streamUrl) extractedLink.sourceUrl else ""
            thumbnailUrl = extractedLink.thumbnailUrl
            qualityLabel = extractedLink.qualityLabel
            durationLabel = if (extractedLink.suggestedType == MediaType.LIVE_TV) "LIVE" else durationLabel
        }
    }

    val importListState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = importListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        // Zero server load card
        item(key = "storage_card") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.admin_storage_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
                        Text(stringResource(R.string.admin_storage_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Starter pack helper when catalog is empty
        if (catalogEmpty && editingItem == null) {
            item(key = "starter_pack") {
                OutlinedButton(
                    onClick = onLoadStarterStreams,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_load_samples_button"),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.admin_load_samples))
                }
            }
        }

        // Smart Link Auto-Fetcher
        if (editingItem == null) {
            item(key = "smart_fetch") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text("Auto-Import From Any Link", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Paste an MP4, HLS (.m3u8), M3U channel playlist, or movie webpage link. Title, poster, and stream link are filled automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = pasteUrl,
                                onValueChange = { if (it.length <= 2000) pasteUrl = it },
                                placeholder = { Text("https://example.com/movie.mp4", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_paste_link_input"),
                            )
                            Button(
                                onClick = { onFetchLink(pasteUrl) },
                                enabled = !fetchingLink && pasteUrl.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("admin_fetch_link_button"),
                            ) {
                                if (fetchingLink) {
                                    CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                                } else {
                                    Text("Fetch")
                                }
                            }
                        }

                        if (extractedLink != null && extractedLink.playlistEntries.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${extractedLink.playlistEntries.size} channels detected", style = MaterialTheme.typography.titleSmall)
                                        Text("Import all directly into Live TV in one tap.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(
                                        onClick = { onImportM3u(extractedLink.playlistEntries, ::resetFields) },
                                        enabled = !busy,
                                        modifier = Modifier.testTag("admin_import_m3u_button"),
                                    ) {
                                        Text("Import")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Editable media form
        item(key = "media_form") {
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
                    Text(
                        text = if (editingItem == null) "Content Details" else "Editing: ${editingItem.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MediaType.catalogTypes.forEach { t ->
                            FilterChip(
                                selected = mediaType == t,
                                onClick = { mediaType = t },
                                label = { Text(t.label) },
                            )
                        }
                    }

                    if (thumbnailUrl.isNotBlank()) {
                        MediaPosterImage(
                            url = thumbnailUrl,
                            mediaType = mediaType,
                            contentDescription = "Poster preview",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(MaterialTheme.shapes.medium),
                        )
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        label = { Text("Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_title_input"),
                    )
                    OutlinedTextField(
                        value = streamUrl,
                        onValueChange = { if (it.length <= 2000) streamUrl = it },
                        label = { Text("Direct stream / video URL (https://…) *") },
                        supportingText = {
                            if (streamUrl.isNotBlank()) {
                                val label = UrlSecurity.platformCompatibilityLabel(streamUrl)
                                Text(
                                    text = "$label • Recommended: H.264 or H.265 (MP4 / HLS)",
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            } else {
                                Text("Recommended: H.264 (AVC) or H.265 (HEVC) for smooth TV playback")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_stream_url_input"),
                    )

                    if (streamUrl.trim().lowercase().startsWith("http://")) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Use HTTPS links when possible; Android may block insecure HTTP playback.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = thumbnailUrl,
                        onValueChange = { if (it.length <= 2000) thumbnailUrl = it },
                        label = { Text("Poster / thumbnail image URL (optional)") },
                        supportingText = {
                            Text("Recommended: WebP or AVIF for crisp quality & smaller size")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = { if (it.length <= 40) category = it },
                            label = { Text("Category *") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = qualityLabel,
                            onValueChange = { if (it.length <= 20) qualityLabel = it },
                            label = { Text("Quality") },
                            singleLine = true,
                            modifier = Modifier.width(108.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = durationLabel,
                            onValueChange = { if (it.length <= 30) durationLabel = it },
                            label = { Text("Duration / LIVE") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = language,
                            onValueChange = { if (it.length <= 30) language = it },
                            label = { Text("Language") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 1000) description = it },
                        label = { Text("Description (optional)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Published (visible to all users)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = published, onCheckedChange = { published = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Featured in Home hero banner", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = featured, onCheckedChange = { featured = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (editingItem != null) {
                            OutlinedButton(
                                onClick = {
                                    resetFields()
                                    onClearEdit()
                                },
                                modifier = Modifier.weight(1f).height(50.dp),
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                        Button(
                            onClick = {
                                onSaveMedia(
                                    MediaDraftInput(
                                        id = editingItem?.id,
                                        title = title,
                                        description = description.ifBlank { null },
                                        mediaType = mediaType,
                                        category = category.ifBlank { "General" },
                                        streamUrl = streamUrl,
                                        sourcePageUrl = sourcePageUrl.ifBlank { null },
                                        thumbnailUrl = thumbnailUrl.ifBlank { null },
                                        durationLabel = durationLabel.ifBlank { null },
                                        qualityLabel = qualityLabel.ifBlank { null },
                                        language = language.ifBlank { null },
                                        featured = featured,
                                        published = published,
                                    ),
                                    ::resetFields,
                                )
                            },
                            enabled = !busy && title.isNotBlank() && streamUrl.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("admin_save_media_button"),
                        ) {
                            Text(
                                text = stringResource(if (editingItem == null) R.string.admin_save_media else R.string.admin_update_media),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        }

        com.example.ui.components.ScreenVerticalScrollbar(
            listState = importListState,
            topPadding = 16.dp,
            bottomPadding = 88.dp,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun AdminCatalogTab(
    items: List<MediaItem>,
    busy: Boolean,
    onEdit: (MediaItem) -> Unit,
    onTogglePublished: (MediaItem) -> Unit,
    onToggleFeatured: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit,
    onLoadStarterStreams: () -> Unit,
) {
    var filterType by rememberSaveable { mutableStateOf<String>("ALL") }
    var itemToDelete by remember { mutableStateOf<MediaItem?>(null) }

    val filtered = remember(items, filterType) {
        if (filterType == "ALL") items else items.filter { it.mediaType == filterType }
    }

    val catalogListState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = catalogListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item(key = "filter_row") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = filterType == "ALL", onClick = { filterType = "ALL" }, label = { Text("All (${items.size})") })
                MediaType.catalogTypes.forEach { t ->
                    FilterChip(selected = filterType == t.name, onClick = { filterType = t.name }, label = { Text(t.label) })
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Filled.Movie,
                    title = "No items in catalog",
                    body = "Import a link on the first tab or load free open-source starter streams.",
                    actionLabel = if (items.isEmpty() && !busy) stringResource(R.string.admin_load_samples) else null,
                    onActionClick = if (items.isEmpty() && !busy) onLoadStarterStreams else null,
                )
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MediaPosterImage(
                                url = item.thumbnailUrl,
                                mediaType = item.parsedType,
                                contentDescription = item.title,
                                modifier = Modifier
                                    .size(width = 76.dp, height = 52.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PillBadge(
                                        text = item.parsedType.label.uppercase(),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (!item.published) {
                                        PillBadge(
                                            text = stringResource(R.string.badge_draft),
                                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.2f),
                                            contentColor = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${item.category} • ${UrlSecurity.platformCompatibilityLabel(item.streamUrl)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (item.published) "Live" else "Draft",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.published) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Switch(checked = item.published, onCheckedChange = { onTogglePublished(item) })
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onToggleFeatured(item) }) {
                                Icon(
                                    imageVector = if (item.featured) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = "Toggle featured",
                                    tint = if (item.featured) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onEdit(item) }) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.cd_edit_item))
                            }
                            IconButton(onClick = { itemToDelete = item }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
        }

        com.example.ui.components.ScreenVerticalScrollbar(
            listState = catalogListState,
            topPadding = 16.dp,
            bottomPadding = 88.dp,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }

    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Delete item?") },
            text = { Text("Remove \"${target.title}\" from MakeMyTV?") },
            confirmButton = {
                Button(onClick = {
                    onDelete(target)
                    itemToDelete = null
                }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
