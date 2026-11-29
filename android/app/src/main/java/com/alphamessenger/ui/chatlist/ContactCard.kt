package com.alphamessenger.ui.chatlist

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.alphamessenger.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

/** The colours a contact card can take; the first is the default. */
internal enum class CardPalette(val start: Color, val end: Color, val label: Int) {
    BLUE(Color(0xFF4C7DFF), Color(0xFF7A5CFF), R.string.card_color_blue),
    CORAL(Color(0xFFFF8A5C), Color(0xFFFF4F7B), R.string.card_color_coral),
    MINT(Color(0xFF1FC8A9), Color(0xFF1596D6), R.string.card_color_mint),
    NIGHT(Color(0xFF2B3340), Color(0xFF11151B), R.string.card_color_night),
    AMBER(Color(0xFFF7B733), Color(0xFFFC6A3D), R.string.card_color_amber),
    LILAC(Color(0xFFB06BFF), Color(0xFF6B5CFF), R.string.card_color_lilac);

    /** The QR's centre mark: a colour that reads on white. */
    val mark: Color get() = if (this == NIGHT) BLUE.start else start
}

/** The card colour the user picked last, kept for every card they show. */
internal object CardPrefs {
    private const val FILE = "contact_card"
    private const val KEY = "palette"

    fun load(ctx: Context): CardPalette =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { name -> CardPalette.entries.firstOrNull { it.name == name } } ?: CardPalette.BLUE

    fun save(ctx: Context, p: CardPalette) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, p.name).apply()
    }
}

/** A long key shown short: its head and tail, the whole of it stays in the QR and the link. */
internal fun shortKey(key: String): String = if (key.length <= 18) key else key.take(10) + "…" + key.takeLast(4)

/**
 * A QR with room for the centre mark: the highest error correction keeps it
 * readable with the middle covered.
 */
internal fun qrWithMark(text: String, size: Int): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) 0xFF11151B.toInt() else 0xFFFFFFFF.toInt() }
    Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
}.getOrNull()

/** The card as a picture, drawn the way the sheet shows it, for sharing or the gallery. */
internal object ContactCardImage {
    private const val W = 1080
    private const val H = 1380

    fun render(ctx: Context, name: String, avatar: Bitmap?, code: String, key: String, palette: CardPalette): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), palette.start.toArgb(), palette.end.toArgb(), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(0f, 0f, W.toFloat(), H.toFloat()), 72f, 72f, paint)
        paint.shader = null

        val avatarSize = 168f
        val avatarRect = RectF(80f, 88f, 80f + avatarSize, 88f + avatarSize)
        paint.color = 0xD9FFFFFF.toInt()
        c.drawOval(RectF(avatarRect.left - 8, avatarRect.top - 8, avatarRect.right + 8, avatarRect.bottom + 8), paint)
        if (avatar != null) {
            val clip = android.graphics.Path().apply { addOval(avatarRect, android.graphics.Path.Direction.CW) }
            c.save(); c.clipPath(clip)
            c.drawBitmap(avatar, null, centerCrop(avatar, avatarRect), Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        } else {
            paint.color = palette.end.toArgb()
            c.drawOval(avatarRect, paint)
            paint.color = 0xFFFFFFFF.toInt(); paint.textSize = 80f; paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            c.drawText(name.take(1).uppercase().ifBlank { "α" }, avatarRect.centerX(), avatarRect.centerY() + 28f, paint)
        }

        paint.textAlign = Paint.Align.LEFT
        paint.color = 0xFFFFFFFF.toInt(); paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = 64f
        c.drawText(ellipsize(name, paint, W - 380f), 290f, 166f, paint)
        paint.typeface = Typeface.DEFAULT; paint.textSize = 38f; paint.color = 0xCCFFFFFF.toInt()
        c.drawText(ellipsize(ctx.getString(R.string.qr_card_scan_hint), paint, W - 380f), 290f, 226f, paint)

        val qrBox = RectF(150f, 330f, W - 150f, 330f + (W - 300f))
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRoundRect(qrBox, 64f, 64f, paint)
        val inset = 52f
        qrWithMark(code, (qrBox.width() - inset * 2).toInt())?.let { qr ->
            c.drawBitmap(qr, qrBox.left + inset, qrBox.top + inset, null)
        }
        val mark = 150f
        val mr = RectF(qrBox.centerX() - mark / 2, qrBox.centerY() - mark / 2, qrBox.centerX() + mark / 2, qrBox.centerY() + mark / 2)
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRoundRect(RectF(mr.left - 12, mr.top - 12, mr.right + 12, mr.bottom + 12), 48f, 48f, paint)
        paint.color = palette.mark.toArgb()
        c.drawRoundRect(mr, 40f, 40f, paint)
        paint.color = 0xFFFFFFFF.toInt(); paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = 92f
        paint.textAlign = Paint.Align.CENTER
        c.drawText("α", mr.centerX(), mr.centerY() + 30f, paint)

        paint.typeface = Typeface.MONOSPACE; paint.textSize = 44f; paint.color = 0xFFFFFFFF.toInt()
        c.drawText(shortKey(key), W / 2f, qrBox.bottom + 110f, paint)
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = 40f; paint.color = 0xB3FFFFFF.toInt()
        c.drawText("Alpha", W / 2f, H - 70f, paint)
        return out
    }

    /** Writes the card where the share sheet can hand it out. */
    fun write(ctx: Context, card: Bitmap): File {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "AlphaContact.jpg")
        f.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return f
    }

    fun share(ctx: Context, file: File, code: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, code)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.qr_share_npub_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun centerCrop(b: Bitmap, dst: RectF): RectF {
        val scale = maxOf(dst.width() / b.width, dst.height() / b.height)
        val w = b.width * scale; val h = b.height * scale
        return RectF(dst.centerX() - w / 2, dst.centerY() - h / 2, dst.centerX() + w / 2, dst.centerY() + h / 2)
    }

    private fun ellipsize(text: String, paint: Paint, max: Float): String {
        if (paint.measureText(text) <= max) return text
        var t = text
        while (t.isNotEmpty() && paint.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }
}
