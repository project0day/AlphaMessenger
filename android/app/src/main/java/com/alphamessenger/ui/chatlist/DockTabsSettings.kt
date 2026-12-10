package com.alphamessenger.ui.chatlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.components.OptionDivider
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionNote
import com.alphamessenger.ui.components.OptionSection
import com.alphamessenger.ui.components.OptionSwitchRow
import com.alphamessenger.ui.theme.AlphaTheme

/** Which tabs the dock carries. Chats always stays; a hidden tab's chats join it. */
@Composable
fun DockTabsSettings() {
    val ctx = LocalContext.current
    TabDockPrefs.load(ctx)
    val rows = listOf(
        ChatListViewModel.BottomTab.GROUPS to R.string.tab_groups,
        ChatListViewModel.BottomTab.CHANNELS to R.string.tab_channels,
        ChatListViewModel.BottomTab.STORIES to R.string.tab_stories,
        ChatListViewModel.BottomTab.CALLS to R.string.tab_calls,
    )
    OptionSection(stringResource(R.string.tabbar_tabs_section))
    OptionGroup {
        rows.forEachIndexed { i, (tab, title) ->
            if (i > 0) OptionDivider()
            OptionSwitchRow(
                title = stringResource(title),
                subtitle = if (tab == ChatListViewModel.BottomTab.CHANNELS) stringResource(R.string.channels_beta_hint) else null,
                checked = TabDockPrefs.shows(tab),
                onCheckedChange = { TabDockPrefs.setTabShown(ctx, tab, it) },
            )
        }
    }
    OptionNote(stringResource(R.string.tabbar_tabs_note))
    Spacer(Modifier.height(12.dp))
}

/** The small "Beta" mark of a feature still being proven. */
@Composable
fun BetaChip(modifier: Modifier = Modifier) {
    val cs = AlphaTheme.colorScheme
    Text(
        stringResource(R.string.beta_label),
        color = cs.accent,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(cs.accent.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Above the channels list: what the beta means for the reader. */
@Composable
fun ChannelsBetaNote() {
    val cs = AlphaTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(cs.bgSecondary)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BetaChip()
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.channels_beta_hint), color = cs.textSecondary, fontSize = 13.sp)
        }
    }
}
