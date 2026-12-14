package com.alphamessenger.ui.chat.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.ui.chat.text.MarkdownKind
import com.alphamessenger.ui.chat.text.Markup
import com.alphamessenger.ui.theme.AlphaColorScheme

/** A group member offered after "@". [token] is what lands in the text. */
data class MentionCandidate(val name: String, val avatarPath: String) {
    val token: String = name.trim().replace(Regex("\\s+"), "_")
        .filter { it.isLetterOrDigit() || it == '_' || it == '.' }.take(40)
}

/** "@que|" right before the cursor: the index of "@" and the typed part. */
fun mentionQuery(v: TextFieldValue): Pair<Int, String>? {
    if (!v.selection.collapsed) return null
    val before = v.text.substring(0, v.selection.start.coerceIn(0, v.text.length))
    val m = Regex("""(?:^|\s)@([\p{L}\p{N}_.]{0,40})$""").find(before) ?: return null
    val q = m.groupValues[1]
    return (before.length - q.length - 1) to q
}

/** Replace "@que" with "@Token " and put the cursor after it. */
fun insertMention(v: TextFieldValue, at: Int, c: MentionCandidate): TextFieldValue {
    val cursor = v.selection.start
    val ins = "@${c.token} "
    val text = v.text.substring(0, at) + ins + v.text.substring(cursor)
    return v.edited(text, TextRange(at + ins.length))
}

/** The styles of the platform field's "Formatting" menu, in their order. */
val FIELD_FORMATS = listOf(
    MarkdownKind.BOLD, MarkdownKind.ITALIC, MarkdownKind.UNDERLINE, MarkdownKind.STRIKETHROUGH,
    MarkdownKind.CODE, MarkdownKind.SPOILER, MarkdownKind.QUOTE, MarkdownKind.CODE_BLOCK, MarkdownKind.LINK,
)

private fun formatLabel(kind: MarkdownKind): Int = when (kind) {
    MarkdownKind.BOLD -> com.alphamessenger.R.string.format_bold
    MarkdownKind.ITALIC -> com.alphamessenger.R.string.format_italic
    MarkdownKind.UNDERLINE -> com.alphamessenger.R.string.format_underline
    MarkdownKind.STRIKETHROUGH -> com.alphamessenger.R.string.format_strike
    MarkdownKind.CODE -> com.alphamessenger.R.string.format_mono
    MarkdownKind.CODE_BLOCK -> com.alphamessenger.R.string.format_code_block
    MarkdownKind.SPOILER -> com.alphamessenger.R.string.format_spoiler
    MarkdownKind.LINK -> com.alphamessenger.R.string.format_link
    MarkdownKind.QUOTE -> com.alphamessenger.R.string.format_quote
}

@Composable
fun fieldFormatLabels(): List<String> = FIELD_FORMATS.map { androidx.compose.ui.res.stringResource(formatLabel(it)) }

/** Asks for a link's address; [onApply] gets it, or null to take the link off. */
@Composable
fun LinkDialog(current: String?, colors: AlphaColorScheme, onDismiss: () -> Unit, onApply: (String?) -> Unit) {
    var url by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(current ?: "https://") }
    val clean = url.trim()
    val valid = Regex("""https?://[^\s()\[\]]+\.[^\s()\[\]]+""").matches(clean)
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSecondary,
        title = { Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.format_link_title), color = colors.textPrimary) },
        text = {
            Column {
                Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.format_link_hint), color = colors.textSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.format_link_address)) },
                    isError = clean.length > 8 && !valid,
                    supportingText = if (clean.length > 8 && !valid) {
                        { Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.format_link_invalid)) }
                    } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (valid) onApply(clean) }),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary, unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent, focusedLabelColor = colors.accent, cursorColor = colors.accent,
                        unfocusedBorderColor = colors.textMuted, unfocusedLabelColor = colors.textMuted,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onApply(clean) }, enabled = valid) {
                Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.common_ok), color = if (valid) colors.accent else colors.textMuted)
            }
        },
        dismissButton = {
            Row {
                if (current != null) androidx.compose.material3.TextButton(onClick = { onApply(null) }) {
                    Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.format_link_remove), color = colors.danger)
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text(androidx.compose.ui.res.stringResource(com.alphamessenger.R.string.common_cancel), color = colors.textSecondary)
                }
            }
        },
    )
}

/** Members matching what follows "@", at most five. */
@Composable
fun MentionList(items: List<MentionCandidate>, colors: AlphaColorScheme, onPick: (MentionCandidate) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = if (items.isEmpty()) 0.dp else 4.dp)) {
        items.forEach { c ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(com.alphamessenger.ui.components.avatarInitial(c.name), color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (c.avatarPath.isNotBlank()) {
                        coil3.compose.AsyncImage(
                            model = java.io.File(c.avatarPath), contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(28.dp).clip(CircleShape),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(c.name, color = colors.textPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("@${c.token}", color = colors.textMuted, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Insert at the caret: the selection is replaced, the caret lands after the insert. */
internal fun TextFieldValue.insert(text: String): TextFieldValue {
    val start = minOf(selection.start, selection.end).coerceIn(0, this.text.length)
    val end = maxOf(selection.start, selection.end).coerceIn(0, this.text.length)
    val updated = this.text.substring(0, start) + text + this.text.substring(end)
    return edited(updated, TextRange(start + text.length))
}

/** Delete the character before the caret (or the selection), like ⌫ on the emoji panel. */
internal fun TextFieldValue.backspace(): TextFieldValue {
    val start = minOf(selection.start, selection.end).coerceIn(0, text.length)
    val end = maxOf(selection.start, selection.end).coerceIn(0, text.length)
    if (start != end) return edited(text.substring(0, start) + text.substring(end), TextRange(start))
    if (start == 0) return this
    // An emoji is several code units: deleting them one by one would leave half a character.
    val prev = text.offsetByCodePoints(start, -1)
    return edited(text.substring(0, prev) + text.substring(start), TextRange(prev))
}
