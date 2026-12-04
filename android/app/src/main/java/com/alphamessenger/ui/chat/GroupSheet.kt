package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alphamessenger.R
import com.alphamessenger.ui.components.RoundAction
import com.alphamessenger.ui.components.RoundActionSpec
import com.alphamessenger.ui.components.RoundActionsRow
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme

/** One member's face in the sheet's stack. */
class GroupFace(val name: String, val avatarPath: String, val id: String)

/** A group's sheet past its name, read once when the sheet opens. */
data class GroupSheetInfo(
    val description: String,
    val faces: List<GroupFace>,
    val muted: Boolean,
    val channel: Boolean,
    /** We are an admin, or the group lets everyone invite. */
    val mayInvite: Boolean,
    /** Everyone but the owner, who first decides the group's fate on its page. */
    val mayLeave: Boolean,
)

/** The group sheet's data with its actions; null info = still being read. */
class GroupSheetModel(
    val info: GroupSheetInfo?,
    val onToggleMute: () -> Unit,
    val onInvite: () -> Unit,
    val onLeave: () -> Unit,
)

/** Chat · Sound · Invite · Info, then the description, the faces and the leave row. */
@Composable
internal fun GroupSheetBody(
    model: GroupSheetModel,
    colors: AlphaColorScheme,
    onChat: () -> Unit,
    onInfo: () -> Unit,
) {
    val info = model.info
    var confirmLeave by remember { mutableStateOf(false) }
    val specs = buildList {
        add(RoundActionSpec(
            if (info?.channel == true) AlphaIcons.Outlined.Campaign else AlphaIcons.AutoMirrored.Outlined.Chat,
            stringResource(if (info?.channel == true) R.string.channel_section else R.string.profile_action_chat),
            onChat,
        ))
        val muted = info?.muted == true
        add(RoundActionSpec(
            if (muted) AlphaIcons.Outlined.NotificationsOff else AlphaIcons.Outlined.NotificationsActive,
            stringResource(if (muted) R.string.profile_action_unmute else R.string.editor_sound),
            model.onToggleMute,
        ))
        if (info?.mayInvite == true) add(RoundActionSpec(AlphaIcons.Outlined.PersonAdd, stringResource(R.string.group_action_invite), model.onInvite))
        add(RoundActionSpec(AlphaIcons.Outlined.Info, stringResource(R.string.profile_action_info), onInfo))
    }
    RoundActionsRow(specs.size) { w -> specs.forEach { RoundAction(it, colors, w) } }
    if (info == null) return

    if (info.description.isNotBlank()) {
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgTertiary)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            com.alphamessenger.ui.chat.text.LinkedLine(info.description, colors.textPrimary, 15.sp, maxLines = 6)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.group_description_label), color = colors.textMuted, fontSize = 12.sp)
        }
    }

    if (info.mayLeave) {
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { confirmLeave = true }
                .padding(vertical = 14.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AlphaIcons.AutoMirrored.Outlined.ExitToApp, null, tint = colors.danger)
            Spacer(Modifier.size(16.dp))
            Text(stringResource(if (info.channel) R.string.channel_leave_title else R.string.group_leave_row), color = colors.danger, fontSize = 16.sp)
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            containerColor = colors.bgSecondary,
            title = { Text(stringResource(if (info.channel) R.string.channel_leave_title else R.string.leave_group_title), color = colors.textPrimary) },
            text = {
                Text(
                    stringResource(if (info.channel) R.string.channel_leave_confirm_text else R.string.leave_confirm_text),
                    color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; model.onLeave() }) {
                    Text(stringResource(R.string.leave_action), color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
            },
        )
    }
}

private val FACE = 26.dp
private val FACE_STEP = 18.dp

/** Up to five members, overlapping, on the member-count line; a tap opens the info page. */
@Composable
internal fun FacesStack(faces: List<GroupFace>, colors: AlphaColorScheme, onClick: () -> Unit) {
    Box(
        Modifier.padding(end = 8.dp).width(FACE + FACE_STEP * (faces.size - 1)).height(FACE)
            .clip(CircleShape).clickable(onClick = onClick),
    ) {
        faces.forEachIndexed { i, face ->
            Box(
                Modifier.offset(x = FACE_STEP * i).size(FACE)
                    .border(2.dp, colors.bgPrimary, CircleShape).padding(2.dp)
                    .clip(CircleShape).background(colors.accentDim),
                contentAlignment = Alignment.Center,
            ) {
                Text(com.alphamessenger.ui.components.avatarInitial(face.name), color = colors.accent,
                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                if (face.avatarPath.isNotBlank()) {
                    AsyncImage(face.avatarPath, null, Modifier.size(FACE), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}
