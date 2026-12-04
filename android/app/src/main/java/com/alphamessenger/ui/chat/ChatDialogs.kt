package com.alphamessenger.ui.chat

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.chat.text.LinkAction
import com.alphamessenger.ui.chat.text.LinkActionSheet
import com.alphamessenger.ui.theme.AlphaColorScheme

/** Who reacted with what; tapping an emoji toggles my own. */
@Composable
internal fun ChatReactionsSheet(m: MessageUi, o: ChatOverlays, viewModel: ChatViewModel, state: ChatState, colors: AlphaColorScheme, react: (String, String) -> Unit) {
    val live = state.messages.firstOrNull { it.id == m.id } ?: m
    val me by androidx.compose.runtime.produceState<uniffi.alphamessenger.ProfileInfo?>(null) {
        value = runCatching { viewModel.repository.getMyProfile() }.getOrNull()
    }
    ReactionsListSheet(
        message = live,
        ownId = state.ownId,
        myName = me?.displayName.orEmpty(),
        myAvatar = me?.avatarPath.orEmpty(),
        nameOf = { sid ->
            state.peerProfiles[sid]?.displayName?.takeIf { it.isNotBlank() }
                ?: (if (!state.isGroup) state.peerDisplayName.takeIf { it.isNotBlank() } else null)
                ?: stringResource(R.string.chat_member_fallback)
        },
        avatarOf = { sid -> state.peerProfiles[sid]?.avatarPath.orEmpty().ifBlank { if (!state.isGroup) state.peerAvatarPath else "" } },
        colors = colors,
        onToggle = { emoji -> react(live.id, emoji) },
        onDismiss = { o.reactionsMsg = null },
    )
}

/** Forward the chosen messages to one or more chats at once. */
@Composable
internal fun ChatForwardPicker(ids: List<String>, o: ChatOverlays, viewModel: ChatViewModel, state: ChatState, colors: AlphaColorScheme) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    ForwardTargetsPicker(
        viewModel = viewModel,
        summary = forwardSummary(state.messages.filter { it.id in ids }),
        colors = colors,
        onDismiss = { o.forwardIds = null },
        onConfirm = { targetIds, comment, plain ->
 // classic multi-forward: send the selected messages to
            // EVERY chosen recipient at once (reuse pipeline, no re-upload), plus an
            // optional comment. Stay in the current screen; a toast confirms.
            viewModel.forwardToTargets(ids, targetIds, comment, plain)
            o.forwardIds = null
            o.exitSelection()
            android.widget.Toast.makeText(
                chatCtx,
                if (targetIds.size > 1) chatCtx.getString(R.string.chat_forwarded_count, targetIds.size) else chatCtx.getString(R.string.chat_forwarded),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        },
    )
}

/** A whisper opened for reading: once, then it burns. */
@Composable
internal fun ChatWhisperReader(id: String, o: ChatOverlays, viewModel: ChatViewModel, state: ChatState) {
    if (state.whispers[id]?.glance == true) {
        com.alphamessenger.ui.chat.whisper.GlanceReader(
            senderName = state.peerDisplayName.ifBlank { stringResource(R.string.chat_member_fallback) },
            loadSecret = { viewModel.whisperSecret(id) },
            loadMedia = { ref -> viewModel.whisperPhoto(ref) },
            onBurn = { used, shot ->
                com.alphamessenger.ui.chat.whisper.WhisperBurnFx.mark(id)
                viewModel.burnWhisper(id, used, shot)
            },
            onForgetMedia = { ref -> viewModel.forgetWhisperPhoto(ref) },
            onClose = { o.whisperOpen = null },
        )
    } else {
        com.alphamessenger.ui.chat.whisper.WhisperReader(
            senderName = state.peerDisplayName.ifBlank { stringResource(R.string.chat_member_fallback) },
            loadSecret = { viewModel.whisperSecret(id) },
            loadPhoto = { ref -> viewModel.whisperPhoto(ref) },
            onBurn = { used, shot ->
                com.alphamessenger.ui.chat.whisper.WhisperBurnFx.mark(id)
                viewModel.burnWhisper(id, used, shot)
            },
            onForgetPhoto = { ref -> viewModel.forgetWhisperPhoto(ref) },
            onClose = { o.whisperOpen = null },
        )
    }
}

@Composable
internal fun LeaveChannelDialog(o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme, onBack: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { o.confirmLeaveChannel = false },
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(R.string.channel_leave_title) + "?", color = colors.textPrimary) },
        text = { Text(stringResource(R.string.channel_leave_confirm_text), color = colors.textSecondary, fontSize = 14.sp) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { o.confirmLeaveChannel = false; viewModel.leaveChannelAndExit { onBack() } }) {
                Text(stringResource(R.string.leave_action), color = colors.danger)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { o.confirmLeaveChannel = false }) {
                Text(stringResource(R.string.common_cancel), color = colors.textMuted)
            }
        },
    )
}

@Composable
internal fun EndSecretChatDialog(o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme, onBack: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { o.confirmSecretEnd = false },
        text = { Text(stringResource(R.string.secret_end_confirm)) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                o.confirmSecretEnd = false
                viewModel.endSecretChat { onBack() }
            }) { Text(stringResource(R.string.secret_end), color = colors.danger) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { o.confirmSecretEnd = false }) {
                Text(stringResource(R.string.secret_not_now))
            }
        },
    )
}

/** A tapped link that asks first: open it, or join the chat it invites to. */
@Composable
internal fun ChatLinkActionSheet(action: LinkAction, o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    LinkActionSheet(
        action = action,
        colors = colors,
        onDismiss = { o.pendingLinkAction = null },
        onOpenInvite = { link ->
            o.pendingLinkAction = null
            viewModel.joinViaLink(link) { m ->
                android.widget.Toast.makeText(chatCtx, m, android.widget.Toast.LENGTH_LONG).show()
            }
        },
    )
}

/** Search → "Go to date": the first message of the chosen day. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ChatDatePicker(o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme) {
    val dateCtx = androidx.compose.ui.platform.LocalContext.current
    val dateScope = rememberCoroutineScope()
    // The picker speaks UTC midnights; days after today hold nothing yet.
    val todayUtc = java.time.LocalDate.now().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    val dateState = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = todayUtc,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
            override fun isSelectableYear(year: Int) = year <= java.time.LocalDate.now().year
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = { o.pickSearchDate = false },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                o.pickSearchDate = false
                val millis = dateState.selectedDateMillis ?: return@TextButton
                val day = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                dateScope.launch {
                    val id = viewModel.messageAtDate(day)
                    if (id != null) o.jumpRequest = id
                    else android.widget.Toast.makeText(dateCtx, dateCtx.getString(R.string.chat_search_no_date), android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.chat_search_go_date), color = colors.accent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { o.pickSearchDate = false }) { Text(stringResource(R.string.common_cancel)) }
        },
    ) { androidx.compose.material3.DatePicker(state = dateState) }
}

/** "Select text": copy a piece, or reply quoting just that piece. */
@Composable
internal fun ChatSelectTextSheet(
    full: String,
    o: ChatOverlays,
    viewModel: ChatViewModel,
    colors: AlphaColorScheme,
    readerOnly: Boolean,
    replyAndTypeKeepQuote: (MessageUi, String) -> Unit,
) {
    val chatCtxText = androidx.compose.ui.platform.LocalContext.current
    SelectTextSheet(
        text = full,
        canReply = o.selectTextMsg != null && !readerOnly,
        colors = colors,
        onReply = { part ->
            val msg = o.selectTextMsg
            o.selectTextOf = null; o.selectTextMsg = null
            if (msg != null) { viewModel.setReplyTo(msg, part); replyAndTypeKeepQuote(msg, part) }
        },
        onCopy = { piece ->
            val cm = chatCtxText.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("msg", piece))
            android.widget.Toast.makeText(chatCtxText, chatCtxText.getString(R.string.chat_copied), android.widget.Toast.LENGTH_SHORT).show()
            o.selectTextOf = null; o.selectTextMsg = null
        },
        onDismiss = { o.selectTextOf = null; o.selectTextMsg = null },
    )
}

@Composable
internal fun ChatLocationConfirm(loc: LocationData, o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme, schedulable: (() -> Unit) -> Unit) {
    LocationConfirmSheet(
        data = loc,
        colors = colors,
        onDismiss = { o.pendingLocation = null },
        onSend = {
            schedulable { viewModel.sendLocation(loc.lat, loc.lng, loc.name, loc.address) }
            o.pendingLocation = null
        },
    )
}

@Composable
internal fun ChatChannelVoice(msg: MessageUi, o: ChatOverlays, state: ChatState, colors: AlphaColorScheme, readerOnly: Boolean, replyAndType: (MessageUi) -> Unit) {
    com.alphamessenger.ui.channel.ChannelVoiceSheet(
        name = msg.senderName.orEmpty(),
        avatarPath = msg.senderAvatarPath.orEmpty(),
        anonymous = state.channel?.anon == true || state.discussion?.cfg?.anon == true || (state.channel == null && state.discussion == null),
        colors = colors,
        inGroup = state.channel == null && state.discussion == null,
        onReply = if (readerOnly) null else ({ replyAndType(msg); o.channelVoice = null }),
        onDismiss = { o.channelVoice = null },
    )
}

/** A scheduled message: send now, move, edit, replace the media, or drop it. */
@Composable
internal fun ChatScheduledActions(msg: MessageUi, o: ChatOverlays, viewModel: ChatViewModel, colors: AlphaColorScheme, heldHere: Map<String, Long>) {
    val id = msg.id.substringBefore("#al")
    ScheduledActionsSheet(
        atMillis = heldHere[id] ?: System.currentTimeMillis(),
        canEdit = (msg.text.isNotBlank() || msg.isMedia) && !msg.isStickerLike,
        colors = colors,
        onSendNow = { o.actionSheetMsg = null; viewModel.sendHeldNow(id) },
        onReschedule = { o.actionSheetMsg = null; o.rescheduleId = id },
        onEdit = { o.actionSheetMsg = null; o.editingMsg = msg },
        // Replace = the waiting message is dropped and the new media is sent
        // through the usual review, held for the same time.
        // Replace with anything: photo/video, a file (apk, pdf...) or music.
        onReplace = if (msg.isMedia) ({ o.actionSheetMsg = null; o.replaceChooserMsg = msg }) else null,
        onDelete = { o.actionSheetMsg = null; viewModel.cancelHeld(id) },
        onDismiss = { o.actionSheetMsg = null },
    )
}

/** Location is off on the phone: offer its settings. */
@Composable
internal fun LocationOffDialog(
    o: ChatOverlays,
    colors: AlphaColorScheme,
    locationSettings: androidx.activity.result.ActivityResultLauncher<android.content.Intent>,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { o.showLocationOffDialog = false },
        title = { Text(stringResource(R.string.chat_location_off_title), color = colors.textPrimary) },
        text = { Text(stringResource(R.string.chat_location_off_text), color = colors.textSecondary) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                o.showLocationOffDialog = false
                runCatching {
                    locationSettings.launch(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            }) { Text(stringResource(R.string.chat_open_settings), color = colors.accent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { o.showLocationOffDialog = false }) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        },
        containerColor = colors.bgSecondary,
    )
}

/** Closing the attach panel with media picked: discard them, or stay. */
@Composable
internal fun AttachDiscardDialog(
    o: ChatOverlays,
    viewModel: ChatViewModel,
    draftVm: com.alphamessenger.ui.media.draft.MediaDraftViewModel,
    colors: AlphaColorScheme,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { o.pickerDiscard = false },
        title = { Text(stringResource(R.string.chat_attach_discard_title), color = colors.textPrimary) },
        text = { Text(stringResource(R.string.chat_attach_discard_text), color = colors.textSecondary) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                o.pickerDiscard = false
                draftVm.discard()
                viewModel.setShowAttachPanel(false)
            }) { Text(stringResource(R.string.chat_attach_discard_reset), color = colors.accent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { o.pickerDiscard = false }) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        },
        containerColor = colors.bgSecondary,
    )
}

/**
 * While this chat is on screen and resumed: it counts as read, and its
 * notifications are held back and cleared.
 */
@Composable
internal fun ChatReadLifecycle(viewModel: ChatViewModel, chatId: String) {
    val readLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val notifCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    DisposableEffect(readLifecycleOwner, chatId) {
        // This observer's own mark: when it is replaced, the new one is in before the
        // old one leaves, so the old one may only take back its own.
        val readToken = Any()
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    viewModel.setScreenActive(readToken, true)
                    // Viewing this chat: suppress its notifications and clear any
     // already-posted card.
                    com.alphamessenger.service.MessageNotifier.activeChatId = chatId
                    runCatching {
                        com.alphamessenger.service.MessageNotifier(notifCtx).cancelChat(chatId)
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    viewModel.setScreenActive(readToken, false)
                    if (!viewModel.isScreenActive && com.alphamessenger.service.MessageNotifier.activeChatId == chatId) {
                        com.alphamessenger.service.MessageNotifier.activeChatId = null
                    }
                }
                else -> {}
            }
        }
        readLifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            readLifecycleOwner.lifecycle.removeObserver(obs)
            viewModel.setScreenActive(readToken, false)
            if (!viewModel.isScreenActive && com.alphamessenger.service.MessageNotifier.activeChatId == chatId) {
                com.alphamessenger.service.MessageNotifier.activeChatId = null
            }
        }
    }
}

/** Top bar while messages are selected: save, forward, copy, delete, comments. */
@Composable
internal fun ChatSelectionBar(o: ChatOverlays, viewModel: ChatViewModel, state: ChatState, colors: AlphaColorScheme, protectedChannel: Boolean) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    val selPost = if (state.channel?.comments == true && state.isOwner && o.selectedIds.size == 1)
        o.selectedIds.first().substringBefore("#al").takeIf { id ->
            state.messages.any { it.id.substringBefore("#al") == id }
        } else null
    // An album part can be picked on its own; a whole album brings all its parts.
    val selMedia = if (protectedChannel) emptyList() else o.selectedIds.flatMap { id ->
        state.messages.find { it.id == id }?.let { it.albumItems ?: listOf(it) }
            ?: state.messages.firstNotNullOfOrNull { m -> m.albumItems?.find { it.id == id } }?.let(::listOf)
            ?: emptyList()
    }.filter { it.mediaType in SAVEABLE_MEDIA && it.mediaRefJson != null && !it.isViewOnce }
        .distinctBy { it.id }
    SelectionTopBar(
        count = o.selectedIds.size,
        colors = colors,
        onDownload = if (selMedia.isEmpty()) null else ({
            viewModel.saveMediaToGallery(selMedia)
            o.exitSelection()
        }),
        commentsOpen = selPost?.let { state.channel?.commentsOpen(it) == true },
        onToggleComments = {
            selPost?.let { id ->
                val nowOpen = state.channel?.commentsOpen(id) != true
                viewModel.setPostCommentsOpen(id, nowOpen)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(if (nowOpen) R.string.cmt_opened_toast else R.string.cmt_closed_toast), android.widget.Toast.LENGTH_SHORT).show()
            }
            o.exitSelection()
        },
        onClose = { o.exitSelection() },
        onForward = {
            if (protectedChannel) {
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            } else {
 // one-time (view-once) messages are never forwarded.
            // Forward the rest; if any were dropped, tell the user why.
            val allowed = o.selectedIds.filter { id ->
                state.messages.find { it.id == id }?.isViewOnce != true
            }
            if (allowed.size < o.selectedIds.size)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_viewonce_no_forward), android.widget.Toast.LENGTH_SHORT).show()
            if (allowed.isNotEmpty()) o.forwardIds = allowed
            }
        },
        onSaved = {
            if (protectedChannel) {
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            } else {
            // Quick forward to Saved Messages — no picker, no menu.
            val allowed = o.selectedIds.filter { id ->
                state.messages.find { it.id == id }?.isViewOnce != true
            }
            if (allowed.size < o.selectedIds.size)
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_viewonce_no_forward), android.widget.Toast.LENGTH_SHORT).show()
            if (allowed.isNotEmpty()) {
                viewModel.forwardToSaved(allowed)
                o.exitSelection()
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_saved_toast), android.widget.Toast.LENGTH_SHORT).show()
            }
            }
        },
        onDelete = if (state.deleteScope(o.selectedIds) == DeleteScope.NONE) null
            else ({ o.deleteDialogIds = o.selectedIds.toList() }),
        onCopy = {
            if (protectedChannel) {
                android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.channel_protected_toast), android.widget.Toast.LENGTH_SHORT).show()
            } else {
            val combined = state.messages
                .filter { it.id in o.selectedIds }
                .joinToString("\n") { com.alphamessenger.assistant.AssistantMarks.answerOf(it.text).ifBlank { it.mediaCaption ?: "" } }
            val cm = chatCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("msgs", combined))
            android.widget.Toast.makeText(chatCtx, chatCtx.getString(R.string.chat_copied), android.widget.Toast.LENGTH_SHORT).show()
            o.exitSelection()
            }
        },
    )
}

/** Scheduled view: replace a waiting message's media with a photo or video, a file, or music. */
@Composable
internal fun ChatReplaceChooser(
    m: MessageUi,
    o: ChatOverlays,
    colors: AlphaColorScheme,
    draft: com.alphamessenger.ui.media.draft.MediaDraftStore,
    heldHere: Map<String, Long>,
    replaceVisualPicker: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest>,
    filePicker: androidx.activity.result.ActivityResultLauncher<String>,
    audioPicker: androidx.activity.result.ActivityResultLauncher<String>,
) {
    val start = {
        val id = m.id.substringBefore("#al")
        o.replaceChooserMsg = null
        o.replaceHeld = id to (heldHere[id] ?: System.currentTimeMillis())
        // The caption stays: the new content opens in the review with it.
        draft.setCaption(m.mediaCaption ?: m.text.takeIf { it.isNotBlank() })
    }
    ReplaceKindSheet(
        colors = colors,
        onGallery = {
            start()
            replaceVisualPicker.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                ),
            )
        },
        onFile = { start(); filePicker.launch("*/*") },
        onMusic = { start(); audioPicker.launch("audio/*") },
        onDismiss = { o.replaceChooserMsg = null },
    )
}

@Composable
internal fun ChatAttachmentRejection(rej: AttachmentRejectionUi, viewModel: ChatViewModel, colors: AlphaColorScheme) {
    AttachmentRejectionSheet(
        rej = rej,
        colors = colors,
        onPickAnother = { viewModel.dismissAttachmentRejection(); viewModel.setShowAttachPanel(true) },
        onDismiss = { viewModel.dismissAttachmentRejection() },
    )
}
