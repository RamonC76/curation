package mx.cormendata.curation.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import mx.cormendata.curation.domain.Edicion
import kotlin.math.roundToInt

/** La imagen reflejada y girada, sin recortar ni tocar el color. */
fun Bitmap.girada(e: Edicion): Bitmap {
    if (e.giro == 0 && !e.espejo) return this
    val m = Matrix().apply {
        if (e.espejo) postScale(-1f, 1f)
        postRotate(e.giro * 90f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, m, true)
}

/** Aplica todos los cambios. */
fun Bitmap.editada(e: Edicion): Bitmap {
    val g = girada(e)
    val r = e.recorte
    val x = (r.izq * g.width).roundToInt().coerceIn(0, g.width - 1)
    val y = (r.arr * g.height).roundToInt().coerceIn(0, g.height - 1)
    val w = (r.ancho * g.width).roundToInt().coerceIn(1, g.width - x)
    val h = (r.alto * g.height).roundToInt().coerceIn(1, g.height - y)
    val salida = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    // Fondo blanco: el archivo final es JPEG y no guarda transparencias.
    salida.eraseColor(android.graphics.Color.WHITE)
    Canvas(salida).drawBitmap(g, -x.toFloat(), -y.toFloat(), Paint().apply { colorFilter = ColorMatrixColorFilter(e.color()) })
    return salida
}
