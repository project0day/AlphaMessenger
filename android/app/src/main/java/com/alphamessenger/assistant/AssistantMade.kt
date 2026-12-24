@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.alphamessenger.assistant

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.alphamessenger.ui.chat.BubbleSpot
import com.alphamessenger.ui.chat.bubbles.BubbleReactionsRow
import com.alphamessenger.ui.chat.bubbles.BubbleReactionsState
import com.alphamessenger.ui.chat.bubbles.BubbleTokens
import com.alphamessenger.ui.chat.bubbles.LocalBubbleReactions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.data.MediaVault
import com.alphamessenger.ui.chat.MessageUi
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume

/** Rows that stand for no single message: something still being made, or several things as tiles. */
fun isAssistantOwnRow(m: MessageUi): Boolean = m.assistantTiles != null || liveGenOf(m.id) != null

@Composable
fun AssistantOwnRow(
    msg: MessageUi, colors: AlphaColorScheme,
    onMedia: (path: String, id: String) -> Unit, onMenu: (MessageUi, BubbleSpot) -> Unit,
) {
    val tiles = msg.assistantTiles
    when {
        tiles != null -> MadeTiles(tiles, colors, onMedia, onMenu)
        liveGenOf(msg.id) == GenKind.VOICE -> AssistantVoicePlaceholder(colors)
        // Being made: the same card, in the same place, the stored picture gets.
        else -> Box(Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 3.dp)) {
            PictureCard(msg, msg.text, colors, null, null, null)
        }
    }
}

/** A picture or a file of the assistant: drawn as a card inside the ordinary message frame. */
fun isAssistantMade(m: MessageUi): Boolean =
    !m.isOutgoing && m.isMedia && m.localMediaPath != null && m.senderId == ASSISTANT_SENDER && (m.mediaType == "file" || m.mediaType == "image")

/** The card of one stored picture or file. A tap beside the picture opens the message menu, a hold selects. */
@Composable
fun AssistantMadeCard(
    msg: MessageUi, colors: AlphaColorScheme, onTap: () -> Unit, onLongPress: () -> Unit,
    onMedia: (path: String, id: String) -> Unit,
) {
    val path = msg.localMediaPath ?: return
    if (msg.mediaType == "image") PictureCard(msg, path, colors, { onMedia(path, msg.id) }, onTap, onLongPress)
    else FileCard(msg, path, colors, onTap, onLongPress)
}

private fun aspectOf(m: MessageUi): Float {
    val w = m.mediaWidth ?: return 1f
    val h = m.mediaHeight?.takeIf { it > 0 } ?: return 1f
    return w.toFloat() / h
}

private sealed interface Look {
    class Page(val image: ImageBitmap) : Look
    class Lines(val text: String) : Look
    class Picture(val image: ImageBitmap, val video: Boolean) : Look
}

private val looks = android.util.LruCache<String, Look>(32)

@Composable
private fun FileCard(m: MessageUi, path: String, colors: AlphaColorScheme, onTap: () -> Unit, onLongPress: () -> Unit) {
    val ctx = LocalContext.current
    val name = m.mediaFilename ?: File(path).name
    val ext = name.substringAfterLast('.', "").lowercase()
    val page = ext in PAGE
    val look = rememberLook(path, if (page) Kind.PAGE else Kind.TEXT)
    val scope = rememberCoroutineScope()
    val open: () -> Unit = { scope.launch { com.alphamessenger.ui.chat.openFileExternally(ctx, path, "file", name) } }
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSecondary)
                .border(1.dp, colors.borderLight, RoundedCornerShape(16.dp))
                .combinedClickable(onClick = onTap, onLongClick = onLongPress),
        ) {
            // The preview's room is kept from the first frame: the list never jumps when it comes.
            if (page) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(PAGE_RATIO).background(Color(0xFF1A1C22))
                        .combinedClickable(onClick = open, onLongClick = onLongPress),
                ) {
                    (look as? Look.Page)?.let { Image(it.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                    TypeBadge(ext, Modifier.align(Alignment.TopStart).padding(10.dp))
                }
            } else {
                Text(
                    (look as? Look.Lines)?.text.orEmpty(),
                    color = colors.textSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 17.sp,
                    maxLines = PREVIEW_LINES, overflow = TextOverflow.Clip,
                    modifier = Modifier.fillMaxWidth().height(PREVIEW_HEIGHT).background(Color(0x22000000))
                        .combinedClickable(onClick = open, onLongClick = onLongPress).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!page) TypeBadge(ext, Modifier.padding(end = 10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(m.mediaSizeBytes?.let { com.alphamessenger.media.MediaSizeFormat.short(it) }, com.alphamessenger.ui.chat.compactTime(m.timestamp)).joinToString(" · "),
                        color = colors.textMuted, fontSize = 12.5.sp, maxLines = 1,
                    )
                }
                IconAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Share, stringResource(R.string.common_share), colors) {
                    scope.launch { com.alphamessenger.ui.chat.shareMediaExternally(ctx, path, name, "file") }
                }
                IconAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Download, stringResource(R.string.common_save), colors) {
                    scope.launch { save(ctx, listOf(m)) }
                }
                IconAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.OpenInNew, stringResource(R.string.common_open), colors, onClick = open)
            }
        }
        m.mediaCaption?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.textPrimary, fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
    }
}

@Composable
private fun MadeTiles(
    items: List<MessageUi>, colors: AlphaColorScheme,
    onMedia: (path: String, id: String) -> Unit, onMenu: (MessageUi, BubbleSpot) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp).widthIn(max = 460.dp).fillMaxWidth()) {
        Text(
            stringResource(R.string.assistant_made_count, items.size).uppercase(),
            color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { Tile(it, colors, Modifier.weight(1f), onMedia, onMenu) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(
            stringResource(R.string.assistant_save_all), color = colors.accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { scope.launch { save(ctx, items) } }.padding(horizontal = 4.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun Tile(
    m: MessageUi, colors: AlphaColorScheme, modifier: Modifier,
    onMedia: (path: String, id: String) -> Unit, onMenu: (MessageUi, BubbleSpot) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val path = m.localMediaPath ?: return
    val type = m.mediaType
    val name = m.mediaFilename ?: File(path).name
    val ext = name.substringAfterLast('.', "").lowercase()
    val kind = when {
        type == "image" -> Kind.IMAGE
        type == "video" -> Kind.VIDEO
        ext in PAGE -> Kind.PAGE
        else -> Kind.TEXT
    }
    val look = rememberLook(path, kind)
    val open: () -> Unit = {
        if (type == "image" || type == "video") onMedia(path, m.id)
        else scope.launch { com.alphamessenger.ui.chat.openFileExternally(ctx, path, type, name) }
    }
    // Where the tile is, for the menu beside it; read on a tap only.
    val spot = remember(m.id) { arrayOfNulls<BubbleSpot>(1) }
    val menu: () -> Unit = { spot[0]?.let { onMenu(m, it) } }
    Column(
        modifier.onGloballyPositioned { spot[0] = BubbleSpot(it.boundsInRoot(), RoundedCornerShape(14.dp)) }
            .clip(RoundedCornerShape(14.dp)).background(colors.bgSecondary).combinedClickable(onClick = menu, onLongClick = menu),
    ) {
        Box(
            Modifier.fillMaxWidth().height(TILE_HEIGHT).background(Color(0xFF1A1C22))
                .combinedClickable(onClick = open, onLongClick = menu),
        ) {
            when (look) {
                is Look.Page -> Image(look.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                is Look.Picture -> Image(look.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                is Look.Lines -> Text(
                    look.text, color = colors.textSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, lineHeight = 13.sp,
                    overflow = TextOverflow.Clip, modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                )
                null -> Unit
            }
            if (kind == Kind.VIDEO) {
                Box(Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    Icon(com.alphamessenger.ui.icons.AlphaIcons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
            if (kind == Kind.PAGE || kind == Kind.TEXT) TypeBadge(ext, Modifier.align(Alignment.TopStart).padding(7.dp))
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            val title = when (kind) {
                Kind.IMAGE -> stringResource(R.string.preview_photo)
                Kind.VIDEO -> stringResource(R.string.media_kind_video)
                else -> name
            }
            Text(title, color = colors.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                m.mediaDurationMs?.takeIf { kind == Kind.VIDEO }?.let { ms -> "%d:%02d".format(ms / 60_000, ms / 1000 % 60) },
                m.mediaSizeBytes?.let { com.alphamessenger.media.MediaSizeFormat.short(it) },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = colors.textMuted, fontSize = 12.sp, maxLines = 1)
            if (m.reactions.isNotEmpty()) {
                val atStart = remember(m.id) { m.reactions.keys.toSet() }
                val reactions = remember(m.reactions, m.myReactions) {
                    BubbleReactionsState(atStart, m.reactions, m.myReactions, onToggle = { menu() }, onOpenPicker = menu)
                }
                CompositionLocalProvider(LocalBubbleReactions provides reactions) {
                    BubbleReactionsRow(isOutgoing = false, colors = colors, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/**
 * A picture the assistant made: while it is drawn the card shows a sphere of grains, then the
 * picture builds itself out of them in the same frame. Under it: save, share, set as wallpaper.
 */
@Composable
private fun PictureCard(
    m: MessageUi, path: String, colors: AlphaColorScheme,
    onOpen: (() -> Unit)?, onTap: (() -> Unit)?, onLongPress: (() -> Unit)?,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val picture = rememberPicture(path)
    val live = onOpen == null
    val shown by animateFloatAsState(if (picture != null) 1f else 0f, tween(200), label = "shown")
    val revealAt = remember(path, picture != null) { if (picture != null) OrbReveal.startOf(path, live) else 0L }
    var built by remember(path, picture != null) {
        mutableStateOf(picture != null && (revealAt == 0L || android.os.SystemClock.uptimeMillis() - revealAt >= OrbReveal.MS))
    }
    var asking by remember { mutableStateOf(false) }
    val aspect = picture?.let { it.width.toFloat() / it.height } ?: aspectOf(m)
    val ready = path.isNotEmpty()
    // The size of any photo in a chat; a taller one is cropped here and whole in the viewer.
    val photoH = (PHOTO_W / aspect).coerceIn(140f, PHOTO_MAX_H).dp
    val viewing = onOpen != null && com.alphamessenger.ui.chat.media.MediaSourceRegistry.isViewing(m.id)
    Box {
        Column(
            Modifier.width(PHOTO_W.dp).then(
                if (onTap != null) Modifier.combinedClickable(
                    remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onTap, onLongClick = onLongPress,
                ) else Modifier,
            ).clip(RoundedCornerShape(18.dp)).background(colors.bgSecondary)
                .border(1.dp, colors.borderLight, RoundedCornerShape(18.dp)),
        ) {
            Box(
                Modifier.fillMaxWidth().height(photoH)
                    .then(
                        if (onOpen != null) Modifier
                            .onGloballyPositioned { com.alphamessenger.ui.chat.media.MediaSourceRegistry.put(m.id, it.boundsInWindow()) }
                            .graphicsLayer { alpha = if (viewing) 0f else 1f }
                            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
                        else Modifier,
                    ),
            ) {
                if (!built && (live || picture != null)) {
                    AssistantOrb(picture?.asAndroidBitmap(), revealAt, Modifier.fillMaxSize()) { built = true }
                    if (picture == null) DrawingLabel(Modifier.align(Alignment.BottomStart))
                } else picture?.let {
                    Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }, contentScale = ContentScale.Crop)
                }
                if (onOpen != null) Text(
                    com.alphamessenger.ui.chat.compactTime(m.timestamp),
                    color = BubbleTokens.footerOnMediaText, fontSize = BubbleTokens.footerTimeSp.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(BubbleTokens.footerPillInset)
                        .clip(RoundedCornerShape(BubbleTokens.footerPillCorner)).background(BubbleTokens.footerPillBg)
                        .padding(horizontal = BubbleTokens.footerPillPadH, vertical = BubbleTokens.footerPillPadV),
                )
            }
            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 2.dp).graphicsLayer { alpha = if (ready) 1f else 0.35f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Download, stringResource(R.string.common_save), colors, enabled = ready) {
                    scope.launch { saveFile(ctx, File(path), "image") }
                }
                IconAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Share, stringResource(R.string.common_share), colors, enabled = ready) {
                    scope.launch { com.alphamessenger.ui.chat.shareMediaExternally(ctx, path, null, "image") }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Text(
                        stringResource(R.string.assistant_set_wallpaper), color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = ready) { asking = true }.padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
    if (asking) WallpaperDialog(path, colors) { asking = false }
}

@Composable
private fun DrawingLabel(modifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "drawing")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    Row(
        modifier.padding(12.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).graphicsLayer { alpha = 0.45f + 0.55f * pulse }.clip(CircleShape).background(Color(0xFF9DB2FF)))
        Text(stringResource(R.string.assistant_gen_image), color = Color.White, fontSize = 12.sp, letterSpacing = 0.8.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/** A round icon button of the cards' bottom bars. */
@Composable
private fun IconAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, colors: AlphaColorScheme, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = colors.textSecondary, modifier = Modifier.size(21.dp))
    }
}

/** A picture at the card's size, loaded once and kept for the stored row that replaces the live one. */
@Composable
private fun rememberPicture(path: String): ImageBitmap? = produceState(pictures[path], path) {
    if (value != null || path.isEmpty()) return@produceState
    value = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            MediaVault.decodeFile(path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PICTURE_PX) sample *= 2
            MediaVault.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }.getOrNull()
    }?.also { pictures.put(path, it) }
}.value

private val pictures = object : android.util.LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}
private const val PICTURE_PX = 1080
private const val PHOTO_W = 280f
private const val PHOTO_MAX_H = 370f

/** The file's kind as a small coloured label: HTML, PY, TXT… */
@Composable
private fun TypeBadge(ext: String, modifier: Modifier) {
    val label = ext.uppercase().take(4).ifEmpty { "TXT" }
    Text(
        label, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(badgeColor(ext)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private fun badgeColor(ext: String): Color = when (ext) {
    "html", "htm" -> Color(0xFFD9652F)
    "py" -> Color(0xFF3B6FD8)
    "js", "ts", "jsx", "tsx" -> Color(0xFFB8962A)
    "json", "xml", "yml", "yaml", "toml" -> Color(0xFF7A5AD8)
    "csv", "tsv" -> Color(0xFF2E9B5A)
    "md" -> Color(0xFF4A5568)
    "css" -> Color(0xFF2F7FC1)
    else -> Color(0xFF5B6170)
}

private enum class Kind { PAGE, TEXT, IMAGE, VIDEO }

@Composable
private fun rememberLook(path: String, kind: Kind): Look? {
    val ctx = LocalContext.current
    return produceState(looks[path], path, kind) {
        if (value != null) return@produceState
        value = when (kind) {
            Kind.PAGE -> PagePicture.of(ctx, File(path))?.let { Look.Page(it.asImageBitmap()) }
            Kind.TEXT -> withContext(Dispatchers.IO) { headOf(File(path)) }?.let { Look.Lines(it) }
            Kind.IMAGE, Kind.VIDEO -> withContext(Dispatchers.IO) { thumbOf(path, kind == Kind.VIDEO) }?.let { Look.Picture(it.asImageBitmap(), kind == Kind.VIDEO) }
        }?.also { looks.put(path, it) }
    }.value
}

/** The first lines of a text file, or null when it is not text. */
private fun headOf(file: File): String? = runCatching {
    val buf = ByteArray(HEAD_BYTES)
    val n = MediaVault.open(file).use { input ->
        var read = 0
        while (read < buf.size) { val r = input.read(buf, read, buf.size - read); if (r <= 0) break; read += r }
        read
    }
    val text = String(buf, 0, n, Charsets.UTF_8)
    if (text.count { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' } > 2) return null
    text.replace("\r", "").replace("\t", "    ").lineSequence().take(PREVIEW_LINES)
        .joinToString("\n") { it.take(120) }.trimEnd()
}.getOrNull()

private fun thumbOf(path: String, video: Boolean): Bitmap? = runCatching {
    if (video) {
        val r = android.media.MediaMetadataRetriever()
        try {
            MediaVault.setSource(r, path)
            r.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { f ->
                val k = THUMB_PX.toFloat() / maxOf(f.width, f.height)
                if (k >= 1f) f else Bitmap.createScaledBitmap(f, (f.width * k).toInt(), (f.height * k).toInt(), true).also { if (it !== f) f.recycle() }
            }
        } finally { r.release() }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        MediaVault.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_PX && bounds.outHeight / (sample * 2) >= THUMB_PX) sample *= 2
        MediaVault.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}.getOrNull()

private suspend fun saveFile(ctx: Context, file: File, type: String) {
    val ok = withContext(Dispatchers.IO) { com.alphamessenger.util.GallerySaver.save(ctx, file, type == "video", null) }
    val text = if (ok) ctx.getString(R.string.chat_saved_to_gallery_count, 1) else ctx.getString(R.string.chat_save_gallery_failed)
    android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).show()
}

private suspend fun save(ctx: Context, items: List<MessageUi>) {
    val (media, files) = withContext(Dispatchers.IO) {
        var media = 0
        var files = 0
        for (m in items) {
            val f = File(m.localMediaPath ?: continue)
            when (m.mediaType) {
                "image", "video" -> if (com.alphamessenger.util.GallerySaver.save(ctx, f, m.mediaType == "video", m.mediaFilename)) media++
                else -> if (com.alphamessenger.util.GallerySaver.saveFile(ctx, f, m.mediaFilename)) files++
            }
        }
        media to files
    }
    val text = when {
        media > 0 && files > 0 -> ctx.getString(R.string.chat_saved_mixed_count, media + files)
        files > 0 -> ctx.getString(R.string.chat_saved_to_downloads_count, files)
        media > 0 -> ctx.getString(R.string.chat_saved_to_gallery_count, media)
        else -> ctx.getString(R.string.chat_save_gallery_failed)
    }
    android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).show()
}

/**
 * A picture of how a web page the assistant wrote looks, kept sealed beside the file.
 * The page is drawn once by a WebView with no network and no file access, placed behind
 * the app's own content so the system renders it without it ever being seen.
 */
private object PagePicture {
    private const val W = 1080
    private const val H = 675
    private const val SETTLE_MS = 900L

    suspend fun of(ctx: Context, file: File): Bitmap? {
        val kept = File(file.parentFile, file.name + ".look")
        withContext(Dispatchers.IO) { if (kept.exists()) MediaVault.decodeFile(kept.path) else null }?.let { return it }
        val html = withContext(Dispatchers.IO) { runCatching { String(MediaVault.readBytes(file), Charsets.UTF_8) }.getOrNull() } ?: return null
        val activity = ctx.activity() ?: return null
        val shot = withContext(Dispatchers.Main) { withTimeoutOrNull(10_000) { draw(activity, html) } } ?: return null
        val small = Bitmap.createScaledBitmap(shot, W / 2, H / 2, true).also { if (it !== shot) shot.recycle() }
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                MediaVault.writeSealed(kept, bytes)
            }
        }
        return small
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private suspend fun draw(activity: Activity, html: String): Bitmap? = suspendCancellableCoroutine { cont ->
        val root = activity.window.decorView as? ViewGroup ?: run { cont.resume(null); return@suspendCancellableCoroutine }
        val web = WebView(activity)
        web.settings.apply {
            javaScriptEnabled = true
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
        }
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        var over = false
        fun end(shoot: Boolean) {
            if (over) return
            over = true
            val bmp = if (shoot) runCatching {
                Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { web.draw(android.graphics.Canvas(it)) }
            }.getOrNull() else null
            root.removeView(web)
            web.destroy()
            if (cont.isActive) cont.resume(bmp)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
            override fun onPageFinished(view: WebView, url: String?) { view.postDelayed({ end(true) }, SETTLE_MS) }
        }
        cont.invokeOnCancellation { root.post { end(false) } }
        root.addView(web, 0, FrameLayout.LayoutParams(W, H))
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun Context.activity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }
}

private val PAGE = setOf("html", "htm", "svg")
private const val PAGE_RATIO = 16f / 10f
private const val PREVIEW_LINES = 8
private val PREVIEW_HEIGHT = 156.dp
private val TILE_HEIGHT = 104.dp
private const val HEAD_BYTES = 4096
private const val THUMB_PX = 360

/** The sender id the assistant's own rows carry. */
internal const val ASSISTANT_SENDER = "assistant"
