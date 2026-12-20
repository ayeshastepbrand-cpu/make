package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * High-performance interactive right-edge vertical scrollbar sidebar for [LazyListState].
 * Scroll progress is read only during layout placement so scrolling never recomposes
 * the scrollbar tree.
 */
@Composable
fun ScreenVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 84.dp,
    bottomPadding: Dp = 84.dp,
) {
    val scope = rememberCoroutineScope()
    val visible by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    val canScrollUp by remember(listState) { derivedStateOf { listState.canScrollBackward } }
    val canScrollDown by remember(listState) { derivedStateOf { listState.canScrollForward } }

    val thumbMetricsProvider = remember(listState) {
        {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalItems == 0 || visibleItems.isEmpty()) {
                ThumbPosition(0f, 1f)
            } else {
                val avgItemSize = visibleItems.map { it.size }.average().toFloat().coerceAtLeast(1f)
                val viewport = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(1f)
                val estimatedTotal = (avgItemSize * totalItems).coerceAtLeast(viewport + 1f)
                val maxScroll = (estimatedTotal - viewport).coerceAtLeast(1f)
                val currentOffset = (listState.firstVisibleItemIndex * avgItemSize) + listState.firstVisibleItemScrollOffset
                val fraction = when {
                    !listState.canScrollBackward -> 0f
                    !listState.canScrollForward -> 1f
                    else -> (currentOffset / maxScroll).coerceIn(0f, 1f)
                }
                val thumbRatio = (viewport / estimatedTotal).coerceIn(0.16f, 0.65f)
                ThumbPosition(fraction, thumbRatio)
            }
        }
    }

    VerticalScrollRailCore(
        visible = visible,
        canScrollUp = canScrollUp,
        canScrollDown = canScrollDown,
        isScrolling = listState.isScrollInProgress,
        thumbMetricsProvider = thumbMetricsProvider,
        onScrubToFraction = { frac ->
            val total = listState.layoutInfo.totalItemsCount
            if (total > 0) {
                val targetIndex = (frac * (total - 1)).roundToInt().coerceIn(0, total - 1)
                scope.launch { listState.scrollToItem(targetIndex) }
            }
        },
        onScrollUp = {
            val info = listState.layoutInfo
            val vp = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(400f)
            scope.launch { listState.animateScrollBy(-vp * 0.85f) }
        },
        onScrollDown = {
            val info = listState.layoutInfo
            val vp = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(400f)
            scope.launch { listState.animateScrollBy(vp * 0.85f) }
        },
        modifier = modifier.padding(top = topPadding, bottom = bottomPadding),
    )
}

/**
 * High-performance interactive right-edge vertical scrollbar sidebar for [LazyGridState].
 */
@Composable
fun ScreenVerticalScrollbar(
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 84.dp,
    bottomPadding: Dp = 84.dp,
) {
    val scope = rememberCoroutineScope()
    val visible by remember(gridState) {
        derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward }
    }
    val canScrollUp by remember(gridState) { derivedStateOf { gridState.canScrollBackward } }
    val canScrollDown by remember(gridState) { derivedStateOf { gridState.canScrollForward } }

    val thumbMetricsProvider = remember(gridState) {
        {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalItems == 0 || visibleItems.isEmpty()) {
                ThumbPosition(0f, 1f)
            } else {
                val firstRow = visibleItems.first().row
                val cols = visibleItems.count { it.row == firstRow }.coerceAtLeast(1)
                val totalRows = ceil(totalItems.toFloat() / cols).toInt().coerceAtLeast(1)
                val avgRowHeight = visibleItems.map { it.size.height }.average().toFloat().coerceAtLeast(1f)
                val viewport = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(1f)
                val estimatedTotal = (avgRowHeight * totalRows).coerceAtLeast(viewport + 1f)
                val maxScroll = (estimatedTotal - viewport).coerceAtLeast(1f)
                val currentOffset = (firstRow * avgRowHeight) + gridState.firstVisibleItemScrollOffset
                val fraction = when {
                    !gridState.canScrollBackward -> 0f
                    !gridState.canScrollForward -> 1f
                    else -> (currentOffset / maxScroll).coerceIn(0f, 1f)
                }
                val thumbRatio = (viewport / estimatedTotal).coerceIn(0.16f, 0.65f)
                ThumbPosition(fraction, thumbRatio)
            }
        }
    }

    VerticalScrollRailCore(
        visible = visible,
        canScrollUp = canScrollUp,
        canScrollDown = canScrollDown,
        isScrolling = gridState.isScrollInProgress,
        thumbMetricsProvider = thumbMetricsProvider,
        onScrubToFraction = { frac ->
            val total = gridState.layoutInfo.totalItemsCount
            if (total > 0) {
                val targetIndex = (frac * (total - 1)).roundToInt().coerceIn(0, total - 1)
                scope.launch { gridState.scrollToItem(targetIndex) }
            }
        },
        onScrollUp = {
            val info = gridState.layoutInfo
            val vp = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(400f)
            scope.launch { gridState.animateScrollBy(-vp * 0.85f) }
        },
        onScrollDown = {
            val info = gridState.layoutInfo
            val vp = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(400f)
            scope.launch { gridState.animateScrollBy(vp * 0.85f) }
        },
        modifier = modifier.padding(top = topPadding, bottom = bottomPadding),
    )
}

/**
 * High-performance interactive right-edge vertical scrollbar sidebar for [ScrollState].
 */
@Composable
fun ScreenVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 24.dp,
    bottomPadding: Dp = 84.dp,
) {
    val scope = rememberCoroutineScope()
    val visible by remember(scrollState) { derivedStateOf { scrollState.maxValue > 0 } }
    val canScrollUp by remember(scrollState) { derivedStateOf { scrollState.value > 0 } }
    val canScrollDown by remember(scrollState) { derivedStateOf { scrollState.value < scrollState.maxValue } }

    val thumbMetricsProvider = remember(scrollState) {
        {
            val maxValue = scrollState.maxValue
            val viewport = scrollState.viewportSize.toFloat().coerceAtLeast(1f)
            if (maxValue <= 0) {
                ThumbPosition(0f, 1f)
            } else {
                val total = maxValue + viewport
                ThumbPosition(
                    fraction = (scrollState.value.toFloat() / maxValue.toFloat()).coerceIn(0f, 1f),
                    thumbRatio = (viewport / total).coerceIn(0.16f, 0.65f),
                )
            }
        }
    }

    VerticalScrollRailCore(
        visible = visible,
        canScrollUp = canScrollUp,
        canScrollDown = canScrollDown,
        isScrolling = scrollState.isScrollInProgress,
        thumbMetricsProvider = thumbMetricsProvider,
        onScrubToFraction = { frac ->
            val target = (frac * scrollState.maxValue).roundToInt().coerceIn(0, scrollState.maxValue)
            scope.launch { scrollState.scrollTo(target) }
        },
        onScrollUp = {
            val vp = scrollState.viewportSize.toFloat().coerceAtLeast(400f)
            scope.launch { scrollState.animateScrollBy(-vp * 0.85f) }
        },
        onScrollDown = {
            val vp = scrollState.viewportSize.toFloat().coerceAtLeast(400f)
            scope.launch { scrollState.animateScrollBy(vp * 0.85f) }
        },
        modifier = modifier.padding(top = topPadding, bottom = bottomPadding),
    )
}

private data class ThumbPosition(
    val fraction: Float,
    val thumbRatio: Float,
)

@Composable
private fun VerticalScrollRailCore(
    visible: Boolean,
    canScrollUp: Boolean,
    canScrollDown: Boolean,
    isScrolling: Boolean,
    thumbMetricsProvider: () -> ThumbPosition,
    onScrubToFraction: (Float) -> Unit,
    onScrollUp: () -> Unit,
    onScrollDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    val active = isDragging || isScrolling

    val thumbWidth by animateDpAsState(
        targetValue = if (active) 7.dp else 5.dp,
        animationSpec = tween(140),
        label = "scrollbar_thumb_width",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        },
        animationSpec = tween(140),
        label = "scrollbar_thumb_color",
    )
    val railAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0.72f,
        animationSpec = tween(160),
        label = "scrollbar_rail_alpha",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(140)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(48.dp)
                .graphicsLayer { alpha = railAlpha },
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.Center,
        ) {
            ScrollRailArrowButton(
                isUp = true,
                enabled = canScrollUp,
                onClick = onScrollUp,
            )

            Box(
                modifier = Modifier
                    .weight(1f, fill = true)
                    .width(48.dp)
                    .pointerInput(visible) {
                        detectTapGestures { offset ->
                            val trackH = size.height.toFloat().coerceAtLeast(1f)
                            onScrubToFraction((offset.y / trackH).coerceIn(0f, 1f))
                        }
                    }
                    .pointerInput(visible) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                val trackH = size.height.toFloat().coerceAtLeast(1f)
                                onScrubToFraction((offset.y / trackH).coerceIn(0f, 1f))
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val trackH = size.height.toFloat().coerceAtLeast(1f)
                                onScrubToFraction((change.position.y / trackH).coerceIn(0f, 1f))
                            },
                        )
                    }
                    .testTag("vertical_scrollbar_rail"),
                contentAlignment = Alignment.TopEnd,
            ) {
                // Subtle persistent track line on right edge
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 5.dp)
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(100.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)),
                )

                // Draggable thumb positioned strictly during layout phase (zero scroll recomposition)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = if (active) 3.dp else 4.dp)
                        .layout { measurable, constraints ->
                            val trackH = constraints.maxHeight.coerceAtLeast(1)
                            val minThumbPx = 44.dp.roundToPx()
                            val metrics = thumbMetricsProvider()
                            val thumbH = (trackH * metrics.thumbRatio).roundToInt().coerceIn(minThumbPx, trackH)
                            val maxOffset = (trackH - thumbH).coerceAtLeast(0)
                            val offsetY = (maxOffset * metrics.fraction).roundToInt()
                            val widthPx = thumbWidth.roundToPx()
                            val placeable = measurable.measure(
                                Constraints.fixed(widthPx, thumbH)
                            )
                            layout(widthPx, trackH) {
                                placeable.placeRelative(0, offsetY)
                            }
                        }
                        .clip(RoundedCornerShape(100.dp))
                        .background(thumbColor),
                )
            }

            ScrollRailArrowButton(
                isUp = false,
                enabled = canScrollDown,
                onClick = onScrollDown,
            )
        }
    }
}

@Composable
private fun ScrollRailArrowButton(
    isUp: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val contentDesc = stringResource(
        if (isUp) R.string.cd_scroll_up else R.string.cd_scroll_down
    )
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(if (isUp) "scrollbar_up_button" else "scrollbar_down_button"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.88f else 0.4f),
            border = BorderStroke(
                1.dp,
                if (enabled) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
            ),
            modifier = Modifier
                .padding(end = 2.dp)
                .size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isUp) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = contentDesc,
                    tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
