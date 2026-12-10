package com.alphamessenger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.alphamessenger.R
import com.alphamessenger.ui.chat.avatarGradientFor

/**
 * A group or channel that has no picture yet: a flock of ghosts (a broadcasting
 * ghost for a channel) on the chat's own gradient, seeded by its id so every
 * chat keeps one stable colour. Fills its parent; the caller clips it.
 */
@Composable
fun GroupAvatarPlaceholder(seed: String, channel: Boolean, modifier: Modifier = Modifier) {
    val grad = remember(seed) { avatarGradientFor(seed) }
    Box(
        modifier.background(Brush.linearGradient(listOf(grad.first, grad.second))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (channel) R.drawable.ic_channel_cast else R.drawable.ic_group_flock),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.fillMaxSize(0.84f),
        )
    }
}
