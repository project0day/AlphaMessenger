package com.alphamessenger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** How a made pattern looks beyond its figures' subject; every field has a sound default. */
data class PatternOptions(
    /** Figures by name (from the library or the app's own); when fewer than four are real, the subject fills in. */
    val icons: List<String> = emptyList(),
    val density: PatternLayout.Density = PatternLayout.Density.NORMAL,
    val size: PatternLayout.Size = PatternLayout.Size.MEDIUM,
    val arrange: PatternLayout.Arrange = PatternLayout.Arrange.SCATTER,
    /** Largest turn of a figure either way, degrees. */
    val rotate: Float = 12f,
    /** How strongly the figures show, 0.05–0.6; null = the mode's own. */
    val opacity: Float? = null,
    /** Line width, 0.8–3.5. */
    val stroke: Float = 1.7f,
    /** Soft focus, 0–12. */
    val blur: Float = 0f,
    /** Ink strength varies between this and full, for depth; 1 = flat. */
    val depth: Float = 0.8f,
    /** Figure colour; null = the theme's accent. */
    val ink: Color? = null,
    val fx: PatternFx = PatternFx.FLAT,
    /** Gradient colours for [fx]; empty = derived from the ink. */
    val fxColors: List<Color> = emptyList(),
    /** False: the background alone (its colour, gradient or mesh), no figures. */
    val figures: Boolean = true,
)

/**
 * A chat pattern made for a theme from a few words: the figures come from the
 * library by [subject] (or by name), the colours from the theme, the layout from
 * [PatternLayout] with a fresh seed, so two themes never share one picture.
 * Whatever an assistant sends, the result is valid.
 */
object ThemePattern {
    fun forTheme(
        theme: CustomTheme, subject: String, options: PatternOptions = PatternOptions(),
        seed: Long = System.nanoTime(),
        /** More background colours (up to four in all) and the gradient's direction ([MESH] for the mesh). */
        more: List<Color> = emptyList(),
        degrees: Float = 180f,
    ): PatternSpec {
        val scheme = theme.scheme()
        val bg = (listOfNotNull(theme.background, theme.background2) + more).take(4).ifEmpty { listOf(scheme.bgChat) }
        return build(theme.name, subject, options, seed, bg, options.ink ?: scheme.accent, theme.isLight, degrees)
    }

    /** A pattern alone: its own colours where given, else Alpha's. */
    fun standalone(
        name: String, subject: String, options: PatternOptions, bg: List<Color>, dark: Boolean,
        degrees: Float = 180f, seed: Long = System.nanoTime(),
    ): PatternSpec {
        val b = bg.take(4).ifEmpty { listOf(if (dark) Color(0xFF121019) else Color(0xFFECE7FB)) }
        val i = options.ink ?: if (dark) Color(0xFFA78BFA) else Color(0xFF6D4FD6)
        return build(name, subject, options, seed, b, i, b.first().luminance() > 0.45f, degrees)
    }

    private fun build(
        name: String, subject: String, o: PatternOptions, seed: Long, bg: List<Color>, ink: Color, light: Boolean, degrees: Float,
    ): PatternSpec {
        val rnd = java.util.Random(seed)
        val named = o.icons.map { it.trim().lowercase() }.filter { motifPath(it) != null }.distinct()
        val pool = if (named.size >= 4) named else (named + figuresFor(subject).ifEmpty { figuresFor(name) }).distinct()
        val set = (pool.takeIf { it.size >= 3 } ?: PATTERN_RECIPES.first().set)
            // Named figures always go in; the found ones are a fresh handful each time.
            .let { all -> named + all.filter { it !in named }.shuffled(rnd) }.take(18)
        val tile = PatternLayout.tileFor(o.size.range, o.density.fill)
        val items = if (!o.figures) emptyList() else PatternLayout.scatter(set, tile, o.density.fill, o.size.range, o.rotate.coerceIn(0f, 45f), seed, o.arrange, o.depth.coerceIn(0.4f, 1f))
        // The figures read on the background in either mode: a stronger tint of the ink on light, a softer one on dark.
        val (lightBg, lightInk, darkBg, darkInk) = if (light) {
            Quad(bg, readable(ink, bg.first(), true), bg.map { lerp(it, Color.Black, 0.86f) }, lerp(ink, Color.White, 0.35f))
        } else {
            Quad(bg.map { lerp(it, Color.White, 0.9f) }, lerp(ink, Color.Black, 0.25f), bg, readable(ink, bg.first(), false))
        }
        return PatternSpec(
            name.take(32), tile, lightBg, lightInk, darkBg, darkInk, degrees,
            (o.opacity ?: if (light) 0.2f else 0.22f).coerceIn(0.05f, 0.6f), 1f,
            o.stroke.coerceIn(0.8f, 3.5f), o.blur.coerceIn(0f, 12f), items, fit = true,
            fx = o.fx, fxColors = o.fxColors.take(4),
        )
    }

    /**
     * Figures for a subject: each word searched on its own and the results dealt in
     * turn, so "coffee cats books" gives all three, not thirty cups; interface
     * glyphs (arrows, folders, formatting) never make a picture.
     */
    fun figuresFor(subject: String): List<String> {
        val words = subject.lowercase().split(Regex("[^a-z0-9-]+")).filter { it.length >= 2 }.distinct().take(6)
        if (words.isEmpty()) return emptyList()
        val lists = words.map { w -> PatternIcons.search(w, 24).filter { !UI_GLYPH.containsMatchIn(it) }.take(10) }
        val out = LinkedHashSet<String>()
        for (i in 0 until 10) for (l in lists) l.getOrNull(i)?.let { out += it }
        return out.toList()
    }

    private val UI_GLYPH = Regex(
        "^(arrow|chevron|align|panel|layout|text|list|table|file|folder|toggle|slider|move|corner|between|grip|git|database|" +
            "server|columns|rows|grid|scan|type|heading|pilcrow|indent|wrap|case|bold|italic|underline|strikethrough|ellipsis|menu|" +
            "sidebar|split|separator|unfold|fold|ungroup|group|frame|crop|maximize|minimize|expand|shrink|scaling|refresh|rotate|" +
            "redo|undo|repeat|shuffle|link|unlink|copy|clipboard|save|upload|download|import|export|filter|sort|search|zoom|square|" +
            "circle|minus|equal|divide|percent|slash|hash|asterisk|braces|brackets|parentheses|binary|regex|variable|function|sigma|" +
            "delete|eraser|log|monitor-|mouse-pointer|picture-in|remove|replace|spell|subscript|superscript|whole-word)($|-)",
    )

    /** [ink] moved away from [bg] until a faint stroke of it still shows. */
    private fun readable(ink: Color, bg: Color, light: Boolean): Color {
        var c = ink
        val away = if (light) Color.Black else Color.White
        var n = 0
        while (contrast(c, bg) < 2.2f && n < 12) { c = lerp(c, away, 0.15f); n++ }
        return c
    }

    private data class Quad(val a: List<Color>, val b: Color, val c: List<Color>, val d: Color)

    /** An assistant's word for the gradient's direction. */
    fun degreesOf(s: String?): Float = when (s?.lowercase()) {
        "diagonal" -> 135f
        "horizontal" -> 90f
        "mesh" -> MESH
        else -> 180f
    }

    fun densityOf(s: String?) = when (s?.lowercase()) {
        "sparse" -> PatternLayout.Density.SPARSE
        "dense" -> PatternLayout.Density.DENSE
        else -> PatternLayout.Density.NORMAL
    }

    fun sizeOf(s: String?) = when (s?.lowercase()) {
        "small" -> PatternLayout.Size.SMALL
        "large" -> PatternLayout.Size.LARGE
        else -> PatternLayout.Size.MEDIUM
    }

    fun arrangeOf(s: String?) = if (s?.lowercase() == "grid") PatternLayout.Arrange.GRID else PatternLayout.Arrange.SCATTER
}
