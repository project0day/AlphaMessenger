@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.alphamessenger.ui.chat.bubbles

import com.alphamessenger.ui.theme.outBubble
import com.alphamessenger.ui.theme.outBubbleBrush
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

/**
 * THE single bubble-shell geometry: EVERY bubble (text / image / video / file /
 * voice / album) applies this and nothing else for its outer geometry. No per-bubble
 * width / clip / background / padding calculation — tailed & tailless, photo &
 * video, 1x1 & group bubbles get IDENTICAL containers computed in ONE place.
 *
 *   BubbleTokens → contentPadding(isOutgoing, showTail) → bubbleShell
 *
 * The outer run tail-shift (aligning a tailless body edge with the tailed body)
 * lives ONCE in MessageLayout and is applied uniformly to every bubble, so it is
 * intentionally NOT duplicated here.
 */
@androidx.compose.runtime.Composable
fun Modifier.bubbleShell(
    isOutgoing: Boolean,
    showTail: Boolean,
    bubbleShape: Shape,
    bubbleColor: Color,
    maxWidth: Dp,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    // Inner content padding. Defaults to the standard text/media rule; a bubble
    // whose padding legitimately differs (e.g. the file card's compact insets)
    // passes its own.
    contentPadding: PaddingValues = BubbleTokens.contentPadding(isOutgoing, showTail),
    /** Message id — publishes the bubble bounds for the viewer's element flight. */
    registerId: String? = null,
    /**
     * Clip the content to the shape: only for content that reaches the edges (media, a map).
     * A path clip is redone on the render thread every frame over the whole bubble, and on a
     * text many screens tall it stalled every scroll frame; padded content needs no clip.
     */
    clipContent: Boolean = registerId != null,
    /** The bubble's way from the input field, while it is on it. */
    flight: com.alphamessenger.ui.chat.SendFlight? = null,
): Modifier = if (LocalBubbleFilled.current) bubbleShellOf(
    isOutgoing, bubbleShape, Color.Transparent, maxWidth, onTap, onLongPress, contentPadding, registerId, null, clipContent,
) else bubbleShellOf(
    isOutgoing, bubbleShape, bubbleColor, maxWidth, onTap, onLongPress, contentPadding, registerId,
    bubbleBrush(isOutgoing, bubbleColor), clipContent, flight,
)

/** Inside a bubble that already paints its shape (a quote above media): the inner shell draws no fill. */
val LocalBubbleFilled = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The bubble's shape and fill alone, for a container that holds a whole bubble's parts. */
@androidx.compose.runtime.Composable
fun Modifier.bubbleFill(isOutgoing: Boolean, bubbleShape: Shape, bubbleColor: Color): Modifier =
    clipDrawing(bubbleShape).then(
        bubbleBrush(isOutgoing, bubbleColor)?.let { Modifier.background(it) } ?: Modifier.background(bubbleColor),
    )

// An own bubble in its usual colour gets the theme's gradient (own themes).
@androidx.compose.runtime.Composable
private fun bubbleBrush(isOutgoing: Boolean, bubbleColor: Color): androidx.compose.ui.graphics.Brush? =
    if (isOutgoing) com.alphamessenger.ui.theme.LocalAlphaColorScheme.current.let { cs ->
        cs.outBubbleBrush?.takeIf { bubbleColor == cs.outBubble }
    } else null

@androidx.compose.runtime.Composable
private fun Modifier.bubbleShellOf(
    @Suppress("UNUSED_PARAMETER") isOutgoing: Boolean,
    bubbleShape: Shape,
    bubbleColor: Color,
    maxWidth: Dp,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    contentPadding: PaddingValues,
    registerId: String?,
    fill: androidx.compose.ui.graphics.Brush?,
    clipContent: Boolean,
    flight: com.alphamessenger.ui.chat.SendFlight? = null,
): Modifier = this
    .widthIn(max = maxWidth)
    .then(flight?.shell(bubbleShape, fill ?: androidx.compose.ui.graphics.SolidColor(bubbleColor)) ?: Modifier)
    .then(
        if (registerId != null) Modifier.onGloballyPositioned {
            com.alphamessenger.ui.chat.media.MediaSourceRegistry.put(registerId, it.boundsInWindow())
        } else Modifier,
    )
    .then(
        when {
            clipContent -> Modifier.clipDrawing(bubbleShape)
                .then(if (fill != null) Modifier.background(fill) else Modifier.background(bubbleColor))
            fill != null -> Modifier.bubblePaint(bubbleShape, fill, flight)
            bubbleColor.alpha > 0f -> Modifier.bubblePaint(bubbleShape, androidx.compose.ui.graphics.SolidColor(bubbleColor), flight)
            else -> Modifier
        },
    )
    .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    .padding(contentPadding)

/**
 * Fills [shape] with [brush]. A bubble outline is a free path; one the GPU cannot draw
 * directly is rasterized into a mask on the CPU, and on a bubble several screens tall that
 * mask was rebuilt and uploaded every scroll frame. Such a bubble is painted as its two
 * short end bands (small paths the GPU keeps cached) and its straight middle as a plain
 * rectangle. The outline itself is unchanged.
 *
 * Under the overscroll stretch a cut lands between pixels and both edges blend with the
 * background: a hairline. So only bubbles tall enough to need it are cut, and an opaque
 * middle reaches under the bands (a translucent one cannot overlap without a darker strip).
 */
private fun Modifier.bubblePaint(
    shape: Shape,
    brush: androidx.compose.ui.graphics.Brush,
    flight: com.alphamessenger.ui.chat.SendFlight?,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    // One shader for the whole bubble, so a gradient runs across the pieces unbroken.
    val paint = (brush as? androidx.compose.ui.graphics.ShaderBrush)
        ?.let { androidx.compose.ui.graphics.ShaderBrush(it.createShader(size)) } ?: brush
    val caps = (shape as? com.alphamessenger.ui.chat.BubbleShape)?.capHeights(size, this)
    val top = caps?.let { kotlin.math.ceil(it.first) } ?: 0f
    val bottom = caps?.let { kotlin.math.floor(size.height - it.second) } ?: 0f
    val opaque = (brush as? androidx.compose.ui.graphics.SolidColor)?.value?.alpha == 1f
    if (outline !is androidx.compose.ui.graphics.Outline.Generic || caps == null || size.height < SPLIT_PX) {
        return@drawWithCache onDrawBehind { if (flight?.paintsFill != true) drawOutline(outline, paint) }
    }
    val overlap = if (opaque) 1f else 0f
    fun band(from: Float, to: Float) = androidx.compose.ui.graphics.Path().apply {
        op(
            outline.path,
            androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, from, size.width, to)) },
            androidx.compose.ui.graphics.PathOperation.Intersect,
        )
    }
    val head = band(0f, top)
    val tail = band(bottom, size.height)
    val middle = band(top, bottom).getBounds()
    onDrawBehind {
        if (flight?.paintsFill == true) return@onDrawBehind
        drawRect(
            paint,
            androidx.compose.ui.geometry.Offset(middle.left, middle.top - overlap),
            androidx.compose.ui.geometry.Size(middle.width, middle.height + 2 * overlap),
        )
        drawPath(head, paint)
        drawPath(tail, paint)
    }
}

/** Below this height a bubble is one path, as the GPU draws it cheaply; only taller ones paid for a mask each frame. */
private const val SPLIT_PX = 1600f

/**
 * Clips what is drawn to [shape] without a clipping layer. A layer clip also
 * decides touches by the shape's path, and on a bubble many screens tall that
 * test misses: every tap inside a long text ("Read more", links) fell through
 * to the row and opened the menu. Touches are judged by the plain bounds here.
 */
private fun Modifier.clipDrawing(shape: Shape): Modifier = drawWithCache {
    val path = androidx.compose.ui.graphics.Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
}
