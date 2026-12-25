package com.alphamessenger.assistant

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.chat.AssistantThinkingUi
import com.alphamessenger.ui.chat.MessageUi
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BADGE = Color(0xFF4EA4FF)
private val ERR = Color(0xFFFF6B6E)

/** A chat id the app shows as the assistant (only local chats can have it). */
fun isAssistantChat(chatId: String): Boolean = chatId.startsWith(AssistantProfile.CHAT_PREFIX)

/** The name given to the assistant in its settings; the chat's own name can lag behind a rename. */
@Composable
fun assistantNameOf(chatId: String): String? {
    val profiles by AssistantStore.profiles.collectAsState()
    if (!isAssistantChat(chatId)) return null
    return profiles.firstOrNull { it.chatId == chatId }?.name?.takeIf { it.isNotBlank() }
}

/** The small robot mark beside a bot's name, so a bot is told apart from a person at a glance. */
@Composable
fun BotMark(size: Dp = 16.dp, modifier: Modifier = Modifier) {
    androidx.compose.material3.Icon(
        com.alphamessenger.ui.icons.AlphaIcons.Outlined.Robot, null,
        tint = Color(0xFF8F9BFF), modifier = modifier.size(size),
    )
}

/** The verified seal: drawn only for the assistant's own local chat, never from a name. */
@Composable
fun VerifiedBadge(size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.minDimension / 2
        val seal = Path()
        val points = 24
        for (i in 0 until points) {
            val a = 2 * PI * i / points - PI / 2
            val rr = if (i % 2 == 0) r else r * 0.84f
            val p = Offset(c.x + (rr * cos(a)).toFloat(), c.y + (rr * sin(a)).toFloat())
            if (i == 0) seal.moveTo(p.x, p.y) else seal.lineTo(p.x, p.y)
        }
        seal.close()
        drawPath(seal, BADGE)
        val tick = Path().apply {
            moveTo(c.x - r * 0.38f, c.y + r * 0.02f)
            lineTo(c.x - r * 0.1f, c.y + r * 0.3f)
            lineTo(c.x + r * 0.4f, c.y - r * 0.26f)
        }
        drawPath(tick, Color.White, style = Stroke(width = r * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The assistant's avatar: the same everywhere, so it is recognised at a glance. */
@Composable
fun AssistantAvatar(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF8F9BFF), Color(0xFF4A3FD1)))),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            com.alphamessenger.ui.icons.AlphaIcons.Outlined.Robot, null,
            tint = Color.White, modifier = Modifier.size(size * 0.56f),
        )
    }
}

/**
 * The rows an assistant chat shows, newest first: each stored reply gets its
 * reasoning (and, in a council, its member) as a row above it, a stored error
 * becomes an error card, a picture of the assistant gets "Set as wallpaper",
 * and the answer on its way goes on top, one voice after another.
 */
fun assistantRows(newestFirst: List<MessageUi>, live: AssistantEngine.Live?, nowIso: String): List<MessageUi> {
    val out = ArrayList<MessageUi>(newestFirst.size + 8)
    if (live != null) {
        // What the tools make, in its place from the first moment until its stored row shows.
        live.made.filter { d -> d.storedId.isEmpty() || newestFirst.none { it.id == d.storedId } }.asReversed().forEach { d ->
            out += MessageUi(
                id = LIVE_GEN + d.kind.name + ":" + d.uid, text = d.path, timestamp = nowIso, isOutgoing = false,
                mediaWidth = (d.aspect * ASPECT_UNIT).toInt(), mediaHeight = ASPECT_UNIT,
            )
        }
        // A part whose row is already in the list gives way to it in this same frame.
        val shown = live.parts.filter { p -> p.storedId.isEmpty() || newestFirst.none { it.id == p.storedId } }
        // Newest first: the last voice is the lowest.
        shown.reversed().forEach { p ->
            // The keys the stored rows will have: the list sees one item grow, then settle.
            if (p.answer.isNotEmpty()) out += MessageUi(id = p.rowId, text = p.answer, timestamp = nowIso, isOutgoing = false, assistantWriting = true)
            if (p.thinking.isNotEmpty() || p.answer.isEmpty() || p.agent.isNotEmpty() || p.waiting) {
                out += MessageUi(
                    id = p.rowId + THINK_SUFFIX, text = "", timestamp = nowIso, isOutgoing = false, assistantWriting = true,
                    assistantThinking = AssistantThinkingUi(
                        p.thinking, p.thoughtSeconds,
                        live = p.answer.isEmpty() || p.waiting, connecting = p.phase == AssistantEngine.Phase.CONNECTING, agent = p.agent,
                    ),
                )
            }
        }
    }
    // The newest answer can be written again, unless one is on its way or the user spoke after it.
    var newestOpen = live == null
    // What the assistant made since the last answer or question, newest first: shown with the
    // answer, above its footer, one item as is and several as tiles.
    val made = ArrayList<MessageUi>()
    // Keyed by the newest message they show: the screen reads up to what its lowest row stands for.
    fun flushMade() {
        if (made.size > 1) {
            out += MessageUi(
                id = made.first().id + TILES_SUFFIX, text = "", timestamp = made.first().timestamp, isOutgoing = false,
                assistantTiles = made.reversed(),
            )
        } else made.firstOrNull()?.let { out += it }
        made.clear()
    }
    for (m in newestFirst) {
        if (m.isOutgoing) { flushMade(); newestOpen = false; out += m; continue }
        if (m.isMedia) {
            if (m.senderId == ASSISTANT_SENDER && m.mediaType in MADE_TYPES && m.localMediaPath != null) {
                // Pictures made within seconds arrive folded into an album: they are tiles here.
                m.albumItems?.asReversed()?.let { made += it } ?: run { made += m }
                continue
            }
            flushMade()
            out += m
            continue
        }
        val err = AssistantMarks.errorOf(m.text)
        if (err != null) { flushMade(); out += m.copy(text = "", assistantError = err); continue }
        val plan = AssistantMarks.relaysOf(m.text)
        if (plan != null) { flushMade(); out += m.copy(text = "", assistantRelays = plan); continue }
        val meta = AssistantMarks.metaOf(m.text)
        val answer = AssistantMarks.answerOf(m.text)
        val newest = newestOpen && answer.isNotBlank()
        if (answer.isNotBlank()) newestOpen = false
        if (newest || meta?.usage != null) {
            out += MessageUi(
                id = (made.firstOrNull()?.id ?: m.id) + FOOTER_SUFFIX, text = "", timestamp = m.timestamp, isOutgoing = false,
                assistantFooter = com.alphamessenger.ui.chat.AssistantFooterUi(m.id, answer, meta?.usage, newest),
            )
        }
        flushMade()
        out += m.copy(text = answer)
        if (meta != null && meta.hasThinkingRow) {
            out += MessageUi(
                id = m.id + THINK_SUFFIX, text = "", timestamp = m.timestamp, isOutgoing = false,
                assistantThinking = AssistantThinkingUi(meta.thinking, meta.seconds, agent = meta.agent),
            )
        }
    }
    flushMade()
    return out
}

const val LIVE_GEN = "assistant-live-gen:"
private val MADE_TYPES = setOf("image", "video", "file")
private const val TILES_SUFFIX = "#tiles"
private const val THINK_SUFFIX = "#think"
private const val FOOTER_SUFFIX = "#foot"
private const val ASPECT_UNIT = 1000

/**
 * What the list shows of [live]: the answer being written, or a written one until
 * its rows are in [messages] — the chat reloads a moment after the engine is done,
 * and a frame with neither would let the list fall to the bottom.
 */
fun shownLive(live: AssistantEngine.Live?, messages: List<MessageUi>): AssistantEngine.Live? {
    if (live == null || !live.done) return live
    val waiting = live.parts.filter { p -> messages.none { it.id == p.storedId } }
    val made = live.made.filter { d -> messages.none { it.id == d.storedId } }
    return if (waiting.isEmpty() && made.isEmpty()) null else live.copy(parts = waiting, made = made)
}

/**
 * Lets an answer onto the screen at an even pace however the service sends it (a word
 * or a whole page at a time), the newest letters fading in. Ticked once per frame, so
 * the list grows by a line at most and its held start never sees a jump.
 */
@androidx.compose.runtime.Stable
class AnswerReveal {
    class Shown(val text: String, val fade: FloatArray)

    private class Row(var full: String, var writing: Boolean) {
        var shown = 0f
        var end = 0
        /** Start of the oldest stretch still fading in. */
        var base = 0
        /** Where each stretch let in ends, and the frame it came in. */
        val steps = ArrayDeque<Pair<Int, Long>>()
    }

    private val rows = HashMap<String, Row>()
    private val clusters = android.icu.text.BreakIterator.getCharacterInstance()
    private var frame by androidx.compose.runtime.mutableLongStateOf(0L)
    private var last = 0L

    /** Letters are still on their way or fading in. */
    var busy by mutableStateOf(false)
        private set

    /**
     * What row [id] shows now, or null for its whole text. An answer seen while written is
     * paced to its end, also once stored; one only read from history never is.
     */
    fun of(id: String, full: String, writing: Boolean): Shown? {
        val now = frame
        val row = rows[id] ?: run {
            if (!writing || full.isEmpty()) return null
            Row(full, true).also { r ->
                // Seen on an earlier visit to the chat: what is written so far shows at once,
                // only what comes from now on is paced (no replay from the first letter).
                if (id in seen) { r.shown = full.length.toFloat(); r.end = full.length; r.base = full.length }
                seen += id
                rows[id] = r
                busy = true
            }
        }
        row.full = full
        row.writing = writing
        var end = row.end.coerceAtMost(full.length)
        // Whole letters only: an emoji of several code points (a flag, a skin tone, a family) cut
        // in two shows as a stray sign until the rest comes.
        if (end in 1 until full.length) {
            clusters.setText(full)
            if (!clusters.isBoundary(end)) end = clusters.preceding(end).coerceAtLeast(0)
        }
        if (end >= full.length && row.steps.isEmpty()) {
            if (!writing) rows.remove(id)
            return null
        }
        // More text than was paced (the last piece came with "done", or the stored answer is
        // longer): the frames must run again, or the rest would never come in.
        if (!busy) busy = true
        // fade[k]: the k-th letter from the end.
        val fade = FloatArray((end - row.base).coerceAtLeast(0))
        var start = row.base
        for ((stepEnd, at) in row.steps) {
            val a = ((now - at).toFloat() / FADE_NS).coerceIn(0.08f, 1f)
            for (c in start until stepEnd.coerceAtMost(end)) fade[end - 1 - c] = a
            start = stepEnd
        }
        return Shown(full.substring(0, end), fade)
    }

    /** One frame: every row lets in what its backlog asks for. */
    fun tick(nanos: Long) {
        val dt = if (last == 0L) 1f / 60 else ((nanos - last) / 1e9f).coerceIn(0f, 0.05f)
        last = nanos
        var behind = false
        for (row in rows.values) {
            val backlog = row.full.length - row.shown
            if (backlog > 0f) {
                val rate = (backlog / LAG_S).coerceIn(MIN_CPS, MAX_CPS)
                row.shown = (row.shown + rate * dt).coerceAtMost(row.full.length.toFloat())
                val end = row.shown.toInt()
                if (end > row.end) {
                    if (row.steps.isEmpty()) row.base = row.end
                    row.steps.addLast(end to nanos)
                    row.end = end
                }
            }
            while (row.steps.isNotEmpty() && nanos - row.steps.first().second >= FADE_NS) {
                row.base = row.steps.removeFirst().first
            }
            if (row.end < row.full.length || row.steps.isNotEmpty()) behind = true
        }
        frame = nanos
        if (!behind) {
            last = 0L
            if (busy) busy = false
        }
    }

    private companion object {
        /** Answers already on screen once: kept past the chat screen, which is made anew on every visit. */
        val seen: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())
        /** How far behind the service the screen may fall before it speeds up. */
        const val LAG_S = 0.7f
        const val MIN_CPS = 45f
        const val MAX_CPS = 900f
        const val FADE_NS = 320_000_000L
    }
}

/**
 * What the list keeps in view while the assistant answers: the start of the text (the row above
 * it is [key]), or, once a tool makes something, the end of the chat, where that stands.
 */
class AnswerPin {
    /** The list follows the answer; any scroll of the reader's ends it. */
    var follow by mutableStateOf(false)
    var key: String? = null
    var ownScroll = false
    /** The newest message when the hold ended: already where it should be, not scrolled to. */
    var releasedFor: String? = null
    /** The newest live row of something being made that was already brought into view. */
    private var made: String? = null
    private var toEnd = false

    fun restart() {
        key = null
        made = null
        toEnd = false
        follow = true
    }

    /** True when the end of the chat is what is held, or a new made row is on its way in. */
    fun holdsEnd(listState: androidx.compose.foundation.lazy.LazyListState, rows: List<MessageUi>): Boolean {
        val newest = newestMade(rows)
        if (newest != null && newest != made) return true
        if (!toEnd) return false
        key = null
        listState.requestScrollToItem(0)
        return true
    }

    /** Slides [row] in like any message that arrives; a reader up in the history is left there. */
    suspend fun bringIn(row: String, listState: androidx.compose.foundation.lazy.LazyListState, atEnd: Boolean) {
        if (row == made) return
        if (!follow && !atEnd) { made = row; return }
        follow = true
        ownScroll = true
        try {
            com.alphamessenger.ui.chat.ScrollCoordinator.execute(listState, com.alphamessenger.ui.chat.ScrollIntent.Arrive)
        } finally {
            ownScroll = false
            made = row
            toEnd = true
        }
    }

    companion object {
        /** Live made rows always come first in [assistantRows]. */
        fun newestMade(rows: List<MessageUi>): String? = rows.firstOrNull()?.id?.takeIf { liveGenOf(it) != null }
    }
}

/** Brings each thing the assistant starts making into view. */
@Composable
fun MadeArrival(pin: AnswerPin, rows: List<MessageUi>, listState: androidx.compose.foundation.lazy.LazyListState, atEnd: Boolean) {
    val row = AnswerPin.newestMade(rows)
    androidx.compose.runtime.LaunchedEffect(row) { if (row != null) pin.bringIn(row, listState, atEnd) }
}


/** What is being made, if [id] is its live row. */
fun liveGenOf(id: String): GenKind? = id.takeIf { it.startsWith(LIVE_GEN) }
    ?.let { runCatching { GenKind.valueOf(it.removePrefix(LIVE_GEN).substringBefore(':')) }.getOrNull() }

/**
 * The model's reasoning, open to the side of the chat rather than in a box: while it thinks,
 * a few lines that scroll up and fade at both edges; after, one line "Thought for N s" a tap unfolds.
 */
@Composable
fun AssistantThinkingRow(t: AssistantThinkingUi, colors: AlphaColorScheme) {
    var open by rememberSaveable(t.live) { mutableStateOf(false) }
    val onlyName = !t.live && t.text.isBlank() && t.agent.isNotBlank()
    val hasText = t.text.isNotBlank()
    Column(
        Modifier
            .padding(start = 14.dp, end = 48.dp, top = 6.dp, bottom = 4.dp)
            .widthIn(max = 440.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(enabled = hasText && !t.live) { open = !open }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (t.agent.isNotBlank()) {
                Text(t.agent, color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!onlyName) {
                ThinkingMark(live = t.live, liveColor = colors.accent, doneColor = colors.textSecondary)
                val label = when {
                    t.connecting -> stringResource(R.string.assistant_connecting)
                    t.live -> stringResource(R.string.assistant_thinking_live, t.seconds)
                    else -> stringResource(R.string.assistant_thought, t.seconds.coerceAtLeast(1))
                }
                Text(
                    label, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    style = if (t.live) androidx.compose.ui.text.TextStyle(brush = shimmer(colors)) else androidx.compose.ui.text.TextStyle(color = colors.textSecondary),
                )
            }
            if (hasText && !t.live) {
                Text("›", color = colors.textMuted, fontSize = 15.sp, modifier = Modifier.rotate(if (open) 90f else 0f))
            }
        }
        if (hasText && (t.live || open)) {
            Row {
                if (t.live) {
                    // The newest lines only: the text rests on the bottom edge and leaves over the top.
                    Box(
                        Modifier.weight(1f).heightIn(max = LIVE_LINES_HEIGHT).clipToBounds()
                            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val edge = 18.dp.toPx().coerceAtMost(size.height / 3)
                                drawRect(Brush.verticalGradient(0f to Color.Transparent, edge / size.height to Color.Black, 1f - edge / size.height to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                            },
                    ) {
                        Box(Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true)) {
                            ReasoningLines(t.text.trim().takeLast(1500), colors)
                        }
                    }
                } else {
                    SelectionContainer(Modifier.weight(1f)) { ReasoningLines(t.text.trim().takeLast(20_000), colors) }
                }
            }
        }
    }
}

/** Five lines of reasoning text while it is written. */
private val LIVE_LINES_HEIGHT = 92.dp

/** One stop on the reasoning's line: a run of same-kind tool steps, or a paragraph of thought. */
private sealed interface ReasonItem {
    /** [found]: for searches, what came back, each "count host host…". */
    data class Steps(val mark: String, val parts: List<String>, val found: List<String> = emptyList()) : ReasonItem
    data class Thought(val text: String) : ReasonItem
}

/** The engine writes each tool step as its own line starting with a mark; neighbours of one kind merge. */
private fun reasonItems(text: String): List<ReasonItem> {
    val out = ArrayList<ReasonItem>()
    val prose = StringBuilder()
    fun flush() { prose.toString().trim().takeIf { it.isNotEmpty() }?.let { out += ReasonItem.Thought(it) }; prose.clear() }
    for (line in text.lines()) {
        val mark = STEP_MARKS.firstOrNull { line.startsWith(it) }
        if (mark == null) {
            if (line.isBlank()) flush() else prose.append(line).append('\n')
            continue
        }
        flush()
        val part = line.removePrefix(mark).trim()
        // A search's results join the search they answer.
        val result = mark == FOUND_MARK
        val group = if (result) SEARCH_MARK else mark
        val last = out.lastOrNull()
        out += if (last is ReasonItem.Steps && last.mark == group) {
            out.removeAt(out.lastIndex)
            if (result) last.copy(found = last.found + part) else last.copy(parts = last.parts + part)
        } else if (result) ReasonItem.Steps(group, emptyList(), listOf(part)) else ReasonItem.Steps(group, listOf(part))
    }
    flush()
    return out
}

private const val SEARCH_MARK = "🔎"
private const val FOUND_MARK = "🔍"
private val STEP_MARKS = listOf(SEARCH_MARK, FOUND_MARK, "🌐", "📄", "📡", "🧠", "🧹", "🎨", "🖼", "🧩", "🔊", "⚠")

/** Thought and tool steps hung on one thin line, each with its own mark. */
@Composable
private fun ReasoningLines(text: String, colors: AlphaColorScheme) {
    val items = reasonItems(text)
    Column {
        items.forEachIndexed { i, item ->
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                Column(Modifier.width(20.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(18.dp), contentAlignment = Alignment.Center) {
                        when (item) {
                            is ReasonItem.Steps -> androidx.compose.material3.Icon(stepIcon(item.mark), null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                            is ReasonItem.Thought -> Box(Modifier.size(5.dp).clip(CircleShape).background(colors.textMuted))
                        }
                    }
                    if (i < items.lastIndex) Box(Modifier.width(1.dp).weight(1f).background(colors.alphaBorder))
                }
                Box(Modifier.weight(1f).padding(start = 8.dp, bottom = if (i < items.lastIndex) 10.dp else 0.dp)) {
                    when (item) {
                        is ReasonItem.Steps -> StepLine(item, colors)
                        is ReasonItem.Thought -> Text(item.text, color = colors.textMuted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}

/** Searches as their queries; pages as their sites, each with a letter badge (no favicon is fetched). */
@Composable
private fun StepLine(s: ReasonItem.Steps, colors: AlphaColorScheme) {
    val ellipsis = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    when (s.mark) {
        SEARCH_MARK -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (s.found.isNotEmpty()) {
                val count = s.found.sumOf { it.substringBefore(' ').toIntOrNull() ?: 0 }
                val hosts = s.found.flatMap { it.substringAfter(' ', "").split(' ') }.filter { it.isNotBlank() }.distinct()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.assistant_found_pages, count, count),
                        color = colors.textSecondary, fontSize = 13.sp, maxLines = 1)
                    SiteBadges(hosts, colors)
                }
            }
            if (s.parts.isNotEmpty()) Text(
                s.parts.joinToString(" · "), color = colors.textMuted, fontSize = 12.sp, lineHeight = 16.sp,
                maxLines = if (s.found.isEmpty()) 2 else 1, overflow = ellipsis,
            )
        }
        "📄", "🌐" -> {
            val hosts = s.parts.map { runCatching { java.net.URI(it).host?.removePrefix("www.") }.getOrNull() ?: it }.distinct()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    if (s.mark == "📄") androidx.compose.ui.res.pluralStringResource(R.plurals.assistant_read_pages, s.parts.size, s.parts.size)
                    else hosts.take(2).joinToString(", ") + if (hosts.size > 2) " +${hosts.size - 2}" else "",
                    color = colors.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = ellipsis,
                )
                SiteBadges(hosts, colors)
            }
        }
        else -> Text(
            s.parts.joinToString(" · "), color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = ellipsis,
        )
    }
}

/** Overlapping round badges, one letter of each site; no icon is fetched from anywhere. */
@Composable
private fun SiteBadges(hosts: List<String>, colors: AlphaColorScheme) {
    val badges = hosts.take(4)
    if (badges.isEmpty()) return
    Box(Modifier.size(width = (22 + 15 * (badges.size - 1)).dp, height = 22.dp)) {
        badges.forEachIndexed { i, h ->
            Box(
                Modifier.padding(start = (15 * i).dp).size(22.dp).clip(CircleShape).background(siteColor(h)).border(1.5.dp, colors.bgPrimary, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(siteLetter(h), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The site's own name, past "www." and "m.": kinogo.bz → K. */
private fun siteLetter(host: String): String =
    host.removePrefix("www.").removePrefix("m.").firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"

/** One steady colour per site, so the same site looks the same in every answer. */
private fun siteColor(host: String): Color {
    val hue = (host.removePrefix("www.").hashCode().toLong() and 0xffffffffL) % 360
    return Color.hsl(hue.toFloat(), 0.55f, 0.42f)
}

private fun stepIcon(mark: String): androidx.compose.ui.graphics.vector.ImageVector = when (mark) {
    "🔎" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.Search
    "🌐" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.Language
    "📄" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.Description
    "📡" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.WifiTethering
    "🧠", "🧹" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.History
    "🔊" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.VolumeUp
    "⚠" -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.WarningAmber
    else -> com.alphamessenger.ui.icons.AlphaIcons.Outlined.Palette
}

/** A soft light that runs along the label while the model thinks. */
@Composable
private fun shimmer(colors: AlphaColorScheme): Brush {
    val run = rememberInfiniteTransition(label = "shimmer")
    val x by run.animateFloat(-300f, 900f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "x")
    return Brush.linearGradient(
        listOf(colors.textMuted, colors.textPrimary, colors.textMuted),
        start = Offset(x - 120f, 0f), end = Offset(x + 120f, 0f),
    )
}

/** A voice message on its way: bars that breathe while it is spoken. */
@Composable
fun AssistantVoicePlaceholder(colors: AlphaColorScheme) {
    val t = rememberInfiniteTransition(label = "voice")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    Row(
        Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp).clip(RoundedCornerShape(16.dp))
            .background(colors.msgIn).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(22) { i ->
            val phase = ((drift * 6f + i * 0.37f) % 1f)
            val h = 6f + 18f * kotlin.math.abs(kotlin.math.sin(phase * PI.toFloat()))
            Box(Modifier.size(width = 3.dp, height = h.dp).clip(RoundedCornerShape(2.dp)).background(colors.accent.copy(alpha = 0.85f)))
        }
        Text(stringResource(R.string.assistant_gen_voice), color = colors.textSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Puts [path] behind the chats, after a yes. */
@Composable
internal fun WallpaperDialog(path: String, colors: AlphaColorScheme, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val themeVm: com.alphamessenger.ui.theme.ThemeViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(R.string.assistant_set_wallpaper_q), color = colors.textPrimary) },
        text = { Text(stringResource(R.string.assistant_set_wallpaper_text), color = colors.textSecondary) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onClose()
                // The wallpaper is read by the image loader: it gets a plain copy.
                val dir = java.io.File(ctx.filesDir, "wallpapers").apply { mkdirs() }
                val out = java.io.File(dir, "ai_${System.currentTimeMillis()}.png")
                val ok = runCatching { com.alphamessenger.data.MediaVault.copyPlain(java.io.File(path), out) }.isSuccess
                if (ok) {
                    themeVm.setChatWallpaper(com.alphamessenger.ui.theme.ChatWallpaper.Gallery("gallery:${out.path}", "file://${out.path}"))
                    AssistantStore.log("", JournalEntry.Kind.ACT, "wallpaper", "")
                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.assistant_wallpaper_set), android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.assistant_set_wallpaper_yes), color = colors.accent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onClose) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
        },
    )
}

/** Relay changes offered by the assistant: applied only by the user's tap. */
@Composable
fun AssistantRelayCard(messageId: String, plan: RelayPlan, colors: AlphaColorScheme, onApply: (done: (Int) -> Unit) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val applied by AssistantStore.applied.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val done = messageId in applied
    Column(
        Modifier
            .padding(start = 12.dp, end = 48.dp, top = 4.dp, bottom = 4.dp)
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.bgSecondary)
            .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.assistant_relays_title), color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (plan.reason.isNotBlank()) Text(plan.reason, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        plan.add.forEach { RelayLine("+", stringResource(R.string.assistant_relays_add), it, OK, colors) }
        plan.enable.forEach { RelayLine("●", stringResource(R.string.assistant_relays_enable), it, OK, colors) }
        plan.disable.forEach { RelayLine("○", stringResource(R.string.assistant_relays_disable), it, colors.textMuted, colors) }
        plan.remove.forEach { RelayLine("✕", stringResource(R.string.assistant_relays_remove), it, ERR, colors) }
        if (plan.reconnect) RelayLine("↻", stringResource(R.string.assistant_relays_reconnect), "", colors.accent, colors)
        if (done) {
            Text("✓ " + stringResource(R.string.assistant_relays_applied), color = colors.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        } else {
            ErrorButton(stringResource(if (busy) R.string.assistant_relays_applying else R.string.assistant_relays_apply), colors, primary = true) {
                if (busy) return@ErrorButton
                busy = true
                onApply { failed ->
                    busy = false
                    if (failed > 0) android.widget.Toast.makeText(ctx, ctx.getString(R.string.assistant_relays_failed, failed), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@Composable
private fun RelayLine(mark: String, action: String, url: String, tint: Color, colors: AlphaColorScheme) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(mark, color = tint, fontSize = 13.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.widthIn(min = 14.dp))
        Text(
            if (url.isEmpty()) action else action + " · " + url.removePrefix("wss://").trimEnd('/'),
            color = colors.textPrimary, fontSize = 13.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

private val OK = Color(0xFF34C759)

/** A failed request: what happened, in words, and what to do about it. */
@Composable
fun AssistantErrorCard(
    e: AssistantError,
    colors: AlphaColorScheme,
    onRetry: () -> Unit,
    onSettings: () -> Unit,
) {
    var details by remember { mutableStateOf(false) }
    val (title, text) = errorWords(e)
    Column(
        Modifier
            .padding(start = 12.dp, end = 48.dp, top = 4.dp, bottom = 4.dp)
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ERR.copy(alpha = 0.12f))
            .border(1.dp, ERR.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⚠", color = ERR, fontSize = 14.sp)
            Text(title, color = ERR, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
            if (e.code > 0) {
                Text(
                    e.code.toString(), color = ERR, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(ERR.copy(alpha = 0.15f)).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
        Text(text, color = colors.textPrimary, fontSize = 13.5.sp, lineHeight = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErrorButton(stringResource(if (e.resume) R.string.assistant_continue else R.string.assistant_retry), colors, primary = true, onClick = onRetry)
            if (e.kind in SETTINGS_KINDS) ErrorButton(stringResource(R.string.assistant_open_settings), colors, primary = false, onClick = onSettings)
        }
        if (e.detail.isNotBlank()) {
            Text(
                stringResource(if (details) R.string.assistant_hide_answer else R.string.assistant_service_answer),
                color = colors.textMuted, fontSize = 12.sp,
                modifier = Modifier.clickable { details = !details },
            )
            if (details) SelectionContainer {
                Text(
                    e.detail, color = colors.textSecondary, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.bgSecondary).padding(8.dp),
                )
            }
        }
    }
}

private val SETTINGS_KINDS = setOf(
    AssistantError.Kind.BAD_KEY, AssistantError.Kind.NOT_FOUND, AssistantError.Kind.NOT_SET_UP,
    AssistantError.Kind.BAD_ADDRESS, AssistantError.Kind.UNSUPPORTED_MEDIA, AssistantError.Kind.TOR_DOWN,
)

@Composable
private fun ErrorButton(text: String, colors: AlphaColorScheme, primary: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (primary) Color.White else colors.textPrimary,
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (primary) colors.accent else colors.bgSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun errorWords(e: AssistantError): Pair<String, String> = when (e.kind) {
    AssistantError.Kind.NO_NETWORK -> stringResource(R.string.assistant_err_network) to stringResource(R.string.assistant_err_network_text)
    AssistantError.Kind.TIMEOUT -> stringResource(R.string.assistant_err_timeout) to stringResource(R.string.assistant_err_timeout_text)
    AssistantError.Kind.TOR_DOWN -> stringResource(R.string.assistant_err_tor) to stringResource(R.string.assistant_err_tor_text)
    AssistantError.Kind.BAD_REQUEST -> stringResource(R.string.assistant_err_bad_request) to
        (e.detail.takeIf { it.isNotBlank() } ?: stringResource(R.string.assistant_err_bad_request_text))
    AssistantError.Kind.BAD_KEY -> stringResource(R.string.assistant_err_key) to stringResource(R.string.assistant_err_key_text)
    AssistantError.Kind.NOT_FOUND -> stringResource(R.string.assistant_err_not_found) to stringResource(R.string.assistant_err_not_found_text)
    AssistantError.Kind.TOO_LARGE -> stringResource(R.string.assistant_err_too_large) to stringResource(R.string.assistant_err_too_large_text)
    AssistantError.Kind.RATE_LIMIT -> stringResource(R.string.assistant_err_rate) to
        (if (e.retryAfter > 0) stringResource(R.string.assistant_err_rate_wait, e.retryAfter) else stringResource(R.string.assistant_err_rate_text))
    AssistantError.Kind.SERVER -> stringResource(R.string.assistant_err_server) to stringResource(R.string.assistant_err_server_text)
    AssistantError.Kind.CUT_OFF -> stringResource(R.string.assistant_err_cut) to
        stringResource(if (e.resume) R.string.assistant_err_cut_resume else R.string.assistant_err_cut_text)
    AssistantError.Kind.EMPTY -> stringResource(R.string.assistant_err_empty) to stringResource(R.string.assistant_err_empty_text)
    AssistantError.Kind.REFUSED -> stringResource(R.string.assistant_err_refused) to stringResource(R.string.assistant_err_refused_text)
    AssistantError.Kind.UNSUPPORTED_MEDIA -> stringResource(R.string.assistant_err_media) to
        stringResource(if (e.detail == "voice") R.string.assistant_err_voice_text else R.string.assistant_err_media_text)
    AssistantError.Kind.NOT_SET_UP -> stringResource(R.string.assistant_err_setup) to stringResource(R.string.assistant_err_setup_text)
    AssistantError.Kind.BAD_ADDRESS -> stringResource(R.string.assistant_err_address) to stringResource(R.string.assistant_err_address_text)
}

/**
 * The quiet line under an answer: Copy and, on the newest answer, Regenerate;
 * then what the answer cost, as the service counted it.
 */
@Composable
fun AssistantAnswerFooter(chatId: String, f: com.alphamessenger.ui.chat.AssistantFooterUi, colors: AlphaColorScheme, onRegenerate: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val fill = if (f.newest) AssistantStore.contextFill.collectAsState().value[chatId.substringBefore('~')] else null
    Row(
        Modifier.padding(start = 10.dp, top = 1.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (f.answer.isNotBlank()) FooterAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.ContentCopy, stringResource(R.string.common_copy), colors) {
            clipboard.setText(androidx.compose.ui.text.AnnotatedString(f.answer))
            android.widget.Toast.makeText(ctx, ctx.getString(R.string.common_copied_to_clipboard), android.widget.Toast.LENGTH_SHORT).show()
        }
        if (f.newest) FooterAction(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Refresh, stringResource(R.string.assistant_regenerate), colors, onRegenerate)
        fill?.let { ContextRing(it, colors) }
        f.usage?.let { u ->
            Text(
                usageText(u), color = colors.textMuted, fontSize = 11.5.sp,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/** How full the context is; at a full ring the older messages get summarized. */
@Composable
private fun ContextRing(fill: Float, colors: AlphaColorScheme) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val percent = (fill * 100).toInt()
    val tint = if (fill >= 0.85f) colors.danger else colors.accent
    val track = colors.textMuted.copy(alpha = 0.25f)
    Row(
        Modifier.clip(RoundedCornerShape(12.dp))
            .clickable {
                android.widget.Toast.makeText(ctx, ctx.getString(R.string.assistant_context_fill, percent), android.widget.Toast.LENGTH_LONG).show()
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(track, style = Stroke(width = 2.dp.toPx()))
            if (fill > 0f) drawArc(tint, -90f, 360f * fill, useCenter = false, style = stroke)
        }
        Text("$percent%", color = colors.textMuted, fontSize = 11.5.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun FooterAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, colors: AlphaColorScheme, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(icon, label, tint = colors.textMuted, modifier = Modifier.size(16.dp))
    }
}

/** "1.2K in · 340 out", with the reasoning share when the service names it. */
@Composable
private fun usageText(u: TokenUsage): String {
    val base = stringResource(R.string.assistant_usage, tokens(u.input), tokens(u.output))
    return if (u.reasoning > 0) base + " · " + stringResource(R.string.assistant_usage_reasoning, tokens(u.reasoning)) else base
}

private fun tokens(n: Int): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000f)
    n >= 10_000 -> "${n / 1000}K"
    n >= 1_000 -> "%.1fK".format(n / 1000f)
    else -> n.toString()
}

/** Which chat has its assistant panel open: the button in the input row and the panel above it share it. */
private object AssistantPanel {
    var openFor by mutableStateOf<String?>(null)
}

/** In the input row of an assistant chat: opens the panel; shows how hard it thinks. */
@Composable
fun AssistantToolsButton(chatId: String, colors: AlphaColorScheme) {
    val profiles by AssistantStore.profiles.collectAsState()
    val p = profiles.firstOrNull { it.chatId == chatId } ?: return
    val open = AssistantPanel.openFor == chatId
    Row(
        Modifier.padding(start = 4.dp).height(32.dp).clip(RoundedCornerShape(16.dp))
            .background(colors.accent.copy(alpha = if (open) 0.26f else 0.14f))
            .clickable(onClickLabel = stringResource(R.string.assistant_panel)) { AssistantPanel.openFor = if (open) null else chatId }
            .padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        androidx.compose.material3.Icon(com.alphamessenger.ui.icons.AlphaIcons.Outlined.AutoAwesome, null, tint = colors.accent, modifier = Modifier.size(16.dp))
        if (!p.isCouncil) Text(
            stringResource(thinkingShort(p.thinking)), color = colors.accent,
            fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        )
        androidx.compose.material3.Icon(
            if (open) com.alphamessenger.ui.icons.AlphaIcons.Outlined.KeyboardArrowDown else com.alphamessenger.ui.icons.AlphaIcons.Outlined.KeyboardArrowUp,
            null, tint = colors.accent, modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Above the input of an assistant chat, while open: what it may do, changed in place.
 * Only real settings of the profile; drawing and speaking need no switch, it does them when asked.
 */
@Composable
fun AssistantToolsPanel(chatId: String, colors: AlphaColorScheme, onSettings: () -> Unit) {
    val profiles by AssistantStore.profiles.collectAsState()
    val p = profiles.firstOrNull { it.chatId == chatId }
    val open = p != null && AssistantPanel.openFor == chatId
    androidx.activity.compose.BackHandler(open) { AssistantPanel.openFor = null }
    androidx.compose.animation.AnimatedVisibility(
        visible = open,
        enter = androidx.compose.animation.expandVertically(expandFrom = Alignment.Bottom) + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Bottom) + androidx.compose.animation.fadeOut(),
    ) {
        if (p == null) return@AnimatedVisibility
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                .clip(shape).background(colors.bgSecondary).border(1.dp, colors.alphaBorder, shape)
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
        ) {
            if (p.isCouncil) {
                PanelLabel(stringResource(R.string.assistant_council_mode), colors)
                Segments(
                    listOf(stringResource(R.string.assistant_council_common_short), stringResource(R.string.assistant_council_each_short)),
                    if (p.eachOwn) 1 else 0, colors,
                ) { i -> AssistantStore.tune(p.id) { it.copy(eachOwn = i == 1) } }
            } else {
                PanelLabel(stringResource(R.string.assistant_thinking), colors)
                Segments(AssistantThinking.entries.map { stringResource(thinkingShort(it)) }, p.thinking.ordinal, colors) { i ->
                    val level = AssistantThinking.entries[i]
                    AssistantStore.tune(p.id) { it.copy(thinking = level) }
                    AssistantStore.log(p.name, JournalEntry.Kind.ACT, "thinking", level.name.lowercase())
                }
                Spacer(Modifier.height(6.dp))
                PermSwitch(p, AssistantPerm.WEB, com.alphamessenger.ui.icons.AlphaIcons.Outlined.Language, R.string.assistant_perm_web, colors)
                PanelSwitch(com.alphamessenger.ui.icons.AlphaIcons.Outlined.History, stringResource(R.string.assistant_memory_on), p.memory, colors) { on ->
                    AssistantStore.tune(p.id) { it.copy(memory = on) }
                }
                PermSwitch(p, AssistantPerm.THEMES, com.alphamessenger.ui.icons.AlphaIcons.Outlined.Palette, R.string.assistant_perm_themes, colors)
                PermSwitch(p, AssistantPerm.CONNECTION, com.alphamessenger.ui.icons.AlphaIcons.Outlined.WifiTethering, R.string.assistant_perm_connection, colors)
                val skills = when {
                    p.imageModel.isNotBlank() && p.ttsModel.isNotBlank() -> R.string.assistant_can_draw_speak
                    p.imageModel.isNotBlank() -> R.string.assistant_can_draw
                    p.ttsModel.isNotBlank() -> R.string.assistant_can_speak
                    else -> null
                }
                if (skills != null) Text(
                    stringResource(skills), color = colors.textMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
            }
            androidx.compose.material3.HorizontalDivider(Modifier.padding(top = 6.dp), thickness = 0.5.dp, color = colors.alphaBorder)
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                    .clickable { AssistantPanel.openFor = null; onSettings() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                androidx.compose.material3.Icon(com.alphamessenger.ui.icons.AlphaIcons.Outlined.Settings, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.assistant_settings_menu), color = colors.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                androidx.compose.material3.Icon(com.alphamessenger.ui.icons.AlphaIcons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PanelLabel(text: String, colors: AlphaColorScheme) {
    Text(
        text.uppercase(), color = colors.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
    )
}

@Composable
internal fun Segments(labels: List<String>, selected: Int, colors: AlphaColorScheme, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgTertiary).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (on) colors.accent else Color.Transparent)
                    .clickable { if (!on) onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = if (on) Color.White else colors.textSecondary,
                    fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PermSwitch(p: AssistantProfile, perm: AssistantPerm, icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, colors: AlphaColorScheme) {
    PanelSwitch(icon, stringResource(title), perm in p.perms, colors) { on ->
        AssistantStore.tune(p.id) { it.copy(perms = if (on) it.perms + perm else it.perms - perm) }
    }
}

@Composable
private fun PanelSwitch(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, on: Boolean, colors: AlphaColorScheme, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp)
            .toggleable(value = on, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.Icon(icon, null, tint = if (on) colors.accent else colors.textMuted, modifier = Modifier.size(20.dp))
        Text(title, color = colors.textPrimary, fontSize = 14.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textMuted, uncheckedTrackColor = colors.bgTertiary, uncheckedBorderColor = colors.alphaBorder,
            ),
        )
    }
}

internal fun thinkingShort(level: AssistantThinking): Int = when (level) {
    AssistantThinking.AUTO -> R.string.assistant_think_auto_short
    AssistantThinking.OFF -> R.string.assistant_think_off_short
    AssistantThinking.LOW -> R.string.assistant_think_low
    AssistantThinking.MEDIUM -> R.string.assistant_think_medium
    AssistantThinking.HIGH -> R.string.assistant_think_high
}

/** "Stop" under the composer while an answer is coming. */
@Composable
fun AssistantStopChip(colors: AlphaColorScheme, onStop: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "stop")
    val a by pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(colors.bgSecondary)
            .border(1.dp, colors.alphaBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onStop).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(9.dp).alpha(a).clip(RoundedCornerShape(2.dp)).background(colors.textPrimary))
        Text(stringResource(R.string.assistant_stop), color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Keeps the live label's seconds moving between stream updates. */
@Composable
fun rememberTicker(active: Boolean): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        while (active) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) }
    }
    return now
}
