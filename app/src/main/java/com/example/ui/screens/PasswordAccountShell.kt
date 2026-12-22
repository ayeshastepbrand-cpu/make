package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.PasswordSession
import com.example.data.MediaItem
import com.example.data.SampleDramaSeries
import com.example.data.SampleLiveChannels
import com.example.data.StreamQuality
import com.example.data.UiState
import com.example.ui.components.AdminAccessGateDialog
import com.example.ui.components.ScreenVerticalScrollbar
import com.example.ui.components.VibeBrandMark

private enum class PasswordShellTab {
    HOME,
    ACCOUNT,
}

/**
 * Authenticated shell for users signed in via the custom email/password backend
 * (stream-proxy). Serves the built-in catalog without calling Firestore so rules
 * stay strictly enforced for Firebase Google Sign-In users.
 */
@Composable
fun PasswordAccountShell(
    session: PasswordSession,
    onSignOut: () -> Unit,
    onSwitchToGoogle: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(PasswordShellTab.HOME) }
    var activeMedia by remember { mutableStateOf<MediaItem?>(null) }
    var streamQuality by rememberSaveable { mutableStateOf(StreamQuality.AUTO) }

    val catalog = remember { SampleLiveChannels.channels }
    val allSeries = remember { SampleDramaSeries.series }

    var homeScrollToTopTrigger by remember { mutableStateOf(0) }
    var showAdminGateDialog by rememberSaveable { mutableStateOf(false) }

    val playing = activeMedia
    if (playing != null) {
        BackHandler { activeMedia = null }
        PlayerScreen(
            item = playing,
            relatedItems = catalog.filter { it.id != playing.id }.take(6),
            saved = false,
            streamQuality = streamQuality,
            onSelectQuality = { streamQuality = it },
            onToggleWatchlist = {},
            onShare = {},
            onSelectRelated = { activeMedia = it },
            onBack = { activeMedia = null },
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                NavigationBarItem(
                    selected = selectedTab == PasswordShellTab.HOME,
                    onClick = { selectedTab = PasswordShellTab.HOME },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == PasswordShellTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                            contentDescription = stringResource(R.string.nav_home),
                        )
                    },
                    label = { Text(stringResource(R.string.nav_home)) },
                    modifier = Modifier.testTag("password_nav_home"),
                )
                NavigationBarItem(
                    selected = selectedTab == PasswordShellTab.ACCOUNT,
                    onClick = { selectedTab = PasswordShellTab.ACCOUNT },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == PasswordShellTab.ACCOUNT) Icons.Filled.Person else Icons.Outlined.Person,
                            contentDescription = stringResource(R.string.nav_library),
                        )
                    },
                    label = { Text(stringResource(R.string.nav_account)) },
                    modifier = Modifier.testTag("password_nav_account"),
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (selectedTab) {
                PasswordShellTab.HOME -> {
                    HomeScreen(
                        channelName = stringResource(R.string.app_name),
                        viewerName = session.displayName,
                        mediaState = UiState.Success(catalog),
                        allSeries = allSeries,
                        watchProgress = emptyList(),
                        adBanners = emptyList(),
                        savedIds = emptySet(),
                        coins = 0L,
                        isAdmin = false,
                        onOpenSeries = { seriesId ->
                            val series = allSeries.firstOrNull { it.id == seriesId }
                            val ep = series?.let { SampleDramaSeries.episodesForSeries(it.id).firstOrNull() }
                            if (series != null && ep != null) {
                                activeMedia = MediaItem(
                                    id = ep.id,
                                    title = "${series.title} — ${ep.title}",
                                    streamUrl = ep.streamUrl,
                                    thumbnailUrl = ep.thumbnailUrl,
                                    category = series.genre,
                                )
                            }
                        },
                        onResumeSeries = { _, _, _ -> },
                        onToggleSaveSeries = {},
                        onShareSeries = {},
                        onPlayItem = { activeMedia = it },
                        onQuickPlayLink = { link ->
                            if (link.startsWith("https://") || link.startsWith("http://")) {
                                activeMedia = MediaItem(
                                    id = "quick_${link.hashCode()}",
                                    title = "Direct Stream",
                                    streamUrl = link,
                                )
                            }
                        },
                        onToggleWatchlist = {},
                        onOpenRewards = { selectedTab = PasswordShellTab.ACCOUNT },
                        onShareApp = {},
                        onShareItem = {},
                        onOpenAdvertise = {},
                        onOpenAdmin = {},
                        onOpenBanner = {},
                        onSeeAllShows = {},
                        onSeeAllLive = { activeMedia = catalog.firstOrNull() },
                        onSeeAllMovies = {},
                        scrollToTopTrigger = homeScrollToTopTrigger,
                        onUpcomingAdminClick = { showAdminGateDialog = true },
                    )
                }

                PasswordShellTab.ACCOUNT -> {
                    val accountScrollState = rememberScrollState()
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(accountScrollState)
                                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            VibeBrandMark(size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.nav_account),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                                        shape = CircleShape,
                                        modifier = Modifier.size(56.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = session.displayName.firstOrNull()?.uppercase() ?: "U",
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Black,
                                                color = MaterialTheme.colorScheme.secondary,
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = session.displayName,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = session.email,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            when (session.authMethod) {
                                                "guest" -> R.string.account_guest_badge
                                                "user_email_otp" -> R.string.account_user_otp_badge
                                                "email_otp" -> R.string.account_admin_otp_badge
                                                else -> R.string.account_password_badge
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        when (session.authMethod) {
                                            "guest" -> R.string.account_guest_note
                                            "user_email_otp" -> R.string.account_user_otp_sync_note
                                            "email_otp" -> R.string.account_admin_otp_sync_note
                                            else -> R.string.account_password_sync_note
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (session.authMethod != "user_email_otp" && session.authMethod != "guest") {
                            Button(
                                onClick = onSwitchToGoogle,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("password_switch_to_google_button"),
                            ) {
                                Icon(Icons.Filled.AccountCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.auth_signin_google),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("password_sign_out_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (session.authMethod == "guest") R.string.action_exit_guest
                                    else R.string.action_sign_out
                                ),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        }

                        ScreenVerticalScrollbar(
                            scrollState = accountScrollState,
                            topPadding = 24.dp,
                            bottomPadding = 84.dp,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }
        }
    }

    if (showAdminGateDialog) {
        AdminAccessGateDialog(
            isCustomPasswordSession = true,
            onSwitchToGoogleAdmin = {
                showAdminGateDialog = false
                onSwitchToGoogle()
            },
            onDismiss = { showAdminGateDialog = false },
        )
    }
}
