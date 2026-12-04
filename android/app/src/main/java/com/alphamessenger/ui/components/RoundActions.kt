package com.alphamessenger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.ui.theme.AlphaColorScheme

/** One round action: its icon, its label under the circle and an optional tint. */
class RoundActionSpec(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val tint: Color? = null,
)

/**
 * A round action drawn from the theme alone (its surface colour, no border), so
 * every theme, made by hand or by a bot, gets fitting ones. Over an open photo it
 * turns to the photo's mist. Only the circle lights up on a press.
 */
@Composable
fun RoundAction(
    spec: RoundActionSpec,
    colors: AlphaColorScheme,
    width: androidx.compose.ui.unit.Dp,
    onPhoto: () -> Float = { 0f },
) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val p = onPhoto()
    val ink = androidx.compose.ui.graphics.lerp(spec.tint ?: colors.textPrimary, Color.White, p)
    Column(
        Modifier.width(width)
            .clickable(interactionSource = press, indication = null, onClick = spec.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(ROUND_ACTION_SIZE).clip(CircleShape)
                .background(androidx.compose.ui.graphics.lerp(colors.bgSecondary, Color.Black.copy(alpha = 0.32f), p))
                .indication(press, androidx.compose.foundation.LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            Icon(spec.icon, null, tint = ink, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(spec.label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

private val ROUND_ACTION_SIZE = 60.dp
/** One round action's room at most; with five on a narrow phone they share the width. */
private val ROUND_ACTION_ROOM = 84.dp

/** The round actions, side by side in the middle. */
@Composable
fun RoundActionsRow(count: Int, content: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val width = minOf(ROUND_ACTION_ROOM, maxWidth / count.coerceAtLeast(1))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { content(width) }
    }
}
