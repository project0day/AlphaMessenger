package com.alphamessenger.ui.chat

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.widget.EditText
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.graphics.ColorUtils
import com.alphamessenger.ui.chat.bubbles.BubbleTokens
import com.alphamessenger.ui.theme.LocalMessageFontScale
import kotlin.math.ceil

/**
 * A sent text leaves the input field and becomes its bubble. The whole bubble travels: it starts
 * around the text in the field, and its fill, quote, time and text move as one to the place the
 * list gives it, while the field's picture of the text cross-fades into the bubble's own.
 */
@Stable
class SendFlight {
    private class Shot(val image: ImageBitmap, val at: Offset, val textPx: Float, val field: EditText, val hint: Int)

    private var shot by mutableStateOf<Shot?>(null)
    private var progress by mutableFloatStateOf(0f)
    private var flying by mutableStateOf(false)

    private var sent = ""
    private var known: Set<String> = emptySet()
    // Set before the new row is composed, so its first frame already belongs to the flight.
    private var row: String? = null
    private var text: LayoutCoordinates? = null
    private var layer: GraphicsLayer? = null
    private var bubblePx = 0f
    private var body: LayoutCoordinates? = null
    /** What the bubble holds besides its fill and its text. */
    private var rest: GraphicsLayer? = null
    private var shape: Shape? = null
    private var fill: Brush? = null
    private var follow: BottomFollow? = null
    private var sky: LayoutCoordinates? = null

    /** Called at the tap on Send, with the text still in [field]. */
    fun launch(field: EditText?, message: String, shown: List<MessageUi>) {
        end()
        val lines = field?.layout ?: return
        if (!ValueAnimator.areAnimatorsEnabled() || message.isBlank() || field.text.isNullOrBlank()) return
        // A field scrolled inside shows only a part of its text: such a bubble just slides in.
        if (lines.height > field.height - field.compoundPaddingTop - field.compoundPaddingBottom) return
        val left = (0 until lines.lineCount).minOf { lines.getLineLeft(it) }
        val right = (0 until lines.lineCount).maxOf { lines.getLineRight(it) }
        val w = ceil(right - left).toInt()
        if (w <= 0 || lines.height <= 0) return
        val picture = Bitmap.createBitmap(w, lines.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(picture).apply { translate(-left, 0f); lines.draw(this) }
        val at = IntArray(2).also(field::getLocationInWindow)
        sent = message.trim()
        known = shown.mapTo(HashSet(shown.size)) { it.id }
        shot = Shot(
            picture.asImageBitmap(),
            Offset(at[0] + field.totalPaddingLeft + left, (at[1] + field.totalPaddingTop).toFloat()),
            field.textSize, field, field.currentHintTextColor,
        )
        // The emptied field's hint would show through the text still standing there.
        field.setHintTextColor(ColorUtils.setAlphaComponent(field.currentHintTextColor, 0))
    }

    /** Called as [rows] (newest first) are committed, before their layout. */
    internal fun onRows(rows: List<MessageUi>, follow: BottomFollow) {
        if (shot == null || flying) return
        this.follow = follow
        val new = rows.take(LOOK).lastOrNull { it.isOutgoing && it.id !in known } ?: return
        if (new.isMedia || new.isOneTime || new.text.trim() != sent || com.alphamessenger.ui.emoji.bigEmojiOf(new.text) != null) return end()
        row = new.id
        flying = true
    }

    /** The flight, for the row it ends in. */
    fun of(id: String): SendFlight? = takeIf { row == id }

    /** The bubble in the list: in flight it is drawn above the composer instead, with [fill] in [shape]. */
    @Composable
    fun shell(shape: Shape, fill: Brush): Modifier {
        val own = rememberGraphicsLayer()
        return Modifier
            .onPlaced { if (flying) { body = it; rest = own; this.shape = shape; this.fill = fill } }
            .drawWithContent {
                if (flying) own.record { this@drawWithContent.drawContent() } else drawContent()
            }
    }

    /** The bubble's own fill is left out while the flight draws it. */
    val paintsFill: Boolean get() = flying

    private fun shift() = (progress / FADE).coerceAtMost(1f)

    private fun end() {
        shot?.let { it.field.setHintTextColor(it.hint) }
        shot = null
        flying = false
        progress = 0f
        row = null
        text = null
        layer = null
        body = null
        rest = null
        shape = null
        fill = null
        follow = null
    }

    /** The text inside the bubble: drawn by the flight until it lands. */
    @Composable
    fun landing(): Modifier {
        val own = rememberGraphicsLayer()
        val px = with(LocalDensity.current) { (BubbleTokens.textBodySp * LocalMessageFontScale.current).sp.toPx() }
        DisposableEffect(own) { onDispose { if (layer === own) end() } }
        return Modifier
            .onPlaced { if (flying) { text = it; layer = own; bubblePx = px } }
            .drawWithContent {
                if (flying) own.record { this@drawWithContent.drawContent() } else drawContent()
            }
    }

    @Composable
    fun Sky(modifier: Modifier) {
        val now = shot
        LaunchedEffect(now) {
            if (now == null) return@LaunchedEffect
            try {
                val asked = withFrameNanos { it }
                var last = asked
                val whole = FLIGHT_NS * motionScale()
                var from = 0L
                while (true) {
                    val t = withFrameNanos { it }
                    if (text == null || body == null) {
                        last = t
                        if (t - asked > WAIT_NS) break
                        continue
                    }
                    if (from == 0L) from = last
                    progress = ((t - from) / whole).coerceAtMost(1f)
                    now.field.setHintTextColor(ColorUtils.setAlphaComponent(now.hint, (android.graphics.Color.alpha(now.hint) * progress).toInt()))
                    if (progress >= 1f) break
                }
            } finally {
                if (shot === now) end()
            }
        }
        Spacer(modifier.onPlaced { sky = it }.drawBehind { now?.let { fly(it) } })
    }

    private fun DrawScope.fly(shot: Shot) {
        val origin = sky?.takeIf { it.isAttached }?.positionInWindow() ?: return
        val from = shot.at - origin
        val letters = text?.takeIf { it.isAttached }
        val bubble = body?.takeIf { it.isAttached }
        val own = layer
        val others = rest
        val outline = shape
        val brush = fill
        if (letters == null || bubble == null || own == null || others == null || outline == null || brush == null ||
            own.size.width == 0 || own.size.height == 0
        ) {
            // Until its row comes the text still stands in the field itself.
            if (flying) drawImage(shot.image, from)
            return
        }
        val p = progress
        val across = EASE_OUT.transform(EASE_OUT_QUINT.transform(p))
        // Aimed at where the gliding list will put the bubble, not at where it is passing now.
        val ahead = Offset(0f, (follow?.ahead ?: 0f) * (1f - p))
        val to = letters.positionInWindow() - origin - ahead
        val place = bubble.positionInWindow() - origin - ahead
        val x = lerp(from.x, to.x, across)
        val y = lerp(from.y, to.y, RISE.transform(p))
        val left = place.x + x - to.x
        val top = place.y + y - to.y
        val right = place.x + bubble.size.width
        val bottom = top + bubble.size.height
        inset(left, top, size.width - right, size.height - bottom) {
            drawOutline(outline.createOutline(size, layoutDirection, this), brush, alpha = shift())
        }
        others.alpha = shift()
        clipRect(left, top, right, bottom) {
            translate(place.x, top) { drawLayer(others) }
            drawLetters(shot, own, x, y, across)
        }
    }

    private fun DrawScope.drawLetters(shot: Shot, own: GraphicsLayer, x: Float, y: Float, across: Float) {
        val sx = shot.textPx / bubblePx
        val sy = shot.image.height.toFloat() / own.size.height
        val shown = shift()
        withTransform({ translate(x, y); scale(lerp(1f, 1f / sx, across), lerp(1f, 1f / sy, across), Offset.Zero) }) {
            drawImage(shot.image, alpha = 1f - shown)
        }
        own.alpha = shown
        withTransform({ translate(x, y); scale(lerp(sx, 1f, across), lerp(sy, 1f, across), Offset.Zero) }) {
            drawLayer(own)
        }
    }

    private companion object {
        const val FLIGHT_NS = 250_000_000f
        /** A row later than this simply slides in. */
        const val WAIT_NS = 400_000_000L
        /** The part of the flight in which the field's text gives way to the bubble's. */
        const val FADE = 0.4f
        /** The new row is among the first few. */
        const val LOOK = 5
        val RISE = CubicBezierEasing(0.2f, 0.01f, 0.28f, 0.91f)
        val EASE_OUT_QUINT = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
        val EASE_OUT = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    }
}

/** Set inside the bubble a sent text is flying to. */
internal val LocalSendFlight = compositionLocalOf<SendFlight?> { null }
