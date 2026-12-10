package com.alphamessenger.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * What sits above a message's bubble: its day and, on the visit's first unread
 * message, the unread line. Measured as one block so the avatar layer finds the row.
 */
@Composable
internal fun MessageHeadDividers(
    viewModel: ChatViewModel,
    messageId: String,
    hasDate: Boolean,
    colors: AlphaColorScheme,
    date: @Composable () -> Unit,
) {
    val attention = viewModel.attention.collectAsState()
    val unreadStart by remember(messageId) { derivedStateOf { attention.value?.unreadFrom == messageId.substringBefore("#al") } }
    if (hasDate || unreadStart) {
        Column(Modifier.onSizeChanged { AvatarLayerDividers.heightPx[messageId] = it.height }) {
            if (hasDate) date()
            if (unreadStart) UnreadDivider(colors)
        }
    } else AvatarLayerDividers.heightPx.remove(messageId)
}

@Composable
private fun UnreadDivider(colors: AlphaColorScheme) {
    val (bg, fg) = serviceChip(colors.bgTertiary, colors.textMuted)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .background(bg)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.chat_unread_divider), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * The visit's reading aids: the open lands on the first unread message, and the "@" and
 * heart buttons take the reader to unread mentions and unseen reactions, oldest first.
 */
@Composable
internal fun ChatAttentionLayer(
    viewModel: ChatViewModel,
    chatId: String,
    listState: LazyListState,
    overlays: ChatOverlays,
    focused: Boolean,
    fabShown: Boolean,
    bottomPad: Dp,
    colors: AlphaColorScheme,
    modifier: Modifier = Modifier,
) {
    val attention by viewModel.attention.collectAsState()
    val visit = attention?.takeIf { it.chatId == chatId }

    // Opened elsewhere (a search hit, a shared item) the reader goes there, not to the unread.
    val start = visit?.unreadFrom
    LaunchedEffect(chatId, start) {
        if (start == null || focused || viewModel.unreadOpened) return@LaunchedEffect
        viewModel.unreadOpened = true
        overlays.jumpOpensUnread = true
        overlays.jumpRequest = start
    }

    LaunchedEffect(listState, chatId) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
            .distinctUntilChanged()
            .collect { viewModel.onVisible(it) }
    }

    val mentions = visit?.mentions.orEmpty()
    val reactions = visit?.reactions.orEmpty()
    val lift by animateDpAsState(if (fabShown) 56.dp else 0.dp, tween(180), label = "attentionLift")
    Column(
        modifier.padding(end = 14.dp, bottom = bottomPad + lift),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.End,
    ) {
        AttentionButton(reactions.size, colors, stringResource(R.string.chat_next_reaction), {
            Icon(AlphaIcons.Filled.Favorite, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
        }) {
            reactions.firstOrNull()?.let { overlays.jumpRequest = it; viewModel.attentionVisited(it) }
        }
        AttentionButton(mentions.size, colors, stringResource(R.string.chat_next_mention), {
            Icon(AlphaIcons.Outlined.At, null, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
        }) {
            mentions.firstOrNull()?.let { overlays.jumpRequest = it; viewModel.attentionVisited(it) }
        }
    }
}

@Composable
private fun AttentionButton(
    count: Int,
    colors: AlphaColorScheme,
    label: String,
    glyph: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = count > 0,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
        exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.85f),
    ) {
        Box {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.bgSecondary)
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { glyph() }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.accent)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > 99) "99+" else count.toString(),
                    color = colors.bgPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
