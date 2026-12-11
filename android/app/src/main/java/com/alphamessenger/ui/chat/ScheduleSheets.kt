package com.alphamessenger.ui.chat

import com.alphamessenger.ui.icons.AlphaIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.components.WheelPicker
import com.alphamessenger.ui.theme.AlphaColorScheme
import java.time.LocalDateTime
import java.time.ZoneId

/** "Today, 20:00" / "Tomorrow, 09:00" / "12 Oct, 09:00". */
@Composable
fun scheduleLabel(atMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val t = java.time.Instant.ofEpochMilli(atMillis).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val time = t.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    return when (t.toLocalDate()) {
        today -> stringResource(R.string.schedule_today_at, time)
        today.plusDays(1) -> stringResource(R.string.schedule_tomorrow_at, time)
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm"))
    }
}

/** How far ahead a message can be scheduled, in days. */
private const val SCHEDULE_DAYS = 365

/** The earliest moment a schedule may name: the first whole minute at least a minute away. */
private fun earliestSlot(): LocalDateTime = LocalDateTime.now().plusMinutes(2).withSecond(0).withNano(0)

/**
 * Day, hour and minute wheels and one button that says when it sends.
 * A time too early is put forward to the earliest allowed one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSendSheet(colors: AlphaColorScheme, onPick: (Long) -> Unit, onDismiss: () -> Unit, initial: Long? = null) {
    val zone = ZoneId.systemDefault()
    val today = remember { java.time.LocalDate.now(zone) }
    val start = remember {
        val min = earliestSlot()
        initial?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), zone) }?.takeIf { it.isAfter(min) } ?: min
    }
    var day by remember { mutableIntStateOf(java.time.temporal.ChronoUnit.DAYS.between(today, start.toLocalDate()).toInt().coerceIn(0, SCHEDULE_DAYS)) }
    var hour by remember { mutableIntStateOf(start.hour) }
    var minute by remember { mutableIntStateOf(start.minute) }
    val chosen = today.plusDays(day.toLong()).atTime(hour, minute)
    LaunchedEffect(day, hour, minute) {
        val min = earliestSlot()
        if (chosen.isBefore(min)) {
            day = java.time.temporal.ChronoUnit.DAYS.between(today, min.toLocalDate()).toInt()
            hour = min.hour; minute = min.minute
        }
    }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val todayLabel = stringResource(R.string.schedule_wheel_today)
    val dayFmt = remember(locale) { java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale) }
    val yearFmt = remember(locale) { java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMyyyy"), locale) }
    val shortFmt = remember(locale) { java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) }
    val dayLabel: (Int) -> String = { d ->
        val date = today.plusDays(d.toLong())
        when {
            d == 0 -> todayLabel
            date.year == today.year -> date.format(dayFmt)
            else -> date.format(yearFmt)
        }
    }
    val at = maxOf(chosen, earliestSlot())
    val time = "%02d:%02d".format(at.hour, at.minute)
    val button = when {
        at.toLocalDate() == today -> stringResource(R.string.schedule_send_today, time)
        at.year == today.year -> stringResource(R.string.schedule_send_on, at.format(shortFmt), time)
        else -> stringResource(R.string.schedule_send_on, at.format(yearFmt), time)
    }
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                stringResource(R.string.schedule_title), color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                WheelPicker(
                    count = SCHEDULE_DAYS + 1, value = day, onValue = { day = it }, label = dayLabel,
                    color = colors.textPrimary, modifier = Modifier.weight(0.5f), align = TextAlign.End,
                )
                WheelPicker(
                    count = 24, value = hour, onValue = { hour = it }, label = { "%02d".format(it) },
                    color = colors.textPrimary, modifier = Modifier.weight(0.2f), wrap = true,
                )
                WheelPicker(
                    count = 60, value = minute, onValue = { minute = it }, label = { "%02d".format(it) },
                    color = colors.textPrimary, modifier = Modifier.weight(0.3f), wrap = true, align = TextAlign.Start,
                )
            }
            Box(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().height(48.dp)
                    .clip(RoundedCornerShape(10.dp)).background(colors.accent)
                    .clickable { onPick(at.atZone(zone).toInstant().toEpochMilli()) },
                contentAlignment = Alignment.Center,
            ) {
                Text(button, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, label: String, colors: AlphaColorScheme, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) colors.danger else colors.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = if (danger) colors.danger else colors.textPrimary, fontSize = 16.sp)
    }
}

/** The strip above the composer: "Scheduled: N" → opens the chat's scheduled view. */
@Composable
fun ScheduledStrip(count: Int, colors: AlphaColorScheme, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(colors.bgSecondary).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AlphaIcons.Outlined.Schedule, null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.schedule_strip, count), color = colors.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.schedule_show), color = colors.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Actions on a scheduled message (the scheduled view of a chat). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledActionsSheet(
    atMillis: Long,
    canEdit: Boolean,
    colors: AlphaColorScheme,
    onSendNow: () -> Unit,
    onReschedule: () -> Unit,
    onEdit: () -> Unit,
    onReplace: (() -> Unit)?,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.schedule_will_send, scheduleLabel(atMillis)), color = colors.textMuted, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Line(AlphaIcons.AutoMirrored.Outlined.Send, stringResource(R.string.schedule_send_now), colors, onClick = onSendNow)
            Line(AlphaIcons.Outlined.Schedule, stringResource(R.string.schedule_reschedule), colors, onClick = onReschedule)
            if (canEdit) Line(AlphaIcons.Outlined.Edit, stringResource(R.string.common_edit), colors, onClick = onEdit)
            if (onReplace != null) Line(AlphaIcons.Outlined.SwapHoriz, stringResource(R.string.schedule_replace), colors, onClick = onReplace)
            Line(AlphaIcons.Outlined.DeleteOutline, stringResource(R.string.common_delete), colors, danger = true, onClick = onDelete)
        }
    }
}

/** Replace a waiting message's content: pick what it becomes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplaceKindSheet(
    colors: AlphaColorScheme,
    onGallery: () -> Unit,
    onFile: () -> Unit,
    onMusic: () -> Unit,
    onDismiss: () -> Unit,
) {
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.schedule_replace), color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Line(AlphaIcons.Outlined.PhotoLibrary, stringResource(R.string.schedule_replace_gallery), colors, onClick = onGallery)
            Line(AlphaIcons.Outlined.InsertDriveFile, stringResource(R.string.preview_file), colors, onClick = onFile)
            Line(AlphaIcons.Outlined.MusicNote, stringResource(R.string.media_kind_music), colors, onClick = onMusic)
        }
    }
}
