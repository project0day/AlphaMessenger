package com.alphamessenger.ui.chat.text

/**
 * Markup carried inside the message text itself:
 *
 *   **bold**   __italic__   ++underline++   `mono`   ~~strike~~   ||spoiler||
 *   [words](https://address)
 *   > a quoted line
 *   ```lang
 *   a code block
 *   ```
 *
 * The markers travel as plain characters, so an older client simply shows
 * them. [parse] removes them and returns the visible text with style ranges
 * over it; [serialize] is its inverse for the composer, which edits styles,
 * not markers. [blocks] splits a message into prose, quotes and code blocks.
 * Pure Kotlin — no Android/Compose dependencies.
 */
object Markup {

    /** [arg] is a link's address or a code block's language. */
    data class Span(val start: Int, val end: Int, val kind: MarkdownKind, val arg: String? = null)

    data class Parsed(val text: String, val spans: List<Span>)

    /** A piece of a message: prose (still with its inline markers), a quote or a code block. */
    sealed interface Block {
        data class Prose(val raw: String) : Block
        data class Code(val lang: String, val code: String) : Block
        /** The quoted lines without their "> ", inline markers kept. */
        data class Quote(val raw: String) : Block
    }

    // A fence opens with ```; a word alone on that line names the language.
    private const val FENCE_P = """```(?:([A-Za-z0-9_+#.-]+)[ \t]*\n|\n)?([\s\S]*?)\n?```"""
    // A quote is a run of lines that each start with "> ".
    private const val QUOTE_P = """(?:^|(?<=\n))> ([^\n]*(?:\n> [^\n]*)*)"""
    private val FENCE = Regex(FENCE_P)
    private val QUOTE = Regex(QUOTE_P)
    private val BLOCK = Regex("$FENCE_P|$QUOTE_P")

    // Code first: its content is taken literally. Content never starts or ends
    // with a space, so "2 ** 3 ** 4" stays as typed; a styled part may span lines.
    private val RE = Regex(
        FENCE_P + "|" + QUOTE_P +
            """|`([^`]+)`""" +
            """|\*\*(\S(?:[\s\S]*?\S)?)\*\*""" +
            """|__(\S(?:[\s\S]*?\S)?)__""" +
            """|~~(\S(?:[\s\S]*?\S)?)~~""" +
            // "++" only at word edges: "C++/C++" or "i++ + j++" stay as written.
            """|(?<![\p{L}\p{N}+])\+\+(\S(?:[\s\S]*?\S)?)\+\+(?![\p{L}\p{N}+])""" +
            """|\|\|(\S(?:[\s\S]*?\S)?)\|\|""" +
            """|\[([^\[\]\n]+)\]\((https?://[^\s()]+)\)"""
    )

    // Groups: 1 fence language, 2 fence code, 3 quote, 4 mono, 5..9 nesting kinds, 10/11 link words/address.
    private val NESTING = arrayOf(
        MarkdownKind.BOLD, MarkdownKind.ITALIC, MarkdownKind.STRIKETHROUGH,
        MarkdownKind.UNDERLINE, MarkdownKind.SPOILER,
    )

    private val SIGNS = charArrayOf('*', '_', '`', '~', '+', '|', '[', '>')

    fun parse(raw: String): Parsed {
        if (raw.indexOfAny(SIGNS) < 0) return Parsed(raw, emptyList())
        val out = StringBuilder(raw.length)
        val spans = ArrayList<Span>()
        var last = 0
        for (m in RE.findAll(raw)) {
            val g = m.groups
            out.append(raw, last, m.range.first)
            val s = out.length
            var kind: MarkdownKind
            var arg: String? = null
            when {
                g[2] != null -> { out.append(g[2]!!.value); kind = MarkdownKind.CODE_BLOCK; arg = g[1]?.value }
                g[4] != null -> { out.append(g[4]!!.value); kind = MarkdownKind.CODE }
                else -> {
                    val inner: String
                    when {
                        g[3] != null -> { inner = g[3]!!.value.replace("\n> ", "\n"); kind = MarkdownKind.QUOTE }
                        g[10] != null -> { inner = g[10]!!.value; kind = MarkdownKind.LINK; arg = g[11]!!.value }
                        else -> {
                            val i = (5..9).first { g[it] != null }
                            inner = g[i]!!.value; kind = NESTING[i - 5]
                        }
                    }
                    // Markup inside a styled part (e.g. **bold `code`**) nests.
                    val nested = parse(inner)
                    nested.spans.forEach { spans += it.copy(start = it.start + s, end = it.end + s) }
                    out.append(nested.text)
                }
            }
            if (out.length > s) spans += Span(s, out.length, kind, arg)
            last = m.range.last + 1
        }
        out.append(raw, last, raw.length)
        return Parsed(out.toString(), spans)
    }

    /** True when the text holds a code block or a quote (the bubble then lays it out in parts). */
    fun hasBlock(raw: String): Boolean =
        (raw.contains("```") && FENCE.containsMatchIn(raw)) || (raw.contains("> ") && QUOTE.containsMatchIn(raw))

    fun blocks(raw: String): List<Block> {
        val out = ArrayList<Block>()
        var last = 0
        for (m in BLOCK.findAll(raw)) {
            val block = m.groups[2]?.let { code ->
                if (code.value.isBlank()) null else Block.Code(m.groups[1]?.value.orEmpty(), code.value)
            } ?: m.groups[3]?.let { q ->
                q.value.replace("\n> ", "\n").takeIf { it.isNotBlank() }?.let { Block.Quote(it) }
            } ?: continue
            raw.substring(last, m.range.first).trim('\n').takeIf { it.isNotBlank() }?.let { out += Block.Prose(it) }
            out += block
            last = m.range.last + 1
        }
        raw.substring(last).trim('\n').takeIf { it.isNotBlank() }?.let { out += Block.Prose(it) }
        return out
    }

    /** Text as it reads, without the markers (copying, quoting, search). */
    fun plain(raw: String): String = parse(raw).text

    /** Text for a preview or a notification: as [plain], with spoilers kept hidden. */
    fun preview(raw: String): String {
        val p = parse(raw)
        val hidden = p.spans.filter { it.kind == MarkdownKind.SPOILER }
        if (hidden.isEmpty()) return p.text
        val t = p.text
        val sb = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            if (!Character.isWhitespace(cp) && hidden.any { i >= it.start && i < it.end }) sb.append('▒') else sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    /** Markers for each inline kind, used by the formatting menu of plain text fields. */
    fun marker(kind: MarkdownKind): String = when (kind) {
        MarkdownKind.BOLD -> "**"
        MarkdownKind.ITALIC -> "__"
        MarkdownKind.CODE -> "`"
        MarkdownKind.STRIKETHROUGH -> "~~"
        MarkdownKind.UNDERLINE -> "++"
        MarkdownKind.SPOILER -> "||"
        MarkdownKind.CODE_BLOCK -> "```"
        MarkdownKind.LINK, MarkdownKind.QUOTE -> ""
    }

    // --- Styles back to markers ---

    private val BLOCK_KINDS = setOf(MarkdownKind.QUOTE, MarkdownKind.CODE_BLOCK)

    /** The marked text that [parse]s back to [text] with [spans]. */
    fun serialize(text: String, spans: List<Span>): String {
        if (spans.isEmpty()) return text
        val clean = normalize(text, spans)
        val blocks = clean.filter { it.kind in BLOCK_KINDS }.sortedBy { it.start }
        val inline = clean.filter { it.kind !in BLOCK_KINDS }
        val sb = StringBuilder(text.length + 16)
        var pos = 0
        for (b in blocks) {
            if (b.start < pos) continue
            sb.append(inline(text, pos, b.start, inline))
            if (b.kind == MarkdownKind.CODE_BLOCK) {
                sb.append("```").append(b.arg.orEmpty()).append('\n').append(text, b.start, b.end).append("\n```")
            } else {
                sb.append("> ").append(inline(text, b.start, b.end, inline).replace("\n", "\n> "))
            }
            pos = b.end
        }
        sb.append(inline(text, pos, text.length, inline))
        return sb.toString()
    }

    /** Spans the markers can carry: block kinds on whole lines, inline kinds without edge spaces. */
    private fun normalize(text: String, spans: List<Span>): List<Span> {
        val n = text.length
        val out = ArrayList<Span>()
        for (raw in spans) {
            var s = raw.start.coerceIn(0, n)
            var e = raw.end.coerceIn(0, n)
            if (raw.kind in BLOCK_KINDS) {
                while (e > s && text[e - 1] == '\n') e--
                if (e <= s) continue
                s = text.lastIndexOf('\n', s - 1) + 1
                e = text.indexOf('\n', e).let { if (it < 0) n else it }
            } else {
                while (s < e && text[s].isWhitespace()) s++
                while (e > s && text[e - 1].isWhitespace()) e--
                if (raw.kind == MarkdownKind.LINK && raw.arg.isNullOrBlank()) continue
            }
            if (e > s) out += raw.copy(start = s, end = e)
        }
        // A code block and mono are literal: nothing else styles inside them.
        val literal = out.filter { it.kind == MarkdownKind.CODE_BLOCK || it.kind == MarkdownKind.CODE }
        return out.filter { sp ->
            sp.kind == MarkdownKind.CODE_BLOCK || sp.kind == MarkdownKind.QUOTE ||
                literal.none { l -> l !== sp && l.start < sp.end && sp.start < l.end && (l.kind == MarkdownKind.CODE_BLOCK || sp.kind != MarkdownKind.CODE) }
        }
    }

    private fun opener(s: Span) = if (s.kind == MarkdownKind.LINK) "[" else marker(s.kind)
    private fun closer(s: Span) = if (s.kind == MarkdownKind.LINK) "](${s.arg})" else marker(s.kind)

    private class Open(val span: Span, val at: Int, val after: Int)

    /** [text] from [a] to [b] with the markers of [spans] (clipped to it); overlaps are split. */
    private fun inline(text: String, a: Int, b: Int, spans: List<Span>): String {
        if (a >= b) return ""
        val local = spans.mapNotNull { s ->
            val cs = maxOf(s.start, a); val ce = minOf(s.end, b)
            if (ce > cs) s.copy(start = cs, end = ce) else null
        }.distinct()
        if (local.isEmpty()) return text.substring(a, b)
        val bounds = (local.flatMap { listOf(it.start, it.end) } + a + b).distinct().sorted()
        val sb = StringBuilder()
        val stack = ArrayList<Open>()

        fun close(o: Open) {
            // A piece that holds only spaces is left unmarked; a closing marker never follows a space.
            if (sb.substring(o.after).isBlank()) { sb.delete(o.at, o.after); return }
            var k = sb.length
            while (k > o.after && sb[k - 1].isWhitespace()) k--
            sb.insert(k, closer(o.span))
        }

        for (i in 0 until bounds.size - 1) {
            val p = bounds[i]; val q = bounds[i + 1]
            val active = local.filter { it.start <= p && it.end >= q }
            val firstGone = stack.indexOfFirst { it.span !in active }
            if (firstGone >= 0) for (j in stack.lastIndex downTo firstGone) close(stack.removeAt(j))
            val opening = active.filter { s -> stack.none { it.span == s } }
                .sortedWith(compareByDescending<Span> { it.end }.thenBy { it.kind.ordinal })
            var from = p
            if (opening.isNotEmpty()) {
                // An opening marker never precedes a space.
                while (from < q && text[from].isWhitespace()) from++
                sb.append(text, p, from)
                for (s in opening) {
                    val at = sb.length
                    sb.append(opener(s))
                    stack += Open(s, at, sb.length)
                }
            }
            sb.append(text, from, q)
        }
        for (j in stack.lastIndex downTo 0) close(stack[j])
        return sb.toString()
    }
}
