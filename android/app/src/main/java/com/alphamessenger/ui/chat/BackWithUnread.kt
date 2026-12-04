package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.data.UnreadTotals
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.readableOn

/** The chat's back arrow, with how many messages wait unread in the other chats. */
@Composable
internal fun BackWithUnread(chatId: String, colors: AlphaColorScheme, onBack: () -> Unit) {
    val byChat by UnreadTotals.byChat.collectAsState()
    val others = remember(byChat, chatId) { byChat.entries.sumOf { if (it.key == chatId) 0 else it.value } }
    Box {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(AlphaIcons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = colors.textPrimary)
        }
        if (others > 0) {
            Text(
                if (others > 99) "99+" else others.toString(),
                color = readableOn(colors.accent), fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = 6.dp)
                    .clip(RoundedCornerShape(8.dp)).background(colors.accent)
                    .defaultMinSize(minWidth = 16.dp).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}
