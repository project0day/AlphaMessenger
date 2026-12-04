package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaTheme
import kotlinx.coroutines.delay

private val SleepChoices = listOf(0, 15, 30, 60)

/** Music sheet row: pause playback after 15 / 30 / 60 minutes, with a live countdown. */
@Composable
fun MusicSleepTimer(controller: MusicPlaybackController, accent: Color) {
    val colors = AlphaTheme.colorScheme
    val sleepAt by controller.sleepAt.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleepAt) {
        while (sleepAt > 0) { now = System.currentTimeMillis(); delay(1000) }
    }
    val leftSec = if (sleepAt > 0) ((sleepAt - now).coerceAtLeast(0) + 999) / 1000 else 0L
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AlphaIcons.Outlined.Schedule, null, tint = if (sleepAt > 0) accent else colors.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            if (sleepAt > 0) stringResource(R.string.music_sleep_left, "%d:%02d".format(leftSec / 60, leftSec % 60))
            else stringResource(R.string.music_sleep),
            color = if (sleepAt > 0) accent else colors.textMuted, fontSize = 13.sp, maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SleepChoices.forEach { min ->
                val selected = if (min == 0) sleepAt == 0L else false
                Box(
                    Modifier.height(28.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) accent.copy(alpha = 0.16f) else colors.bgTertiary)
                        .clickable { controller.setSleep(min) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (min == 0) stringResource(R.string.music_sleep_off) else stringResource(R.string.music_sleep_min, min),
                        color = if (selected) accent else colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
