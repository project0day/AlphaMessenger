package com.alphamessenger.ui.chat

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.R
import com.alphamessenger.ui.components.OptionGroup
import com.alphamessenger.ui.components.OptionRow
import com.alphamessenger.ui.components.OptionSection
import com.alphamessenger.ui.theme.AlphaTheme

/**
 * Words that hide other people's messages in groups and channels (never in a
 * direct chat, never my own). Whole words, any case; kept on this phone only.
 */
object MessageFilters {
    private const val PREFS = "msg_filters"
    private const val KEY = "words"

    var words by mutableStateOf<List<String>>(emptyList())
        private set
    private var pattern: Regex? = null
    @Volatile private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        apply(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty())
    }

    fun set(ctx: Context, raw: String) {
        apply(raw)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, words.joinToString(", ")).apply()
    }

    private fun apply(raw: String) {
        words = raw.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(100)
        pattern = if (words.isEmpty()) null else Regex(
            "(?<![\\p{L}\\p{N}])(" + words.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE,
        )
    }

    /** Someone else's message that carries a filtered word. */
    fun hides(m: MessageUi): Boolean {
        val p = pattern ?: return false
        if (m.isOutgoing) return false
        return p.containsMatchIn(m.text) || m.mediaCaption?.let { p.containsMatchIn(it) } == true
    }
}

/** Privacy → "Message filter": the words, comma separated. */
@Composable
fun MessageFilterSetting() {
    val ctx = LocalContext.current
    val colors = AlphaTheme.colorScheme
    MessageFilters.load(ctx)
    var editing by remember { mutableStateOf(false) }
    val words = MessageFilters.words
    OptionSection(stringResource(R.string.msg_filter_title))
    OptionGroup {
        OptionRow(
            title = stringResource(R.string.msg_filter_words),
            subtitle = if (words.isEmpty()) stringResource(R.string.msg_filter_hint) else words.joinToString(", "),
            onClick = { editing = true },
        )
    }
    if (editing) {
        var text by remember { mutableStateOf(words.joinToString(", ")) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = colors.bgSecondary,
            title = { Text(stringResource(R.string.msg_filter_words), color = colors.textPrimary) },
            text = {
                Column {
                    Text(stringResource(R.string.msg_filter_hint), color = colors.textMuted, fontSize = 13.sp)
                    Box(
                        Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgTertiary)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        BasicTextField(
                            value = text, onValueChange = { text = it.take(2000) },
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 16.sp),
                            cursorBrush = SolidColor(colors.accent), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { MessageFilters.set(ctx, text); editing = false }) {
                    Text(stringResource(R.string.common_save), color = colors.accent)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { editing = false }) { Text(stringResource(R.string.common_cancel), color = colors.textMuted) }
            },
        )
    }
}
