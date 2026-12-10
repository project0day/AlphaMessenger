package com.alphamessenger.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.AlphaTheme

/**
 * What a banned member sees of a group or channel: the ban and its reason,
 * nothing else. The chat's content is already gone from the phone.
 */
@Composable
fun BanScreen(
    name: String,
    reason: String,
    atSec: Long,
    isChannel: Boolean,
    /** Not a ban: the owner deleted the chat for everyone (no reason, no names). */
    disbanded: Boolean = false,
    onBack: () -> Unit,
    onRemove: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val cs = AlphaTheme.colorScheme
    val tone = cs.danger
    // One entrance: the badge settles, the text follows.
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }

    Box(
        Modifier.fillMaxSize().background(cs.bgPrimary).background(
            Brush.verticalGradient(0f to tone.copy(alpha = 0.10f), 0.45f to Color.Transparent),
        ),
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(AlphaIcons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), tint = cs.textPrimary)
                }
                Text(
                    name, color = cs.textSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 16.dp),
                )
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(36.dp))
                HaloBadge(
                    icon = if (disbanded) AlphaIcons.Outlined.DeleteOutline else AlphaIcons.Outlined.Block,
                    tone = tone,
                    modifier = Modifier.graphicsLayer {
                        val p = enter.value
                        scaleX = 0.82f + 0.18f * p; scaleY = scaleX; alpha = p
                    },
                )
                Spacer(Modifier.height(28.dp))
                Column(
                    Modifier.graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 24.dp.toPx() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(
                            if (!disbanded) R.string.ban_screen_title
                            else if (isChannel) R.string.disband_title_channel else R.string.disband_title_group,
                        ),
                        color = cs.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(
                            if (disbanded) { if (isChannel) R.string.disband_text_channel else R.string.disband_text_group }
                            else if (isChannel) R.string.ban_screen_text_channel else R.string.ban_screen_text_group,
                        ),
                        color = cs.textSecondary, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(28.dp))
                    if (!disbanded) {
                        ReasonCard(reason, tone, cs)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (atSec > 0) {
                        InfoRow(
                            AlphaIcons.Outlined.Schedule, stringResource(R.string.ban_screen_date),
                            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.SHORT)
                                .format(java.util.Date(atSec * 1000)),
                            cs,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Icon(AlphaIcons.Outlined.Shield, null, tint = cs.textMuted, modifier = Modifier.size(16.dp).padding(top = 1.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(
                                if (disbanded) R.string.disband_screen_wiped
                                else if (isChannel) R.string.ban_screen_wiped_channel else R.string.ban_screen_wiped_group,
                            ),
                            color = cs.textMuted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            Box(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth().height(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(tone.copy(alpha = 0.12f))
                    .border(1.dp, tone.copy(alpha = 0.28f), RoundedCornerShape(27.dp))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AlphaIcons.Outlined.DeleteOutline, null, tint = tone, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ban_screen_remove), color = tone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** The glyph in a soft disc with two fading rings around it. */
@Composable
private fun HaloBadge(icon: ImageVector, tone: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(148.dp).clip(CircleShape).background(Brush.radialGradient(listOf(tone.copy(alpha = 0.16f), Color.Transparent))))
        Box(Modifier.size(118.dp).clip(CircleShape).border(1.dp, tone.copy(alpha = 0.14f), CircleShape))
        Box(
            Modifier.size(88.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(tone.copy(alpha = 0.26f), tone.copy(alpha = 0.12f))))
                .border(1.dp, tone.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tone, modifier = Modifier.size(40.dp))
        }
    }
}

/** The admin's words, set apart as a quote. */
@Composable
private fun ReasonCard(reason: String, tone: Color, cs: AlphaColorScheme) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(18.dp)).background(cs.bgSecondary)
            .padding(end = 16.dp),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(tone))
        Column(Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp)) {
            Text(
                stringResource(R.string.ban_screen_reason).uppercase(),
                color = tone, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
            )
            Spacer(Modifier.height(6.dp))
            if (reason.isBlank()) {
                Text(stringResource(R.string.ban_screen_no_reason), color = cs.textMuted, fontSize = 15.sp, fontStyle = FontStyle.Italic)
            } else {
                Text(reason.trim(), color = cs.textPrimary, fontSize = 16.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String, cs: AlphaColorScheme) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.bgSecondary).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(cs.bgTertiary), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.textSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = cs.textMuted, fontSize = 12.sp)
            Text(value, color = cs.textPrimary, fontSize = 15.sp)
        }
    }
}
