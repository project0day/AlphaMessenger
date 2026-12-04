package com.alphamessenger.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme

/** The in-chat search field under the top bar; focuses itself unless opened with a query. */
@Composable
internal fun ChatSearchField(q: String, o: ChatOverlays, colors: AlphaColorScheme, searchQuery: String?) {
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (searchQuery == null) runCatching { searchFocus.requestFocus() } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.bgTertiary)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AlphaIcons.Outlined.Search, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = q,
            onValueChange = { o.chatSearchQuery = it },
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = colors.textPrimary, fontSize = 16.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
            modifier = Modifier.weight(1f).focusRequester(searchFocus),
            decorationBox = { inner ->
                if (q.isEmpty()) Text(stringResource(R.string.chat_search_hint), color = colors.textMuted, fontSize = 16.sp)
                inner()
            },
        )
        IconButton(onClick = { o.chatSearchQuery = null }, modifier = Modifier.size(32.dp)) {
            Icon(AlphaIcons.Outlined.Close, stringResource(R.string.chat_search_close), tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = colors.alphaBorder)
}
