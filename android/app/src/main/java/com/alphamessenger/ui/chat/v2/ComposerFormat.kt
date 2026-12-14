package com.alphamessenger.ui.chat.v2

import android.graphics.Typeface
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.text.style.ParagraphStyle
import android.text.style.QuoteSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import com.alphamessenger.ui.chat.text.MarkdownKind
import com.alphamessenger.ui.chat.text.Markup
import com.alphamessenger.ui.theme.AlphaColorScheme

/*
 * The composer edits styles, not markers: a styled range lives in the field as a span
 * and in its TextFieldValue as an annotation. Markers appear only when the text leaves
 * the composer ([marked]) and are read back when a marked text comes in ([styledFrom]).
 */

private const val TAG_PREFIX = "fmt:"

/** The style runs a composer value carries. */
fun TextFieldValue.formatRuns(): List<Markup.Span> = annotatedString.formatRuns()

private fun AnnotatedString.formatRuns(): List<Markup.Span> =
    getStringAnnotations(0, length).mapNotNull { a ->
        if (!a.tag.startsWith(TAG_PREFIX) || a.end <= a.start) return@mapNotNull null
        val kind = runCatching { MarkdownKind.valueOf(a.tag.removePrefix(TAG_PREFIX)) }.getOrNull() ?: return@mapNotNull null
        Markup.Span(a.start, a.end, kind, a.item.ifEmpty { null })
    }.sortedWith(RUN_ORDER)

private val RUN_ORDER = compareBy<Markup.Span>({ it.start }, { it.end }, { it.kind.ordinal }, { it.arg })

fun styledValue(text: String, runs: List<Markup.Span>, selection: TextRange): TextFieldValue =
    TextFieldValue(
        if (runs.isEmpty()) AnnotatedString(text) else buildAnnotatedString {
            append(text)
            for (r in runs) if (r.end > r.start && r.end <= text.length) addStringAnnotation(TAG_PREFIX + r.kind.name, r.arg.orEmpty(), r.start, r.end)
        },
        selection,
    )

/** The text as it is sent: styles written as markers. */
fun TextFieldValue.marked(): String = Markup.serialize(text, formatRuns())

/** A marked text as the composer shows it, cursor at its end. */
fun styledFrom(raw: String): TextFieldValue {
    val p = Markup.parse(raw)
    return styledValue(p.text, p.spans, TextRange(p.text.length))
}

/**
 * [newText] replacing this value's text, its runs moved the way the field moves its
 * spans: the changed middle is found by the common start and end of both texts.
 */
fun TextFieldValue.edited(newText: String, selection: TextRange): TextFieldValue {
    val runs = formatRuns()
    if (runs.isEmpty()) return TextFieldValue(newText, selection)
    val old = text
    var pre = 0
    val max = minOf(old.length, newText.length)
    while (pre < max && old[pre] == newText[pre]) pre++
    var suf = 0
    while (suf < max - pre && old[old.length - 1 - suf] == newText[newText.length - 1 - suf]) suf++
    val oldEnd = old.length - suf
    val delta = newText.length - old.length
    fun move(i: Int) = when {
        i <= pre -> i
        i >= oldEnd -> i + delta
        else -> pre
    }
    val moved = runs.mapNotNull { r -> r.copy(start = move(r.start), end = move(r.end)).takeIf { it.end > it.start } }
    return styledValue(newText, moved, selection)
}

// --- Spans inside the platform field ---

/** A composer style span; its [kind] (and [arg]) is what the runs carry. */
internal interface FormatSpan {
    val kind: MarkdownKind
    val arg: String? get() = null
}

internal class BoldFmt : StyleSpan(Typeface.BOLD), FormatSpan { override val kind = MarkdownKind.BOLD }
internal class ItalicFmt : StyleSpan(Typeface.ITALIC), FormatSpan { override val kind = MarkdownKind.ITALIC }
internal class UnderlineFmt : UnderlineSpan(), FormatSpan { override val kind = MarkdownKind.UNDERLINE }
internal class StrikeFmt : StrikethroughSpan(), FormatSpan { override val kind = MarkdownKind.STRIKETHROUGH }

internal class MonoFmt(private val bg: Int, override val kind: MarkdownKind, override val arg: String? = null) : MetricAffectingSpan(), FormatSpan {
    override fun updateMeasureState(p: TextPaint) { p.typeface = Typeface.MONOSPACE }
    override fun updateDrawState(tp: TextPaint) { tp.typeface = Typeface.MONOSPACE; tp.bgColor = bg }
}

/** While typing a spoiler stays readable, set apart by a tint. */
internal class SpoilerFmt(private val bg: Int) : CharacterStyle(), FormatSpan {
    override val kind = MarkdownKind.SPOILER
    override fun updateDrawState(tp: TextPaint) { tp.bgColor = bg }
}

internal class LinkFmt(private val color: Int, override val arg: String) : CharacterStyle(), FormatSpan {
    override val kind = MarkdownKind.LINK
    override fun updateDrawState(tp: TextPaint) { tp.color = color; tp.isUnderlineText = true }
}

internal class QuoteFmt(color: Int) : QuoteSpan(color), FormatSpan { override val kind = MarkdownKind.QUOTE }

private fun spanFor(kind: MarkdownKind, arg: String?, colors: AlphaColorScheme?): FormatSpan {
    val accent = colors?.accent?.toArgb() ?: 0xFF53A9FF.toInt()
    val tint = colors?.textPrimary?.copy(alpha = 0.16f)?.toArgb() ?: 0x29808080
    val codeBg = colors?.accent?.copy(alpha = 0.14f)?.toArgb() ?: 0x2453A9FF
    return when (kind) {
        MarkdownKind.BOLD -> BoldFmt()
        MarkdownKind.ITALIC -> ItalicFmt()
        MarkdownKind.UNDERLINE -> UnderlineFmt()
        MarkdownKind.STRIKETHROUGH -> StrikeFmt()
        MarkdownKind.CODE, MarkdownKind.CODE_BLOCK -> MonoFmt(codeBg, kind, arg)
        MarkdownKind.SPOILER -> SpoilerFmt(tint)
        MarkdownKind.LINK -> LinkFmt(accent, arg.orEmpty())
        MarkdownKind.QUOTE -> QuoteFmt(accent)
    }
}

/** A menu entry's title drawn in the style it applies. */
internal fun styledLabel(label: String, kind: MarkdownKind, colors: AlphaColorScheme?): CharSequence {
    val sb = SpannableStringBuilder(label)
    sb.setSpan(spanFor(kind, "https://", colors), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return sb
}

/** The runs the field holds now. */
internal fun Spanned.formatRuns(): List<Markup.Span> =
    getSpans(0, length, FormatSpan::class.java).mapNotNull { s ->
        val a = getSpanStart(s); val b = getSpanEnd(s)
        if (a < 0 || b <= a) null else Markup.Span(a, b, s.kind, s.arg)
    }.sortedWith(RUN_ORDER)

/** [text] with [runs] as field spans. */
internal fun styledText(text: String, runs: List<Markup.Span>, colors: AlphaColorScheme?): CharSequence {
    if (runs.isEmpty()) return text
    val sb = SpannableStringBuilder(text)
    for (r in runs) if (r.end > r.start && r.end <= text.length) {
        sb.setSpan(spanFor(r.kind, r.arg, colors), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return sb
}

private val LINE_KINDS = setOf(MarkdownKind.QUOTE, MarkdownKind.CODE_BLOCK)
private val INLINE_KINDS = setOf(
    MarkdownKind.BOLD, MarkdownKind.ITALIC, MarkdownKind.UNDERLINE, MarkdownKind.STRIKETHROUGH,
    MarkdownKind.SPOILER, MarkdownKind.LINK, MarkdownKind.CODE,
)

/** A range without its edge spaces; quotes and code blocks grow to whole lines. */
private fun Editable.rangeFor(kind: MarkdownKind, start: Int, end: Int): IntRange? {
    var s = start; var e = end
    if (kind in LINE_KINDS) {
        while (e > s && this[e - 1] == '\n') e--
        if (e <= s) return null
        s = lastIndexOf('\n', s - 1) + 1
        e = indexOf('\n', e).let { if (it < 0) length else it }
    } else {
        while (s < e && this[s].isWhitespace()) s++
        while (e > s && this[e - 1].isWhitespace()) e--
    }
    return if (e > s) s until e else null
}

/** Every char of [start]..[end] (spaces aside) already carries [kind]. */
internal fun Editable.covers(kind: MarkdownKind, start: Int, end: Int): Boolean {
    val r = rangeFor(kind, start, end) ?: return false
    val spans = getSpans(r.first, r.last + 1, FormatSpan::class.java).filter { it.kind == kind }
    return (r.first..r.last).all { i -> this[i].isWhitespace() || spans.any { getSpanStart(it) <= i && i < getSpanEnd(it) } }
}

/** Remove [kind] from [start]..[end], keeping the parts of its spans outside it. */
internal fun Editable.removeFormat(kind: MarkdownKind, start: Int, end: Int, colors: AlphaColorScheme?) {
    for (sp in getSpans(start, end, FormatSpan::class.java)) {
        if (sp.kind != kind) continue
        val a = getSpanStart(sp); val b = getSpanEnd(sp)
        if (b <= start || a >= end) continue
        removeSpan(sp)
        if (a < start) setSpan(spanFor(kind, sp.arg, colors), a, start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (b > end) setSpan(spanFor(kind, sp.arg, colors), end, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

/** Add [kind] over [start]..[end], merged with the same style it touches. */
private fun Editable.addFormat(kind: MarkdownKind, arg: String?, start: Int, end: Int, colors: AlphaColorScheme?) {
    var s = start; var e = end
    for (sp in getSpans(start, end, FormatSpan::class.java)) {
        if (sp.kind != kind || sp.arg != arg) continue
        val a = getSpanStart(sp); val b = getSpanEnd(sp)
        if (b < start || a > end) continue
        s = minOf(s, a); e = maxOf(e, b)
        removeSpan(sp)
    }
    // A link elsewhere under the range gives way to the new one.
    if (kind == MarkdownKind.LINK) removeFormat(kind, s, e, colors)
    setSpan(spanFor(kind, arg, colors), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
}

/**
 * The formatting menu's action on the selection: a style already over all of it is
 * taken off, otherwise put on. Mono and code blocks are literal, so they and the
 * other styles push each other out; a quote and a code block likewise.
 */
internal fun Editable.toggleFormat(kind: MarkdownKind, start: Int, end: Int, colors: AlphaColorScheme?, arg: String? = null) {
    val r = rangeFor(kind, start, end) ?: return
    val s = r.first; val e = r.last + 1
    if (kind != MarkdownKind.LINK && covers(kind, s, e)) { removeFormat(kind, s, e, colors); return }
    val pushedOut: Collection<MarkdownKind> = when (kind) {
        MarkdownKind.CODE -> INLINE_KINDS - MarkdownKind.CODE
        MarkdownKind.CODE_BLOCK -> MarkdownKind.values().toSet() - MarkdownKind.CODE_BLOCK
        MarkdownKind.QUOTE -> setOf(MarkdownKind.CODE_BLOCK)
        else -> setOf(MarkdownKind.CODE, MarkdownKind.CODE_BLOCK)
    }
    for (k in pushedOut) removeFormat(k, s, e, colors)
    addFormat(kind, arg, s, e, colors)
}

/** "Regular": every style off the selection (quotes and code blocks by whole lines). */
internal fun Editable.clearFormats(start: Int, end: Int, colors: AlphaColorScheme?) {
    if (end <= start) return
    for (k in MarkdownKind.values()) {
        val r = (if (k in LINE_KINDS) rangeFor(k, start, end) else start until end) ?: continue
        removeFormat(k, r.first, r.last + 1, colors)
    }
}

/** The link already on the selection, if one covers its start. */
internal fun Spanned.linkAt(start: Int, end: Int): String? =
    getSpans(start, maxOf(start, end), LinkFmt::class.java).firstOrNull()?.arg

/**
 * Styling pasted from elsewhere becomes the composer's own where the markers can carry
 * it (bold, italic, underline, strike, mono, web links); any other look is dropped.
 */
internal fun Editable.adoptPasted(start: Int, end: Int, colors: AlphaColorScheme?) {
    if (end <= start) return
    for (sp in getSpans(start, end, Any::class.java)) {
        if (sp is FormatSpan || (sp !is CharacterStyle && sp !is ParagraphStyle)) continue
        if (getSpanFlags(sp) and Spanned.SPAN_COMPOSING != 0) continue
        val a = maxOf(getSpanStart(sp), start); val b = minOf(getSpanEnd(sp), end)
        removeSpan(sp)
        if (b <= a) continue
        val kinds = when (sp) {
            is StyleSpan -> when (sp.style) {
                Typeface.BOLD -> listOf(MarkdownKind.BOLD)
                Typeface.ITALIC -> listOf(MarkdownKind.ITALIC)
                Typeface.BOLD_ITALIC -> listOf(MarkdownKind.BOLD, MarkdownKind.ITALIC)
                else -> emptyList()
            }
            is UnderlineSpan -> listOf(MarkdownKind.UNDERLINE)
            is StrikethroughSpan -> listOf(MarkdownKind.STRIKETHROUGH)
            is TypefaceSpan -> if (sp.family == "monospace") listOf(MarkdownKind.CODE) else emptyList()
            is URLSpan -> if (sp.url.startsWith("http://") || sp.url.startsWith("https://")) {
                addFormat(MarkdownKind.LINK, sp.url, a, b, colors); emptyList()
            } else emptyList()
            else -> emptyList()
        }
        for (k in kinds) addFormat(k, null, a, b, colors)
    }
}
