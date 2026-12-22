package com.alphamessenger.ui.chat.v2

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.ActionMode
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.alphamessenger.R
import com.alphamessenger.ui.chat.text.MarkdownKind
import com.alphamessenger.ui.theme.AlphaColorScheme

/** The composer's platform text field: selection, its menu and scrolling are the system's own. */
class ComposerEditText(context: Context, attrs: AttributeSet?) : EditText(context, attrs) {
    internal var onSelection: (() -> Unit)? = null
    /** Set while the text is written from outside, so it is not echoed back. */
    internal var syncing = false
    internal var appliedColors: AlphaColorScheme? = null

    private val box = IntArray(6) { -1 }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (selStart != selEnd && !syncing) holdKeyboardUpdates() else releaseKeyboardUpdates()
        if (!syncing) onSelection?.invoke()
    }

    /*
     * The keyboard sets its capitals from the text before the selection start, so a
     * handle dragged upward flips them at every sentence it passes. A batch edit is the
     * platform's way to hold selection reports back from the keyboard: it stays open
     * while a range keeps moving and closes once it rests, sending one final report.
     */
    private var keyboardHeld = false
    private val releaseHold = Runnable { releaseKeyboardUpdates() }

    private fun holdKeyboardUpdates() {
        if (!keyboardHeld) { keyboardHeld = true; beginBatchEdit() }
        removeCallbacks(releaseHold)
        postDelayed(releaseHold, 300)
    }

    internal fun releaseKeyboardUpdates() {
        removeCallbacks(releaseHold)
        if (keyboardHeld) { keyboardHeld = false; endBatchEdit() }
    }

    /** Told whenever the field gains or loses focus. */
    internal var onFocus: ((Boolean) -> Unit)? = null

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        if (!focused) releaseKeyboardUpdates()
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        onFocus?.invoke(focused)
    }

    override fun onDetachedFromWindow() {
        releaseKeyboardUpdates()
        super.onDetachedFromWindow()
    }

    /**
     * Size limits and padding, applied only when they change. Each setter requests a
     * layout, and while one is pending the field defers the scroll that keeps a
     * dragged selection handle in view, so the drag would stall every frame.
     */
    internal fun applyBox(minH: Int, maxH: Int, left: Int, top: Int, right: Int, bottom: Int) {
        if (box[0] != minH) { box[0] = minH; minHeight = minH }
        if (box[1] != maxH) { box[1] = maxH; maxHeight = maxH }
        if (box[2] != left || box[3] != top || box[4] != right || box[5] != bottom) {
            box[2] = left; box[3] = top; box[4] = right; box[5] = bottom
            setPadding(left, top, right, bottom)
        }
    }

    // Typing replaces a selected range, so capitals are asked of the cursor only once
    // it is a single point again.
    override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? {
        val ic = super.onCreateInputConnection(outAttrs) ?: return null
        com.alphamessenger.util.IncognitoKeyboard.applyTo(outAttrs)
        return object : android.view.inputmethod.InputConnectionWrapper(ic, false) {
            override fun getCursorCapsMode(reqModes: Int): Int =
                if (selectionStart != selectionEnd) 0 else super.getCursorCapsMode(reqModes)
        }
    }

    // Connecting to the keyboard asks for a neighbouring editor (for "Next") by a focus
    // search that runs into Compose, which walks the whole screen: seconds, up to an
    // ANR. The field stands alone, so there is no neighbour to find.
    override fun focusSearch(direction: Int): android.view.View? =
        if (direction == FOCUS_UP || direction == FOCUS_DOWN) null else super.focusSearch(direction)

    /** Told when styles change without a text edit (format menu, pasted styling). */
    internal var onFormatsChanged: (() -> Unit)? = null

    // Pasted styling stays where the markers can carry it; any other look is dropped.
    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id != android.R.id.paste) return super.onTextContextMenuItem(id)
        val from = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val done = super.onTextContextMenuItem(id)
        text?.let { it.adoptPasted(from, selectionEnd.coerceAtLeast(from), appliedColors); onFormatsChanged?.invoke() }
        return done
    }

    internal fun value(): TextFieldValue {
        val t = text
        val sel = TextRange(selectionStart.coerceAtLeast(0), selectionEnd.coerceAtLeast(0))
        return if (t == null) TextFieldValue("", sel) else styledValue(t.toString(), t.formatRuns(), sel)
    }
}

private const val ID_FORMAT = 0x7A1000
private const val ID_REGULAR = 0x7A1101

/** A link being asked for: the range it goes on and the address already there. */
private data class LinkAsk(val start: Int, val end: Int, val current: String?)


/**
 * The app's text field on the platform's own widget: selection, its menu (with our
 * formatting entries), scrolling under a dragged handle and the scroll bar are the
 * system's. [value] is the truth; the field reports an edit through [onEdit] and a
 * selection move over the same text through [onSelect], and takes any change made
 * elsewhere (mention, format, emoji, draft, clear after send).
 */
@Composable
fun PlatformTextField(
    value: TextFieldValue,
    onEdit: (TextFieldValue) -> Unit,
    onSelect: (TextRange) -> Unit,
    hint: String,
    colors: AlphaColorScheme,
    textSizeSp: Float,
    lineHeightSp: Float,
    minHeight: Dp,
    maxHeight: Dp,
    padding: FieldPadding,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onTapped: () -> Unit = {},
    onMultiline: () -> Unit = {},
    /** A thin scroll bar at the right while the text is taller than the field. */
    scrollBar: Boolean = true,
    onField: (EditText?) -> Unit = {},
) {
    val density = LocalDensity.current
    val labels = fieldFormatLabels()
    val regularLabel = stringResource(R.string.format_regular)
    var linkAsk by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<LinkAsk?>(null) }
    val fieldRef = androidx.compose.runtime.remember { arrayOfNulls<ComposerEditText>(1) }
    val current = rememberUpdatedState(value)
    val edit = rememberUpdatedState(onEdit)
    val select = rememberUpdatedState(onSelect)
    val tapped = rememberUpdatedState(onTapped)
    val multiline = rememberUpdatedState(onMultiline)
    val field = rememberUpdatedState(onField)
    val currentLabels = rememberUpdatedState(labels to regularLabel)
    fun px(dp: Dp) = with(density) { dp.roundToPx() }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val et = (LayoutInflater.from(ctx).inflate(R.layout.composer_field, null) as ComposerEditText).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                if (Build.VERSION.SDK_INT >= 28) lineHeight = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, lineHeightSp, resources.displayMetrics).toInt()
                scrollBarSize = px(3.dp)
                isVerticalScrollBarEnabled = scrollBar
                // Only an edit carries text out. A selection move carries only the selection,
                // and only over the same text: one arriving after the text was replaced from
                // outside (sent, cleared) would otherwise bring the old text back.
                onSelection = {
                    val v = value()
                    val held = current.value
                    if (v.text == held.text && v.selection != held.selection) select.value(v.selection)
                }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        if (syncing || s == null) return
                        val held = current.value
                        if (s.toString() != held.text || s.formatRuns() != held.formatRuns()) edit.value(value())
                    }
                })
                onFormatsChanged = { if (!syncing) edit.value(value()) }
                fieldRef[0] = this
                // A tap, not a focus change: focus also returns on its own after a clear.
                setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_UP) tapped.value(); false }
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> if ((v as EditText).lineCount > 1) multiline.value() }
                // The styles sit in the selection menu's overflow, next to the system entries.
                customSelectionActionModeCallback = object : ActionMode.Callback {
                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean = true
                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                        val (names, regularName) = currentLabels.value
                        val shown = menu.findItem(ID_REGULAR) != null
                        if (selectionStart == selectionEnd) {
                            if (shown) { FIELD_FORMATS.indices.forEach { menu.removeItem(ID_FORMAT + it) }; menu.removeItem(ID_REGULAR) }
                            return true
                        }
                        if (!shown) {
                            FIELD_FORMATS.indices.forEach { i ->
                                menu.add(Menu.NONE, ID_FORMAT + i, 50 + i, styledLabel(names.getOrElse(i) { "" }, FIELD_FORMATS[i], appliedColors)).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                            }
                            menu.add(Menu.NONE, ID_REGULAR, 50 + FIELD_FORMATS.size, regularName).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                        }
                        return true
                    }
                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                        val s = minOf(selectionStart, selectionEnd)
                        val e = maxOf(selectionStart, selectionEnd)
                        val t = text ?: return false
                        when (val id = item.itemId) {
                            ID_REGULAR -> { t.clearFormats(s, e, appliedColors); onFormatsChanged?.invoke() }
                            else -> {
                                val kind = FIELD_FORMATS.getOrNull(id - ID_FORMAT) ?: return false
                                if (kind == MarkdownKind.LINK) {
                                    linkAsk = LinkAsk(s, e, t.linkAt(s, e))
                                    mode.finish()
                                } else {
                                    t.toggleFormat(kind, s, e, appliedColors)
                                    onFormatsChanged?.invoke()
                                }
                            }
                        }
                        return true
                    }
                    override fun onDestroyActionMode(mode: ActionMode) {}
                }
                field.value(this)
            }
            // Compose sets the minimum size of the view it hosts on every measure, which
            // requests a layout; the field would then defer the scroll that follows a
            // dragged selection handle. The holder takes those calls instead.
            android.widget.FrameLayout(ctx).apply {
                addView(et, android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        },
        onRelease = { fieldRef[0] = null; field.value(null) },
        update = { holder ->
            val et = holder.getChildAt(0) as ComposerEditText
            et.isEnabled = enabled
            if (et.hint?.toString() != hint) et.hint = hint
            et.applyBox(
                px(minHeight), px(maxHeight),
                px(padding.start), px(padding.top), px(padding.end), px(padding.bottom),
            )
            var restyle = false
            if (et.appliedColors != colors) {
                restyle = et.appliedColors != null && value.formatRuns().isNotEmpty()
                et.appliedColors = colors
                et.setTextColor(colors.textPrimary.toArgb())
                et.setHintTextColor(colors.textMuted.toArgb())
                et.highlightColor = colors.accent.copy(alpha = 0.35f).toArgb()
                if (Build.VERSION.SDK_INT >= 29) {
                    et.textCursorDrawable = GradientDrawable().apply { setColor(colors.accent.toArgb()); setSize(px(2.dp), 0) }
                    listOf(et.textSelectHandle, et.textSelectHandleLeft, et.textSelectHandleRight).forEachIndexed { i, d ->
                        val tinted = d?.mutate()?.apply { setTint(colors.accent.toArgb()) } ?: return@forEachIndexed
                        when (i) { 0 -> et.setTextSelectHandle(tinted); 1 -> et.setTextSelectHandleLeft(tinted); else -> et.setTextSelectHandleRight(tinted) }
                    }
                    val r = px(2.dp).toFloat()
                    et.verticalScrollbarThumbDrawable = GradientDrawable().apply { setColor(colors.textMuted.copy(alpha = 0.75f).toArgb()); cornerRadius = r }
                    et.verticalScrollbarTrackDrawable = GradientDrawable().apply { setColor(colors.textMuted.copy(alpha = 0.18f).toArgb()); cornerRadius = r }
                }
            }
            val len = value.text.length
            val runs = value.formatRuns()
            val shown = et.text
            if (restyle || shown?.toString() != value.text || shown.formatRuns() != runs) {
                et.syncing = true
                et.setText(styledText(value.text, runs, colors))
                et.setSelection(value.selection.start.coerceIn(0, len), value.selection.end.coerceIn(0, len))
                et.syncing = false
            } else if (et.selectionStart != value.selection.start || et.selectionEnd != value.selection.end) {
                et.syncing = true
                et.setSelection(value.selection.start.coerceIn(0, len), value.selection.end.coerceIn(0, len))
                et.syncing = false
            }
        },
    )
    linkAsk?.let { ask ->
        LinkDialog(
            current = ask.current,
            colors = colors,
            onDismiss = { linkAsk = null },
            onApply = { url ->
                linkAsk = null
                val et = fieldRef[0] ?: return@LinkDialog
                val t = et.text ?: return@LinkDialog
                val s = ask.start.coerceIn(0, t.length); val e = ask.end.coerceIn(s, t.length)
                if (url == null) t.removeFormat(MarkdownKind.LINK, s, e, et.appliedColors)
                else t.toggleFormat(MarkdownKind.LINK, s, e, et.appliedColors, url)
                et.onFormatsChanged?.invoke()
            },
        )
    }
}

/**
 * A [PlatformTextField] for a caller that keeps the marked text as a String: the field
 * shows it styled and hands back markers. A change made outside resets the cursor to the end.
 */
@Composable
fun MarkedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    colors: AlphaColorScheme,
    maxLines: Int,
    padding: FieldPadding,
    minHeight: Dp,
    modifier: Modifier = Modifier,
    textSizeSp: Float = 15f,
    lineHeightSp: Float = 20f,
    onField: (EditText?) -> Unit = {},
) {
    var held by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(styledFrom(value)) }
    val shown = if (held.marked() == value) held else styledFrom(value)
    PlatformTextField(
        value = shown,
        onEdit = { v ->
            held = v
            val marked = v.marked()
            if (marked != value) onValueChange(marked)
        },
        onSelect = { held = shown.copy(selection = it) },
        hint = hint,
        colors = colors,
        textSizeSp = textSizeSp,
        lineHeightSp = lineHeightSp,
        minHeight = minHeight,
        maxHeight = (maxLines * lineHeightSp).dp + padding.top + padding.bottom,
        padding = padding,
        modifier = modifier,
        scrollBar = false,
        onField = onField,
    )
}

/** Inner space of a [PlatformTextField], around its text. */
data class FieldPadding(val start: Dp, val top: Dp, val end: Dp, val bottom: Dp)

/** The chat composer's field: [BottomSurfaceState.textFieldValue] is its truth. */
@Composable
internal fun ComposerField(
    state: BottomSurfaceState,
    enabled: Boolean,
    hint: String,
    colors: AlphaColorScheme,
    twoRow: Boolean,
    maxHeight: Dp,
    onChange: (TextFieldValue) -> Unit,
    onTapped: () -> Unit,
    onMultiline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlatformTextField(
        value = state.textFieldValue,
        onEdit = onChange,
        // Straight into the state: a selection never touches the text the chat holds.
        onSelect = { state.textFieldValue = state.textFieldValue.copy(selection = it) },
        hint = hint,
        colors = colors,
        textSizeSp = 15f,
        lineHeightSp = 20f,
        minHeight = 44.dp,
        maxHeight = maxHeight,
        padding = FieldPadding(
            start = if (twoRow) 16.dp else 2.dp, top = 12.dp,
            end = if (twoRow) 18.dp else 4.dp, bottom = if (twoRow) 4.dp else 12.dp,
        ),
        modifier = modifier,
        enabled = enabled,
        onTapped = onTapped,
        onMultiline = onMultiline,
        onField = { state.field = it },
    )
}

/** Cursor into the field and the keyboard up. */
internal fun EditText.focusAndShowKeyboard(onRequested: (() -> Unit)? = null) {
    requestFocus()
    // A window without focus (still behind the lock screen, still coming back) has its
    // keyboard request dropped by the system, so the request waits for the focus.
    if (hasWindowFocus()) showKeyboardNow(onRequested)
    else viewTreeObserver.addOnWindowFocusChangeListener(object : ViewTreeObserver.OnWindowFocusChangeListener {
        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus) return
            viewTreeObserver.removeOnWindowFocusChangeListener(this)
            showKeyboardNow(onRequested)
        }
    })
}

private fun EditText.showKeyboardNow(onRequested: (() -> Unit)?) {
    post {
        val imm = context.getSystemService(InputMethodManager::class.java)
        if (isFocused && imm != null && !imm.showSoftInput(this, 0)) {
            // A refused request is cleared by cycling the focus once.
            clearFocus()
            requestFocus()
            imm.showSoftInput(this, 0)
        }
        onRequested?.invoke()
    }
}

/**
 * For a screen drawn over the chat in the chat's own window. On entry the field underneath
 * gives up the keyboard, or whatever is typed next lands in it unseen. On exit the screen's
 * own keyboard goes with it: its field leaves, but the window keeps the keyboard up.
 */
@Composable
internal fun TakeKeyboardFromBelow() {
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    DisposableEffect(view) {
        // Through the composition's own focus: a field blurred behind its back is the
        // one it hands focus back to on the next tap, wherever that tap lands.
        (view.rootView.findFocus() as? EditText)?.let { field ->
            field.hideKeyboard()
            focusManager.clearFocus(force = true)
        }
        onDispose {
            view.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
}

/** Keyboard down and the cursor out of the field. */
internal fun EditText.hideKeyboardAndBlur() {
    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    if (hasFocus()) clearFocus()
}

/** Keyboard down; the cursor stays where it is. */
internal fun EditText.hideKeyboard() {
    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
}
