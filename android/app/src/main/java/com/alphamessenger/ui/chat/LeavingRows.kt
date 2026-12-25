package com.alphamessenger.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/**
 * Deleted messages on screen stay in the list a moment longer: each fades where it stands
 * while its height folds, so the rows around it close up smoothly instead of jumping.
 */
@Stable
class LeavingRows {
    private val leaving = HashMap<String, MessageUi>()
    private var folded by mutableIntStateOf(0)
    private var shown: List<MessageUi> = emptyList()
    private var source: List<MessageUi>? = null

    /** [rows] (newest first, built from [all]) with the leaving ones kept in their places. */
    fun keep(rows: List<MessageUi>, all: List<MessageUi>, list: LazyListState, live: Boolean): List<MessageUi> {
        folded // Read, so that a finished fold builds the list again.
        if (!live) { leaving.clear(); return rows }
        if (all === source && leaving.isEmpty()) return rows
        val ids = rows.mapTo(HashSet(rows.size)) { it.id }
        leaving.keys.removeAll(ids)
        if (source != null && all !== source) {
            val before = shown.mapTo(HashSet(shown.size)) { it.id }
            val gone = shown.filter { it.id !in ids && it.id !in leaving }
            // Rows that came in along with it (older history filling the page aside) mean a
            // replacement, and a row still in the chat is only filtered out: neither is a deletion.
            val stayed = rows.indexOfLast { it.id in before }
            if (gone.isNotEmpty() && stayed >= 0 && (0..stayed).all { rows[it].id in before }) {
                val held = all.mapTo(HashSet(all.size)) { it.id }
                val seen = list.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
                for (m in gone) if (m.id !in held && m.id in seen) leaving[m.id] = m
            }
        }
        if (leaving.isEmpty()) return rows
        // Each goes right before the nearest older row that stays.
        val out = ArrayList<MessageUi>(rows.size + leaving.size)
        val ahead = HashMap<String?, MutableList<MessageUi>>()
        var older: String? = null
        for (m in shown.asReversed()) {
            if (m.id in ids) older = m.id
            else leaving[m.id]?.let { ahead.getOrPut(older) { ArrayList() }.add(0, it) }
        }
        for (m in rows) { ahead[m.id]?.let(out::addAll); out.add(m) }
        ahead[null]?.let(out::addAll)
        return out
    }

    fun onShown(rows: List<MessageUi>, all: List<MessageUi>) { shown = rows; source = all }

    fun has(id: String) = id in leaving

    /** The message above [index] that stays: the one a day's date is decided against. */
    fun olderOf(rows: List<MessageUi>, index: Int): MessageUi? {
        var i = index + 1
        while (i < rows.size && rows[i].id in leaving) i++
        return rows.getOrNull(i)
    }

    @Composable
    fun fold(id: String): Modifier {
        if (id !in leaving) return Modifier
        val fold = remember(id) { Animatable(1f) }
        LaunchedEffect(id) { fold.animateTo(0f, tween(FOLD_MS, easing = CLOSE)); done(id) }
        DisposableEffect(id) { onDispose { done(id) } }
        return Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                val h = (p.height * fold.value).roundToInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }
            .graphicsLayer { alpha = ((fold.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
    }

    private fun done(id: String) {
        if (leaving.remove(id) == null) return
        shown = shown.filter { it.id != id }
        folded++
    }

    private companion object {
        const val FOLD_MS = 250
        val CLOSE = CubicBezierEasing(0.2f, 0.01f, 0.28f, 0.91f)
    }
}
