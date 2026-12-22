package com.alphamessenger.ui.media.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alphamessenger.ui.media.draft.MediaDraftFactory
import com.alphamessenger.ui.media.draft.MediaDraftItem
import com.alphamessenger.ui.media.draft.MediaDraftStore
import com.alphamessenger.ui.theme.AlphaColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** "Drawing" asked for (the attach panel's action), answered by the chat screen. */
object SketchUi {
    var open by mutableStateOf(false)
}

/**
 * A drawing on a blank sheet: the photo editor's brush, emoji and stickers over a
 * white page. On Done the sheet joins the set like any photo, so caption, review
 * and sending stay the one media path.
 */
@Composable
fun SketchFlow(colors: AlphaColorScheme, store: MediaDraftStore, onAdded: () -> Unit) {
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<MediaDraftItem?>(null) }
    LaunchedEffect(Unit) {
        sheet = withContext(Dispatchers.IO) { blankSheet(context) }
        if (sheet == null) SketchUi.open = false
    }
    val item = sheet ?: return
    val close = { SketchUi.open = false }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = true,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        com.alphamessenger.ui.chat.map.FullscreenDialogWindow(darkIcons = false)
        PhotoEditorScreen(
            item = item,
            colors = colors,
            sketch = true,
            onCancel = {
                MediaDraftStore.cleanupTemporaries(context, listOf(item))
                close()
            },
            onApply = { edited, photo ->
                if (!edited.isDirty && photo.uri == item.uri) {
                    MediaDraftStore.cleanupTemporaries(context, listOf(item))
                    close()
                    return@PhotoEditorScreen
                }
                // A crop returns its own file: the blank sheet is then no longer needed.
                if (photo.uri != item.uri) MediaDraftStore.cleanupTemporaries(context, listOf(item))
                store.add(edited.applyTo(photo))
                store.setCurrent(store.size - 1)
                close()
                onAdded()
            },
        )
    }
}

/** A white portrait page in the draft directory, so an abandoned one is swept with the rest. */
private suspend fun blankSheet(context: Context): MediaDraftItem? {
    val dir = File(context.cacheDir, "${MediaDraftStore.DRAFT_DIR}/${System.currentTimeMillis()}").apply { mkdirs() }
    val file = File(dir, "drawing.png")
    val page = Bitmap.createBitmap(SHEET_WIDTH, SHEET_HEIGHT, Bitmap.Config.ARGB_8888)
    page.eraseColor(android.graphics.Color.WHITE)
    val written = runCatching { file.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess
    page.recycle()
    if (!written) return null
    return MediaDraftFactory.fromUri(context, Uri.fromFile(file), MediaDraftItem.Source.CAMERA)
        .getOrNull()
        ?.copy(deleteAfterUse = true)
}

private const val SHEET_WIDTH = 1080
private const val SHEET_HEIGHT = 1440
