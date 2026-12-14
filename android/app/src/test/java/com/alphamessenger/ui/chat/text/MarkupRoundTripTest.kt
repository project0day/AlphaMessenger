package com.alphamessenger.ui.chat.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupRoundTripTest {

    private fun span(s: Int, e: Int, k: MarkdownKind, arg: String? = null) = Markup.Span(s, e, k, arg)

    /** Styles survive the trip through markers: same text, same coverage per kind. */
    private fun roundTrip(text: String, spans: List<Markup.Span>): String {
        val raw = Markup.serialize(text, spans)
        val back = Markup.parse(raw)
        assertEquals(raw, text, back.text)
        for (k in MarkdownKind.values()) {
            fun cover(list: List<Markup.Span>) = list.filter { it.kind == k }
                .flatMap { s -> (s.start until s.end).filter { !text[it].isWhitespace() }.map { it to s.arg } }.toSet()
            assertEquals("$k in $raw", cover(spans), cover(back.spans))
        }
        return raw
    }

    @Test
    fun simpleStyles() {
        assertEquals("a **bold** b", roundTrip("a bold b", listOf(span(2, 6, MarkdownKind.BOLD))))
        assertEquals("||secret||", roundTrip("secret", listOf(span(0, 6, MarkdownKind.SPOILER))))
        assertEquals("see [the site](https://example.org) now",
            roundTrip("see the site now", listOf(span(4, 12, MarkdownKind.LINK, "https://example.org"))))
    }

    @Test
    fun edgeSpacesStayOutside() {
        assertEquals("a **word** b", roundTrip("a word b", listOf(span(1, 7, MarkdownKind.BOLD))))
    }

    @Test
    fun overlapsAreSplit() {
        // bold "hello world", italic "world foo"
        roundTrip("hello world foo", listOf(span(0, 11, MarkdownKind.BOLD), span(6, 15, MarkdownKind.ITALIC)))
        // Underline markers only work at word edges, so it covers whole words here.
        roundTrip("one two three four", listOf(span(0, 13, MarkdownKind.STRIKETHROUGH), span(8, 18, MarkdownKind.SPOILER), span(4, 7, MarkdownKind.UNDERLINE)))
    }

    @Test
    fun nestedStyles() {
        assertEquals("**bold __both__**", roundTrip("bold both", listOf(span(0, 9, MarkdownKind.BOLD), span(5, 9, MarkdownKind.ITALIC))))
    }

    @Test
    fun quoteLines() {
        val raw = roundTrip("before\nline one\nline two\nafter", listOf(span(7, 24, MarkdownKind.QUOTE), span(16, 20, MarkdownKind.BOLD)))
        assertEquals("before\n> line one\n> **line** two\nafter", raw)
        assertTrue(Markup.hasBlock(raw))
        assertEquals(
            listOf(Markup.Block.Prose("before"), Markup.Block.Quote("line one\n**line** two"), Markup.Block.Prose("after")),
            Markup.blocks(raw),
        )
    }

    @Test
    fun codeBlockIsLiteral() {
        val raw = roundTrip("run\nval a = 1\ndone", listOf(span(4, 13, MarkdownKind.CODE_BLOCK, "kotlin")))
        assertEquals("run\n```kotlin\nval a = 1\n```\ndone", raw)
        // Styles inside a code block are dropped, not turned into markers.
        assertEquals("```\nx\n```", Markup.serialize("x", listOf(span(0, 1, MarkdownKind.CODE_BLOCK), span(0, 1, MarkdownKind.BOLD))))
    }

    @Test
    fun previewHidesSpoilers() {
        assertEquals("pin ▒▒▒▒", Markup.preview("pin ||1234||"))
        assertEquals("pin 1234", Markup.plain("pin ||1234||"))
    }

    @Test
    fun plainTextIsUntouched() {
        assertEquals("a > b, x|y, [a] (b)", Markup.serialize("a > b, x|y, [a] (b)", emptyList()))
        assertEquals("a > b", Markup.plain("a > b"))
    }
}
