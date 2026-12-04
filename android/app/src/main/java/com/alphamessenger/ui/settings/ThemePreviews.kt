package com.alphamessenger.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.theme.AlphaTheme
import com.alphamessenger.ui.theme.ChatWallpaper
import com.alphamessenger.ui.theme.LocalAlphaColorScheme
import com.alphamessenger.ui.theme.SystemBars
import com.alphamessenger.ui.theme.readableOn

/** One theme offered in the preview: [key] says what applying it means to the caller. */
internal class ThemeOption(val key: String, val name: String, val scheme: AlphaColorScheme, val editable: Boolean)

/** Preview chrome (top row, preview bars, the buttons) that the chat preview must leave room for. */
private val PREVIEW_CHROME = 116.dp

/**
 * A theme tried on before it is applied: the screen wears it, a swipe goes to the
 * next one, and nothing changes until Apply.
 */
@Composable
internal fun ThemePreviewPager(
    options: List<ThemeOption>,
    start: Int,
    wallpaper: ChatWallpaper,
    msgFontFactor: Float,
    bubbleRadius: Float,
    onCancel: () -> Unit,
    onApply: (ThemeOption) -> Unit,
    onEdit: (ThemeOption) -> Unit,
) {
    BackHandler(onBack = onCancel)
    val pager = rememberPagerState(initialPage = start.coerceIn(0, options.lastIndex)) { options.size }
    val current = options[pager.currentPage]
    val bg by animateColorAsState(current.scheme.bgPrimary, tween(250), label = "previewBg")
    val light = current.scheme.bgPrimary.luminance() > 0.5f
    DisposableEffect(light) {
        SystemBars.lightIcons = light
        onDispose { SystemBars.lightIcons = null }
    }
    CompositionLocalProvider(LocalAlphaColorScheme provides current.scheme) {
        Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(AlphaIcons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.common_back), tint = current.scheme.textPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(current.name, color = current.scheme.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pager.currentPage + 1} / ${options.size}", color = current.scheme.textMuted, fontSize = 12.sp)
                }
                if (current.editable) IconButton(onClick = { onEdit(current) }, modifier = Modifier.size(48.dp)) {
                    Icon(AlphaIcons.Outlined.Edit, stringResource(R.string.common_edit), tint = current.scheme.textPrimary)
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val chatHeight = (maxHeight - PREVIEW_CHROME).coerceAtLeast(160.dp)
                HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 12.dp) { page ->
                    val o = options[page]
                    CompositionLocalProvider(LocalAlphaColorScheme provides o.scheme) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            LiveChatPreview(scheme = o.scheme, wallpaper = wallpaper, msgFontFactor = msgFontFactor,
                                bubbleRadius = bubbleRadius, chatHeight = chatHeight)
                        }
                    }
                }
            }
            CancelApplyBar(current.scheme, onCancel = onCancel, onApply = { onApply(current) })
        }
    }
}

/** Cancel on the left, the accent Apply on the right. */
@Composable
internal fun CancelApplyBar(scheme: AlphaColorScheme, onCancel: () -> Unit, onApply: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp))
                .border(1.dp, scheme.alphaBorder, RoundedCornerShape(14.dp)).clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.common_cancel), color = scheme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        Box(
            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(scheme.accent).clickable(onClick = onApply),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.common_apply), color = readableOn(scheme.accent), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

/**
 * A photo background before it goes on: how dark and how soft it is, seen
 * under the chat at once (blur settles when the finger lifts: it is computed once).
 */
@Composable
internal fun WallpaperPhotoEditor(
    photo: ChatWallpaper.Gallery,
    scheme: AlphaColorScheme,
    onCancel: () -> Unit,
    onApply: (ChatWallpaper.Gallery) -> Unit,
) {
    BackHandler(onBack = onCancel)
    val darkTheme = scheme.bgPrimary.luminance() < 0.5f
    var dim by remember { mutableFloatStateOf((photo.dim ?: if (darkTheme) 25 else 0).toFloat()) }
    var blurLive by remember { mutableFloatStateOf(photo.blur.toFloat()) }
    var blur by remember { mutableIntStateOf(photo.blur) }
    val tuned = photo.tuned(dim.toInt(), blur)
    CompositionLocalProvider(LocalAlphaColorScheme provides scheme) {
        Column(Modifier.fillMaxSize().background(scheme.bgPrimary).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(AlphaIcons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.common_back), tint = scheme.textPrimary)
                }
                Text(stringResource(R.string.wp_photo_title), color = scheme.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
                LiveChatPreview(scheme = scheme, wallpaper = tuned, msgFontFactor = 1f, chatHeight = (maxHeight - 110.dp).coerceAtLeast(160.dp))
            }
            Spacer(Modifier.height(8.dp))
            TuneSlider(stringResource(R.string.wp_dim), dim, 0f..80f, scheme, onChange = { dim = it })
            TuneSlider(stringResource(R.string.wp_blur), blurLive, 0f..100f, scheme, onChange = { blurLive = it }, onDone = { blur = blurLive.toInt() })
            CancelApplyBar(scheme, onCancel = onCancel, onApply = { onApply(photo.tuned(dim.toInt(), blurLive.toInt())) })
        }
    }
}

@Composable
private fun TuneSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, scheme: AlphaColorScheme, onChange: (Float) -> Unit, onDone: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = scheme.textPrimary, fontSize = 14.sp, modifier = Modifier.width(96.dp))
        com.alphamessenger.ui.components.AlphaSlider(
            value = value, onValueChange = onChange, valueRange = range, onValueChangeFinished = onDone,
            colors = SliderDefaults.colors(thumbColor = scheme.accent, activeTrackColor = scheme.accent, inactiveTrackColor = scheme.bgTertiary),
            modifier = Modifier.weight(1f),
        )
        Text("${value.toInt()}%", color = scheme.textMuted, fontSize = 12.sp, modifier = Modifier.width(40.dp).padding(start = 8.dp))
    }
}

