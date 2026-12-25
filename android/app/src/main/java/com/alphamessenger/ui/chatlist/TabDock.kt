package com.alphamessenger.ui.chatlist

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import com.alphamessenger.ui.theme.bgBottom
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alphamessenger.ui.theme.AlphaColorScheme
import com.alphamessenger.ui.components.glassPanel

/*
 * The floating tab dock: tabs in one rounded capsule (like the message field)
 * with the screen's main action as a round button beside it. Everything under
 * it stays visible; scrolling down hides it, scrolling up brings it back.
 * Bottom (default) or top, auto-hide and labels are settings.
 */

/** Tab dock settings (Appearance → Tab bar). */
object TabDockPrefs {
    private const val PREFS = "ui_prefs"
    var top by mutableStateOf(false)
        private set
    var autoHide by mutableStateOf(true)
        private set
    var labels by mutableStateOf(true)
        private set
    /** Thin lines between the rows of the lists (off: a cleaner, airier list). */
    var dividers by mutableStateOf(false)
        private set
    /** Tabs taken off the dock (names of [ChatListViewModel.BottomTab]); Chats always stays. */
    var hiddenTabs by mutableStateOf(emptySet<String>())
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        top = p.getBoolean("dock_top", false)
        autoHide = p.getBoolean("dock_autohide", true)
        labels = p.getBoolean("dock_labels", true)
        dividers = p.getBoolean("list_dividers", false)
        hiddenTabs = p.getStringSet("dock_hidden", emptySet()).orEmpty().toSet()
    }

    fun setTop(ctx: Context, v: Boolean) { top = v; save(ctx, "dock_top", v) }
    fun setAutoHide(ctx: Context, v: Boolean) { autoHide = v; save(ctx, "dock_autohide", v) }
    fun setLabels(ctx: Context, v: Boolean) { labels = v; save(ctx, "dock_labels", v) }
    fun setDividers(ctx: Context, v: Boolean) { dividers = v; save(ctx, "list_dividers", v) }

    fun setTabShown(ctx: Context, tab: ChatListViewModel.BottomTab, shown: Boolean) {
        if (tab == ChatListViewModel.BottomTab.CHATS) return
        hiddenTabs = if (shown) hiddenTabs - tab.name else hiddenTabs + tab.name
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("dock_hidden", hiddenTabs).apply()
    }

    fun shows(tab: ChatListViewModel.BottomTab) = tab.name !in hiddenTabs

    private fun save(ctx: Context, key: String, v: Boolean) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, v).apply()
}

/** Room the lists leave at their start: they run under the frosted header. */
val LocalListTopInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The list under the bottom dock, blurred behind its capsule. */
val LocalDockHaze = androidx.compose.runtime.compositionLocalOf<com.alphamessenger.ui.components.GlassState?> { null }

/** Room the lists leave at their end so the last row is not under the dock. */
val LocalDockInset = compositionLocalOf { 0.dp }

class DockTab(
    val key: ChatListViewModel.BottomTab,
    val icon: ImageVector,
    val label: String,
    val badge: Int = 0,
)

/** What the round button does on the current tab. */
class DockAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Height the bottom dock takes, system navigation bar included. */
@Composable
fun dockInset(): Dp {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return if (TabDockPrefs.top) nav + 88.dp else nav + (if (TabDockPrefs.labels) 64.dp else 56.dp) + 26.dp
}

/**
 * Where the swipeable tab pages are right now: page index plus the fraction
 * of the swipe (2.4 = 40% of the way from the 3rd tab to the 4th). The dock
 * highlights from it frame by frame, so it moves WITH the finger instead of
 * switching once the swipe settles. null = no pager: follow the selected tab.
 */
val LocalTabPosition = androidx.compose.runtime.compositionLocalOf<(() -> Float)?> { null }

@Composable
fun TabPill(
    tabs: List<DockTab>,
    selected: ChatListViewModel.BottomTab,
    onSelect: (ChatListViewModel.BottomTab) -> Unit,
    colors: AlphaColorScheme,
    modifier: Modifier = Modifier,
    /** How far the capsule is drawn in to its right end: 0 = whole, 1 = the round button's size. */
    fold: () -> Float = { 0f },
) {
    val ctx = LocalContext.current
    val labels = TabDockPrefs.labels
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier
            .foldToEnd(fold)
            .clip(shape)
            .then(
                LocalDockHaze.current?.let { haze ->
                    Modifier.glassPanel(haze, shape, tint = colors.bgSecondary.copy(alpha = 0.55f), backdrop = colors.bgPrimary, blur = 22.dp)
                } ?: Modifier.background(colors.bgSecondary.copy(alpha = 0.5f))
            )
            .border(1.dp, colors.alphaBorder, shape)
            .height(if (labels) 64.dp else 56.dp)
            .keepWidth(fold)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val position = LocalTabPosition.current
        tabs.forEach { t ->
            val on = t.key == selected
            val animBg by animateColorAsState(if (on) colors.accent.copy(alpha = 0.15f) else Color.Transparent, label = "tabBg")
            val animFg by animateColorAsState(if (on) colors.accent else colors.textMuted, label = "tabFg")
            // With the pages: 1 on this tab, falling to 0 one page away.
            val near = position?.let { (1f - kotlin.math.abs(it() - t.key.ordinal)).coerceIn(0f, 1f) }
            val bg = if (near != null) colors.accent.copy(alpha = 0.15f * near) else animBg
            val fg = if (near != null) androidx.compose.ui.graphics.lerp(colors.textMuted, colors.accent, near) else animFg
            Column(
                Modifier
                    .weight(1f)
                    .height(if (labels) 52.dp else 44.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(bg)
                    .clickable {
                        if (!on) com.alphamessenger.util.Haptics.tick(ctx)
                        onSelect(t.key)
                    }
                    .semantics { role = Role.Tab; this.selected = on; contentDescription = t.label },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box {
                    Icon(t.icon, null, tint = fg, modifier = Modifier.size(24.dp))
                    if (t.badge > 0) {
                        val txt = if (t.badge > 99) "99+" else t.badge.toString()
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 8.dp, y = (-1).dp)
                                .heightIn(min = 16.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(txt, color = colors.bgPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 9.sp)
                        }
                    }
                }
                if (labels) Text(t.label, color = fg, fontSize = 10.5.sp, maxLines = 1, lineHeight = 12.sp)
            }
        }
    }
}

/** Takes only the right part of its width as [fold] grows, down to a round button's. */
private fun Modifier.foldToEnd(fold: () -> Float) = layout { measurable, constraints ->
    val f = fold().coerceIn(0f, 1f)
    val full = constraints.maxWidth
    val w = if (f == 0f) full else androidx.compose.ui.util.lerp(full, 60.dp.roundToPx().coerceAtMost(full), f)
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(full, p.height) { p.place(full - w, 0) }
}

/** The tabs keep their places at full width while the capsule closes over them, and fade out. */
private fun Modifier.keepWidth(fold: () -> Float) = this
    .layout { measurable, constraints ->
        val f = fold().coerceIn(0f, 1f)
        val end = 60.dp.roundToPx()
        val full = if (f >= 1f || constraints.maxWidth <= end) constraints.maxWidth
            else ((constraints.maxWidth - end * f) / (1f - f)).toInt()
        val p = measurable.measure(constraints.copy(minWidth = full, maxWidth = full))
        layout(constraints.maxWidth, p.height) { p.placeWithLayer(constraints.maxWidth - full, 0) { alpha = (1f - f * 1.7f).coerceIn(0f, 1f) } }
    }

@Composable
fun DockFab(action: DockAction, colors: AlphaColorScheme, modifier: Modifier = Modifier) {
    Box(
        modifier

            .size(60.dp)
            .clip(CircleShape)
            .background(colors.accent)
            .clickable(onClick = action.onClick)
            .semantics { role = Role.Button; contentDescription = action.label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(action.icon, null, tint = colors.bgPrimary, modifier = Modifier.size(26.dp))
    }
}

/**
 * The bottom dock: capsule + round button. Scrolling down draws the capsule into the button,
 * which stays; scrolling up lets it out again.
 */
@Composable
fun BottomTabDock(
    visible: Boolean,
    tabs: List<DockTab>,
    selected: ChatListViewModel.BottomTab,
    onSelect: (ChatListViewModel.BottomTab) -> Unit,
    action: DockAction?,
    colors: AlphaColorScheme,
    modifier: Modifier = Modifier,
) {
    // The dock's haze reaches under the navigation buttons: no scrim over it.
    if (visible) com.alphamessenger.ui.theme.NavigationBarColor(androidx.compose.ui.graphics.Color.Transparent)
    // 0 = the capsule stands whole, 1 = it is inside the button.
    val fold = androidx.compose.animation.core.animateFloatAsState(
        if (visible) 0f else 1f, spring(dampingRatio = if (visible) 0.8f else 1f, stiffness = 340f, visibilityThreshold = 0.001f), label = "dockFold",
    )
    val gone by remember { androidx.compose.runtime.derivedStateOf { fold.value > 0.995f } }
    androidx.compose.ui.layout.Layout(
        modifier = modifier.fillMaxWidth()
            // A haze under the dock and the navigation buttons: the list fades out, no band.
            .drawBehind {
                val a = (1f - fold.value).coerceIn(0f, 1f)
                if (a > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to colors.bgBottom.copy(alpha = 0f), 0.55f to colors.bgBottom.copy(alpha = 0.6f * a), 1f to colors.bgBottom.copy(alpha = 0.9f * a)))
            }
            .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp, top = 12.dp),
        content = {
            Box(Modifier.layoutId("pill")) { if (!gone) TabPill(tabs, selected, onSelect, colors, fold = { fold.value }) }
            Box(Modifier.layoutId("button")) {
                // Swells a little as the capsule goes in or comes out.
                if (action != null) DockFab(action, colors, Modifier.graphicsLayer {
                    val f = fold.value.coerceIn(0f, 1f)
                    val s = 1f + 0.1f * kotlin.math.sin(Math.PI.toFloat() * f)
                    scaleX = s; scaleY = s
                })
            }
        },
    ) { measurables, constraints ->
        val button = measurables.first { it.layoutId == "button" }.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val gap = if (button.width > 0) 10.dp.roundToPx() else 0
        val pill = measurables.first { it.layoutId == "pill" }
            .measure(androidx.compose.ui.unit.Constraints.fixedWidth((constraints.maxWidth - button.width - gap).coerceAtLeast(0)))
        val h = maxOf((if (TabDockPrefs.labels) 64.dp else 56.dp).roundToPx(), button.height)
        layout(constraints.maxWidth, h) {
            // The capsule's right end travels to the button's centre line and under it.
            val slide = ((button.width + gap) * fold.value.coerceIn(0f, 1f)).toInt()
            if (pill.height > 0) pill.place(slide, (h - pill.height) / 2)
            button.place(constraints.maxWidth - button.width, (h - button.height) / 2, 1f)
        }
    }
}

/** The top variant: the capsule under the title; folds away on scroll down. */
@Composable
fun TopTabDock(
    visible: Boolean,
    tabs: List<DockTab>,
    selected: ChatListViewModel.BottomTab,
    onSelect: (ChatListViewModel.BottomTab) -> Unit,
    colors: AlphaColorScheme,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(200)) + fadeOut(tween(140)),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDockHaze provides null) {
            TabPill(tabs, selected, onSelect, colors, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp))
        }
    }
}

/** Top variant's lone round button, bottom-right. */
@Composable
fun FloatingDockAction(visible: Boolean, action: DockAction?, colors: AlphaColorScheme, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible && action != null,
        modifier = modifier,
        enter = scaleIn(spring(dampingRatio = 0.45f, stiffness = 500f), initialScale = 0.4f) + fadeIn(),
        exit = scaleOut(tween(160), targetScale = 0.4f) + fadeOut(tween(160)),
    ) {
        if (action != null) DockFab(action, colors, Modifier.navigationBarsPadding().padding(20.dp))
    }
}
