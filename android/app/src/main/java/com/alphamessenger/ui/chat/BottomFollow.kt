package com.alphamessenger.ui.chat

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.exp

/**
 * Keeps a reader at the bottom of the chat there as rows come in: the rows on screen stay
 * where they are, the new ones are laid out below them, and the list glides up by what is
 * left. It is one motion for everything (messages of both sides, the typing row): a row that
 * comes in mid-glide only lengthens the way, the speed carries on.
 */
internal class BottomFollow(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    /** The reader is still at the bottom. */
    private val following: () -> Boolean,
) {
    private var job: Job? = null
    private var speed = 0f
    private var frameAt = 0L
    /** Our own repositioning ends a scroll in progress: that glide goes on, one the user took over does not. */
    private var repositioned = false
    private var head: String? = null

    var gliding = false
        private set

    /** On the way to the bottom, from the moment the new rows are committed. */
    val busy get() = job?.isActive == true

    /** How far the list still has to glide. */
    val ahead get() = if (busy) left().coerceAtLeast(0f) else 0f

    /** Called as [rows] (newest first, [lead] rows of the list before them) are committed, before their layout. */
    fun onRows(rows: List<MessageUi>, lead: Int, held: Boolean) {
        val first = rows.firstOrNull()?.let { "$lead:${it.id}" }
        val before = head
        head = first
        if (before == null || first == null || before == first || held || !following()) return
        if (list.isScrollInProgress && !gliding) return
        val newest = HashMap<Any, Int>()
        for (i in 0 until minOf(rows.size, LOOK)) newest[rows[i].id] = i
        val anchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key in newest } ?: return
        val at = lead + newest.getValue(anchor.key)
        if (at == 0) return
        repositioned = gliding
        list.requestScrollToItem(at, -anchor.offset)
        follow()
    }

    fun follow() {
        if (job?.isActive == true) return
        job = scope.launch {
            // A fling of the reader's own ends first.
            snapshotFlow { list.isScrollInProgress }.first { !it }
            if (!following()) return@launch
            speed = 0f
            frameAt = 0L
            while (true) {
                try {
                    list.scroll {
                        gliding = true
                        try { glide() } finally { gliding = false }
                    }
                    return@launch
                } catch (e: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    if (!repositioned) return@launch
                    repositioned = false
                }
            }
        }
    }

    /** A critically damped spring to the bottom, measured anew every frame. */
    private suspend fun ScrollScope.glide() {
        val pace = OMEGA / motionScale()
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - frameAt) / 1e9f).takeIf { it in 0.001f..0.05f } ?: 0.008f
            frameAt = now
            var left = left()
            if (left <= 0f) return
            val view = list.layoutInfo.viewportSize.height.toFloat()
            // Far behind (a long absence of frames, a big batch): the last screen is glided over.
            if (view > 0f && left > view) left += scrollBy(view - left)
            val pull = pace * left - speed
            val fade = exp(-pace * dt)
            val rest = (left + pull * dt) * fade
            speed = (pace * (left + pull * dt) - pull).coerceAtLeast(0f) * fade
            scrollBy(-(left - rest).coerceIn(minOf(1f, left), left))
        }
    }

    /** How far the newest row's end is below the bottom; rows not laid out yet are estimated. */
    private fun left(): Float {
        val seen = list.layoutInfo.visibleItemsInfo
        val first = seen.firstOrNull() ?: return 0f
        val hidden = if (first.index == 0) 0f else first.index * (seen.sumOf { it.size } / seen.size).toFloat()
        return hidden - first.offset
    }

    private companion object {
        /** Settles in about a quarter of a second. */
        const val OMEGA = 26f
        /** Rows searched for the one that stays put. */
        const val LOOK = 80
    }
}

/** The system's animation speed, which motion driven by bare frames has to apply itself. */
internal suspend fun motionScale(): Float =
    (currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f).coerceAtLeast(0.05f)
