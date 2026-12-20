package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdBanner
import com.example.data.AdBannerDraftInput
import com.example.data.AdInquiry
import com.example.data.AdPlacement
import com.example.data.AppConfig
import com.example.data.InquiryStatus
import com.example.data.StreamProxyConfig
import com.example.data.VideoAdConfig
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PillBadge
import com.example.util.FIREBASE_HOSTING_WEB_URL

@Composable
fun AdminAdsAndLeadsTab(
    banners: List<AdBanner>,
    inquiries: List<AdInquiry>,
    videoAdConfig: VideoAdConfig,
    busy: Boolean,
    onToggleAdsEnabled: (Boolean) -> Unit,
    onSaveVideoAdConfig: (VideoAdConfig) -> Unit,
    onSaveBanner: (AdBannerDraftInput, () -> Unit) -> Unit,
    onToggleBanner: (AdBanner) -> Unit,
    onDeleteBanner: (AdBanner) -> Unit,
    onUpdateInquiryStatus: (String, InquiryStatus) -> Unit,
) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var subtitle by rememberSaveable { mutableStateOf("") }
    var ctaLabel by rememberSaveable { mutableStateOf("Visit") }
    var targetUrl by rememberSaveable { mutableStateOf("") }
    var imageUrl by rememberSaveable { mutableStateOf("") }
    var placement by rememberSaveable { mutableStateOf(AdPlacement.HOME) }
    var priorityText by rememberSaveable { mutableStateOf("10") }
    var active by rememberSaveable { mutableStateOf(true) }
    var bannerToDelete by remember { mutableStateOf<AdBanner?>(null) }

    fun resetForm() {
        editingId = null
        title = ""
        subtitle = ""
        ctaLabel = "Visit"
        targetUrl = ""
        imageUrl = ""
        placement = AdPlacement.HOME
        priorityText = "10"
        active = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "video_ads_config") {
            AdminVideoAdsCard(
                config = videoAdConfig,
                busy = busy,
                onToggleAdsEnabled = onToggleAdsEnabled,
                onSaveConfig = onSaveVideoAdConfig,
            )
        }

        item(key = "ad_form") {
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
                        text = if (editingId == null) "Create Sponsored Ad Banner" else "Edit Sponsored Ad Banner",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Banners are automatically labeled AD • SPONSORED to stay compliant with Play policies.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 80) title = it },
                        label = { Text("Headline *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ad_title_input"),
                    )
                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { if (it.length <= 160) subtitle = it },
                        label = { Text("Subtitle (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = ctaLabel,
                            onValueChange = { if (it.length <= 30) ctaLabel = it },
                            label = { Text("Button label") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = priorityText,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) priorityText = it },
                            label = { Text("Priority") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(104.dp),
                        )
                    }
                    OutlinedTextField(
                        value = targetUrl,
                        onValueChange = { if (it.length <= 2000) targetUrl = it },
                        label = { Text("Destination link (https://…) *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ad_url_input"),
                    )
                    OutlinedTextField(
                        value = imageUrl,
                        onValueChange = { if (it.length <= 2000) imageUrl = it },
                        label = { Text("Banner image URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AdPlacement.entries.forEach { slot ->
                            FilterChip(
                                selected = placement == slot,
                                onClick = { placement = slot },
                                label = { Text(slot.label, maxLines = 1) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Active right now", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (editingId != null) {
                            OutlinedButton(onClick = ::resetForm, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                        Button(
                            onClick = {
                                onSaveBanner(
                                    AdBannerDraftInput(
                                        id = editingId,
                                        title = title,
                                        subtitle = subtitle.ifBlank { null },
                                        ctaLabel = ctaLabel.ifBlank { "Visit" },
                                        imageUrl = imageUrl.ifBlank { null },
                                        targetUrl = targetUrl,
                                        placement = placement,
                                        active = active,
                                        priority = priorityText.toLongOrNull() ?: 10L,
                                    ),
                                    ::resetForm,
                                )
                            },
                            enabled = !busy && title.isNotBlank() && targetUrl.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_ad_save_button"),
                        ) {
                            Text(stringResource(if (editingId == null) R.string.admin_ad_save else R.string.admin_ad_update))
                        }
                    }
                }
            }
        }

        item(key = "banners_header") {
            Text("Ad Banners (${banners.size})", style = MaterialTheme.typography.titleLarge)
        }

        if (banners.isEmpty()) {
            item(key = "no_banners") {
                EmptyStateCard(
                    icon = Icons.Filled.Campaign,
                    title = "No ad banners yet",
                    body = "Create a sponsored banner above to promote your own channel or partner brands.",
                )
            }
        } else {
            items(banners, key = { it.id }) { banner ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                PillBadge(
                                    text = banner.parsedPlacement.label.uppercase(),
                                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                                    contentColor = MaterialTheme.colorScheme.secondary,
                                )
                                PillBadge(
                                    text = if (banner.active) "ACTIVE" else "PAUSED",
                                    containerColor = if (banner.active) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (banner.active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(banner.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(banner.targetUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(checked = banner.active, onCheckedChange = { onToggleBanner(banner) })
                        IconButton(onClick = {
                            editingId = banner.id
                            title = banner.title
                            subtitle = banner.subtitle.orEmpty()
                            ctaLabel = banner.ctaLabel
                            targetUrl = banner.targetUrl
                            imageUrl = banner.imageUrl.orEmpty()
                            placement = banner.parsedPlacement
                            priorityText = banner.priority.toString()
                            active = banner.active
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.cd_edit_item))
                        }
                        IconButton(onClick = { bannerToDelete = banner }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item(key = "inquiries_divider") {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        item(key = "inquiries_header") {
            Text("Advertiser Inquiries (${inquiries.size})", style = MaterialTheme.typography.titleLarge)
        }

        if (inquiries.isEmpty()) {
            item(key = "no_inquiries") {
                Text(
                    text = "When users tap the Advertise icon and submit a campaign request, it appears here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(inquiries, key = { it.id }) { inquiry ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(inquiry.brandName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            PillBadge(
                                text = inquiry.parsedStatus.label.uppercase(),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Text(
                            text = listOfNotNull(inquiry.contactEmail, inquiry.budgetLabel).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(inquiry.message, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InquiryStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = inquiry.parsedStatus == st,
                                    onClick = { onUpdateInquiryStatus(inquiry.id, st) },
                                    label = { Text(st.label) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    bannerToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { bannerToDelete = null },
            title = { Text("Delete ad banner?") },
            text = { Text("Remove \"${target.title}\" permanently?") },
            confirmButton = {
                Button(onClick = {
                    onDeleteBanner(target)
                    bannerToDelete = null
                }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { bannerToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
fun AdminPromoTab(
    config: AppConfig,
    busy: Boolean,
    onSaveConfig: (channelName: String, shareMessage: String, promoUrl: String, contact: String?) -> Unit,
    onTestShare: () -> Unit,
    streamProxyConfig: StreamProxyConfig = StreamProxyConfig(),
    onToggleStreamProxyEnabled: (Boolean) -> Unit = {},
    onSaveStreamProxyConfig: (StreamProxyConfig) -> Unit = {},
) {
    var channelName by rememberSaveable { mutableStateOf(config.channelName) }
    var shareMessage by rememberSaveable { mutableStateOf(config.shareMessage) }
    var promoUrl by rememberSaveable { mutableStateOf(config.promoUrl) }
    var contact by rememberSaveable { mutableStateOf(config.advertiseContact.orEmpty()) }

    LaunchedEffect(config) {
        if (config.updatedAt != null) {
            channelName = config.channelName
            shareMessage = config.shareMessage
            promoUrl = config.promoUrl
            contact = config.advertiseContact.orEmpty()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Channel Share & Promotion", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Customize the message and channel link sent when users tap the Share button to post on Facebook, Instagram, or WhatsApp.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = channelName,
                        onValueChange = { if (it.length <= 60) channelName = it },
                        label = { Text("Channel / App display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = shareMessage,
                        onValueChange = { if (it.length <= 400) shareMessage = it },
                        label = { Text("Default share message") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = promoUrl,
                        onValueChange = { if (it.length <= 1000) promoUrl = it },
                        label = { Text("Smart App Link / iOS PWA URL (https://…)") },
                        supportingText = {
                            Text("Android users open the native app; iPhone & iPad users redirect straight to the PWA.")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = contact,
                        onValueChange = { if (it.length <= 160) contact = it },
                        label = { Text("Advertise contact email (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onSaveConfig(channelName, shareMessage, promoUrl, contact.ifBlank { null }) },
                            enabled = !busy && channelName.isNotBlank() && shareMessage.isNotBlank() && promoUrl.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_promo_save_button"),
                        ) {
                            Text(stringResource(R.string.admin_promo_save))
                        }
                        OutlinedButton(
                            onClick = onTestShare,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test")
                        }
                    }
                }
            }
        }
        item(key = "cross_platform_routing") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            text = "Android Native + iOS PWA Routing",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = "Every Share button builds a smart link using the URL above. Android phones open this native app directly (makemytv:// & App Links), while iOS devices are automatically redirected to the installable PWA interface.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Default Firebase Hosting URL: $FIREBASE_HOSTING_WEB_URL",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    if (!promoUrl.trim().equals(FIREBASE_HOSTING_WEB_URL, ignoreCase = true)) {
                        OutlinedButton(
                            onClick = { promoUrl = FIREBASE_HOSTING_WEB_URL },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("admin_use_firebase_hosting_url_button"),
                        ) {
                            Text("Use Firebase Hosting URL")
                        }
                    }
                }
            }
        }
        item(key = "stream_proxy_config") {
            AdminStreamProxyCard(
                config = streamProxyConfig,
                busy = busy,
                onToggleEnabled = onToggleStreamProxyEnabled,
                onSaveConfig = onSaveStreamProxyConfig,
            )
        }
    }
}
