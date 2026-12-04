package com.alphamessenger.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.io.File

/**
 * Photo backgrounds, decoded once off the main thread and kept for the process: a chat
 * draws its background from the first frame, as the window's own drawable would. An
 * image loaded per screen leaves the first frames of the open transition without a
 * background, and the screen below shows through everything else.
 */
object WallpaperImages {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceAtLeast(16 shl 20),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private val pending = HashMap<String, Deferred<ImageBitmap?>>()

    /** The file's stamp is in the key: a background replaced under the same name is decoded again. */
    private fun key(w: ChatWallpaper.Gallery): String {
        val uri = Uri.parse(w.uri)
        val stamp = if (uri.scheme == "file") uri.path?.let { File(it).lastModified() } ?: 0L else 0L
        return "${w.uri}|${w.blur}|$stamp"
    }

    /** The decoded picture, or null while it is not decoded yet. */
    fun cached(w: ChatWallpaper.Gallery): ImageBitmap? = cache.get(key(w))

    /** Starts decoding [w] in the background (nothing when it is ready or on its way). */
    fun prefetch(ctx: Context, w: ChatWallpaper.Gallery) {
        request(ctx.applicationContext, w)
    }

    suspend fun load(ctx: Context, w: ChatWallpaper.Gallery): ImageBitmap? =
        cached(w) ?: request(ctx.applicationContext, w).await()

    private fun request(app: Context, w: ChatWallpaper.Gallery): Deferred<ImageBitmap?> = synchronized(pending) {
        val k = key(w)
        pending[k]?.let { return it }
        val job = scope.async {
            try {
                cache.get(k) ?: decode(app, w)?.also { cache.put(k, it) }
            } finally {
                synchronized(pending) { pending.remove(k) }
            }
        }
        pending[k] = job
        job
    }

    private fun decode(app: Context, w: ChatWallpaper.Gallery): ImageBitmap? = runCatching {
        val uri = Uri.parse(w.uri)
        val dm = app.resources.displayMetrics
        val target = maxOf(dm.widthPixels, dm.heightPixels)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val src = app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return@runCatching null
        val out = if (w.blur > 0) WallpaperBlur.apply(src, w.blur).also { if (it !== src) src.recycle() } else src
        out.prepareToDraw()
        out.asImageBitmap()
    }.getOrNull()
}
