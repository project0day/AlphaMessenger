package com.alphamessenger.ui.theme

import android.graphics.Bitmap

/**
 * Blurs a photo background once, when it is decoded: no per-frame cost under a
 * scrolling chat, and the same on every Android version (RenderEffect needs 12).
 * Works on a small copy (a blur hides the detail anyway); the screen scales it up.
 */
object WallpaperBlur {
    private const val WORK_SIDE = 480

    fun apply(input: Bitmap, amount: Int): Bitmap {
        val k = WORK_SIDE.toFloat() / maxOf(input.width, input.height)
        val w = maxOf(1, (input.width * minOf(1f, k)).toInt())
        val h = maxOf(1, (input.height * minOf(1f, k)).toInt())
        val small = Bitmap.createScaledBitmap(input, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val radius = 1 + amount.coerceIn(0, 100) * 12 / 100
        val tmp = IntArray(px.size)
        // Three box passes come close to a Gaussian.
        repeat(3) {
            boxPass(px, tmp, w, h, radius, horizontal = true)
            boxPass(tmp, px, w, h, radius, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun at(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) line * w + c else c * w + line
            }
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[at(i)]
                sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (i in 0 until len) {
                dst[at(i)] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[at(i + r + 1)]
                val sub = src[at(i - r)]
                sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
    }
}
