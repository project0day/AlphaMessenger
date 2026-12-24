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
            onPaper = { p -> withContext(Dispatchers.IO) { repaint(item, p) } },
            onCancel = {
                discardSheets(item)
                close()
            },
            onApply = { edited, photo ->
                if (!edited.isDirty && photo.uri == item.uri) {
                    discardSheets(item)
                    close()
                    return@PhotoEditorScreen
                }
                // Earlier sheets of this drawing are no longer needed; the one sent is kept.
                sheetDir(item)?.listFiles()?.forEach { if (Uri.fromFile(it) != photo.uri) it.delete() }
                store.add(edited.applyTo(photo))
                store.setCurrent(store.size - 1)
                close()
                onAdded()
            },
        )
    }
}

/** A white portrait page in its own draft directory, so an abandoned one is swept with the rest. */
private suspend fun blankSheet(context: Context): MediaDraftItem? {
    val dir = File(context.cacheDir, "${MediaDraftStore.DRAFT_DIR}/${System.currentTimeMillis()}").apply { mkdirs() }
    val file = File(dir, "drawing.png")
    if (!writeSheet(file, Paper.WHITE)) return null
    return MediaDraftFactory.fromUri(context, Uri.fromFile(file), MediaDraftItem.Source.CAMERA)
        .getOrNull()
        ?.copy(deleteAfterUse = true)
}

/** Every page of a drawing lives in the directory made for it. */
private fun sheetDir(item: MediaDraftItem): File? = item.uri.path?.let { File(it).parentFile }

private fun discardSheets(item: MediaDraftItem) {
    sheetDir(item)?.deleteRecursively()
}

/** A new page in [paper]: a fresh name, so the editor reads it again; the previous page goes. */
private fun repaint(item: MediaDraftItem, paper: Paper): Uri? {
    val dir = sheetDir(item) ?: return null
    val file = File(dir, "drawing_${System.nanoTime()}.png")
    if (!writeSheet(file, paper)) return null
    dir.listFiles()?.forEach { if (it != file) it.delete() }
    return Uri.fromFile(file)
}

private fun writeSheet(file: File, paper: Paper): Boolean {
    val page = Bitmap.createBitmap(SHEET_WIDTH, SHEET_HEIGHT, Bitmap.Config.ARGB_8888)
    val bottom = paper.bottom
    if (bottom == null) page.eraseColor(paper.top) else {
        val w = SHEET_WIDTH.toFloat()
        val h = SHEET_HEIGHT.toFloat()
        val (x1, y1) = when (paper.direction) {
            Paper.ACROSS -> w to 0f
            Paper.DIAGONAL -> w to h
            else -> 0f to h
        }
        val paint = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, x1, y1, paper.top, bottom, android.graphics.Shader.TileMode.CLAMP)
        }
        android.graphics.Canvas(page).drawRect(0f, 0f, w, h, paint)
    }
    val written = runCatching { file.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess
    page.recycle()
    return written
}

private const val SHEET_WIDTH = 1080
private const val SHEET_HEIGHT = 1440
