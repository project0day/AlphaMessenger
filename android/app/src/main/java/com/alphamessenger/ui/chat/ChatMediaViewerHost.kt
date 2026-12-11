package com.alphamessenger.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.alphamessenger.R
import com.alphamessenger.ui.chat.media.MediaItem as AlphaMediaItem
import com.alphamessenger.ui.chat.media.MediaViewer
import com.alphamessenger.ui.chat.media.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The fullscreen viewer over the chat: pages through the whole chat's media,
 * starting at the opened file, with the same actions as the chat.
 */
@Composable
internal fun ChatMediaViewerHost(
    path: String,
    o: ChatOverlays,
    viewModel: ChatViewModel,
    state: ChatState,
    scope: CoroutineScope,
    react: (String, String) -> Unit,
) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    // Flat list of the chat's media messages (album items expanded),
    // oldest→newest — the swipe order matches the message feed.
    // A whisper or a view-once is opened only from its own row, under its own rules:
    // paging through the chat's media must never reach it.
    // A photo folded into an album already comes with the album: listing its own row too repeats it.
    // Senders by their real names, as the bubbles show them, never the "peer…XX" placeholder.
    fun named(m: MessageUi): MessageUi {
        if (m.isOutgoing) return m
        val real = state.peerProfiles[m.senderId]?.displayName?.takeIf { it.isNotBlank() }
            ?: state.peerDisplayName.takeIf { it.isNotBlank() && !state.isGroup }
        return if (real != null) m.copy(senderName = real) else m
    }
    val galleryMsgs = remember(state.messages, state.whispers, state.peerProfiles, state.peerDisplayName) {
        state.messages.filterNot { it.hiddenInAlbum || it.isDeleted || it.isOneTime || it.id in state.whispers }.map(::named).flatMap { m ->
            // The album caption belongs to the album: every item shows it.
            m.albumItems?.map { named(it).copy(mediaCaption = it.mediaCaption ?: m.mediaCaption) } ?: listOf(m)
        }
    }
    // A picture sent as a file opens among the chat's files, every kind with a page of its own;
    // a photo or video opens among the photos and videos.
    val openedAsFile = remember(o.fullscreenMediaMessageId, galleryMsgs) {
        galleryMsgs.firstOrNull { it.id == o.fullscreenMediaMessageId }?.mediaType == "file"
    }
    // A place opens its own map, not a page here: paging over it would show black.
    val galleryItems = remember(galleryMsgs, openedAsFile) {
        if (openedAsFile) galleryMsgs.filter { it.mediaType == "file" }.mapNotNull { it.toMediaItem(withDocuments = true) }
        else galleryMsgs.mapNotNull { it.toMediaItem() }.filter { it.kind != com.alphamessenger.ui.chat.media.MediaItem.Kind.LOCATION }
    }
    // MediaItem.id == MessageUi.id → reverse mapping for Overlay actions.
    val msgById = remember(galleryMsgs) { galleryMsgs.associateBy { it.id } }
    val startIndex = remember(path, o.fullscreenMediaMessageId, galleryItems) {
        // First the EXACT message that was tapped. A forwarded copy shares
        // the original's file path, so a path lookup would land on the first
        // (oldest) message with the same file.
        val byMessage = o.fullscreenMediaMessageId?.let { id ->
            galleryItems.indexOfFirst { it.id == id }
        }?.takeIf { it >= 0 }
        byMessage ?: run {
            val base = path.substringAfterLast('/').substringAfterLast('\\')
            galleryItems.indexOfFirst { item ->
                item.localPath == path || run {
                    val cached = viewModel.repository.cachedMediaPathIfPresent(item.refJson)
                    cached == path || (cached != null && base.isNotEmpty() &&
                        cached.substringAfterLast('/').substringAfterLast('\\') == base)
                }
            }
        }
    }
    // The SET defines the SOURCE, not the viewer. We page through the
    // WHOLE chat media feed: swiping left/right moves to the neighbouring
 // photo or video instead of hitting the bounds of a
    // single message.
    val opened = if (startIndex >= 0) galleryItems.getOrNull(startIndex) else null
    val ownerMsg = opened?.let { msgById[it.id] }
    val albumSiblings = ownerMsg?.id?.substringBefore("#al")?.let { headId ->
        state.messages.firstOrNull { it.id == headId }?.albumItems
    }
    // A stable set: recreating it on every recomposition cut the animation
    // short (the Animatable was rebuilt, the hero lived ~120ms instead of 300).
    // Fixed for the whole open: a reaction or reply reloads the message list,
    // and a rebuilt set restarted the viewer (black screen, video still playing).
    val collection = remember(path, o.fullscreenMediaMessageId) { when {
        // Item not in the gallery (an image-as-file, not-yet-decrypted
        // media). Find the message owning the path and take ITS id — else the
        // Hero cannot find the bubble bounds and the transition degrades to
        // a fade.
        opened == null -> {
            val ownerId = galleryMsgs.firstOrNull { m ->
                m.localMediaPath == path ||
                    m.mediaRefJson?.let { r -> viewModel.repository.cachedMediaPathIfPresent(r) } == path
            }?.id
            com.alphamessenger.ui.chat.media.MediaCollection.single(
                AlphaMediaItem(
                    id = ownerId ?: path,
                    kind = AlphaMediaItem.kindOf("file", path),
                    localPath = path,
                ),
            )
        }
        // The whole chat feed, starting at the opened item. Album items are
        // already expanded in galleryItems, so an album pages like any other
        // item — and continues into the neighbouring messages.
        else -> com.alphamessenger.ui.chat.media.MediaCollection.chat(galleryItems, startIndex)
    } }
    // The viewer covers the chat: what arrives meanwhile is read on return.
    DisposableEffect(Unit) {
        val cover = Any()
        viewModel.setScreenCovered(cover, true)
        onDispose { viewModel.setScreenCovered(cover, false) }
    }
    MediaViewer(
        collection = collection,
        downloadOf = { item -> item.refJson?.let { viewModel.transferUi.flowFor(com.alphamessenger.transfer.TransferKey.download(it)) } },
        source = com.alphamessenger.ui.chat.media.MediaSource(
            messageId = collection.items.getOrNull(collection.startIndex)?.id,
        ),
        onDismiss = {
            o.fullscreenMediaPath = null
            o.fullscreenMediaMessageId = null
            // The viewer may have fetched the file itself (▶ on an
            // undownloaded video) — the transfer engine does not know, and the
            // bubble keeps a "download" badge. Ask for a re-check: consider()
            // only reads the disk (an evicted file whose bytes are back becomes
            // ready); it never starts a download the policy would not.
            viewModel.transferUi.let { ui ->
                galleryMsgs.forEach { m ->
                    val ref = m.mediaRefJson ?: return@forEach
                    ui.consider(
                        com.alphamessenger.transfer.TransferKey.download(ref), m.mediaType, m.mediaFilename,
                        m.mediaSizeBytes ?: 0L, m.isOutgoing, m.localMediaPath, m.id,
                    )
                }
            }
        },
        onDownload = { item ->
            msgById[item.id]?.let { viewModel.saveMediaToGallery(listOf(it)) }
        },
        repository = viewModel.repository,
        // The "three dots" menu actions — the same operations as in chat.
        onForward = { item ->
            msgById[item.id]?.let { m ->
                o.fullscreenMediaPath = null
                o.forwardIds = listOf(m.id)
            }
        },
        onReply = { item ->
            msgById[item.id]?.let { m ->
                o.fullscreenMediaPath = null
                viewModel.setReplyTo(m)
            }
        },
 // Answer / react right from the viewer — the viewer stays open.
        onQuickReply = { item, text ->
            msgById[item.id]?.let { m ->
                viewModel.sendQuickReply(m, text) { ok ->
                    android.widget.Toast.makeText(
                        chatCtx,
                        chatCtx.getString(if (ok) R.string.viewer_reply_sent else R.string.chat_media_send_failed),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onReact = if (state.reactionPolicy.enabled) ({ item, emoji -> react(item.id.substringBefore("#al"), emoji) }) else null,
        reactionPolicy = state.reactionPolicy,
        myReactions = { item ->
            state.messages.firstOrNull { it.id == item.id.substringBefore("#al") }?.myReactions ?: emptySet()
        },
        reactions = { item ->
            state.messages.firstOrNull { it.id == item.id.substringBefore("#al") }?.reactions ?: emptyMap()
        },
        onShowInChat = { item ->
            msgById[item.id]?.let { m ->
                o.fullscreenMediaPath = null
                // An album child id of the form "<msg>#alN" → jump to the
                // head message itself.
                val target = m.id.substringBefore("#al")
                o.highlightedId = target
                o.mediaScrollToId = target
            }
        },
        onShare = { item ->
            msgById[item.id]?.let { m ->
                o.fullscreenMediaPath = null
                scope.launch {
                    val ref = m.mediaRefJson
                    val path = m.localMediaPath?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { MediaPathCache[it] }?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { viewModel.repository.downloadMediaToCache(it) }
                    if (path != null) shareMediaExternally(chatCtx, path, m.mediaFilename, m.mediaType)
                    else android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_file_prepare_failed), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
        onOpenWith = { item ->
            msgById[item.id]?.let { m ->
                scope.launch {
                    val ref = m.mediaRefJson
                    val path = m.localMediaPath?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { MediaPathCache[it] }?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { viewModel.repository.downloadMediaToCache(it) }
                    if (path != null) openFileExternally(chatCtx, path, m.mediaType, m.mediaFilename)
                    else android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_file_not_downloaded), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}
