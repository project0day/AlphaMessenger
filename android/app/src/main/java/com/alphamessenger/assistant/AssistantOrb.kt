package com.alphamessenger.assistant

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** When each fresh picture began to build itself, so the stored row goes on where the live one was. */
internal object OrbReveal {
    const val MS = 2600L
    private val starts = android.util.LruCache<String, Long>(16)

    /** The start of the build, or 0 when this picture is simply shown. */
    fun startOf(path: String, live: Boolean): Long {
        starts[path]?.let { return it }
        if (!live || !ValueAnimator.areAnimatorsEnabled()) return 0L
        return SystemClock.uptimeMillis().also { starts.put(path, it) }
    }
}

/**
 * The picture being drawn: a sphere of light grains with waves running over it. Once [picture] is
 * here its pieces leave the sphere and settle into place; [onBuilt] says the last one has landed.
 */
@Composable
internal fun AssistantOrb(picture: Bitmap?, revealAt: Long, modifier: Modifier, onBuilt: () -> Unit) {
    val orb = remember { Orb() }
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(revealAt) {
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        // The frame clock rather than an animator: a system animation scale must not speed it up.
        while (revealAt == 0L || now - revealAt < OrbReveal.MS) withFrameNanos { now = it / 1_000_000 }
        onBuilt()
    }
    Spacer(modifier.drawBehind {
        val build = if (picture != null && revealAt > 0L) (now - revealAt).coerceAtLeast(0L) / 1000f else -1f
        orb.draw(drawContext.canvas.nativeCanvas, size.width, size.height, now % HOUR_MS / 1000f, picture, build)
    })
}

private const val HOUR_MS = 3_600_000L

private class Orb {
    private val dir = FloatArray(GRAINS * 3)
    private val phase = FloatArray(GRAINS)
    private val leap = FloatArray(GRAINS)
    private val at = FloatArray(GRAINS * 2)
    private val bucket = IntArray(GRAINS)
    private val first = IntArray(TINTS * DEPTHS + 1)
    private val next = IntArray(TINTS * DEPTHS)
    private val sorted = FloatArray(GRAINS * 2)

    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; xfermode = add }
    private val back = Paint(Paint.DITHER_FLAG)
    private val aura = Paint(Paint.DITHER_FLAG).apply { xfermode = add }
    private var w = 0f
    private var h = 0f
    private var pieces: Pieces? = null

    init {
        for (i in 0 until GRAINS) {
            // A golden-angle spiral spreads the grains evenly.
            val y = 1f - 2f * (i + 0.5f) / GRAINS
            val r = sqrt(1f - y * y)
            val a = i * 2.399963
            dir[i * 3] = (cos(a) * r).toFloat()
            dir[i * 3 + 1] = y
            dir[i * 3 + 2] = (sin(a) * r).toFloat()
            phase[i] = noise(i)
            leap[i] = if (noise(i + 8) > 0.92f) 44f * noise(i + 9) else 0f
        }
    }

    fun draw(c: Canvas, width: Float, height: Float, t: Float, picture: Bitmap?, build: Float) {
        if (width <= 0f || height <= 0f) return
        if (width != w || height != h) resize(width, height)
        c.drawRect(0f, 0f, w, h, back)
        place(t)
        val light = if (build < 0f) 1f else 1f - ease((build - 0.3f) / 1.4f)
        if (light > 0f) {
            aura.alpha = (255 * light).roundToInt()
            c.drawRect(0f, 0f, w, h, aura)
            grains(c, light)
        }
        if (build >= 0f && picture != null) {
            val p = pieces?.takeIf { it.of(picture, w, h) } ?: Pieces(picture, w, h).also { pieces = it }
            p.draw(c, build, at)
        }
    }

    private fun resize(width: Float, height: Float) {
        w = width
        h = height
        back.shader = RadialGradient(w / 2, h / 2, hypot(w, h) / 2, 0xFF131A38.toInt(), 0xFF05060F.toInt(), Shader.TileMode.CLAMP)
        aura.shader = RadialGradient(
            w / 2, h / 2, min(w, h) * 0.46f, intArrayOf(0x4D4660FF, 0x1A4660FF, 0x004660FF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
    }

    private fun place(t: Float) {
        val unit = min(w, h) / FIELD
        val ca = cos(t * 0.24f)
        val sa = sin(t * 0.24f)
        val breath = 1f + 0.04f * sin(t * 0.9f)
        first.fill(0)
        for (i in 0 until GRAINS) {
            val x = dir[i * 3]
            val y = dir[i * 3 + 1]
            val z = dir[i * 3 + 2]
            val wave = sin(x * 3.4f + t * 0.9f) * sin(y * 3.1f - t * 0.7f) + 0.6f * sin(z * 5.2f + t * 1.1f + x * 2f)
            val fly = if (leap[i] == 0f) 0f else {
                val e = t * 0.09f + phase[i]
                sin((e - floor(e)) * PI.toFloat()) * leap[i]
            }
            val r = (72f + wave * 6.5f + fly) * breath
            val depth = (x * sa + z * ca) * r
            val near = 250f / (250f - depth)
            at[i * 2] = w / 2 + (x * ca - z * sa) * r * near * unit
            at[i * 2 + 1] = h / 2 + y * r * near * unit
            val tint = ((wave + 1.3f) / 2.6f * TINTS).toInt().coerceIn(0, TINTS - 1)
            val layer = ((depth + 84f) / 168f * DEPTHS).toInt().coerceIn(0, DEPTHS - 1)
            val b = layer * TINTS + tint
            bucket[i] = b
            first[b + 1]++
        }
        // Grains of one tint and depth go out in a single call, the far ones first.
        for (b in 1..TINTS * DEPTHS) first[b] += first[b - 1]
        first.copyInto(next, 0, 0, next.size)
        for (i in 0 until GRAINS) {
            val o = next[bucket[i]]++ * 2
            sorted[o] = at[i * 2]
            sorted[o + 1] = at[i * 2 + 1]
        }
    }

    private fun grains(c: Canvas, light: Float) {
        val unit = min(w, h) / FIELD
        for (b in 0 until TINTS * DEPTHS) {
            val n = first[b + 1] - first[b]
            if (n == 0) continue
            val tint = (b % TINTS) / (TINTS - 1f)
            val layer = (b / TINTS + 0.5f) / DEPTHS
            val near = 250f / (250f - (layer * 168f - 84f))
            val size = (0.8f + tint * 0.95f) * near * unit
            val alpha = (0.16f + 0.8f * layer) * light
            val r = mix(86f, 255f, tint).toInt()
            val g = mix(120f, 190f, tint).toInt()
            val bl = mix(255f, 224f, tint).toInt()
            if (layer > 0.5f && tint > 0.35f) {
                for (halo in HALOS) {
                    dots.strokeWidth = size * halo
                    dots.color = Color.argb((255 * alpha * 0.055f).toInt(), r, g, bl)
                    c.drawPoints(sorted, first[b] * 2, n * 2, dots)
                }
            }
            dots.strokeWidth = size
            dots.color = Color.argb((255 * alpha).toInt(), r, g, bl)
            c.drawPoints(sorted, first[b] * 2, n * 2, dots)
        }
    }

    private companion object {
        const val GRAINS = 3200
        const val TINTS = 12
        const val DEPTHS = 8
        val HALOS = floatArrayOf(3.6f, 2.7f, 1.9f)
        /** The sphere is laid out in a square this many units wide. */
        const val FIELD = 238f
    }
}

/** The finished picture cut into squares that fly from the sphere's grains to their own places. */
private class Pieces(private val picture: Bitmap, private val w: Float, private val h: Float) {
    private val cell = w / COLUMNS
    private val rows = max(1, (h / cell).roundToInt())
    private val cellH = h / rows
    private val count = COLUMNS * rows
    private val verts = FloatArray(count * 8)
    private val texs = FloatArray(count * 8)
    private val order = ShortArray(count * 6)
    private val delay = FloatArray(count)
    private val swing = FloatArray(count)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scale = max(w / picture.width, h / picture.height)
    private val left = (picture.width - w / scale) / 2
    private val top = (picture.height - h / scale) / 2

    init {
        paint.shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val reach = hypot(w, h) / 2
        for (i in 0 until count) {
            val x = (i % COLUMNS) * cell
            val y = (i / COLUMNS) * cellH
            quad(texs, i, left + x / scale, top + y / scale, left + (x + cell) / scale, top + (y + cellH) / scale)
            delay[i] = 0.45f * noise(i) + 0.5f * hypot(x - w / 2, y - h / 2) / reach
            swing[i] = (noise(i + 3) - 0.5f) * min(w, h) * 0.5f
            val v = i * 4
            val o = i * 6
            order[o] = v.toShort()
            order[o + 1] = (v + 1).toShort()
            order[o + 2] = (v + 2).toShort()
            order[o + 3] = (v + 2).toShort()
            order[o + 4] = (v + 1).toShort()
            order[o + 5] = (v + 3).toShort()
        }
    }

    fun of(b: Bitmap, width: Float, height: Float) = b === picture && width == w && height == h

    fun draw(c: Canvas, t: Float, from: FloatArray) {
        // Older systems do not draw meshes on a hardware canvas: there the picture fades in.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            paint.alpha = (255 * ease(t / 1.6f)).roundToInt()
            val shader = paint.shader
            paint.shader = null
            c.drawBitmap(picture, null, RectF(-left * scale, -top * scale, w + left * scale, h + top * scale), paint)
            paint.shader = shader
            return
        }
        val grain = min(w, h) / 238f * 0.8f
        for (i in 0 until count) {
            val k = ease((t - delay[i]) / FLIGHT)
            if (k <= 0f) { quad(verts, i, 0f, 0f, 0f, 0f); continue }
            val s = (i * 7919 % (from.size / 2)) * 2
            val tx = (i % COLUMNS + 0.5f) * cell
            val ty = (i / COLUMNS + 0.5f) * cellH
            val dx = tx - from[s]
            val dy = ty - from[s + 1]
            val far = hypot(dx, dy).coerceAtLeast(1f)
            val bend = sin(k * PI.toFloat()) * swing[i]
            val x = from[s] + dx * k - dy / far * bend
            val y = from[s + 1] + dy * k + dx / far * bend
            val grown = ease((k - 0.45f) / 0.55f)
            val hw = mix(grain, cell / 2, grown)
            val hh = mix(grain, cellH / 2, grown)
            quad(verts, i, x - hw, y - hh, x + hw, y + hh)
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, verts.size, verts, 0, texs, 0, null, 0, order, 0, order.size, paint)
    }

    private fun quad(a: FloatArray, i: Int, l: Float, t: Float, r: Float, b: Float) {
        val o = i * 8
        a[o] = l; a[o + 1] = t
        a[o + 2] = r; a[o + 3] = t
        a[o + 4] = l; a[o + 5] = b
        a[o + 6] = r; a[o + 7] = b
    }

    private companion object {
        const val COLUMNS = 64
        const val FLIGHT = 1.6f
    }
}

private fun noise(i: Int): Float {
    val x = sin(i * 127.1 + 11.7) * 43758.5453
    return (x - floor(x)).toFloat()
}

private fun mix(a: Float, b: Float, k: Float): Float = a + (b - a) * k

private fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
