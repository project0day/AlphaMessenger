package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.util.Strings

/** A change to a group, as the core shapes it for this phone: who did what to whom. */
@Immutable
data class GroupUpdate(
    val action: String,
    val bySelf: Boolean,
    val toSelf: Boolean,
    val byName: String,
    val toName: String,
    /** What changed: a new title, a close time, a pinned message. */
    val detail: String = "",
) {
    /** Joins and leaves: what the group's "joins and leaves" setting hides. */
    val isMembership: Boolean get() = action in MEMBERSHIP

    companion object {
        private val MEMBERSHIP = setOf("join", "leave", "add", "approved")
    }
}

/** A history row's content (`{"a","by","to","byName","toName","d"}`), or null. */
fun parseGroupUpdate(content: String?): GroupUpdate? {
    val o = content?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: return null
    val action = o.optString("a").ifBlank { return null }
    return GroupUpdate(
        action = action,
        bySelf = o.optString("by") == "self",
        toSelf = o.optString("to") == "self",
        byName = o.optString("byName"),
        toName = o.optString("toName"),
        detail = o.optJSONObject("d")?.toString().orEmpty(),
    )
}

/** The sentence for [u] in this phone's language, from the reader's side. */
fun groupUpdateText(u: GroupUpdate, s: Strings): String = groupUpdateText(u) { id, args -> s.get(id, *args) }

/** [groupUpdateText] over any string source (a composable passes its resources). */
fun groupUpdateText(u: GroupUpdate, get: (Int, Array<out Any>) -> String): String {
    val s = Res(get)
    val by = u.byName.ifBlank { s.get(R.string.gu_someone) }
    val to = u.toName.ifBlank { s.get(R.string.gu_someone) }
    val d = runCatching { org.json.JSONObject(u.detail) }.getOrNull()
    // Who did it to whom: us, to us, or between two others.
    fun person(you: Int, toYou: Int, other: Int): String = when {
        u.bySelf -> s.get(you, to)
        u.toSelf -> s.get(toYou, by)
        else -> s.get(other, by, to)
    }
    fun alone(you: Int, other: Int): String = if (u.bySelf) s.get(you) else s.get(other, by)
    fun withValue(you: Int, other: Int, value: String): String =
        if (u.bySelf) s.get(you, value) else s.get(other, by, value)
    return when (u.action) {
        "created" -> withValue(R.string.gu_created_you, R.string.gu_created, d?.optString("title").orEmpty())
        "add" -> person(R.string.gu_add_you, R.string.gu_add_to_you, R.string.gu_add)
        "approved" -> person(R.string.gu_approved_you, R.string.gu_approved_to_you, R.string.gu_approved)
        "join" -> alone(R.string.gu_join_you, R.string.gu_join)
        "leave" -> alone(R.string.gu_leave_you, R.string.gu_leave)
        "ban" -> person(R.string.gu_ban_you, R.string.gu_ban_to_you, R.string.gu_ban) +
            // The reason is for the banned member only.
            (d?.optString("r")?.takeIf { u.toSelf && it.isNotBlank() }?.let { "\n" + s.get(R.string.gu_reason, it) } ?: "")
        "ban_legacy" -> s.get(R.string.gu_ban_legacy, to)
        "unban" -> person(R.string.gu_unban_you, R.string.gu_unban_to_you, R.string.gu_unban)
        "mute" -> person(R.string.gu_mute_you, R.string.gu_mute_to_you, R.string.gu_mute)
        "unmute" -> person(R.string.gu_unmute_you, R.string.gu_unmute_to_you, R.string.gu_unmute)
        "role_admin" -> person(R.string.gu_admin_you, R.string.gu_admin_to_you, R.string.gu_admin)
        "role_moderator" -> person(R.string.gu_moderator_you, R.string.gu_moderator_to_you, R.string.gu_moderator)
        "role_member" -> person(R.string.gu_member_you, R.string.gu_member_to_you, R.string.gu_member)
        "role_owner" -> person(R.string.gu_owner_you, R.string.gu_owner_to_you, R.string.gu_owner)
        "title" -> withValue(R.string.gu_title_you, R.string.gu_title, d?.optString("title").orEmpty())
        "avatar" -> alone(R.string.gu_avatar_you, R.string.gu_avatar)
        "description" -> alone(R.string.gu_description_you, R.string.gu_description)
        "perms" -> if (d?.optString("write") == "admins") alone(R.string.gu_write_admins_you, R.string.gu_write_admins)
            else alone(R.string.gu_write_all_you, R.string.gu_write_all)
        "closed" -> withValue(R.string.gu_closed_you, R.string.gu_closed, closeTime(d?.optLong("until") ?: 0L))
        "opened" -> alone(R.string.gu_opened_you, R.string.gu_opened)
        "pin" -> alone(R.string.gu_pin_you, R.string.gu_pin)
        "deleted" -> alone(R.string.gu_deleted_you, R.string.gu_deleted)
        else -> alone(R.string.gu_settings_you, R.string.gu_settings)
    }
}

/** The few calls [groupUpdateText] makes, over a plain string getter. */
private class Res(private val source: (Int, Array<out Any>) -> String) {
    fun get(id: Int, vararg args: Any): String = source(id, args)
}

private fun closeTime(unixSecs: Long): String =
    java.time.Instant.ofEpochSecond(unixSecs).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))

fun groupUpdateIcon(action: String): ImageVector = when (action) {
    "created" -> AlphaIcons.Outlined.GroupAdd
    "add", "approved", "join" -> AlphaIcons.Outlined.PersonAdd
    "leave" -> AlphaIcons.Outlined.ExitToApp
    "ban", "ban_legacy" -> AlphaIcons.Outlined.Block
    "unban" -> AlphaIcons.Outlined.CheckCircle
    "mute" -> AlphaIcons.Outlined.VolumeOff
    "unmute" -> AlphaIcons.Outlined.VolumeUp
    "role_admin", "role_moderator", "role_member" -> AlphaIcons.Outlined.AdminPanelSettings
    "role_owner" -> AlphaIcons.Outlined.Key
    "title", "description" -> AlphaIcons.Outlined.Edit
    "avatar" -> AlphaIcons.Outlined.Photo
    "perms", "closed" -> AlphaIcons.Outlined.Lock
    "opened" -> AlphaIcons.Outlined.LockOpen
    "pin" -> AlphaIcons.Outlined.PushPin
    "deleted" -> AlphaIcons.Outlined.Delete
    else -> AlphaIcons.Outlined.Settings
}

/** A history row: a centred chip with the change's glyph. */
@Composable
fun GroupUpdateNotice(text: String, action: String, colors: AlphaColorScheme) {
    val (bg, fg) = serviceChip(colors.textMuted.copy(alpha = 0.12f), colors.textSecondary)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(groupUpdateIcon(action), null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = text, color = fg, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
        }
    }
}
