package com.alphamessenger.ui.theme

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.alphamessenger.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One figure of a pattern: a contour in a 24×24 box placed at [x],[y] (tile units), or a [raw] contour in tile units. */
data class PatternItem(val d: String, val x: Float, val y: Float, val s: Float, val r: Float, val raw: Boolean = false, val motif: String? = null, val a: Float = 1f)

/**
 * A chat wallpaper pattern: figures repeated over a colour or gradient. It is
 * only numbers and contours, never an image, SVG or code: [parse] accepts a
 * narrow JSON with hard limits, and the app draws it with its own path code.
 */
data class PatternSpec(
    val name: String,
    val tile: Float,
    val lightBg: List<Color>,
    val lightInk: Color,
    val darkBg: List<Color>,
    val darkInk: Color,
    val degrees: Float,
    val opacity: Float,
    val scale: Float,
    val stroke: Float,
    val blur: Float,
    val items: List<PatternItem>,
    /** Figures are drawn centred on their own outline and sized by it, not by the 24-unit box (patterns laid out since this). */
    val fit: Boolean = false,
    /** How the figures take colour: flat ink, lit by a gradient, or cut out of a veil over one. */
    val fx: PatternFx = PatternFx.FLAT,
    /** The gradient for [fx]; empty = drawn from the ink. */
    val fxColors: List<Color> = emptyList(),
) {
    fun bg(dark: Boolean) = if (dark) darkBg else lightBg
    fun ink(dark: Boolean) = if (dark) darkInk else lightInk

    fun toJson(): String = JSONObject().apply {
        put("v", 1).put("name", name).put("tile", tile.toDouble())
        put("light", JSONObject().put("bg", hexes(lightBg)).put("ink", hex(lightInk)))
        put("dark", JSONObject().put("bg", hexes(darkBg)).put("ink", hex(darkInk)))
        put("deg", degrees.toDouble()).put("opacity", opacity.toDouble()).put("scale", scale.toDouble())
        put("stroke", stroke.toDouble()).put("blur", blur.toDouble())
        if (fit) put("fit", true)
        if (fx != PatternFx.FLAT) put("fx", fx.key)
        if (fxColors.isNotEmpty()) put("fxc", hexes(fxColors))
        put("items", JSONArray().apply {
            items.forEach { i ->
                put(JSONObject().apply {
                    if (i.motif != null && !i.raw) put("m", i.motif) else put("d", i.d)
                    // Rounded: a full tile of figures at float precision runs into MAX_JSON.
                    put("x", round(i.x, 10f)).put("y", round(i.y, 10f)).put("s", round(i.s, 1000f)).put("r", round(i.r, 1f))
                    if (i.raw) put("raw", true)
                    if (i.a < 1f) put("a", round(i.a, 100f))
                })
            }
        })
    }.toString()

    /** The persisted wallpaper id: the whole spec, so it needs no storage of its own. */
    fun id(): String = PATTERN_PREFIX + Base64.encodeToString(toJson().toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    companion object {
        const val MAX_ITEMS = 96
        const val MAX_PATH = 600
        const val MAX_RAW_PATH = 4000
        const val MAX_JSON = 12_000
        private val PATH_CHARS = Regex("^[MmLlHhVvCcSsQqTtAaZz0-9eE.,\\s+-]+$")
        private val HEX = Regex("^#?[0-9a-fA-F]{6}$")

        private fun round(v: Float, k: Float): Double = Math.round(v * k) / k.toDouble()
        private fun hex(c: Color) ="#%06X".format(c.toArgb() and 0xFFFFFF)
        private fun hexes(l: List<Color>) = JSONArray().apply { l.forEach { put(hex(it)) } }

        /** A contour is accepted only if it is plain geometry and actually parses. */
        fun pathOk(d: String, max: Int = MAX_PATH): Boolean =
            d.length in 1..max && PATH_CHARS.matches(d) && runCatching { PathParser().parsePathString(d) }.isSuccess

        /** Anything off (size, keys, colours, contours) refuses the whole pattern. */
        fun parse(json: String): PatternSpec? = runCatching {
            if (json.length > MAX_JSON) return null
            val o = JSONObject(json)
            fun num(k: String, lo: Float, hi: Float, def: Float): Float {
                val v = o.optDouble(k, def.toDouble()).toFloat()
                return if (v.isNaN()) def else v.coerceIn(lo, hi)
            }
            fun colour(v: String?): Color? = v?.trim()?.takeIf { HEX.matches(it) }?.removePrefix("#")?.toLong(16)?.let { Color(0xFF000000 or it) }
            fun side(k: String): Pair<List<Color>, Color>? {
                val s = o.optJSONObject(k) ?: return null
                val bgRaw = s.opt("bg")
                val bg = when (bgRaw) {
                    is JSONArray -> (0 until bgRaw.length()).mapNotNull { colour(bgRaw.optString(it)) }
                    else -> listOfNotNull(colour(s.optString("bg")))
                }
                if (bg.isEmpty() || bg.size > 4) return null
                return bg to (colour(s.optString("ink")) ?: return null)
            }
            val light = side("light") ?: return null
            val dark = side("dark") ?: light
            val arr = o.optJSONArray("items") ?: return null
            if (arr.length() > MAX_ITEMS) return null
            val tile = num("tile", 80f, 400f, 200f)
            val items = (0 until arr.length()).map { i ->
                val it = arr.getJSONObject(i)
                val raw = it.optBoolean("raw", false)
                val motif = it.optString("m").takeIf { m -> m.isNotBlank() }
                val d = if (motif != null && !raw) motifPath(motif) ?: return null else it.optString("d")
                if (!pathOk(d, if (raw) MAX_RAW_PATH else MAX_PATH)) return null
                PatternItem(
                    d,
                    it.optDouble("x", 0.0).toFloat().coerceIn(-tile, tile * 2),
                    it.optDouble("y", 0.0).toFloat().coerceIn(-tile, tile * 2),
                    it.optDouble("s", 1.0).toFloat().coerceIn(0.2f, 4f),
                    it.optDouble("r", 0.0).toFloat().coerceIn(-360f, 360f),
                    raw, motif.takeIf { !raw }, it.optDouble("a", 1.0).toFloat().coerceIn(0.05f, 1f),
                )
            }
            PatternSpec(
                o.optString("name").take(32), tile, light.first, light.second, dark.first, dark.second,
                num("deg", MESH, 360f, 180f), num("opacity", 0.03f, 0.7f, 0.18f), num("scale", 0.5f, 2f, 1f),
                num("stroke", 0.6f, 5f, 1.8f), num("blur", 0f, 16f, 0f), items, o.optBoolean("fit", false),
                PatternFx.of(o.optString("fx")),
                o.optJSONArray("fxc")?.let { a -> (0 until minOf(a.length(), 4)).mapNotNull { colour(a.optString(it)) } }.orEmpty(),
            )
        }.getOrNull()

        fun fromId(id: String): PatternSpec? = runCatching {
            if (!id.startsWith(PATTERN_PREFIX)) return null
            val b = id.removePrefix(PATTERN_PREFIX)
            if (b.length > MAX_JSON * 2) return null
            parse(String(Base64.decode(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
        }.getOrNull()
    }
}

const val PATTERN_PREFIX = "pattern:"

enum class PatternFx(val key: String) {
    FLAT("flat"), GLOW("glow"), CUT("cut");

    companion object {
        /** Unknown values (a newer app's) fall back to flat ink. */
        fun of(s: String?) = entries.firstOrNull { it.key == s?.lowercase() } ?: FLAT
    }
}

/** [PatternSpec.degrees] for a mesh: soft patches of the colours in the corners (older apps draw it as a plain gradient). */
const val MESH = -1f

/** A pattern's ground: flat, a gradient at its angle, or the mesh of up to four colours. */
fun Modifier.patternBackground(colors: List<Color>, degrees: Float): Modifier =
    if (degrees >= 0f || colors.size < 2) customWallpaperBackground(colors, degrees.coerceAtLeast(0f)) else drawBehind {
        drawRect(colors[0])
        val r = maxOf(size.width, size.height) * 0.85f
        val spots = listOf(androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, size.height * 0.15f),
            androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height))
        spots.forEachIndexed { i, at ->
            val c = colors[i % colors.size]
            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = at, radius = r))
        }
    }

/** The figures the app ships, in a 24×24 box; a pattern names them or brings its own contour. */
val MOTIFS: Map<String, String> = mapOf(
    "alpha" to "M18 7c-1.2 5.5-3.4 10-7.4 10C7.6 17 5.5 14.6 5.5 11.6S7.6 6 10.6 6c4 0 5.6 6 7.9 11",
    "bubble" to "M5 5h14a3 3 0 0 1 3 3v7a3 3 0 0 1-3 3h-8l-5 4v-4H5a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z",
    "lines" to "M7 10h10M7 13.5h6",
    "lock" to "M6 11h12v10H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3M12 15v2.5",
    "key" to "M3 10a4 4 0 1 0 8 0a4 4 0 1 0-8 0zM11 10h10M18 10v3.5M21 10v4",
    "shield" to "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z",
    "star" to "M12 3l2 7 7 2-7 2-2 7-2-7-7-2 7-2z",
    "plus" to "M12 7v10M7 12h10",
    "dot" to "M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0z",
    "ring" to "M8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0z",
    "heart" to "M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10z",
    "signal" to "M12 20v-7M8.5 9.5a5 5 0 0 1 7 0M5.5 6.5a9.2 9.2 0 0 1 13 0",
    "moon" to "M19 14.5A7.5 7.5 0 1 1 9.5 5a6 6 0 0 0 9.5 9.5z",
    "wave" to "M2 12c2.5-3.5 4.5-3.5 7 0s4.5 3.5 7 0 4.5-3.5 6-1.5",
    "smile" to "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0zM9 14.5c1.6 1.6 4.4 1.6 6 0M9.5 10h0M14.5 10h0",
    "leaf" to "M5 19C5 10 10 5 19 5c0 9-5 14-14 14zM5 19l7-7",
    // Glyphs for the falling-code pattern.
    "g0" to "M10 5h4a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
    "g1" to "M10 7l3-2v14M10 19h6",
    "g2" to "M8 8h8M6 16h12",
    "g3" to "M9 6v8M15 5v9c0 3-2 5-5 6",
    "g4" to "M7 7l1.5 3M11 6l1.5 3M18 6c-1 7-5 11-11 13",
    "g5" to "M10 6c-1 5-3 9-5 12M14 6c1 5 3 9 5 12",
    "g6" to "M7 7h10l-3 4M9 11h7c-1 4-4 7-8 8",
    "g7" to "M12 5v14M7 9h10M8 15l4-3 4 3",
)


/** A figure by name: one of [MOTIFS], a drawn one, or an icon of the library. */
fun motifPath(name: String): String? = MOTIFS[name] ?: DrawnMotifs.path(name) ?: PatternIcons.path(name)

/**
 * The library of pattern figures shipped in assets (`pattern_icons.json`, open
 * icons in the same 24×24 line style): name → contour and search words.
 * Read once, on first use.
 */
object PatternIcons {
    @Volatile private var app: Context? = null
    private val all: Map<String, Pair<String, String>> by lazy {
        val ctx = app ?: return@lazy emptyMap()
        runCatching {
            val o = JSONObject(ctx.assets.open("pattern_icons.json").bufferedReader().use { it.readText() })
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { it.getString(0) to it.optString(1) } }
        }.getOrDefault(emptyMap())
    }

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun path(name: String): String? = all[name]?.first

    /** Figures whose name or words match [query] (English words), the closest first; Alpha's drawn ones lead on a real match. */
    fun search(query: String, limit: Int = 60): List<String> {
        val words = query.lowercase().split(Regex("[^a-z0-9_-]+")).filter { it.length >= 2 }
        if (words.isEmpty()) return emptyList()
        return (DrawnMotifs.all.entries + all.entries).mapNotNull { (name, v) ->
            val tags = v.second.split(',')
            val drawn = name.startsWith("d_")
            val bare = name.removePrefix("d_")
            val parts = bare.split('-')
            var score = 0
            for (w in words) score += when {
                name == w || bare == w -> 5
                w in parts -> 3
                tags.any { it == w } -> 2
                tags.any { it.contains(w) } || bare.contains(w) -> 1
                else -> 0
            }
            if (drawn && score >= 2) score += 4
            if (score > 0) name to score else null
        }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length }).take(limit).map { it.first }
    }
}

/**
 * A figure's real outline in its 24-unit box. Library icons sit off-centre and
 * differ in extent, so a fitted pattern centres and sizes each by its outline.
 */
object MotifBounds {
    /** The longer side of every fitted figure, in box units. */
    const val FIT = 20f
    private val cache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.RectF>()

    fun of(d: String): android.graphics.RectF = cache.getOrPut(d) {
        val r = android.graphics.RectF()
        runCatching {
            // Points on the drawn line itself: the control points of curves reach well past it.
            val pts = PathParser().parsePathString(d).toPath().asAndroidPath().approximate(0.25f)
            var i = 0
            var first = true
            while (i + 2 < pts.size) {
                val x = pts[i + 1]; val y = pts[i + 2]
                if (first) { r.set(x, y, x, y); first = false } else r.union(x, y)
                i += 3
            }
        }
        if (r.width() < 0.5f && r.height() < 0.5f) android.graphics.RectF(0f, 0f, 24f, 24f) else r
    }

    /**
     * The factor that brings the outline's longer side towards [FIT]: part of the way only, so a small figure
     * stays a little smaller; tiny accents (dots, sparks) keep their own size.
     */
    fun norm(b: android.graphics.RectF): Float {
        val side = maxOf(b.width(), b.height())
        if (side < 8f) return 1f
        return Math.pow((FIT / side).toDouble(), 0.6).toFloat().coerceIn(0.8f, 1.8f)
    }
}

/**
 * Lays figures out over a tile the way a drawn wallpaper looks. Scatter: each
 * figure goes to the spot farthest from the ones already there (best of many
 * tries, measured across the tile edges so the repeat has no seams or clumps),
 * the larger first, each by its real outline. Grid: a staggered lattice with a
 * little play. Figures are dealt in turn so each appears about as often.
 */
object PatternLayout {
    enum class Density(val fill: Float) { SPARSE(0.15f), NORMAL(0.23f), DENSE(0.32f) }
    enum class Size(val range: ClosedFloatingPointRange<Float>) { SMALL(0.7f..0.9f), MEDIUM(0.9f..1.15f), LARGE(1.15f..1.45f) }
    enum class Arrange { SCATTER, GRID }

    /** How far a fitted figure reaches from its centre at scale [sc]: between its half-side and half-diagonal. */
    fun reachOf(d: String, sc: Float): Float {
        val b = MotifBounds.of(d)
        val n = MotifBounds.norm(b)
        val w = b.width() * n
        val h = b.height() * n
        return 1.15f * sc * (0.25f * hypot(w, h) + 0.25f * maxOf(w, h))
    }

    private fun gapOf(fill: Float) = ((0.38f - fill) * 50f).coerceIn(2f, 18f)

    private fun typicalOf(size: ClosedFloatingPointRange<Float>) =
        1.15f * (size.start + size.endInclusive) / 2f * (0.25f * hypot(MotifBounds.FIT, MotifBounds.FIT * 0.8f) + 0.25f * MotifBounds.FIT)

    /**
     * The tile that holds about [FIGURES] figures at [fill]: density moves figures closer by shrinking the
     * repeat, since a pattern's figure count is capped and a fixed tile could only spread them apart.
     */
    fun tileFor(size: ClosedFloatingPointRange<Float>, fill: Float): Float {
        val cell = typicalOf(size) + gapOf(fill) / 2f
        return kotlin.math.sqrt(FIGURES * Math.PI.toFloat() * cell * cell / 0.78f).coerceIn(140f, 400f)
    }

    private const val FIGURES = 80

    fun scatter(
        icons: List<String>, tile: Float, fill: Float, size: ClosedFloatingPointRange<Float>, rotate: Float, seed: Long,
        arrange: Arrange = Arrange.SCATTER,
        /** Each figure's ink strength varies down to this, for a little depth; 1 = all alike. */
        depth: Float = 1f,
    ): List<PatternItem> {
        val usable = icons.filter { motifPath(it) != null }.distinct()
        if (usable.isEmpty()) return emptyList()
        var s = seed and 0xFFFFFFFFL
        fun r(): Float { s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL; return s / 4294967296f }
        val bag = ArrayList<String>()
        fun next(): String {
            if (bag.isEmpty()) {
                bag += usable
                for (i in bag.size - 1 downTo 1) { val j = (r() * (i + 1)).toInt(); val t = bag[i]; bag[i] = bag[j]; bag[j] = t }
            }
            return bag.removeAt(bag.size - 1)
        }
        fun turn() = ((r() * 2f - 1f) * rotate).roundToInt().toFloat()
        fun ink() = if (depth >= 1f) 1f else depth + r() * (1f - depth)
        val typical = typicalOf(size)
        if (arrange == Arrange.GRID) {
            val count = (fill * tile * tile / (Math.PI.toFloat() * typical * typical)).roundToInt().coerceIn(6, PatternSpec.MAX_ITEMS - 2)
            return grid(count, tile, size, ::next, ::r, ::turn, ::ink)
        }
        // Density is the free space kept between neighbours; widened only when a fixed tile would need more figures than a pattern holds.
        var gap = gapOf(fill)
        while (tile * tile * 0.78f / (Math.PI.toFloat() * (typical + gap / 2f) * (typical + gap / 2f)) > PatternSpec.MAX_ITEMS - 6) gap += 2f
        return spread(tile, size, gap, usable, ::next, ::r, ::turn, ::ink)
    }

    /**
     * Fill to the brim: each figure goes into the largest empty spot left (on a fine
     * grid of candidate points, distances across the tile edges, so the repeat has no
     * seams), sized to that spot within the size range, until no spot is big enough
     * for the smallest figure. Nothing is thrown away, so no holes are left behind.
     */
    private fun spread(
        tile: Float, size: ClosedFloatingPointRange<Float>, gap: Float, usable: List<String>,
        next: () -> String, r: () -> Float, turn: () -> Float, ink: () -> Float,
    ): List<PatternItem> {
        val n = 60
        val step = tile / n
        val unit = HashMap<String, Float>()
        fun reach1(d: String) = unit.getOrPut(d) { reachOf(d, 1f) }
        val smallest = usable.mapNotNull { motifPath(it) }.minOf { reach1(it) } * size.start
        // A little noise on the start keeps equal holes from filling in grid order.
        val clear = FloatArray(n * n) { 1e6f + r() }
        val out = ArrayList<PatternItem>()
        fun torus(ax: Float, ay: Float, bx: Float, by: Float): Float {
            var dx = kotlin.math.abs(ax - bx); var dy = kotlin.math.abs(ay - by)
            dx = minOf(dx, tile - dx); dy = minOf(dy, tile - dy)
            return hypot(dx, dy)
        }
        val placed = ArrayList<FloatArray>() // x, y, reach
        fun exact(x: Float, y: Float): Float {
            var b = Float.MAX_VALUE
            for (p in placed) { val c = torus(x, y, p[0], p[1]) - p[2]; if (c < b) b = c }
            return b
        }
        while (out.size < PatternSpec.MAX_ITEMS - 2) {
            var best = 0
            for (i in 1 until clear.size) if (clear[i] > clear[best]) best = i
            if (clear[best] - gap < smallest) break
            // Off the candidate grid: the best of a few nearby points, so figures never line up in rows.
            val x0 = (best % n + 0.5f) * step
            val y0 = (best / n + 0.5f) * step
            var x = x0; var y = y0; var bc = exact(x0, y0)
            repeat(16) {
                val px = (x0 + (r() * 2f - 1f) * step * 1.2f).mod(tile)
                val py = (y0 + (r() * 2f - 1f) * step * 1.2f).mod(tile)
                val c = exact(px, py)
                if (c > bc) { bc = c; x = px; y = py }
            }
            val room = bc - gap
            if (room < smallest) { clear[best] = -1f; continue }
            // The next figure in turn, or a later one that fits this spot.
            var m = next()
            var d = motifPath(m)!!
            var tries = 0
            while (reach1(d) * size.start > room && tries < usable.size) { m = next(); d = motifPath(m)!!; tries++ }
            if (reach1(d) * size.start > room) { clear[best] = -1f; continue }
            // As large as the spot allows, near the top of the range: holes are filled, not dotted.
            val sc = minOf(size.endInclusive * (0.88f + r() * 0.12f), room / reach1(d))
            val reach = reach1(d) * sc
            placed += floatArrayOf(x, y, reach)
            out += PatternItem(d, x, y, sc, turn(), motif = m, a = ink())
            for (i in clear.indices) {
                val c = torus((i % n + 0.5f) * step, (i / n + 0.5f) * step, x, y) - reach
                if (c < clear[i]) clear[i] = c
            }
        }
        return out
    }

    private fun grid(
        count: Int, tile: Float, size: ClosedFloatingPointRange<Float>,
        next: () -> String, r: () -> Float, turn: () -> Float, ink: () -> Float,
    ): List<PatternItem> {
        // An even number of rows, so the half-cell stagger of odd rows wraps seamlessly.
        val cols = kotlin.math.sqrt(count.toFloat()).roundToInt().coerceIn(3, 9)
        val rows = (cols + cols % 2).coerceAtLeast(4)
        val cw = tile / cols
        val ch = tile / rows
        val mid = (size.start + size.endInclusive) / 2f
        val out = ArrayList<PatternItem>()
        for (row in 0 until rows) for (col in 0 until cols) {
            val m = next()
            val d = motifPath(m) ?: continue
            var sc = mid * (0.94f + r() * 0.12f)
            // Never wider than its cell allows.
            val room = 0.42f * minOf(cw, ch)
            val reach = reachOf(d, sc)
            if (reach > room) sc *= room / reach
            val x = ((col + 0.5f + (row % 2) * 0.5f) * cw + (r() - 0.5f) * cw * 0.12f).mod(tile)
            val y = ((row + 0.5f) * ch + (r() - 0.5f) * ch * 0.12f).mod(tile)
            out += PatternItem(d, x, y, sc, turn(), motif = m, a = ink())
        }
        return out.take(PatternSpec.MAX_ITEMS)
    }
}

/** The density [relaid] would need to give this spacing (for a density control's start). */
fun PatternSpec.fillEstimate(): Float {
    val figures = items.filter { !it.raw }
    if (figures.isEmpty()) return 0.23f
    val cell = kotlin.math.sqrt(tile * tile * 0.78f / (figures.size * Math.PI.toFloat()))
    val reach = figures.map { PatternLayout.reachOf(it.d, it.s) }.average().toFloat()
    return 0.38f - 2f * (cell - reach) / 50f
}

/**
 * The same figures laid out again at [fill], keeping their size range, tilt and
 * depth: density changes how many figures fill the tile, not how large it is.
 * Connector lines of the old layout no longer fit and are left out.
 */
fun PatternSpec.relaid(fill: Float, seed: Long): PatternSpec {
    val figures = items.filter { !it.raw && it.motif != null }
    val names = figures.mapNotNull { it.motif }.distinct()
    if (names.isEmpty()) return this
    val lo = figures.minOf { it.s }
    val hi = maxOf(figures.maxOf { it.s }, lo + 0.05f)
    val tilt = figures.maxOf { kotlin.math.abs(it.r) }
    val depth = figures.minOf { it.a }
    val t = PatternLayout.tileFor(lo..hi, fill)
    return copy(tile = t, items = PatternLayout.scatter(names, t, fill, lo..hi, tilt, seed, depth = depth), fit = true)
}

/** A brand pattern: which figures, how they lie, and its colour pairs (light bg, ink, dark bg, ink). */
class PatternRecipe(
    val key: String, @StringRes val title: Int, val tile: Float, val set: List<String>,
    val size: ClosedFloatingPointRange<Float>, val palettes: List<List<Long>>,
    val fill: Float = PatternLayout.Density.NORMAL.fill, val rotate: Float = 30f, val mesh: Boolean = false,
    /** Columns of glyphs ([columns] of them), each a streak whose head is bright and whose tail fades. */
    val rain: Boolean = false, val columns: Int = 8, val opacity: Float = 0.18f,
) {
    /** Small and a little brighter, for a picker tile. */
    val thumb: PatternSpec by lazy { spec(0).let { it.copy(scale = 0.42f, opacity = (it.opacity * 1.8f).coerceAtMost(0.6f)) } }

    /** The same seed always gives the same pattern. */
    fun spec(palette: Int = 0, seed: Long = defaultSeed): PatternSpec {
        val p = palettes[palette.coerceIn(0, palettes.size - 1)]
        fun made(items: List<PatternItem>, stroke: Float, fit: Boolean) = PatternSpec(key, tile, listOf(Color(p[0])), Color(p[1]), listOf(Color(p[2])), Color(p[3]),
            180f, opacity, 1f, stroke, 0f, items.take(PatternSpec.MAX_ITEMS), fit)
        if (rain) {
            var s = seed and 0xFFFFFFFFL
            fun r(): Float { s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL; return s / 4294967296f }
            val items = ArrayList<PatternItem>()
            val cell = tile / columns
            for (col in 0 until columns) {
                val len = 3 + (r() * 6).toInt()
                val head = (r() * columns).toInt()
                for (k in 0 until len) {
                    val row = ((head - k) % columns + columns) % columns
                    val m = set[(r() * set.size).toInt().coerceAtMost(set.size - 1)]
                    val sc = size.start + r() * (size.endInclusive - size.start)
                    // Brightest at the head, fading up the tail; wrapped rows keep the streak seamless.
                    val d = motifPath(m) ?: continue
                    items += PatternItem(d, (col + 0.5f) * cell, (row + 0.5f) * cell, sc, 0f, motif = m,
                        a = if (k == 0) 1f else (0.85f - k * (0.75f / len)).coerceAtLeast(0.12f))
                }
            }
            // Glyph columns keep their box geometry: the streak reads by its rhythm, not by each glyph's size.
            return made(items, 1.6f, fit = false)
        }
        val items = ArrayList(PatternLayout.scatter(set, tile, fill, size, rotate, seed))
        if (mesh) meshOf(items.filter { it.motif == "ring" || it.motif == "dot" })?.let { items.add(0, it) }
        return made(items, 1.7f, fit = true)
    }

    private val defaultSeed: Long get() = 7L + PATTERN_RECIPES.indexOf(this) * 31L

    /** Relay lines between near nodes (across tile edges too), stopping short of them. */
    private fun meshOf(nodes: List<PatternItem>): PatternItem? {
        val d = StringBuilder()
        nodes.forEachIndexed { i, a ->
            nodes.drop(i + 1).forEach { b ->
                for (ox in -1..1) for (oy in -1..1) {
                    val bx = b.x + ox * tile
                    val by = b.y + oy * tile
                    val dist = hypot(bx - a.x, by - a.y)
                    if (dist < tile * 0.32f && dist > 30f) {
                        val k = 14f / dist
                        d.append("M%.1f %.1fL%.1f %.1f".format(java.util.Locale.ROOT,
                            a.x + (bx - a.x) * k, a.y + (by - a.y) * k, bx - (bx - a.x) * k, by - (by - a.y) * k))
                    }
                }
            }
        }
        return d.takeIf { it.isNotEmpty() && it.length <= PatternSpec.MAX_RAW_PATH }?.let { PatternItem(it.toString(), 0f, 0f, 1f, 0f, raw = true) }
    }
}

private fun pal(vararg p: Long): List<List<Long>> = p.toList().chunked(4)

val PATTERN_RECIPES: List<PatternRecipe> = listOf(
    PatternRecipe("drawn", R.string.pattern_drawn, 300f, listOf("d_ghost", "d_ghostwave", "d_onion", "d_bubbleheart", "d_locksmile", "d_keyheart", "d_wingmail", "d_tower", "d_planet", "d_rocket", "d_cat", "d_coffee", "d_headphones", "d_camera", "d_crown", "d_bolt", "d_rain", "d_moonstars", "d_plant", "d_cactus", "d_icecream", "d_pizza", "d_donut", "d_notes", "d_gamepad", "d_cool", "d_sparkle2", "d_shieldok", "d_heartshine", "d_starface", "d_cloud", "d_paperplane", "d_balloon", "d_wink", "d_bulb", "d_cupcake", "d_ufo", "d_spark"), 0.95f..1.35f,
        pal(0xFFECE7FB, 0xFF6D4FD6, 0xFF121019, 0xFFA78BFA, 0xFFE8F1EC, 0xFF2F7A5A, 0xFF0E1612, 0xFF8FD6B4, 0xFFF6ECE4, 0xFFA35A2C, 0xFF1B130E, 0xFFEAB08A),
        fill = 0.3f),
    PatternRecipe("matrix", R.string.pattern_matrix, 192f, listOf("g0", "g1", "g2", "g3", "g4", "g5", "g6", "g7", "alpha"), 0.62f..0.78f,
        pal(0xFFE7F5EA, 0xFF138A36, 0xFF030A05, 0xFF3DFF7A, 0xFFE6F3F7, 0xFF0E7490, 0xFF02090C, 0xFF5EEBFF, 0xFFF1EAFB, 0xFF7C3AED, 0xFF07030D, 0xFFC084FC),
        rain = true, opacity = 0.42f),
    PatternRecipe("alpha", R.string.pattern_alpha, 240f, listOf("alpha", "alpha", "sparkles", "star", "message-circle", "lock", "shield", "key-round", "send", "smile"), 0.8f..1.4f,
        pal(0xFFECE7FB, 0xFF6D4FD6, 0xFF121019, 0xFFA78BFA, 0xFFFBE9F4, 0xFFC0267A, 0xFF1A0F1A, 0xFFF0ABFC, 0xFFE9F1FB, 0xFF3B5BD6, 0xFF0E1420, 0xFF93B4FF)),
    PatternRecipe("net", R.string.pattern_net, 260f, listOf("ring", "ring", "ring", "dot", "signal", "radio-tower", "satellite-dish", "wifi", "globe"), 0.75f..1.2f,
        pal(0xFFE6F2F1, 0xFF2F8A84, 0xFF0F1B1D, 0xFF6FD3C6, 0xFFEEF0FB, 0xFF5560D0, 0xFF10121E, 0xFF9AA5FF, 0xFFF3EFE6, 0xFF9A6B23, 0xFF1B160E, 0xFFE2B56A),
        fill = 0.2f, mesh = true),
    PatternRecipe("doodle", R.string.pattern_doodle, 300f, listOf("d_wink", "d_heartshine", "d_leafvein", "d_chats", "d_starface", "d_note", "d_coffee", "d_camera", "d_cat", "d_sun", "d_cloud", "d_gift", "d_paperplane", "d_rocket", "d_daisy", "d_ghost", "d_headphones", "d_umbrella", "d_anchor", "d_paw", "d_controller", "d_bulb", "d_specs", "d_crown", "d_moonstars", "d_spark"), 0.75f..1.15f,
        pal(0xFFEEE9DC, 0xFF568D8C, 0xFF172A31, 0xFF75AAA5, 0xFFF4EAD9, 0xFFB0663A, 0xFF21160F, 0xFFE0A37A, 0xFFE9ECF1, 0xFF5A6270, 0xFF14171C, 0xFFA9B1BF),
        fill = 0.32f),
    PatternRecipe("space", R.string.pattern_space, 300f, listOf("d_rocket", "d_planet", "d_moonstars", "d_ufo", "d_astronaut", "d_comet", "d_starface", "d_telescope", "d_constellation", "d_alien", "d_spark", "d_spark", "dot", "plus"), 0.6f..1.3f,
        pal(0xFFE8EBF7, 0xFF3F4AA8, 0xFF0B0D1C, 0xFFC7CDFA, 0xFFF3EAFA, 0xFF8B3FB8, 0xFF120A1A, 0xFFE3B5FF, 0xFFE6F0F5, 0xFF22708F, 0xFF08141A, 0xFF9FE0F7),
        fill = 0.28f, rotate = 40f),
    PatternRecipe("cafe", R.string.pattern_cafe, 300f, listOf("d_coffee", "d_mug", "d_teapot", "d_croissant", "d_cupcake", "d_cookie", "d_donut", "d_icecream", "d_milkshake", "d_popsicle", "d_cherries", "d_lemon", "d_strawberry", "d_bread", "d_cake", "d_pizzaslice", "d_burger", "d_avocado"), 0.75f..1.15f,
        pal(0xFFF4ECE1, 0xFF8A5A34, 0xFF1C1611, 0xFFD9A774, 0xFFFCEFF1, 0xFFB4446A, 0xFF1E1015, 0xFFF0A3BC, 0xFFEFF5EA, 0xFF4F7F3A, 0xFF121A0E, 0xFFA9D68F),
        fill = 0.32f),
    PatternRecipe("nature", R.string.pattern_nature, 300f, listOf("d_leafvein", "d_tree", "d_pine", "d_daisy", "d_tulip", "d_sunflower", "d_mushroom", "d_mountain", "d_sun", "d_cloud", "d_butterfly", "d_bee", "d_ladybug", "d_snail", "d_bird", "d_clover", "d_drop", "d_rainbow", "d_plant", "d_cactus"), 0.7f..1.2f,
        pal(0xFFEAF3E6, 0xFF3F7D3A, 0xFF0F1A0F, 0xFF8FD18A, 0xFFE8F1F5, 0xFF2C6E8A, 0xFF0B151A, 0xFF8CCBE6, 0xFFF6F0E2, 0xFF8A6A1F, 0xFF1A160B, 0xFFE0C36A),
        fill = 0.3f),
    PatternRecipe("pets", R.string.pattern_pets, 280f, listOf("d_cat", "d_dog", "d_paw", "d_paw", "d_fish", "d_bunny", "d_bird", "d_turtle", "d_chick", "d_heartshine", "d_bear", "d_pig"), 0.75f..1.25f,
        pal(0xFFF6EEE6, 0xFFA0603A, 0xFF1E140F, 0xFFE8AE85, 0xFFF0ECF8, 0xFF6A4FB5, 0xFF130F1D, 0xFFB9A4F2, 0xFFEAF2EE, 0xFF3D7A63, 0xFF0F1915, 0xFF8ED4B8),
        fill = 0.3f),
    PatternRecipe("music", R.string.pattern_music, 280f, listOf("d_notes", "d_note", "d_headphones", "d_guitar", "d_mic", "d_drum", "d_vinyl", "d_radio", "d_cassette", "d_spark"), 0.75f..1.25f,
        pal(0xFFF1ECFA, 0xFF6B3FC0, 0xFF120D1C, 0xFFC4A8FF, 0xFFFBEDEA, 0xFFC0452D, 0xFF1E100D, 0xFFF4A28F, 0xFFE8F2F4, 0xFF20707E, 0xFF0A1517, 0xFF84D6E4),
        fill = 0.28f),
    PatternRecipe("travel", R.string.pattern_travel, 300f, listOf("d_airplane", "d_paperplane", "d_suitcase", "d_compass", "d_map", "d_pin", "d_car", "d_bike", "d_sailboat", "d_anchor", "d_tent", "d_hotballoon", "d_globe", "d_ticket", "d_camera", "d_palm", "d_mountain"), 0.75f..1.2f,
        pal(0xFFE6F0F7, 0xFF2D6A9A, 0xFF0B141B, 0xFF8EC2EA, 0xFFF7EFE3, 0xFFA3662A, 0xFF1C150D, 0xFFEAB878, 0xFFEAF4EC, 0xFF3A7D52, 0xFF0E1911, 0xFF92D7A8),
        fill = 0.3f),
    PatternRecipe("party", R.string.pattern_party, 280f, listOf("d_gift", "d_balloon", "d_popper", "d_cake", "d_cupcake", "d_partyhat", "d_heartshine", "d_crown", "d_trophy", "d_starface", "d_spark", "d_candy", "d_lollipop", "d_cocktail"), 0.75f..1.25f,
        pal(0xFFFBEEF4, 0xFFC0267A, 0xFF1C0F16, 0xFFF39AC7, 0xFFFFF4E0, 0xFFB7791F, 0xFF1D160A, 0xFFF2C66B, 0xFFEEF0FC, 0xFF4F5BD5, 0xFF0F1120, 0xFFA5ADFF),
        fill = 0.3f, rotate = 35f),
    PatternRecipe("tech", R.string.pattern_tech, 300f, listOf("d_phone", "d_laptop", "d_robot", "d_bulb", "d_wifi", "d_code", "d_watch", "d_controller", "d_tower", "d_headphones", "d_rocket", "d_spark"), 0.75f..1.2f,
        pal(0xFFE9EEF4, 0xFF3E5C7E, 0xFF0C1118, 0xFF93B6DD, 0xFFE7F5EA, 0xFF178A45, 0xFF06120A, 0xFF5EE59A, 0xFFF0EAFB, 0xFF7240D0, 0xFF0F0A19, 0xFFC1A3FF),
        fill = 0.28f, rotate = 20f),
    PatternRecipe("winter", R.string.pattern_winter, 300f, listOf("d_snowflake", "d_snowflake", "d_snowman", "d_pine", "d_gift", "d_candle", "d_bell", "d_mug", "d_cookie", "d_penguin", "d_spark", "d_starface"), 0.7f..1.25f,
        pal(0xFFE8F1F8, 0xFF2F6E9E, 0xFF0A1219, 0xFF9CCBF0, 0xFFF7ECEC, 0xFFB03A3A, 0xFF1C0E0E, 0xFFF0A0A0, 0xFFEAF4EE, 0xFF2E7550, 0xFF0C1710, 0xFF8FD6AE),
        fill = 0.3f),
    PatternRecipe("keys", R.string.pattern_keys, 260f, listOf("lock", "key", "shield", "key-round", "fingerprint", "eye", "dot", "plus"), 0.8f..1.3f,
        pal(0xFFEEF0F3, 0xFF4A5568, 0xFF111318, 0xFFA0AEC0, 0xFFEFE9FB, 0xFF7C3AED, 0xFF130F1D, 0xFFC4B5FD, 0xFFFBF1E6, 0xFFB45309, 0xFF1C140C, 0xFFFBBF6A)),
)

/**
 * One tile of [spec] drawn into a bitmap, with every figure also drawn at its
 * eight wrapped copies, so figures crossing an edge continue across it and the
 * repeat has no seams. Strokes keep their width whatever a figure's size.
 */
fun renderPatternTile(spec: PatternSpec, ink: Color, density: Float): ImageBitmap {
    val t = (spec.tile * spec.scale * density).coerceIn(32f, 1024f)
    val px = t.roundToInt()
    val k = px / spec.tile
    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
        color = ink.toArgb()
    }
    val paths = HashMap<String, android.graphics.Path>()
    for (it in spec.items) {
        val path = paths.getOrPut(it.d) { PathParser().parsePathString(it.d).toPath().asAndroidPath() }
        val box = if (spec.fit && !it.raw) MotifBounds.of(it.d) else null
        val unit = if (it.raw) k else k * it.s * 1.15f * (box?.let { b -> MotifBounds.norm(b) } ?: 1f)
        // A cut line must be wide enough for the colour under it to read.
        paint.strokeWidth = spec.stroke * (if (spec.fx == PatternFx.CUT) 1.6f else 1f) * density / unit
        paint.alpha = (it.a * 255).roundToInt()
        for (ox in -1..1) for (oy in -1..1) {
            c.save()
            if (it.raw) {
                c.translate(ox * px.toFloat(), oy * px.toFloat())
                c.scale(k, k)
            } else {
                c.translate((it.x + ox * spec.tile) * k, (it.y + oy * spec.tile) * k)
                c.rotate(it.r)
                c.scale(unit, unit)
                if (box != null) c.translate(-box.centerX(), -box.centerY()) else c.translate(-12f, -12f)
            }
            c.drawPath(path, paint)
            c.restore()
        }
    }
    return bmp.asImageBitmap()
}

/** Paints [spec] over its background: light or dark by the theme, the figures repeated, softened by its blur. */
@Composable
fun PatternWallpaper(spec: PatternSpec, modifier: Modifier = Modifier, dark: Boolean = AlphaTheme.colorScheme.bgPrimary.luminance() < 0.5f) {
    val density = LocalDensity.current.density
    val ink = spec.ink(dark)
    val tile by produceState<ImageBitmap?>(null, spec, ink, density) {
        value = withContext(Dispatchers.Default) { runCatching { renderPatternTile(spec, ink, density) }.getOrNull() }
    }
    Box(modifier.clipToBounds().patternBackground(spec.bg(dark), spec.degrees)) {
        val bmp = tile?.takeIf { spec.items.isNotEmpty() } ?: return@Box
        // The layer reaches past the edges by the blur, so the softened edge falls outside the screen.
        val reach = (spec.blur * 2.5f).dp
        Box(
            Modifier.fillMaxSize()
                .layout { m, c ->
                    val e = reach.roundToPx()
                    val p = m.measure(c.copy(maxWidth = c.maxWidth + 2 * e, minWidth = c.maxWidth + 2 * e,
                        maxHeight = c.maxHeight + 2 * e, minHeight = c.maxHeight + 2 * e))
                    layout(c.maxWidth, c.maxHeight) { p.place(-e, -e) }
                }
                .then(if (spec.blur > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(spec.blur.dp, BlurredEdgeTreatment.Unbounded) else Modifier)
                .then(if (spec.fx == PatternFx.FLAT) Modifier else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen })
                .drawBehind {
                    val figures = ShaderBrush(ImageShader(bmp, TileMode.Repeated, TileMode.Repeated))
                    when (spec.fx) {
                        PatternFx.FLAT -> drawRect(figures, alpha = spec.opacity)
                        PatternFx.GLOW -> {
                            drawRect(figures, alpha = (spec.opacity * 2.4f).coerceAtMost(0.9f))
                            drawRect(vivid(spec, dark, size), blendMode = BlendMode.SrcIn)
                        }
                        PatternFx.CUT -> {
                            // A veil of the ground with the figures cut out of it, the gradient showing through.
                            val bg = spec.bg(dark)
                            val veil = if (bg.size < 2) SolidColor(bg.first()) else Brush.linearGradient(bg, Offset.Zero, Offset(0f, size.height))
                            drawRect(veil, alpha = 0.9f)
                            drawRect(figures, alpha = (spec.opacity * 3.2f).coerceAtMost(1f), blendMode = BlendMode.DstOut)
                            drawRect(vivid(spec, dark, size), blendMode = BlendMode.DstOver)
                        }
                    }
                },
        )
    }
}

/** The gradient that lights or shows through the figures: the spec's own colours, else three hues around the ink. */
private fun vivid(spec: PatternSpec, dark: Boolean, size: androidx.compose.ui.geometry.Size): Brush {
    val colours = spec.fxColors.takeIf { it.size >= 2 } ?: run {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV((spec.fxColors.firstOrNull() ?: spec.ink(dark)).toArgb(), hsv)
        val sat = maxOf(hsv[1], if (dark) 0.6f else 0.75f)
        val value = if (dark) 1f else 0.78f
        listOf(-32f, 0f, 42f).map { dh -> Color(android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + dh + 360f) % 360f, sat, value))) }
    }
    return Brush.linearGradient(colours, Offset.Zero, Offset(size.width, size.height))
}

/** Patterns the user keeps (made in the editor or offered by the assistant), newest first, at most [MAX]. */
object PatternStore {
    private const val MAX = 12
    var mine by mutableStateOf<List<PatternSpec>>(emptyList())
        private set
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("chat_patterns", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        mine = prefs(ctx).getString("mine", "").orEmpty().split('\n').filter { it.isNotBlank() }.mapNotNull { PatternSpec.fromId(it) }
    }

    fun save(ctx: Context, spec: PatternSpec) {
        load(ctx)
        val id = spec.id()
        mine = (listOf(spec) + mine.filter { it.id() != id }).take(MAX)
        prefs(ctx).edit().putString("mine", mine.joinToString("\n") { it.id() }).apply()
    }

    fun delete(ctx: Context, spec: PatternSpec) {
        load(ctx)
        val id = spec.id()
        mine = mine.filter { it.id() != id }
        prefs(ctx).edit().putString("mine", mine.joinToString("\n") { it.id() }).apply()
    }
}
