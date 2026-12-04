package com.alphamessenger.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Unread messages per chat (muted and archived chats left out), as of the last chat-list read. */
object UnreadTotals {
    private val _byChat = MutableStateFlow<Map<String, Int>>(emptyMap())
    val byChat: StateFlow<Map<String, Int>> = _byChat.asStateFlow()

    fun update(chats: List<uniffi.alphamessenger.ChatInfo>) {
        _byChat.value = chats.asSequence()
            .filter { it.mutedUntil == 0uL && it.archivedAt == 0uL }
            .map { it.id to maxOf(it.unreadCount.toInt(), if (it.unreadOverride) 1 else 0) }
            .filter { it.second > 0 }
            .toMap()
    }
}
