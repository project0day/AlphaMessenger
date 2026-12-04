package com.alphamessenger.ui.chat

import kotlinx.coroutines.Deferred
import uniffi.alphamessenger.MessageInfo

/**
 * The first page of a chat's history, read when its row is tapped. A chat shown before
 * opens from [ConversationSnapshotCache]; one never shown waits briefly for this read so
 * it appears with its messages, and the chat's first load takes it instead of reading
 * again. Short-lived: an entry not taken within [FRESH_MS] is ignored.
 */
object ChatOpenPrefetch {
    /** The window a chat opens with (the chat's own first page). */
    const val PAGE: UInt = 100u
    private const val FRESH_MS = 1_000L

    private class Entry(val rows: Deferred<List<MessageInfo>?>, val at: Long)

    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    fun put(chatId: String, rows: Deferred<List<MessageInfo>?>) {
        entries[chatId] = Entry(rows, android.os.SystemClock.elapsedRealtime())
    }

    /** The prefetched page of [chatId], once; null when none or too old. */
    suspend fun take(chatId: String): List<MessageInfo>? {
        val e = entries.remove(chatId) ?: return null
        if (android.os.SystemClock.elapsedRealtime() - e.at > FRESH_MS) return null
        return runCatching { e.rows.await() }.getOrNull()
    }
}
