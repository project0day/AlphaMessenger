package com.alphamessenger.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** The colour one screen asks for under the navigation buttons; null = the screen colour. */
@Stable
class NavScrimSlot {
    internal var color by mutableStateOf<Color?>(null)
}

private val LocalNavScrimSlot = staticCompositionLocalOf<NavScrimSlot?> { null }

/**
 * A screen with its own strip under the navigation buttons. The strip belongs to the
 * screen's layer, so it slides and fades with it in a transition instead of appearing
 * on its own once the screen it replaced has left.
 */
@Composable
fun ScreenWithNavScrim(content: @Composable () -> Unit) {
    val slot = remember { NavScrimSlot() }
    val base = LocalAlphaColorScheme.current.bgBottom
    Box(Modifier.fillMaxSize(), propagateMinConstraints = true) {
        CompositionLocalProvider(LocalNavScrimSlot provides slot) { content() }
        NavigationBarScrim({ slot.color ?: base }, Modifier.matchParentSize())
    }
}

/**
 * What the current screen draws under the navigation buttons; [Color.Transparent] =
 * the screen draws there itself. Outside a [ScreenWithNavScrim] it goes to the window.
 */
@Composable
fun NavigationBarColor(color: Color) {
    val slot = LocalNavScrimSlot.current
    DisposableEffect(slot, color) {
        if (slot != null) {
            slot.color = color
            onDispose { slot.color = null }
        } else {
            val owner = Any()
            SystemBars.requestNav(owner, color)
            onDispose { SystemBars.releaseNav(owner) }
        }
    }
}

/** While shown, the screens of a navigation host draw their own strips (not the window). */
@Composable
fun ScreensDrawNavScrim() {
    DisposableEffect(Unit) {
        val owner = Any()
        SystemBars.attachScreenHost(owner)
        onDispose { SystemBars.detachScreenHost(owner) }
    }
}
