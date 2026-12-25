package com.alphamessenger.ui.chat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/**
 * The chat screen's sheets, menus and selection: one holder, so each overlay
 * lives in its own composable and takes this instead of a dozen loose states.
 */
@Stable
class ChatOverlays {
    /** The message whose action menu is open. */
    var actionSheetMsg by mutableStateOf<MessageUi?>(null)
    /** The menu opens straight on the full emoji set. */
    var actionSheetPicker by mutableStateOf(false)
    /** Where the message with the menu open is right now (bubble, or the whole row). */
    var menuSpot by mutableStateOf<Pair<String, BubbleSpot>?>(null)
    var menuRow by mutableStateOf<Pair<String, Rect>?>(null)

    var selectionMode by mutableStateOf(false)
    var selectedIds by mutableStateOf<Set<String>>(emptySet())
    var editingMsg by mutableStateOf<MessageUi?>(null)
    /** "Select text": the text, and the message it came from. */
    var selectTextOf by mutableStateOf<String?>(null)
    var selectTextMsg by mutableStateOf<MessageUi?>(null)
    var forwardIds by mutableStateOf<List<String>?>(null)
    var deleteDialogIds by mutableStateOf<List<String>?>(null)

    /** Briefly highlighted after a jump to it (a reply quote, "show in chat"). */
    var highlightedId by mutableStateOf<String?>(null)
    /** The fullscreen viewer: the opened file, and the message it belongs to. */
    var fullscreenMediaPath by mutableStateOf<String?>(null)
    var fullscreenMediaMessageId by mutableStateOf<String?>(null)
    /** "Show in chat" from the viewer: where the list scrolls once laid out. */
    var mediaScrollToId by mutableStateOf<String?>(null)
    /** The disappearing-messages timer picker. */
    var showTimerDialog by mutableStateOf(false)
    /** A group member's profile card, opened from their avatar. */
    var avatarPreview by mutableStateOf<MessageUi?>(null)
    /** Who reacted with what, for one message. */
    var reactionsMsg by mutableStateOf<MessageUi?>(null)
    /** The whisper being read. */
    var whisperOpen by mutableStateOf<String?>(null)
    var confirmLeaveChannel by mutableStateOf(false)
    var confirmSecretEnd by mutableStateOf(false)
    /** A tapped link that asks what to do (open, join, copy). */
    var pendingLinkAction by mutableStateOf<com.alphamessenger.ui.chat.text.LinkAction?>(null)

    /** Search → "Go to date", and the message the list then jumps to. */
    var pickSearchDate by mutableStateOf(false)
    var jumpRequest by mutableStateOf<String?>(null)
    /** The pending jump opens the chat at its first unread: top-aligned, at once, no highlight. */
    var jumpOpensUnread = false
    /** Where the chat was left, read with its first rows; null once the list stands there or it is gone. */
    var leftAt: ChatScrollMemory.Spot? = null
    var leftAtRead = false
    /** The chat opens where it was left: the first fill does not pin it to the newest. */
    var opensWhereLeft = false
    /** The message whose history date the floating date covers (that date hides). */
    var stuckDateId by mutableStateOf<String?>(null)
    /** Messages a quote tap left from: the down button walks back through them before the bottom. */
    val returnStack = ArrayList<String>()
    /** A picked place, waiting for "send". */
    var pendingLocation by mutableStateOf<LocationData?>(null)
    /** A channel post's author card (the channel speaks, not a person). */
    var channelVoice by mutableStateOf<MessageUi?>(null)
    /** Scheduled messages: the one being moved to another time, or given new media. */
    var rescheduleId by mutableStateOf<String?>(null)
    var replaceChooserMsg by mutableStateOf<MessageUi?>(null)

    /** Leaving the attach panel with picked media: discard them? */
    var pickerDiscard by mutableStateOf(false)
    /** "Send location" with location turned off on the phone. */
    var showLocationOffDialog by mutableStateOf(false)

    /** In-chat search: the query while the search bar is open, null when closed. */
    var chatSearchQuery by mutableStateOf<String?>(null)

    /** Scheduled view: a waiting message whose media is being replaced (its id, its send time). */
    var replaceHeld by mutableStateOf<Pair<String, Long>?>(null)

    /** A sent text on its way from the input field into its bubble. */
    val flight = SendFlight()
    /** Deleted messages folding away. */
    val leaving = LeavingRows()

    fun exitSelection() { selectionMode = false; selectedIds = emptySet() }
}
