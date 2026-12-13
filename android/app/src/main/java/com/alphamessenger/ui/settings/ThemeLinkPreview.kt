package com.alphamessenger.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.ChatWallpaper
import com.alphamessenger.ui.theme.LocalAlphaColorScheme
import com.alphamessenger.ui.theme.readableOn
import kotlinx.coroutines.launch

/**
 * A shared theme tried on over the whole screen before it is applied: a chat in
 * it, and a swipe to the main screen in it. [extra] sits under the buttons.
 */
@Composable
fun ThemeLinkPreview(
    name: String,
    scheme: AlphaColorScheme,
    wallpaper: ChatWallpaper,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.alphamessenger.ui.chat.map.FullscreenDialogWindow(darkIcons = scheme.bgPrimary.luminance() > 0.5f)
        val pager = rememberPagerState { 2 }
        val scope = rememberCoroutineScope()
        CompositionLocalProvider(LocalAlphaColorScheme provides scheme) {
            Column(Modifier.fillMaxSize().background(scheme.bgPrimary).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                        Icon(AlphaIcons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.common_back), tint = scheme.textPrimary)
                    }
                    Text(name, color = scheme.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                // Which screen is shown; a tap goes there too.
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(scheme.bgTertiary).padding(3.dp)) {
                    listOf(R.string.theme_preview_chat, R.string.theme_preview_home).forEachIndexed { i, label ->
                        val on = pager.currentPage == i
                        Box(
                            Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (on) scheme.bgSecondary else scheme.bgTertiary)
                                .clickable { scope.launch { pager.animateScrollToPage(i) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(label), color = if (on) scheme.textPrimary else scheme.textMuted, fontSize = 13.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val height = maxHeight
                    HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 12.dp) { page ->
                        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            if (page == 0) LiveChatPreview(scheme = scheme, wallpaper = wallpaper, msgFontFactor = 1f,
                                chatHeight = (height - 136.dp).coerceAtLeast(160.dp))
                            else ChatListMock(scheme)
                        }
                    }
                }
                CancelApplyBar(scheme, onCancel = onCancel, onApply = onApply)
                extra()
            }
        }
    }
}

private val MOCK_CHATS = listOf("Emma Clarke", "Design Team", "David Moore", "Olivia Hart", "Lucas Grant", "Sophia Reed", "Book Club")
private val MOCK_TIMES = listOf("14:24", "13:02", "12:40", "11:15", "09:30", "08:05", "07:48")

/** The main screen in [scheme]: a title bar, a few chats and the tab bar. */
@Composable
private fun ChatListMock(scheme: AlphaColorScheme) {
    val messages = listOf(R.string.theme_msg_1, R.string.theme_msg_2, R.string.preview_voice, R.string.theme_msg_4).map { stringResource(it) }
    Column(
        Modifier.fillMaxSize().shadow(8.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(scheme.bgPrimary),
    ) {
        Row(Modifier.fillMaxWidth().background(scheme.bgSecondary).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_chats), color = scheme.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Icon(AlphaIcons.Outlined.Search, null, tint = scheme.textSecondary, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth()) {
            MOCK_CHATS.forEachIndexed { i, name ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(Brush.linearGradient(listOf(scheme.avatarGradient1Start, scheme.avatarGradient1End))),
                        contentAlignment = Alignment.Center,
                    ) { Text(name.take(1), color = readableOn(scheme.avatarGradient1Start), fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, color = scheme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(messages[i % messages.size], color = scheme.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(MOCK_TIMES[i], color = if (i < 2) scheme.accent else scheme.textMuted, fontSize = 12.sp)
                        if (i < 2) {
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.size(20.dp).clip(CircleShape).background(scheme.badgeBg), contentAlignment = Alignment.Center) {
                                Text("${2 - i + 1}", color = scheme.badgeText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(scheme.bgSecondary).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Icon(AlphaIcons.AutoMirrored.Outlined.Chat, null, tint = scheme.accent, modifier = Modifier.size(24.dp))
            Icon(AlphaIcons.Outlined.Phone, null, tint = scheme.textMuted, modifier = Modifier.size(24.dp))
            Icon(AlphaIcons.Outlined.Settings, null, tint = scheme.textMuted, modifier = Modifier.size(24.dp))
        }
    }
}

