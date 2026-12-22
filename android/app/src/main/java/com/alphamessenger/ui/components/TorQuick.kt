package com.alphamessenger.ui.components

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alphamessenger.R
import com.alphamessenger.data.EmbeddedTor
import com.alphamessenger.ui.theme.AlphaTheme
import kotlinx.coroutines.launch

/** Whether the Tor quick button sits on the chat list. On by default. */
object TorButtonPref {
    private const val PREFS = "ui_prefs"
    private const val KEY = "tor_button"
    var visible by mutableStateOf(true)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        visible = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun set(ctx: Context, value: Boolean) {
        visible = value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

/** Tor's onion: two layers around a core, with a sprout. One mark for every Tor place. */
val OnionVector: ImageVector by lazy {
    fun stroke(b: ImageVector.Builder, width: Float, d: String) = b.addPath(
        pathData = addPathNodes(d),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    ImageVector.Builder("Onion", 24.dp, 24.dp, 24f, 24f).apply {
        stroke(this, 1.7f, "M12 6.4C10.3 8.3 5.2 10.2 5.2 15c0 3.6 3 6.2 6.8 6.2s6.8-2.6 6.8-6.2c0-4.8-5.1-6.7-6.8-8.6z")
        stroke(this, 1.5f, "M12 9.4c-1.1 1.4-3.7 2.8-3.7 5.8 0 2.2 1.6 3.6 3.7 3.6s3.7-1.4 3.7-3.6c0-3-2.6-4.4-3.7-5.8z")
        stroke(this, 1.7f, "M12 6.4V4.4")
        stroke(this, 1.5f, "M12 4.4c0.5-1.3 1.6-2 3.1-2-0.3 1.4-1.6 2.1-3.1 2z")
        addPath(
            pathData = addPathNodes("M12 12.4c-0.7 0.9-1.5 1.7-1.5 2.9 0 0.9 0.7 1.5 1.5 1.5s1.5-0.6 1.5-1.5c0-1.2-0.8-2-1.5-2.9z"),
            fill = SolidColor(Color.Black),
        )
    }.build()
}

@Composable
fun OnionIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Icon(OnionVector, contentDescription = null, tint = color, modifier = modifier.size(size))
}

/** Private mode as the current process runs it: on, connecting, off. */
@Composable
fun torIndicatorColor(): Color {
    val colors = AlphaTheme.colorScheme
    val state by EmbeddedTor.state.collectAsState()
    val on by EmbeddedTor.enabled.collectAsState()
    return when {
        !on -> colors.danger
        state == EmbeddedTor.State.ON -> colors.success
        else -> colors.warning
    }
}

/** Tap → confirm → private mode switches at once (the core's net switch reroutes live). */
@Composable
fun TorQuickButton(setCore: suspend (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val tint = torIndicatorColor()
    var confirm by remember { mutableStateOf(false) }
    val label = stringResource(R.string.tor_quick_cd)
    IconButton(onClick = { confirm = true }, modifier = modifier.semantics { contentDescription = label }) {
        OnionIcon(tint, 24.dp)
    }
    if (confirm) {
        TorToggleDialog(
            enable = !EmbeddedTor.enabled.value,
            setCore = setCore,
            onDismiss = { confirm = false },
        )
    }
}

/** Asks before switching private mode; on confirm switches it. */
@Composable
fun TorToggleDialog(enable: Boolean, setCore: suspend (Boolean) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val colors = AlphaTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSecondary,
        title = { Text(stringResource(if (enable) R.string.tor_quick_on_title else R.string.tor_quick_off_title), color = colors.textPrimary) },
        text = { Text(stringResource(R.string.tor_quick_body), color = colors.textSecondary) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                // Not this dialog's scope: it is gone the moment the dialog closes.
                EmbeddedTor.scope.launch { runCatching { applyTorSetting(ctx, enable, setCore) } }
            }) { Text(stringResource(if (enable) R.string.tor_quick_enable else R.string.tor_quick_disable), color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel), color = colors.textSecondary) }
        },
    )
}

/** One place that switches private mode: core setting, Kotlin mirror, the Tor itself. */
suspend fun applyTorSetting(ctx: Context, enabled: Boolean, setCore: suspend (Boolean) -> Unit) {
    setCore(enabled)
    com.alphamessenger.data.NetworkPrivacyPrefs(ctx.applicationContext).torEnabled = enabled
    if (enabled) EmbeddedTor.start(ctx) else EmbeddedTor.stop(ctx)
}
