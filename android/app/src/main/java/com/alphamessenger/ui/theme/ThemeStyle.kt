package com.alphamessenger.ui.theme

import android.content.Context
import com.alphamessenger.ui.chat.ChatPanels
import com.alphamessenger.ui.components.GlassPrefs

/**
 * The shape and glass half of a theme: bubbles, message text and the chat's
 * panels. Every field is optional; a missing one leaves the user's own setting.
 * Put on once when the theme is put on, so the sliders stay the user's after.
 */
data class ThemeStyle(
    val radius: Float? = null,
    val tailBottom: Boolean? = null,
    val textScale: Float? = null,
    /** "frost" | "dim" | "solid". */
    val glass: String? = null,
    val floating: Boolean? = null,
    val blur: Float? = null,
    val panelOpacity: Float? = null,
    val haze: Float? = null,
    val menuOpacity: Float? = null,
) {
    val isEmpty: Boolean get() = this == ThemeStyle()

    /** Link and storage form: "r12,tb,x1.1,gfrost,f1,b18,o0.55,h0.8,m0.6". */
    fun encode(): String = listOfNotNull(
        radius?.let { "r" + num(it) },
        tailBottom?.let { if (it) "tb" else "tt" },
        textScale?.let { "x" + num(it) },
        glass?.let { "g$it" },
        floating?.let { "f" + if (it) "1" else "0" },
        blur?.let { "b" + num(it) },
        panelOpacity?.let { "o" + num(it) },
        haze?.let { "h" + num(it) },
        menuOpacity?.let { "m" + num(it) },
    ).joinToString(",")

    /** Puts the glass and panel fields on, as their Appearance settings would (bubbles and text are the theme store's). */
    fun applyPanels(ctx: Context) {
        glass?.let { GlassPrefs.setMode(ctx, it) }
        ChatPanels.load(ctx)
        if (floating != null || blur != null || panelOpacity != null || haze != null) ChatPanels.set(
            ctx,
            floating = floating ?: ChatPanels.floating, blur = blur ?: ChatPanels.blur,
            haze = haze ?: ChatPanels.haze, opacity = panelOpacity ?: ChatPanels.opacity,
        )
        menuOpacity?.let { ChatPanels.setMenuOpacity(ctx, it) }
    }

    companion object {
        val RADIUS = BUBBLE_RADIUS_MIN..BUBBLE_RADIUS_MAX
        val TEXT = MSG_FONT_MIN..MSG_FONT_MAX
        val BLUR = 4f..32f
        val OPACITY = 0.2f..0.9f
        val HAZE = 0f..1f
        val MENU = 0.3f..1f
        val GLASS = setOf("frost", "dim", "solid")

        private fun num(f: Float) = "%.2f".format(java.util.Locale.ROOT, f).trimEnd('0').trimEnd('.')

        /** Unknown or out-of-range parts are dropped one by one; the rest still comes. */
        fun decode(s: String?): ThemeStyle? {
            if (s.isNullOrBlank() || s.length > 120) return null
            var st = ThemeStyle()
            for (part in s.split(',')) {
                if (part.isEmpty()) continue
                val v = part.drop(1)
                fun f(range: ClosedFloatingPointRange<Float>) = v.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(range)
                st = when (part[0]) {
                    'r' -> st.copy(radius = f(RADIUS))
                    't' -> st.copy(tailBottom = when (v) { "b" -> true; "t" -> false; else -> null })
                    'x' -> st.copy(textScale = f(TEXT))
                    'g' -> st.copy(glass = v.takeIf { it in GLASS })
                    'f' -> st.copy(floating = when (v) { "1" -> true; "0" -> false; else -> null })
                    'b' -> st.copy(blur = f(BLUR))
                    'o' -> st.copy(panelOpacity = f(OPACITY))
                    'h' -> st.copy(haze = f(HAZE))
                    'm' -> st.copy(menuOpacity = f(MENU))
                    else -> st
                }
            }
            return st.takeIf { !it.isEmpty }
        }

        /** What is set now in Appearance, for a theme made by hand to carry it. */
        fun current(ctx: Context, radius: Float, tailBottom: Boolean, textScale: Float, dark: Boolean): ThemeStyle {
            GlassPrefs.load(ctx)
            ChatPanels.load(ctx)
            return ThemeStyle(
                radius = radius, tailBottom = tailBottom, textScale = textScale,
                glass = GlassPrefs.mode, floating = ChatPanels.floating, blur = ChatPanels.blur,
                panelOpacity = ChatPanels.opacity, haze = ChatPanels.haze, menuOpacity = ChatPanels.menuOpacity(dark),
            )
        }
    }
}
