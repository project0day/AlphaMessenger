package com.alphamessenger.ui.components

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * A wheel of [count] values; the one in the middle is chosen. [wrap] makes it
 * endless (hours, minutes). Setting [value] from outside turns the wheel to it.
 */
@Composable
fun WheelPicker(
    count: Int,
    value: Int,
    onValue: (Int) -> Unit,
    label: (Int) -> String,
    color: Color,
    modifier: Modifier = Modifier,
    wrap: Boolean = false,
    align: TextAlign = TextAlign.Center,
    rows: Int = 5,
    rowHeight: Dp = 44.dp,
) {
    val half = rows / 2
    // Endless: the values repeat often enough that no fling reaches an end.
    val total = if (wrap) count * WRAP_LAPS else count + 2 * half
    // The wheel is placed by its top row; the value shown is [half] rows below it.
    val first = if (wrap) count * (WRAP_LAPS / 2) + value - half else value
    val state = rememberLazyListState(first)
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val centred by remember(state, rowPx) {
        derivedStateOf {
            val top = state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0
            if (wrap) (top + half) % count else top.coerceIn(0, count - 1)
        }
    }
    val report by rememberUpdatedState(onValue)
    LaunchedEffect(state) { snapshotFlow { centred }.collect { report(it) } }
    // Moved from outside (a time too early was put forward): turn to it, the short way.
    LaunchedEffect(value) {
        snapshotFlow { state.isScrollInProgress }.first { !it }
        if (value == centred) return@LaunchedEffect
        val target = if (wrap) {
            val now = state.firstVisibleItemIndex
            val base = now - now % count
            listOf(base - count, base, base + count).map { it + value - half }.minBy { abs(it - now) }
        } else value
        state.animateScrollToItem(target)
    }
    Box(modifier.height(rowHeight * rows)) {
        LazyColumn(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
            modifier = Modifier.fillMaxWidth().height(rowHeight * rows),
        ) {
            items(total) { i ->
                val v = if (wrap) i % count else i - half
                Box(
                    Modifier.fillMaxWidth().height(rowHeight).graphicsLayer {
                        // Fades and shrinks with its distance from the middle row.
                        val info = state.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.index == i }
                        val mid = (info.viewportEndOffset + info.viewportStartOffset) / 2f
                        val d = if (item == null) 1f else
                            (abs(item.offset + item.size / 2f - mid) / (rowPx * (half + 0.5f))).coerceIn(0f, 1f)
                        alpha = 1f - 0.75f * d
                        val s = 1f - 0.15f * d
                        scaleX = s; scaleY = s
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (wrap || v in 0 until count) Text(
                        label(v), color = color, fontSize = 20.sp, textAlign = align, maxLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private const val WRAP_LAPS = 400
