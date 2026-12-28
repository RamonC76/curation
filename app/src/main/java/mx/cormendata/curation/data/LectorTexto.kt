package mx.cormendata.curation.data

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import mx.cormendata.curation.domain.Zona
import mx.cormendata.curation.domain.ZonasTexto
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lee el texto de una imagen dentro del teléfono. */
interface LectorTexto {
    fun leer(imagen: Bitmap): String

    /** Suelta los modelos; se vuelven a cargar si hacen falta. */
    fun liberar()
}

/** Modelos PP-OCR: uno encuentra los renglones y otro los lee. */
class LectorOnnx(private val cargar: (String) -> ByteArray) : LectorTexto {
    private class Modelos(val entorno: OrtEnvironment, val zonas: OrtSession, val texto: OrtSession) {
        val alfabeto: List<String> = texto.metadata.getCustomMetadataValue("character").get().split('\n')
    }

    private var modelos: Modelos? = null

    @Synchronized
    override fun leer(imagen: Bitmap): String {
        val m = modelos ?: OrtEnvironment.getEnvironment().let { e ->
            // Dos hilos: suficiente para avanzar sin trabar el teléfono.
            fun sesion(n: String) = OrtSession.SessionOptions().use { o ->
                o.setIntraOpNumThreads(2)
                e.createSession(cargar("ocr/$n.onnx"), o)
            }
            Modelos(e, sesion("zonas"), sesion("texto")).also { modelos = it }
        }
        val renglones = encontrar(m, imagen).mapNotNull { z ->
            leerZona(m, imagen, z).takeIf { (t, seguridad) -> seguridad >= .6f && t.any(Char::isLetterOrDigit) }?.let { z to it.first }
        }
        val texto = ZonasTexto.enRenglones(renglones) { it.first }.joinToString("\n") { f -> f.joinToString(" ") { it.second } }
        // Una o dos letras sueltas suelen ser ruido de una textura.
        return if (texto.count(Char::isLetterOrDigit) >= 3) texto else ""
    }

    @Synchronized
    override fun liberar() {
        modelos?.run {
            zonas.close()
            texto.close()
        }
        modelos = null
    }

    private fun encontrar(m: Modelos, b: Bitmap): List<Zona> {
        val e = min(736f / min(b.width, b.height), 1600f / max(b.width, b.height))
        val w = max(32, (b.width * e / 32).roundToInt() * 32)
        val h = max(32, (b.height * e / 32).roundToInt() * 32)
        val chica = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(chica).drawBitmap(b, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val mapa = correr(m, m.zonas, chica)
        val sx = b.width / w.toFloat()
        val sy = b.height / h.toFloat()
        return ZonasTexto.buscar(mapa, w, h).map { Zona(it.cx * sx, it.cy * sy, it.ancho * sx, it.alto * sy, it.angulo) }
    }

    private fun leerZona(m: Modelos, b: Bitmap, z: Zona): Pair<String, Float> {
        val e = ALTO / z.alto
        val w = (z.ancho * e).roundToInt().coerceIn(16, 3200)
        // El modelo espera al menos este ancho; lo que sobra queda en gris neutro.
        val tira = Bitmap.createBitmap(max(w, 320), ALTO.toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF808080.toInt()) }
        val giro = Matrix().apply {
            postTranslate(-z.cx, -z.cy)
            postRotate(-Math.toDegrees(z.angulo.toDouble()).toFloat())
            postScale(e, e)
            postTranslate(w / 2f, ALTO / 2)
        }
        Canvas(tira).run {
            clipRect(0f, 0f, w.toFloat(), ALTO)
            drawBitmap(b, giro, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val clases = m.alfabeto.size + 2
        val s = correr(m, m.texto, tira)
        return ZonasTexto.letras(s, s.size / clases, clases, m.alfabeto)
    }

    /** Pasa la imagen por el modelo, en azul, verde y rojo, con valores de -1 a 1. */
    private fun correr(m: Modelos, sesion: OrtSession, b: Bitmap): FloatArray {
        val n = b.width * b.height
        val px = IntArray(n)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val datos = FloatArray(n * 3)
        for (i in 0 until n) {
            datos[i] = (px[i] and 255) / 127.5f - 1
            datos[n + i] = (px[i] shr 8 and 255) / 127.5f - 1
            datos[2 * n + i] = (px[i] shr 16 and 255) / 127.5f - 1
        }
        return OnnxTensor.createTensor(m.entorno, FloatBuffer.wrap(datos), longArrayOf(1, 3, b.height.toLong(), b.width.toLong())).use { t ->
            sesion.run(mapOf(sesion.inputNames.first() to t)).use { r ->
                (r[0] as OnnxTensor).floatBuffer.let { f -> FloatArray(f.remaining()).also(f::get) }
            }
        }
    }

    private companion object {
        const val ALTO = 48f
    }
}
