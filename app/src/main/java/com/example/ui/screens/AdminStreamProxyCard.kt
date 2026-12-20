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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StreamProxyConfig
import com.example.player.MAX_PROXY_BASE_URL_LENGTH
import com.example.player.StreamProxyClient
import com.example.ui.components.PillBadge

@Composable
fun AdminStreamProxyCard(
    config: StreamProxyConfig,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSaveConfig: (StreamProxyConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    var proxyBaseUrl by rememberSaveable { mutableStateOf(config.proxyBaseUrl.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(config.proxyBaseUrl) {
        proxyBaseUrl = config.proxyBaseUrl.orEmpty()
        validationError = null
    }

    val statusText = if (config.enabled) stringResource(R.string.admin_ads_yes) else stringResource(R.string.admin_ads_no)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (config.isActive) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_stream_proxy_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = if (config.isActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.admin_proxy_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.admin_proxy_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PillBadge(
                    text = statusText,
                    containerColor = if (config.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (config.enabled) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("admin_proxy_status_badge"),
                )
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { checked ->
                        validationError = null
                        onToggleEnabled(checked)
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .semantics { contentDescription = "Enable Stream Proxy: $statusText" }
                        .testTag("admin_proxy_enabled_switch"),
                )
            }

            if (config.enabled && config.proxyBaseUrl.isNullOrBlank()) {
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
                        text = "Enter and save your deployed proxy URL below. Playback uses direct links until a proxy URL is saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            OutlinedTextField(
                value = proxyBaseUrl,
                onValueChange = { if (it.length <= MAX_PROXY_BASE_URL_LENGTH) proxyBaseUrl = it },
                label = { Text("Proxy server base URL (https://…)") },
                placeholder = { Text("https://makemytv-stream-proxy-xxxx.run.app", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = { Text("Deploy the included stream-proxy service to Cloud Run (or Node 20+) and paste its HTTPS base URL here.") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_proxy_url_input"),
            )

            if (proxyBaseUrl.trim().lowercase().startsWith("http://")) {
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
                        text = "Use HTTPS for production so playback tokens and streams remain encrypted in transit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Button(
                onClick = {
                    val normalized = StreamProxyClient.normalizeProxyBaseUrl(proxyBaseUrl)
                    if (normalized != null && !StreamProxyClient.isValidProxyBaseUrl(normalized)) {
                        validationError = "Please enter a valid public HTTP/HTTPS proxy server URL."
                    } else {
                        validationError = null
                        onSaveConfig(config.copy(proxyBaseUrl = normalized))
                    }
                },
                enabled = !busy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("admin_proxy_save_button"),
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.admin_proxy_save), fontWeight = FontWeight.Bold)
            }
        }
    }
}
