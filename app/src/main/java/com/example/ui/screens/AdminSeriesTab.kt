package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DramaEpisode
import com.example.data.DramaEpisodeDraftInput
import com.example.data.DramaSeries
import com.example.data.DramaSeriesDraftInput
import com.example.data.MediaType
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MediaPosterImage
import com.example.ui.components.PillBadge
import kotlinx.coroutines.flow.Flow

@Composable
fun AdminSeriesTab(
    seriesList: List<DramaSeries>,
    observeEpisodesFor: (String) -> Flow<List<DramaEpisode>>,
    busy: Boolean,
    onSaveSeries: (DramaSeriesDraftInput, (String) -> Unit) -> Unit,
    onTogglePublished: (DramaSeries) -> Unit,
    onDeleteSeries: (DramaSeries) -> Unit,
    onSaveEpisode: (DramaEpisodeDraftInput, Boolean, () -> Unit) -> Unit,
    onDeleteEpisode: (DramaEpisode) -> Unit,
) {
    var managingSeriesId by rememberSaveable { mutableStateOf<String?>(null) }
    val managingSeries = remember(managingSeriesId, seriesList) {
        seriesList.firstOrNull { it.id == managingSeriesId }
    }

    if (managingSeries != null) {
        AdminEpisodesManager(
            series = managingSeries,
            observeEpisodesFor = observeEpisodesFor,
            busy = busy,
            onSaveEpisode = onSaveEpisode,
            onDeleteEpisode = onDeleteEpisode,
            onBack = { managingSeriesId = null },
        )
        return
    }

    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("Drama") }
    var language by rememberSaveable { mutableStateOf("Hindi") }
    var synopsis by rememberSaveable { mutableStateOf("") }
    var posterUrl by rememberSaveable { mutableStateOf("") }
    var badge by rememberSaveable { mutableStateOf("NEW") }
    var freeCount by rememberSaveable { mutableStateOf("2") }
    var coinCost by rememberSaveable { mutableStateOf("15") }
    var published by rememberSaveable { mutableStateOf(true) }
    var featured by rememberSaveable { mutableStateOf(false) }
    var trending by rememberSaveable { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<DramaSeries?>(null) }

    fun resetForm() {
        editingId = null
        title = ""
        genre = "Drama"
        language = "Hindi"
        synopsis = ""
        posterUrl = ""
        badge = "NEW"
        freeCount = "2"
        coinCost = "15"
        published = true
        featured = false
        trending = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "series_form") {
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
                        text = if (editingId == null) "Create Micro-Drama Series" else "Edit Series",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        label = { Text("Show Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_series_title_input"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = genre,
                            onValueChange = { if (it.length <= 40) genre = it },
                            label = { Text("Genre") },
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
                        value = synopsis,
                        onValueChange = { if (it.length <= 1000) synopsis = it },
                        label = { Text("Synopsis") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = posterUrl,
                        onValueChange = { if (it.length <= 2000) posterUrl = it },
                        label = { Text("Poster Image URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = freeCount,
                            onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) freeCount = it },
                            label = { Text("Free Eps") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = coinCost,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) coinCost = it },
                            label = { Text("Coins / Ep") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = badge,
                            onValueChange = { if (it.length <= 12) badge = it },
                            label = { Text("Badge") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Published", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = published, onCheckedChange = { published = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Featured in Hero", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = featured, onCheckedChange = { featured = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Show in Trending", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = trending, onCheckedChange = { trending = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editingId != null) {
                            OutlinedButton(onClick = ::resetForm, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Cancel Edit")
                            }
                        }
                        Button(
                            onClick = {
                                onSaveSeries(
                                    DramaSeriesDraftInput(
                                        id = editingId,
                                        title = title,
                                        genre = genre,
                                        language = language,
                                        synopsis = synopsis,
                                        posterUrl = posterUrl.ifBlank { null },
                                        rating = "4.8",
                                        badge = badge.ifBlank { null },
                                        freeEpisodeCount = freeCount.toIntOrNull() ?: 2,
                                        episodeCost = coinCost.toLongOrNull() ?: 15L,
                                        featured = featured,
                                        trending = trending,
                                        published = published,
                                    )
                                ) { resetForm() }
                            },
                            enabled = !busy && title.trim().isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_series_save_button"),
                        ) {
                            Text(if (editingId == null) "Save Show" else "Update Show", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (seriesList.isEmpty()) {
            item(key = "empty_series") {
                EmptyStateCard(
                    icon = Icons.Filled.Movie,
                    title = "No cloud shows yet",
                    body = "Create a vertical micro-drama above and attach direct MP4 or HLS episode links.",
                )
            }
        } else {
            items(seriesList, key = { it.id }) { show ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MediaPosterImage(
                                url = show.posterUrl,
                                mediaType = MediaType.SERIES,
                                contentDescription = show.title,
                                modifier = Modifier
                                    .size(width = 56.dp, height = 78.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    PillBadge(
                                        text = if (show.published) "PUBLISHED" else stringResource(R.string.badge_draft),
                                        containerColor = if (show.published) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = if (show.published) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text("${show.episodeCount} eps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                                Text(show.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${show.genre} • ${show.language} • ${show.freeEpisodeCount} free",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingId = show.id
                                    title = show.title
                                    genre = show.genre
                                    language = show.language
                                    synopsis = show.synopsis
                                    posterUrl = show.posterUrl.orEmpty()
                                    badge = show.badge.orEmpty()
                                    freeCount = show.freeEpisodeCount.toString()
                                    coinCost = show.episodeCost.toString()
                                    published = show.published
                                    featured = show.featured
                                    trending = show.trending
                                },
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.cd_edit_item))
                            }
                            IconButton(onClick = { pendingDelete = show }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onTogglePublished(show) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(if (show.published) "Unpublish" else "Publish")
                            }
                            Button(
                                onClick = { managingSeriesId = show.id },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_manage_eps_${show.id}"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Episodes")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete show?") },
            text = { Text("Remove \"${target.title}\" and all its episodes from MakeMyTV?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSeries(target)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun AdminEpisodesManager(
    series: DramaSeries,
    observeEpisodesFor: (String) -> Flow<List<DramaEpisode>>,
    busy: Boolean,
    onSaveEpisode: (DramaEpisodeDraftInput, Boolean, () -> Unit) -> Unit,
    onDeleteEpisode: (DramaEpisode) -> Unit,
    onBack: () -> Unit,
) {
    val episodesFlow = remember(series.id) { observeEpisodesFor(series.id) }
    val episodes by episodesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var epNum by rememberSaveable(series.id, episodes.size) { mutableStateOf(((episodes.maxOfOrNull { it.episodeNumber } ?: 0) + 1).toString()) }
    var epTitle by rememberSaveable { mutableStateOf("") }
    var streamUrl by rememberSaveable { mutableStateOf("") }
    var thumbUrl by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("1:30") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_navigate_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(series.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${episodes.size} episodes • Add MP4 or HLS links", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item(key = "add_ep_form") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = epNum,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) epNum = it },
                            label = { Text("Ep #") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(88.dp),
                        )
                        OutlinedTextField(
                            value = epTitle,
                            onValueChange = { if (it.length <= 120) epTitle = it },
                            label = { Text("Episode Title *") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = streamUrl,
                        onValueChange = { if (it.length <= 2000) streamUrl = it },
                        label = { Text("Video Stream URL (.mp4 / .m3u8) *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = thumbUrl,
                            onValueChange = { if (it.length <= 2000) thumbUrl = it },
                            label = { Text("Thumbnail URL") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = duration,
                            onValueChange = { if (it.length <= 12) duration = it },
                            label = { Text("Length") },
                            singleLine = true,
                            modifier = Modifier.width(96.dp),
                        )
                    }
                    Button(
                        onClick = {
                            onSaveEpisode(
                                DramaEpisodeDraftInput(
                                    seriesId = series.id,
                                    episodeNumber = epNum.toIntOrNull() ?: (episodes.size + 1),
                                    title = epTitle,
                                    synopsis = null,
                                    streamUrl = streamUrl,
                                    thumbnailUrl = thumbUrl.ifBlank { null },
                                    durationLabel = duration.ifBlank { "1:30" },
                                ),
                                series.published,
                            ) {
                                epTitle = ""
                                streamUrl = ""
                                thumbUrl = ""
                            }
                        },
                        enabled = !busy && epTitle.trim().isNotEmpty() && streamUrl.trim().isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_add_episode_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Episode", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(episodes, key = { it.id }) { ep ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PillBadge(
                        text = "EP ${ep.episodeNumber}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ep.durationLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDeleteEpisode(ep) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
