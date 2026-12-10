package com.alphamessenger.ui.contacts

import com.alphamessenger.data.AlphaCoreRepository

/**
 * We leave a group or channel: the core tells the members (a row of the group's
 * history), then our copy is removed.
 */
suspend fun leaveGroupChat(repository: AlphaCoreRepository, chatId: String) {
    runCatching { repository.leaveChat(chatId) }
    runCatching { repository.deleteChat(chatId) }
}
