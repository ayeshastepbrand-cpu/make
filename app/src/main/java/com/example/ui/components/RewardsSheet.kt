package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdBanner
import com.example.data.CHECK_IN_REWARDS
import com.example.data.DramaEpisode
import com.example.data.DramaSeries
import com.example.data.RewardTaskType
import com.example.data.UserWallet
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardsBottomSheet(
    wallet: UserWallet,
    onClaimCheckIn: () -> Unit,
    onShareForCoins: () -> Unit,
    onStartPromoTask: () -> Unit,
    onGoWatchReels: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val checkedIn = wallet.checkedInToday()
    val activeDayIdx = wallet.nextCheckInDayIndex()
    val todayReward = CHECK_IN_REWARDS[activeDayIdx]

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Balance hero
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                            )
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MonetizationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.rewards_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "${wallet.coins} Coins",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.rewards_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 7-Day Check-In strip
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.rewards_checkin_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (wallet.streak > 0L) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.rewards_streak_label, wallet.streak),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CHECK_IN_REWARDS.forEachIndexed { idx, reward ->
                        val completed = if (checkedIn) idx <= activeDayIdx else idx < activeDayIdx
                        val isToday = idx == activeDayIdx && !checkedIn
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                completed -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                                isToday -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                width = if (isToday) 1.5.dp else 1.dp,
                                color = when {
                                    isToday -> MaterialTheme.colorScheme.secondary
                                    completed -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "D${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    imageVector = when {
                                        completed -> Icons.Filled.CheckCircle
                                        idx == 6 -> Icons.Filled.Star
                                        else -> Icons.Filled.MonetizationOn
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        completed -> MaterialTheme.colorScheme.tertiary
                                        idx == 6 || isToday -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "+$reward",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onClaimCheckIn,
                    enabled = !checkedIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("claim_checkin_button"),
                ) {
                    Text(
                        text = if (checkedIn) {
                            stringResource(R.string.rewards_checkin_done)
                        } else {
                            stringResource(R.string.rewards_checkin_cta, activeDayIdx + 1, todayReward)
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Daily bonus tasks
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.rewards_tasks_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                RewardTaskType.entries.forEach { task ->
                    val claimed = wallet.isTaskClaimedToday(task)
                    val icon = when (task) {
                        RewardTaskType.SHARE -> Icons.Filled.Share
                        RewardTaskType.SAVE -> Icons.Filled.Bookmark
                        RewardTaskType.WATCH -> Icons.Filled.PlayCircle
                        RewardTaskType.PROMO -> Icons.Filled.Campaign
                    }
                    val actionLabel = when {
                        claimed -> stringResource(R.string.rewards_claimed)
                        task == RewardTaskType.SHARE -> "Share"
                        task == RewardTaskType.PROMO -> "Watch 5s"
                        task == RewardTaskType.WATCH -> "Watch"
                        else -> "Auto"
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    PillBadge(
                                        text = "+${task.reward}",
                                        containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                                        contentColor = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                                Text(
                                    text = task.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                            if (claimed || task == RewardTaskType.SAVE) {
                                PillBadge(
                                    text = if (claimed) stringResource(R.string.rewards_claimed) else "Save any",
                                    containerColor = if (claimed) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = if (claimed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        when (task) {
                                            RewardTaskType.SHARE -> {
                                                onDismiss()
                                                onShareForCoins()
                                            }
                                            RewardTaskType.PROMO -> onStartPromoTask()
                                            RewardTaskType.WATCH -> {
                                                onDismiss()
                                                onGoWatchReels()
                                            }
                                            RewardTaskType.SAVE -> Unit
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("reward_task_${task.id}"),
                                ) {
                                    Text(actionLabel, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockEpisodeSheet(
    series: DramaSeries,
    episode: DramaEpisode,
    coins: Long,
    lockedRemainingCount: Int,
    onUnlockWithCoins: () -> Unit,
    onWatchPromo: () -> Unit,
    onUnlockAll: () -> Unit,
    onOpenRewards: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val canAffordSingle = coins >= series.episodeCost
    val bundleCost = series.bundleUnlockCost(lockedRemainingCount)
    val canAffordBundle = lockedRemainingCount >= 2 && coins >= bundleCost

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${series.title} • Ep ${episode.episodeNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Your balance: $coins reward coins",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Text(
                text = stringResource(R.string.reels_locked_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = {
                    if (canAffordSingle) onUnlockWithCoins() else onOpenRewards()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("unlock_with_coins_button"),
            ) {
                Icon(Icons.Filled.MonetizationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (canAffordSingle) {
                        stringResource(R.string.reels_unlock_coins, series.episodeCost)
                    } else {
                        "Need ${series.episodeCost - coins} more coins — Earn Free"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }

            OutlinedButton(
                onClick = onWatchPromo,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("unlock_with_promo_button"),
            ) {
                Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.reels_unlock_promo), fontWeight = FontWeight.SemiBold)
            }

            if (lockedRemainingCount >= 2) {
                TextButton(
                    onClick = { if (canAffordBundle) onUnlockAll() else onOpenRewards() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unlock_bundle_button"),
                ) {
                    Text(
                        text = stringResource(R.string.reels_unlock_all, lockedRemainingCount, bundleCost),
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun SponsoredRewardDialog(
    banner: AdBanner?,
    rewardLabel: String,
    onCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val totalSeconds = 5
    var remaining by remember { mutableIntStateOf(totalSeconds) }

    LaunchedEffect(Unit) {
        while (remaining > 0) {
            delay(1_000L)
            remaining--
        }
    }

    AlertDialog(
        onDismissRequest = { if (remaining == 0) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PillBadge(
                    text = stringResource(R.string.badge_sponsored_preview),
                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
                    contentColor = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = banner?.title ?: "MakeMyTV Direct Streaming",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = banner?.subtitle
                        ?: "Watch Live TV, movies, and original vertical micro-dramas streamed straight to your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { (totalSeconds - remaining).toFloat() / totalSeconds.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = if (remaining > 0) {
                        "Reward unlocks in ${remaining}s…"
                    } else {
                        "Ready! Tap below to claim: $rewardLabel"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (remaining > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onCompleted,
                enabled = remaining == 0,
                modifier = Modifier.testTag("promo_reward_claim_button"),
            ) {
                Text(if (remaining > 0) "${remaining}s" else "Claim Reward")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
