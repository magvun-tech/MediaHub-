package ru.proektor.mediahub.util

import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

object QrCode {

    private const val SIZE_DP = 240

    fun loginLink(url: String, pin: String): String {
        if (url.isBlank() || pin.isBlank()) return ""
        return if (url.contains('?')) {
            "$url&pin=$pin"
        } else {
            "${url.trimEnd('/')}/?pin=$pin"
        }
    }

    fun show(view: ImageView, content: String) {
        if (view.tag == content) return
        view.tag = content

        if (content.isBlank()) {
            view.visibility = View.GONE
            view.setImageDrawable(null)
            return
        }

        val size = (SIZE_DP * view.resources.displayMetrics.density).toInt().coerceAtLeast(256)
        val bitmap = bitmap(content, size)
        view.setImageBitmap(bitmap)
        view.visibility = if (bitmap == null) View.GONE else View.VISIBLE
    }

    private fun bitmap(text: String, size: Int): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val offset = y * size
            for (x in 0 until size) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }.getOrNull()
}
