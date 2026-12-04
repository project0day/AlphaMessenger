package com.alphamessenger.ui.chat.media.v2.chrome

import com.alphamessenger.ui.icons.AlphaIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R

private val MenuFill = Color(0xF2232327)
private val MenuEdge = Color.White.copy(alpha = 0.08f)
private val MenuInk = Color.White.copy(alpha = 0.94f)
private val MenuIcon = Color.White.copy(alpha = 0.78f)
private val MenuRule = Color.White.copy(alpha = 0.09f)

/**
 * Media actions menu: a dark rounded card over the viewer, in three groups —
 * the message (reply, forward, find it in the chat), the file (save, share,
 * open elsewhere), and where to go next (all media, details).
 *
 * The menu never decides availability: an unavailable action arrives as `null`
 * and is not drawn; an empty group draws no rule.
 */
@Composable
fun ChromeActionsMenu(
    expanded: Boolean,
    onDismissMenu: () -> Unit,
    onReply: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null,
    onShowInChat: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    saveLabel: String? = null,
    onSave: (() -> Unit)? = null,
    onOpenWith: (() -> Unit)? = null,
    onShowAllMedia: (() -> Unit)? = null,
    onInfo: (() -> Unit)? = null,
) {
    val save = if (saveLabel != null) onSave else null
    val groups: List<List<Triple<String, ImageVector, () -> Unit>>> = listOf(
        listOfNotNull(
            onReply?.let { Triple(stringResource(R.string.notif_reply), AlphaIcons.AutoMirrored.Outlined.Reply, it) },
            onForward?.let { Triple(stringResource(R.string.common_forward), AlphaIcons.Filled.KeyboardDoubleArrowRight, it) },
            onShowInChat?.let { Triple(stringResource(R.string.chat_show_in_chat), AlphaIcons.Outlined.Chat, it) },
        ),
        listOfNotNull(
            save?.let { Triple(saveLabel!!, AlphaIcons.Outlined.Download, it) },
            onShare?.let { Triple(stringResource(R.string.common_share), AlphaIcons.Outlined.Share, it) },
            onOpenWith?.let { Triple(stringResource(R.string.chat_open_with), AlphaIcons.Outlined.OpenInNew, it) },
        ),
        listOfNotNull(
            onShowAllMedia?.let { Triple(stringResource(R.string.chat_show_all_media), AlphaIcons.Outlined.PhotoLibrary, it) },
            onInfo?.let { Triple(stringResource(R.string.common_info), AlphaIcons.Outlined.Info, it) },
        ),
    ).filter { it.isNotEmpty() }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissMenu,
        offset = DpOffset((-6).dp, 6.dp),
        shape = RoundedCornerShape(18.dp),
        containerColor = MenuFill,
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(0.5.dp, MenuEdge),
        modifier = Modifier.widthIn(min = 230.dp),
    ) {
        groups.forEachIndexed { g, rows ->
            if (g > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.5.dp).background(MenuRule))
            rows.forEach { (label, icon, action) -> MenuRow(label, icon) { onDismissMenu(); action() } }
        }
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clickable(onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MenuIcon, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = MenuInk, fontSize = 15.sp)
    }
}
