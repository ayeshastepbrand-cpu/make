package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.VideoAdConfig
import com.example.player.MAX_AD_TAG_URL_LENGTH
import com.example.player.MAX_MID_ROLL_INTERVAL_SEC
import com.example.player.MIN_MID_ROLL_INTERVAL_SEC
import com.example.player.VideoAdSampleTags
import com.example.player.VideoAdSupport
import com.example.ui.components.PillBadge

@Composable
fun AdminVideoAdsCard(
    config: VideoAdConfig,
    busy: Boolean,
    onToggleAdsEnabled: (Boolean) -> Unit,
    onSaveConfig: (VideoAdConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    var vpaidEnabled by rememberSaveable { mutableStateOf(config.vpaidEnabled) }
    var livePreRollEnabled by rememberSaveable { mutableStateOf(config.livePreRollEnabled) }
    var vmapTagUrl by rememberSaveable { mutableStateOf(config.vmapTagUrl.orEmpty()) }
    var preRollTagUrl by rememberSaveable { mutableStateOf(config.preRollTagUrl.orEmpty()) }
    var midRollTagUrl by rememberSaveable { mutableStateOf(config.midRollTagUrl.orEmpty()) }
    var postRollTagUrl by rememberSaveable { mutableStateOf(config.postRollTagUrl.orEmpty()) }
    var midRollIntervalText by rememberSaveable { mutableStateOf(config.midRollIntervalSec.toString()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        config.vpaidEnabled,
        config.livePreRollEnabled,
        config.vmapTagUrl,
        config.preRollTagUrl,
        config.midRollTagUrl,
        config.postRollTagUrl,
        config.midRollIntervalSec,
    ) {
        vpaidEnabled = config.vpaidEnabled
        livePreRollEnabled = config.livePreRollEnabled
        vmapTagUrl = config.vmapTagUrl.orEmpty()
        preRollTagUrl = config.preRollTagUrl.orEmpty()
        midRollTagUrl = config.midRollTagUrl.orEmpty()
        postRollTagUrl = config.postRollTagUrl.orEmpty()
        midRollIntervalText = config.midRollIntervalSec.toString()
        validationError = null
    }

    val yesLabel = stringResource(R.string.admin_ads_yes)
    val noLabel = stringResource(R.string.admin_ads_no)
    val enableAdsStatus = if (config.enabled) yesLabel else noLabel

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (config.enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_video_ads_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Master Enable Ads switch (instant sync to Firestore so ads render only when Yes)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (config.enabled) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (config.enabled) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = null,
                        tint = if (config.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.admin_enable_ads_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.admin_enable_ads_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PillBadge(
                        text = enableAdsStatus,
                        containerColor = if (config.enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (config.enabled) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.testTag("admin_enable_ads_status_badge"),
                    )
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { checked ->
                            validationError = null
                            onToggleAdsEnabled(checked)
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .semantics {
                                contentDescription = "Enable Ads: $enableAdsStatus"
                            }
                            .testTag("admin_enable_ads_switch"),
                    )
                }
            }

            if (config.enabled && !config.hasAnyAdTag) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Ads are set to Yes, but no video ad tag URL is saved yet. Add a VMAP or VAST tag below or load IMA test tags.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.admin_video_ads_heading),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = stringResource(R.string.admin_video_ads_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Allow interactive ad creatives (SIMID / VAST 4)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Turn off to restrict ads to standard linear video formats (MP4/HLS/DASH).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (vpaidEnabled) yesLabel else noLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (vpaidEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = vpaidEnabled,
                    onCheckedChange = { vpaidEnabled = it },
                    enabled = !busy,
                    modifier = Modifier.testTag("admin_vpaid_switch"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Play pre-roll ads on Live TV", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Shows a pre-roll ad before tuning into a live channel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (livePreRollEnabled) yesLabel else noLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (livePreRollEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = livePreRollEnabled,
                    onCheckedChange = { livePreRollEnabled = it },
                    enabled = !busy,
                    modifier = Modifier.testTag("admin_live_preroll_switch"),
                )
            }

            OutlinedTextField(
                value = vmapTagUrl,
                onValueChange = { if (it.length <= MAX_AD_TAG_URL_LENGTH) vmapTagUrl = it },
                label = { Text("VMAP tag URL (all-in-one pre/mid/post)") },
                placeholder = { Text("https://…/ads?output=vmap", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = { Text("Optional. When provided, overrides separate VOD pre/mid/post slots.") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_vmap_url_input"),
            )

            OutlinedTextField(
                value = preRollTagUrl,
                onValueChange = { if (it.length <= MAX_AD_TAG_URL_LENGTH) preRollTagUrl = it },
                label = { Text("Pre-roll VAST/VPAID tag URL (before video)") },
                placeholder = { Text("https://…/ads?output=vast", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_preroll_url_input"),
            )

            OutlinedTextField(
                value = midRollTagUrl,
                onValueChange = { if (it.length <= MAX_AD_TAG_URL_LENGTH) midRollTagUrl = it },
                label = { Text("Mid-roll VAST/VPAID tag URL (during video)") },
                placeholder = { Text("https://…/ads?output=vast", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_midroll_url_input"),
            )

            OutlinedTextField(
                value = midRollIntervalText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }
                    if (digits.length <= 4) midRollIntervalText = digits
                },
                label = { Text("Mid-roll interval (seconds)") },
                supportingText = { Text("Between $MIN_MID_ROLL_INTERVAL_SEC and $MAX_MID_ROLL_INTERVAL_SEC seconds (e.g. 300 = every 5 min).") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_midroll_interval_input"),
            )

            OutlinedTextField(
                value = postRollTagUrl,
                onValueChange = { if (it.length <= MAX_AD_TAG_URL_LENGTH) postRollTagUrl = it },
                label = { Text("Post-roll VAST/VPAID tag URL (after video)") },
                placeholder = { Text("https://…/ads?output=vast", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_postroll_url_input"),
            )

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        vmapTagUrl = VideoAdSampleTags.VMAP_PRE_MID_POST
                        preRollTagUrl = VideoAdSampleTags.PRE_ROLL_SKIPPABLE
                        midRollTagUrl = ""
                        postRollTagUrl = ""
                        midRollIntervalText = "300"
                        validationError = null
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_load_ima_test_tags_button"),
                ) {
                    Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.admin_video_ads_load_samples),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = {
                        vmapTagUrl = ""
                        preRollTagUrl = ""
                        midRollTagUrl = ""
                        postRollTagUrl = ""
                        validationError = null
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("admin_clear_ad_tags_button"),
                ) {
                    Text("Clear")
                }
            }

            Button(
                onClick = {
                    val vmap = VideoAdSupport.normalizeAdTagUrl(vmapTagUrl)
                    val pre = VideoAdSupport.normalizeAdTagUrl(preRollTagUrl)
                    val mid = VideoAdSupport.normalizeAdTagUrl(midRollTagUrl)
                    val post = VideoAdSupport.normalizeAdTagUrl(postRollTagUrl)
                    val parsedInterval = midRollIntervalText.toLongOrNull()

                    validationError = when {
                        vmap != null && !VideoAdSupport.isValidAdTagUrl(vmap) ->
                            "VMAP tag URL must be a valid public HTTP/HTTPS address."
                        pre != null && !VideoAdSupport.isValidAdTagUrl(pre) ->
                            "Pre-roll tag URL must be a valid public HTTP/HTTPS address."
                        mid != null && !VideoAdSupport.isValidAdTagUrl(mid) ->
                            "Mid-roll tag URL must be a valid public HTTP/HTTPS address."
                        post != null && !VideoAdSupport.isValidAdTagUrl(post) ->
                            "Post-roll tag URL must be a valid public HTTP/HTTPS address."
                        parsedInterval == null || parsedInterval !in MIN_MID_ROLL_INTERVAL_SEC..MAX_MID_ROLL_INTERVAL_SEC ->
                            "Mid-roll interval must be between $MIN_MID_ROLL_INTERVAL_SEC and $MAX_MID_ROLL_INTERVAL_SEC seconds."
                        else -> null
                    }
                    if (validationError == null && parsedInterval != null) {
                        onSaveConfig(
                            config.copy(
                                vpaidEnabled = vpaidEnabled,
                                livePreRollEnabled = livePreRollEnabled,
                                vmapTagUrl = vmap,
                                preRollTagUrl = pre,
                                midRollTagUrl = mid,
                                postRollTagUrl = post,
                                midRollIntervalSec = parsedInterval,
                            )
                        )
                    }
                },
                enabled = !busy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("admin_save_video_ads_button"),
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.admin_video_ads_save), fontWeight = FontWeight.Bold)
            }
        }
    }
}
