package com.alphamessenger.ui.chat

import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Where the reader left each chat, kept across restarts: the bottom-most message on
 * screen and how far it was scrolled. No entry means the chat was left at its newest
 * message, and opens there.
 */
object ChatScrollMemory {
    data class Spot(val messageId: String, val offset: Int)

    private const val PREFS = "chat_scroll"

    fun get(ctx: Context, key: String): Spot? {
        val raw = prefs(ctx).getString(key, null) ?: return null
        val id = raw.substringBeforeLast('|').takeIf { it.isNotEmpty() } ?: return null
        return Spot(id, raw.substringAfterLast('|').toIntOrNull() ?: 0)
    }

    fun put(ctx: Context, key: String, spot: Spot?) {
        val p = prefs(ctx)
        val now = spot?.let { it.messageId + "|" + it.offset }
        if (p.getString(key, null) == now) return
        p.edit().apply { if (now == null) remove(key) else putString(key, now) }.apply()
    }

    /**
     * Called while the list is composed. The first rows that hold the place the chat was
     * left are laid out there at once, so no frame shows the newest messages first. The
     * history read already reaches that place (ChatViewModel.loadMessages); rows without
     * it wait for the fresh read, and a place no longer in it is let go: the newest shows.
     * [skip]: the chat opens elsewhere (unread, a message asked for, scheduled).
     */
    fun openWhereLeft(
        ctx: Context, key: String, overlays: ChatOverlays, listState: LazyListState,
        rendered: List<MessageUi>, typingLead: Int, fresh: Boolean, skip: Boolean,
    ) {
        if (rendered.isEmpty()) return
        if (!overlays.leftAtRead) {
            overlays.leftAtRead = true
            overlays.leftAt = if (skip) null else get(ctx, key)
            overlays.opensWhereLeft = overlays.leftAt != null
        }
        val spot = overlays.leftAt ?: return
        val idx = rendered.indexOfFirst { it.id.substringBefore("#al") == spot.messageId }
        if (idx >= 0) {
            listState.requestScrollToItem(idx + typingLead, spot.offset)
            overlays.leftAt = null
        } else if (fresh) overlays.leftAt = null
    }

    /** The spot [listState] shows now; null at the newest message. */
    fun spotOf(listState: LazyListState): Spot? {
        val index = listState.firstVisibleItemIndex
        if (index == 0) return null
        val first = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
        // Message rows are keyed by their id; the list's own rows (typing, banners) by "__…".
        val id = (first.key as? String)?.takeUnless { it.startsWith("__") } ?: return null
        return Spot(id.substringBefore("#al"), listState.firstVisibleItemScrollOffset)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * Saves the reader's place when the chat is left or the app goes to the background,
 * as long as the list shows the chat's real rows ([settled]).
 */
@Composable
fun RememberChatScroll(key: String, listState: LazyListState, settled: Boolean) {
    val ctx = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val ready by rememberUpdatedState(settled)
    DisposableEffect(key, listState, lifecycle) {
        val save = { if (ready) ChatScrollMemory.put(ctx, key, ChatScrollMemory.spotOf(listState)) }
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) save() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            save()
        }
    }
}
