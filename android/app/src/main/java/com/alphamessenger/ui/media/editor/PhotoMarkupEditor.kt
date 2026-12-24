package com.alphamessenger.ui.media.editor

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.icons.AlphaIcons
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlin.math.abs
import kotlin.math.roundToInt

/** The brush colours, light to dark and round the wheel. */
val BRUSH_COLORS = listOf(
    Color.White, Color(0xFFFFCC00), Color(0xFFFF9500), Color(0xFFFF3B30), Color(0xFFFF2D55),
    Color(0xFFAF52DE), Color(0xFF0A84FF), Color(0xFF34C759), Color.Black,
)

/** Brush widths as fractions of the frame's shorter side. */
val BRUSH_WIDTHS = listOf(0.006f, 0.013f, 0.024f)

/** Letter height of a new caption, as a fraction of the frame's width. */
internal const val NEW_TEXT_SIZE = 0.08f

/**
 * Over the frame: items under the finger move (one finger), scale and turn (two);
 * anywhere else the brush draws while [drawing]. A second tap on a selected caption
 * asks to edit it. Only gestures and what is in motion are drawn here: the finished
 * drawing is part of the frame's own rendering.
 */
@Composable
internal fun MarkupLayer(
    markup: PhotoMarkup,
    frame: FittedFrame,
    drawing: Boolean,
    brush: Color,
    brushWidth: Float,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    /** A change starts: [before] is the state to step back to. */
    onBegin: (before: PhotoMarkup) -> Unit,
    onMarkup: (PhotoMarkup) -> Unit,
    onEditText: (Int) -> Unit,
) {
    val current by rememberUpdatedState(markup)
    val chosen by rememberUpdatedState(selected)
    val live = remember { mutableStateListOf<Float>() }
    val density = LocalDensity.current
    Box(
        Modifier.fillMaxSize().pointerInput(frame, drawing, brush, brushWidth) {
            fun nx(x: Float) = ((x - frame.originX) / frame.width).coerceIn(0f, 1f)
            fun ny(y: Float) = ((y - frame.originY) / frame.height).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val p = down.position
                val hit = current.stickers.indices.reversed().firstOrNull { i ->
                    val k = current.stickers[i]
                    val (hw, hh) = MarkupRenderer.halfExtents(k, frame.width)
                    abs(p.x - (frame.originX + k.x * frame.width)) <= hw && abs(p.y - (frame.originY + k.y * frame.height)) <= hh
                }
                if (hit != null) {
                    down.consume()
                    val before = current
                    val wasChosen = chosen == hit
                    onSelect(hit)
                    var list = current.stickers
                    var at: Int = hit
                    var started = false
                    var travel = 0f
                    var multi = false
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.count { it.pressed } > 1) multi = true
                        val pan = ev.calculatePan()
                        val zoom = ev.calculateZoom()
                        val turn = ev.calculateRotation()
                        travel += pan.getDistance()
                        val moving = multi || travel > viewConfiguration.touchSlop
                        if (moving) {
                            if (!started) {
                                started = true
                                onBegin(before)
                                // Brought to the front while it is being handled.
                                list = list.toMutableList().apply { add(removeAt(at)) }
                                at = list.lastIndex
                                onSelect(at)
                            }
                            val k = list[at]
                            val (lo, hi) = if (k.isText) 0.02f to 0.4f else 0.06f to 1.4f
                            list = list.toMutableList().apply {
                                set(at, k.copy(
                                    x = (k.x + pan.x / frame.width).coerceIn(0f, 1f),
                                    y = (k.y + pan.y / frame.height).coerceIn(0f, 1f),
                                    size = (k.size * zoom).coerceIn(lo, hi),
                                    rotation = k.rotation + turn,
                                ))
                            }
                            onMarkup(current.copy(stickers = list))
                        }
                        ev.changes.forEach { it.consume() }
                    } while (ev.changes.any { it.pressed })
                    if (!started && wasChosen && current.stickers.getOrNull(at)?.isText == true) onEditText(at)
                    return@awaitEachGesture
                }
                onSelect(null)
                if (!drawing) return@awaitEachGesture
                down.consume()
                live.clear(); live.add(nx(p.x)); live.add(ny(p.y))
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    c.consume()
                    live.add(nx(c.position.x)); live.add(ny(c.position.y))
                }
                if (live.size >= 2) {
                    onBegin(current)
                    onMarkup(current.copy(strokes = current.strokes + PhotoMarkup.Stroke(brush.toArgb(), brushWidth, live.toList())))
                }
                live.clear()
            }
        },
    ) {
        val k = selected?.let { markup.stickers.getOrNull(it) }
        val half = k?.let { MarkupRenderer.halfExtents(it, frame.width) }
        Canvas(Modifier.fillMaxSize()) {
            // The line being drawn, until the finger lifts.
            if (live.size >= 2) drawIntoCanvas { c ->
                c.nativeCanvas.save()
                c.nativeCanvas.translate(frame.originX, frame.originY)
                MarkupRenderer.draw(
                    c.nativeCanvas, frame.width, frame.height,
                    PhotoMarkup(strokes = listOf(PhotoMarkup.Stroke(brush.toArgb(), brushWidth, live.toList()))),
                ) { null }
                c.nativeCanvas.restore()
            }
            if (k != null && half != null) {
                val cx = frame.originX + k.x * frame.width
                val cy = frame.originY + k.y * frame.height
                rotate(k.rotation, Offset(cx, cy)) {
                    drawRect(
                        Color.White, Offset(cx - half.first, cy - half.second), Size(half.first * 2, half.second * 2),
                        style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                    )
                }
            }
        }
        if (k != null && half != null) {
            val bx = frame.originX + k.x * frame.width + half.first
            val by = frame.originY + k.y * frame.height - half.second
            val r = with(density) { 14.dp.toPx() }
            Box(
                Modifier.offset { IntOffset((bx - r).roundToInt(), (by - r).roundToInt()) }
                    .size(28.dp).clip(CircleShape).background(Color(0xFFFF3B30))
                    .clickable {
                        onBegin(markup)
                        onMarkup(markup.copy(stickers = markup.stickers.filterIndexed { i, _ -> i != selected }))
                        onSelect(null)
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(AlphaIcons.Outlined.Close, stringResource(R.string.common_delete), tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
    }
}

/** Everything for drawing on one panel: widths, caption, stickers, undo, colours. */
@Composable
internal fun MarkupTools(
    color: Color,
    width: Float,
    canUndo: Boolean,
    onColor: (Color) -> Unit,
    onWidth: (Float) -> Unit,
    onText: () -> Unit,
    onSticker: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    /** The sheet's colour or gradient (a drawing on a blank sheet only). */
    onPaper: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BRUSH_WIDTHS.forEach { w ->
                val on = w == width
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onWidth(w) },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size((6 + w * 700).dp.coerceAtMost(24.dp)).clip(CircleShape).background(color)) }
            }
            Spacer(Modifier.weight(1f))
            if (onPaper != null) ToolButton(AlphaIcons.Outlined.Palette, stringResource(R.string.sketch_paper), onClick = onPaper)
            ToolButton(AlphaIcons.Outlined.TextFields, stringResource(R.string.editor_action_text), onClick = onText)
            ToolButton(EditorIcons.Sticker, stringResource(R.string.editor_action_sticker), onClick = onSticker)
            ToolButton(AlphaIcons.Outlined.Undo, stringResource(R.string.editor_undo), enabled = canUndo, onClick = onUndo)
        }
        ColorChooser(color, onColor, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun ToolButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f), modifier = Modifier.size(24.dp)) }
}

/** Swatches with the palette in front: any colour, and the ones picked from it lately. */
@Composable
internal fun ColorChooser(color: Color, onColor: (Color) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var recent by remember { mutableStateOf(MarkupColors.load(ctx)) }
    var picking by remember { mutableStateOf(false) }
    val swatches = (recent + BRUSH_COLORS).distinct()
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(Brush.sweepGradient(HUE_STOPS))
                .clickable { picking = true },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(color).border(2.dp, Color.White, CircleShape))
        }
        swatches.forEach { c ->
            val on = c == color
            Box(
                Modifier.size(34.dp).clip(CircleShape)
                    .border(if (on) 3.dp else 1.dp, if (on) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
                    .padding(if (on) 5.dp else 2.dp).clip(CircleShape).background(c)
                    .clickable { onColor(c) },
            )
        }
    }
    if (picking) ColorPickerSheet(
        initial = color,
        onPick = { c ->
            picking = false
            recent = MarkupColors.add(ctx, c)
            onColor(c)
        },
        onDismiss = { picking = false },
    )
}

private val HUE_STOPS = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF),
    Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

/** Colours picked from the palette, newest first, kept between drawings. */
internal object MarkupColors {
    private const val PREFS = "markup_colors"
    private const val KEY = "recent"
    private const val MAX = 6

    fun load(ctx: Context): List<Color> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
            .split(',').mapNotNull { it.toLongOrNull()?.let { v -> Color(v.toInt()) } }

    fun add(ctx: Context, c: Color): List<Color> {
        val list = (listOf(c) + load(ctx).filter { it != c }).take(MAX)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, list.joinToString(",") { it.toArgb().toLong().toString() }).apply()
        return list
    }
}

/** Any colour: saturation and brightness on the square, hue on the strip below. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ColorPickerSheet(initial: Color, onPick: (Color) -> Unit, onDismiss: () -> Unit) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val picked = Color.hsv(hue, sat, value)
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 22.dp, bottom = 16.dp).navigationBarsPadding()) {
            Box(
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    .pointerInput(Unit) {
                        track { o ->
                            sat = (o.x / size.width).coerceIn(0f, 1f)
                            value = 1f - (o.y / size.height).coerceIn(0f, 1f)
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(sat * size.width, (1f - value) * size.height)
                    drawCircle(Color.White, 11.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                }
            }
            Box(
                Modifier.padding(top = 16.dp).fillMaxWidth().height(28.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(HUE_STOPS))
                    .pointerInput(Unit) { track { o -> hue = (o.x / size.width).coerceIn(0f, 1f) * 359.9f } },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val x = (hue / 360f) * size.width
                    drawCircle(Color.White, 12.dp.toPx(), Offset(x.coerceIn(12.dp.toPx(), size.width - 12.dp.toPx()), size.height / 2f), style = Stroke(3.dp.toPx()))
                }
            }
            Row(Modifier.padding(top = 18.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(picked).border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape))
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.common_done), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(picked.takeIf { it.luminanceOk() } ?: Color(0xFF3D8BFD))
                        .clickable { onPick(picked) }.padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** A Done button tinted with the colour stays readable only for mid-dark colours. */
private fun Color.luminanceOk(): Boolean = MarkupRenderer.brightness(toArgb()) in 0.15f..0.6f

/** Reports the finger's place from touch-down until it lifts. */
private suspend fun PointerInputScope.track(onAt: (Offset) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        onAt(down.position)
        while (true) {
            val ev = awaitPointerEvent()
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            c.consume()
            onAt(c.position)
        }
    }
}

/**
 * Writing or changing a caption over the frame: its look ([PhotoMarkup.Sticker.style],
 * stepped by one button), alignment, underline, font and colour are all here.
 * Done with no text removes the caption.
 */
@Composable
internal fun TextEditOverlay(
    initial: PhotoMarkup.Sticker,
    onDone: (PhotoMarkup.Sticker?) -> Unit,
) {
    var k by remember { mutableStateOf(initial) }
    var field by remember {
        val t = initial.text.orEmpty()
        mutableStateOf(TextFieldValue(t, TextRange(t.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val finish = { onDone(field.text.takeIf { it.isNotBlank() }?.let { k.copy(text = it) }) }
    val (fg, plate, outline) = MarkupRenderer.textColors(k)
    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = finish),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.common_done), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = finish).padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                BasicTextField(
                    value = field,
                    onValueChange = { field = it },
                    textStyle = TextStyle(
                        color = Color(fg),
                        fontSize = 32.sp,
                        fontFamily = FontFamily(MarkupRenderer.typeface(k.font)),
                        textAlign = when (k.align) {
                            PhotoMarkup.ALIGN_LEFT -> TextAlign.Start
                            PhotoMarkup.ALIGN_RIGHT -> TextAlign.End
                            else -> TextAlign.Center
                        },
                        textDecoration = if (k.underline) TextDecoration.Underline else null,
                        shadow = if (outline != 0) Shadow(Color(outline), blurRadius = 8f) else null,
                    ),
                    cursorBrush = SolidColor(Color(fg)),
                    modifier = Modifier.widthIn(min = 48.dp).focusRequester(focus)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (plate != 0) Color(plate) else Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StyleButton(k.style) { k = k.copy(style = (k.style + 1) % PhotoMarkup.TEXT_STYLES) }
                AlignButton(k.align) { k = k.copy(align = (k.align + 1) % 3) }
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (k.underline) Color.White.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { k = k.copy(underline = !k.underline) },
                    contentAlignment = Alignment.Center,
                ) { Text("U", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline) }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FONT_LABELS.forEachIndexed { i, label ->
                        val on = k.font == i
                        Text(
                            label, color = if (on) Color.Black else Color.White, fontSize = 14.sp,
                            fontFamily = FontFamily(MarkupRenderer.typeface(i)),
                            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                .background(if (on) Color.White else Color.White.copy(alpha = 0.12f))
                                .clickable { k = k.copy(font = i) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            ColorChooser(Color(k.color), { k = k.copy(color = it.toArgb()) }, Modifier.padding(vertical = 12.dp))
        }
    }
}

/** Font chips, each written in its own font. */
private val FONT_LABELS = listOf("Sans", "Italic", "Serif", "Condensed", "Mono")

/** Shows the current caption look; a tap steps to the next one. */
@Composable
private fun StyleButton(style: Int, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(6.dp)
        val base = Modifier.size(26.dp)
        val look = when (style) {
            PhotoMarkup.TEXT_FILLED -> base.clip(shape).background(Color.White)
            PhotoMarkup.TEXT_SEMI -> base.clip(shape).background(Color.White.copy(alpha = 0.35f))
            PhotoMarkup.TEXT_OUTLINE -> base.border(1.5.dp, Color.White, shape)
            else -> base
        }
        Box(look, contentAlignment = Alignment.Center) {
            Text(
                "A", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                color = if (style == PhotoMarkup.TEXT_FILLED) Color.Black else Color.White,
            )
        }
    }
}

/** Three lines lined up as the caption is; a tap steps left, centre, right. */
@Composable
private fun AlignButton(align: Int, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp)) {
            val stroke = 2.dp.toPx()
            listOf(1f, 0.6f, 0.85f).forEachIndexed { i, part ->
                val len = size.width * part
                val y = size.height * (0.2f + i * 0.3f)
                val x0 = when (align) {
                    PhotoMarkup.ALIGN_LEFT -> 0f
                    PhotoMarkup.ALIGN_RIGHT -> size.width - len
                    else -> (size.width - len) / 2f
                }
                drawLine(Color.White, Offset(x0, y), Offset(x0 + len, y), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/** Emoji, then each of the user's sets (stickers and custom emoji) by its cover. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StickerPickSheet(
    colors: AlphaColorScheme,
    onEmoji: (String) -> Unit,
    /** A picture from a set; [small] for custom emoji, which sit smaller than stickers. */
    onSticker: (path: String, small: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val packs = remember { com.alphamessenger.ui.sticker.StickerStore.packs(ctx).filter { it.stickers.isNotEmpty() } }
    // -1: the emoji keyboard; otherwise an index into [packs].
    var tab by remember { mutableStateOf(-1) }
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val chip = { on: Boolean -> Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(if (on) colors.bgTertiary else Color.Transparent) }
                Box(chip(tab == -1).clickable { tab = -1 }, contentAlignment = Alignment.Center) {
                    Icon(AlphaIcons.Outlined.EmojiEmotions, stringResource(R.string.editor_tab_emoji), tint = colors.textSecondary, modifier = Modifier.size(24.dp))
                }
                packs.forEachIndexed { i, pack ->
                    Box(chip(tab == i).clickable { tab = i }.padding(6.dp)) {
                        pack.cover?.let { com.alphamessenger.ui.sticker.StickerImage(it.file, Modifier.fillMaxSize(), side = 96, contentDescription = pack.name) }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(380.dp)) {
                val pack = packs.getOrNull(tab)
                if (pack == null) com.alphamessenger.ui.chat.v2.EmojiPanelV2(
                    modifier = Modifier.fillMaxSize(),
                    colors = colors,
                    onPick = { onEmoji(it) },
                    onBackspace = {},
                ) else {
                    val small = pack.source == com.alphamessenger.ui.sticker.StickerPack.SOURCE_NOSTR
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (small) 6 else 4),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(pack.stickers.map { it.file }.distinct()) { f ->
                            Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { onSticker(f, small) }) {
                                com.alphamessenger.ui.sticker.StickerImage(f, Modifier.fillMaxSize(), side = 192)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The sheet under a drawing: one colour, or [bottom] blending in along [direction]. */
data class Paper(val top: Int, val bottom: Int? = null, val direction: Int = DOWN) {
    val isGradient: Boolean get() = bottom != null

    /** Average brightness, to keep the brush visible on it. */
    val brightness: Float
        get() = (MarkupRenderer.brightness(top) + MarkupRenderer.brightness(bottom ?: top)) / 2f

    fun brush(): Brush {
        val a = Color(top)
        val b = Color(bottom ?: top)
        return when (direction) {
            ACROSS -> Brush.horizontalGradient(listOf(a, b))
            DIAGONAL -> Brush.linearGradient(listOf(a, b))
            else -> Brush.verticalGradient(listOf(a, b))
        }
    }

    companion object {
        const val DOWN = 0
        const val ACROSS = 1
        const val DIAGONAL = 2
        val WHITE = Paper(android.graphics.Color.WHITE)
    }
}

private val PAPER_GRADIENTS = listOf(
    Paper(0xFFFF9A8B.toInt(), 0xFFFF6A88.toInt()),
    Paper(0xFFA18CD1.toInt(), 0xFFFBC2EB.toInt()),
    Paper(0xFF84FAB0.toInt(), 0xFF8FD3F4.toInt()),
    Paper(0xFFFCCB90.toInt(), 0xFFD57EEB.toInt()),
    Paper(0xFF0F2027.toInt(), 0xFF2C5364.toInt()),
    Paper(0xFF232526.toInt(), 0xFF414345.toInt()),
    Paper(0xFFF6D365.toInt(), 0xFFFDA085.toInt()),
    Paper(0xFF30CFD0.toInt(), 0xFF330867.toInt()),
)

/** Choosing the sheet: a plain colour, or a gradient with its two ends and direction. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PaperSheet(colors: AlphaColorScheme, initial: Paper, onPick: (Paper) -> Unit, onDismiss: () -> Unit) {
    var paper by remember { mutableStateOf(initial) }
    // Which end of a gradient the colour row changes: 0 the start, 1 the end.
    var end by remember { mutableStateOf(0) }
    com.alphamessenger.ui.components.AlphaSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 16.dp).navigationBarsPadding()) {
            Box(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(120.dp)
                    .clip(RoundedCornerShape(16.dp)).background(paper.brush())
                    .border(1.dp, colors.alphaBorder, RoundedCornerShape(16.dp)),
            )
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.sketch_paper_solid to false, R.string.sketch_paper_gradient to true).forEach { (label, gradient) ->
                    val on = paper.isGradient == gradient
                    Text(
                        stringResource(label), color = if (on) colors.bgPrimary else colors.textSecondary,
                        fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) colors.accent else colors.bgTertiary)
                            .clickable {
                                end = 0
                                paper = if (gradient) paper.copy(bottom = paper.bottom ?: PAPER_GRADIENTS[0].bottom, top = if (paper.isGradient) paper.top else PAPER_GRADIENTS[0].top)
                                else paper.copy(bottom = null)
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    )
                }
            }
            if (paper.isGradient) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PAPER_GRADIENTS.forEach { g ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(g.copy(direction = paper.direction).brush())
                                .clickable { paper = g.copy(direction = paper.direction) },
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(paper.top, paper.bottom ?: paper.top).forEachIndexed { i, c ->
                        val on = end == i
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .border(if (on) 3.dp else 1.dp, if (on) colors.accent else colors.alphaBorder, CircleShape)
                                .padding(4.dp).clip(CircleShape).background(Color(c))
                                .clickable { end = i },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    listOf(Paper.DOWN, Paper.ACROSS, Paper.DIAGONAL).forEach { d ->
                        val on = paper.direction == d
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(if (on) colors.bgTertiary else Color.Transparent)
                                .clickable { paper = paper.copy(direction = d) },
                            contentAlignment = Alignment.Center,
                        ) { DirectionMark(d, colors.textPrimary) }
                    }
                }
            }
            ColorChooser(
                Color(if (paper.isGradient && end == 1) paper.bottom!! else paper.top),
                { c -> paper = if (paper.isGradient && end == 1) paper.copy(bottom = c.toArgb()) else paper.copy(top = c.toArgb()) },
                Modifier.padding(top = 14.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp)) {
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.common_done), color = colors.bgPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(colors.accent)
                        .clickable { onPick(paper) }.padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** An arrow along a gradient direction. */
@Composable
private fun DirectionMark(direction: Int, tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val s = 2.dp.toPx()
        val (from, to) = when (direction) {
            Paper.ACROSS -> Offset(0f, w / 2f) to Offset(w, w / 2f)
            Paper.DIAGONAL -> Offset(w * 0.1f, w * 0.1f) to Offset(w * 0.9f, w * 0.9f)
            else -> Offset(w / 2f, 0f) to Offset(w / 2f, w)
        }
        drawLine(tint, from, to, s, androidx.compose.ui.graphics.StrokeCap.Round)
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = kotlin.math.hypot(dx, dy)
        val ux = dx / len
        val uy = dy / len
        val head = w * 0.35f
        drawLine(tint, to, Offset(to.x - head * (ux - uy * 0.7f), to.y - head * (uy + ux * 0.7f)), s, androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(tint, to, Offset(to.x - head * (ux + uy * 0.7f), to.y - head * (uy - ux * 0.7f)), s, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}
