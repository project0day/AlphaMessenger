package com.alphamessenger.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme

/** Three dots → "Disappearing messages": the chat's timer, one choice. */
@Composable
internal fun ChatTimerDialog(o: ChatOverlays, viewModel: ChatViewModel, state: ChatState, colors: AlphaColorScheme) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { o.showTimerDialog = false },
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(R.string.chat_disappearing), color = colors.textPrimary) },
        text = {
            Column {
                Text(
                    stringResource(R.string.chat_disappearing_hint),
                    color = colors.textSecondary, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                CHAT_TIMER_OPTIONS.forEach { opt ->
                    val selected = state.chatTimerSeconds == opt.seconds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                viewModel.setChatTimer(opt.seconds)
                                o.showTimerDialog = false
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (selected) AlphaIcons.Filled.RadioButtonChecked else AlphaIcons.Outlined.RadioButtonUnchecked,
                            null,
                            tint = if (selected) colors.accent else colors.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(opt.labelRes),
                            color = if (selected) colors.accent else colors.textPrimary,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { o.showTimerDialog = false }) {
                Text(stringResource(R.string.common_close), color = colors.accent)
            }
        },
    )
}

/** A group member's profile card, opened from their avatar in the chat. */
@Composable
internal fun MemberProfileCard(
    msg: MessageUi,
    o: ChatOverlays,
    viewModel: ChatViewModel,
    colors: AlphaColorScheme,
    onOpenDirectChat: (String) -> Unit,
    onOpenMemberInfo: (String, String) -> Unit,
) {
    val chatCtx = androidx.compose.ui.platform.LocalContext.current
    val npub = msg.senderNpub?.takeIf { it.isNotBlank() }
    // Cover and presence live in the ViewModel exactly as long as the sheet
    // is open.
    val member by viewModel.memberProfile.collectAsState()
    DisposableEffect(msg.senderId) {
        viewModel.openMemberProfile(msg.senderId)
        onDispose { viewModel.closeMemberProfile() }
    }
    ProfileScreen(
        displayName = msg.senderName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.chat_member_fallback),
        avatarPath = msg.senderAvatarPath.orEmpty(),
        npub = npub.orEmpty(),
        avatarSeed = msg.senderId,
        colors = colors,
        bannerPath = member?.coverPath.orEmpty(),
        videoPath = member?.videoPath.orEmpty(),
        status = profileStatusOf(member?.status ?: "offline"),
        statusText = member?.statusText.orEmpty(),
        statusColor = member?.statusColor?.takeIf { it != 0 },
        bio = member?.bio.orEmpty(),
        lastSeen = lastSeenLabel(member?.lastSeen ?: 0L),
        // A 1:1 chat with this member may not exist yet — nothing to delete.
        showDeleteChat = false,
        onMessage = { npub?.let(onOpenDirectChat) },
        onVoiceCall = if (member?.canCall == false) null else ({
            npub?.let { n ->
                viewModel.openDirectChatWith(n) { id ->
                    com.alphamessenger.calls.CallLauncher.start(chatCtx, id, com.alphamessenger.calls.CallType.AUDIO)
                }
            }
        }),
        onVideoCall = if (member?.canVideo == false) null else ({
            npub?.let { n ->
                viewModel.openDirectChatWith(n) { id ->
                    com.alphamessenger.calls.CallLauncher.start(chatCtx, id, com.alphamessenger.calls.CallType.VIDEO)
                }
            }
        }),
        onInfo = { npub?.let { onOpenMemberInfo(msg.senderId, it) } },
        onBlock = {
            o.avatarPreview = null
            viewModel.blockMember(npub.orEmpty(), msg.senderName.orEmpty(), msg.senderAvatarPath.orEmpty())
        },
        onDismiss = { o.avatarPreview = null },
    )
}
