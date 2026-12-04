package com.alphamessenger.ui.contacts

import com.alphamessenger.R
import com.alphamessenger.data.AlphaCoreRepository
import com.alphamessenger.util.Strings

/**
 * A member leaves a group or channel. A group gets a visible notice, sent while we
 * are still in it (a channel's feed does not); then we drop out and our copy is removed.
 */
suspend fun leaveGroupChat(repository: AlphaCoreRepository, strings: Strings, chatId: String, isGroup: Boolean, isChannel: Boolean) {
    if (isGroup && !isChannel) {
        val myName = runCatching { repository.getMyProfile()?.displayName }.getOrNull().orEmpty()
        val shown = myName.ifBlank { strings.get(R.string.chat_member_fallback) }
        runCatching { repository.sendText(chatId, com.alphamessenger.ui.chat.buildLeaveNotice(shown)) }
    }
    runCatching { repository.leaveChat(chatId) }
    runCatching { repository.deleteChat(chatId) }
}
