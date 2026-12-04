package com.alphamessenger.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Rect
import com.alphamessenger.R
import com.alphamessenger.ui.chat.bubbles.DocumentThumbCache
import com.alphamessenger.ui.chat.bubbles.MediaImageCache
import com.alphamessenger.ui.components.GlassState
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The action menu of one message: reactions, reply, copy, forward, save, delete, moderation. */
@Composable
internal fun ChatActionSheetHost(
    msg: MessageUi,
    o: ChatOverlays,
    viewModel: ChatViewModel,
    state: ChatState,
    colors: AlphaColorScheme,
    bubbleBounds: Map<String, BubbleSpot>,
    messageBounds: Map<String, Rect>,
    chatHaze: GlassState,
    protectedChannel: Boolean,
    readerOnly: Boolean,
    scope: CoroutineScope,
    react: (String, String) -> Unit,
    replyAndType: (MessageUi) -> Unit,
) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    // A discussion's moderator on someone else's comment: the author's
    // restriction as it is right now, from the core.
    val moderated = state.discussion?.canModerate == true && !msg.isOutgoing && !msg.isDeleted &&
        msg.callLog == null && msg.timerSeconds == null
    val mutedUntil by androidx.compose.runtime.produceState(0L, msg.id, moderated) {
        if (moderated) value = viewModel.commenterMutedUntil(msg)
    }
    MessageActionSheet(
        message = msg,
        colors = colors,
        anchor = o.menuSpot?.takeIf { it.first == msg.id }?.second?.bounds
            ?: o.menuRow?.takeIf { it.first == msg.id }?.second
            ?: bubbleBounds[msg.id]?.bounds ?: messageBounds[msg.id],
        hole = o.menuSpot?.takeIf { it.first == msg.id }?.second?.shape ?: bubbleBounds[msg.id]?.shape,
        haze = chatHaze,
        moderation = if (moderated) ({
            com.alphamessenger.ui.channel.CommentModerationSection(
                authorName = msg.senderName.orEmpty(),
                mutedUntil = mutedUntil,
                colors = colors,
                onAction = { choice -> viewModel.moderateComment(choice.on(msg)); o.actionSheetMsg = null },
            )
        }) else null,
        reactionPolicy = state.reactionPolicy,
        startWithPicker = o.actionSheetPicker,
        allowCopyPhoto = !protectedChannel && !msg.isViewOnce,
        readerOnly = readerOnly,
        canDelete = state.deleteScope(msg) != DeleteScope.NONE,
        // Only while the channel has comments on: closing or opening one post.
        onToggleComments = if (state.channel?.comments == true && state.isOwner) ({
            val pid = msg.id.substringBefore("#al")
            viewModel.setPostCommentsOpen(pid, state.channel?.commentsOpen(pid) != true)
            o.actionSheetMsg = null
        }) else null,
        commentsOpen = state.channel?.commentsOpen(msg.id.substringBefore("#al")) == true,
        onTogglePin = if (state.canPin && !msg.isDeleted && msg.callLog == null && msg.timerSeconds == null)
            ({ viewModel.togglePin(msg.id); o.actionSheetMsg = null }) else null,
        isPinned = msg.id.substringBefore("#al") in state.pinnedIds,
        onDismiss = { o.actionSheetMsg = null },
        onSelectText = if ((msg.text.isNotBlank() || !msg.mediaCaption.isNullOrBlank()) && !msg.isDeleted && !msg.isStickerLike) {
            { o.selectTextOf = msg.text.ifBlank { msg.mediaCaption.orEmpty() }; o.selectTextMsg = msg; o.actionSheetMsg = null }
        } else null,
        onReact = { emoji -> react(msg.id, emoji); o.actionSheetMsg = null },
        onReply = { replyAndType(msg); o.actionSheetMsg = null },
        onCopy = {
            if (protectedChannel) {
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            } else {
            val cm = chatCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("msg", msg.text.ifBlank { msg.mediaCaption ?: "" }))
            android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_copied), android.widget.Toast.LENGTH_SHORT).show()
            }
            o.actionSheetMsg = null
        },
        onEdit = { o.editingMsg = msg; o.actionSheetMsg = null },
        onDelete = { o.deleteDialogIds = listOf(msg.id); o.actionSheetMsg = null },
        // Our own message that has not gone out yet: the queue knows whether
        // work is running or has failed, and the offers differ. Ask the queue,
        // not the transfer engine: its state lives in memory and does not
        // survive a restart, while the work sits on disk.
        onCancelSend = if (msg.isOutgoing && viewModel.sendInFlight(msg.id))
            { { viewModel.cancelUpload(msg.id); o.actionSheetMsg = null } } else null,
        onRetrySend = if (msg.isOutgoing && viewModel.sendFailed(msg.id))
            { { viewModel.retryPendingMedia(msg.id); o.actionSheetMsg = null } }
        // A text still under the clock: it is not out, so nothing else applies to it yet.
        else if (msg.isOutgoing && msg.status == MessageStatus.SENDING && !msg.isMedia && !msg.isDeleted)
            { { viewModel.resendNow(); o.actionSheetMsg = null } }
        else null,
        onForward = {
 // one-time (view-once) messages are never forwarded;
            // neither are a protected channel's posts.
            if (protectedChannel)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            else if (msg.isViewOnce)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_viewonce_no_forward), android.widget.Toast.LENGTH_SHORT).show()
            else o.forwardIds = listOf(msg.id)
            o.actionSheetMsg = null
        },
        onSaved = {
            if (protectedChannel)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            else if (msg.isViewOnce)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_viewonce_no_forward), android.widget.Toast.LENGTH_SHORT).show()
            else viewModel.forwardToSaved(listOf(msg.id))
            o.actionSheetMsg = null
        },
        onSelect = {
            o.selectionMode = true
            o.selectedIds = o.selectedIds + msg.id
            o.actionSheetMsg = null
        },
        onSaveGallery = {
            viewModel.saveMediaToGallery(msg.albumItems ?: listOf(msg))
            o.actionSheetMsg = null
        },
        onSaveSticker = if (protectedChannel) null
        else if (!msg.isMedia && com.alphamessenger.ui.emoji.bigEmojiOf(msg.text) != null &&
            com.alphamessenger.ui.emoji.AnimatedEmoji.codeOf(chatCtx, msg.text.trim()) != null) ({
            // A big animated emoji: kept among my stickers as its animation.
            o.actionSheetMsg = null
            scope.launch {
                val ok = com.alphamessenger.ui.sticker.StickerStore.saveAnimatedEmoji(
                    chatCtx, msg.text.trim(), chatCtx.getString(R.string.sticker_saved_pack))
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(if (ok) R.string.sticker_saved else R.string.chat_file_prepare_failed),
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        })
        else if (!msg.isSticker) null else ({
            o.actionSheetMsg = null
            scope.launch {
                val ref = msg.mediaRefJson
                val path = msg.localMediaPath?.takeIf { java.io.File(it).exists() }
                    ?: ref?.let { MediaPathCache[it] }?.takeIf { java.io.File(it).exists() }
                    ?: ref?.let { viewModel.repository.downloadMediaToCache(it) }
                val ok = path != null && com.alphamessenger.ui.sticker.StickerStore.saveReceived(
                    chatCtx, path, ref, msg.stickerEmoji.orEmpty(), chatCtx.getString(R.string.sticker_saved_pack))
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(if (ok) R.string.sticker_saved else R.string.chat_file_prepare_failed),
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }),
        onSaveGif = if (!msg.isGif || protectedChannel || msg.isViewOnce) null else ({
            o.actionSheetMsg = null
            scope.launch {
                val ref = msg.mediaRefJson
                val path = msg.localMediaPath?.takeIf { java.io.File(it).exists() }
                    ?: ref?.let { MediaPathCache[it] }?.takeIf { java.io.File(it).exists() }
                    ?: ref?.let { viewModel.repository.downloadMediaToCache(it) }
                val ok = path != null &&
                    com.alphamessenger.ui.gif.GifLibrary.save(chatCtx, java.io.File(path), msg.mediaCaption.orEmpty())
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(if (ok) R.string.gif_saved else R.string.chat_file_prepare_failed),
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }),
        onShare = {
            o.actionSheetMsg = null
            scope.launch {
                // An album goes out whole; a single message as itself.
                val items = (msg.albumItems ?: listOf(msg)).mapNotNull { m ->
                    val ref = m.mediaRefJson
                    val path = m.localMediaPath?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { MediaPathCache[it] }?.takeIf { java.io.File(it).exists() }
                        ?: ref?.let { viewModel.repository.downloadMediaToCache(it) }
                    path?.let { com.alphamessenger.util.ShareOut.Item(it, m.mediaFilename, m.mediaType) }
                }
                val ok = items.isNotEmpty() &&
                    com.alphamessenger.util.ShareOut.share(chatCtx, items, chatCtx.getString(R.string.common_share))
                if (!ok) android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_file_prepare_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        onClearCache = {
            val items = msg.albumItems ?: listOf(msg)
            val refs = items.mapNotNull { it.mediaRefJson }
            refs.forEach { ref ->
                MediaPathCache.remove(ref)
                runCatching { MediaImageCache.remove(ref) }
                runCatching { DocumentThumbCache.remove(ref) }
                MediaCacheEvictions.evict(ref)
            }
            // Deletion and the sender-copy decision happen in the ViewModel,
            // in the background: telling whether the send has finished needs a
            // queue query. The screen only shows the result, and success means
            // bytes REALLY freed — not "the file exists somewhere", which is
            // exactly the case where nothing was deleted.
            viewModel.clearMediaCache(msg) { freed ->
                android.widget.Toast.makeText(
                    chatCtx,
                    if (freed > 0L)
                        chatCtx.getString(R.string.chat_cache_cleared, com.alphamessenger.media.MediaSizeFormat.short(freed))
                    else chatCtx.getString(R.string.chat_cache_empty),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            o.actionSheetMsg = null
        },
    )
}
