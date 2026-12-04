package com.alphamessenger.ui.contacts

import com.alphamessenger.data.AlphaCoreRepository
import com.alphamessenger.ui.chat.MessageUi
import com.alphamessenger.ui.chat.MessageUiLabels
import com.alphamessenger.ui.chat.isOneTime
import com.alphamessenger.ui.chat.markWhispers
import com.alphamessenger.ui.chat.toMessageUi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A chat's shared media by kind, newest first; an album's parts one by one. */
data class SharedMediaSet(
    val media: List<MessageUi> = emptyList(),
    val files: List<MessageUi> = emptyList(),
    val music: List<MessageUi> = emptyList(),
    val voice: List<MessageUi> = emptyList(),
    val links: List<MessageUi> = emptyList(),
) {
    val count: Int get() = media.size + files.size + music.size + voice.size + links.size
}

/**
 * What the info page needs before the core answers, kept in memory per chat:
 *  - the shared media, preloaded while the chat itself is open, so the page shows
 *    it on its first frame and only refreshes behind it;
 *  - the 1:1 peer's name and picture as the open chat shows them (the core's own
 *    row for a direct chat carries only a key-derived placeholder name).
 */
object ContactInfoCache {
    private const val MAX_CHATS = 16
    private const val SHARED_PAGE = 600

    private val shared = object : LinkedHashMap<String, SharedMediaSet>(MAX_CHATS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SharedMediaSet>) = size > MAX_CHATS
    }
    private val headers = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()
    private val loading = Mutex()

    @Synchronized
    fun sharedNow(chatId: String): SharedMediaSet? = shared[chatId]

    @Synchronized
    private fun putShared(chatId: String, set: SharedMediaSet) { shared[chatId] = set }

    @Synchronized
    fun trim() { shared.clear() }

    @Synchronized
    fun forget(chatId: String) { shared.remove(chatId); headers.remove(chatId) }

    fun header(chatId: String): Pair<String, String>? = headers[chatId]

    fun putHeader(chatId: String, name: String, avatarPath: String) {
        if (chatId.isNotBlank() && name.isNotBlank()) headers[chatId] = name to avatarPath
    }

    /** Reads [chatId]'s shared media from the core and keeps it. Whispers and view-once never. */
    suspend fun loadShared(repo: AlphaCoreRepository, labels: MessageUiLabels, chatId: String, ownNpub: String): SharedMediaSet =
        loading.withLock {
            val whisperIds = repo.whisperIds(chatId)
            suspend fun kinds(vararg k: String): List<MessageUi> =
                repo.chatMedia(chatId, k.toList(), limit = SHARED_PAGE)
                    .map { it.toMessageUi(ownNpub, labels) }
                    .markWhispers(whisperIds)
                    .filter { !it.isDeleted && !it.isOneTime }
                    .flatMap { m -> if (m.mediaType == "album") m.albumItems.orEmpty() else listOf(m) }
            SharedMediaSet(
                media = kinds("media").filter { !it.isSticker },
                files = kinds("file", "doc", "app", "archive"),
                music = kinds("music"),
                voice = kinds("voice", "round"),
                links = kinds("link"),
            ).also { putShared(chatId, it) }
        }
}
