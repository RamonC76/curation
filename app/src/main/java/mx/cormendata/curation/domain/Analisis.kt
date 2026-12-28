package mx.cormendata.curation.domain

/** Imagen en escala de grises, 0..255 por píxel. */
class Gris(val ancho: Int, val alto: Int, val px: FloatArray) {
    init {
        require(px.size == ancho * alto)
    }

    /** Reduce promediando áreas, para que el ruido no altere la huella. */
    fun reducir(w: Int, h: Int): Gris {
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val x0 = x * ancho / w
            val x1 = maxOf(x0 + 1, (x + 1) * ancho / w).coerceAtMost(ancho)
            val y0 = y * alto / h
            val y1 = maxOf(y0 + 1, (y + 1) * alto / h).coerceAtMost(alto)
            var suma = 0f
            for (j in y0 until y1) for (i in x0 until x1) suma += px[j * ancho + i]
            out[y * w + x] = suma / ((x1 - x0) * (y1 - y0))
        }
        return Gris(w, h, out)
    }

    companion object {
        fun deArgb(ancho: Int, alto: Int, argb: IntArray) = Gris(
            ancho, alto,
            FloatArray(ancho * alto) {
                val c = argb[it]
                (c shr 16 and 0xFF) * .30f + (c shr 8 and 0xFF) * .59f + (c and 0xFF) * .11f
            },
        )
    }
}

object Analisis {
    /** Por debajo de este valor ni la zona más detallada de la foto está enfocada. */
    const val UMBRAL_BORROSA = 34
    private const val BLOQUE = 32

    /** Huella perceptual (dHash) de 64 bits: tomas parecidas difieren en pocos bits. */
    fun huella(g: Gris): Long {
        val m = g.reducir(9, 8).px
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            h = h shl 1
            if (m[y * 9 + x] > m[y * 9 + x + 1]) h = h or 1L
        }
        return h
    }

    fun distancia(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Nitidez: varianza del laplaciano en la octava parte de bloques con más detalle.
     * Medir solo esas zonas evita marcar como borrosos los cielos lisos o los fondos desenfocados.
     */
    fun nitidez(g: Gris): Int {
        val w = g.ancho
        val h = g.alto
        val l = g.px
        val bloque = minOf(BLOQUE, (w - 2) / 2, (h - 2) / 2)
        if (bloque < 4) return Int.MAX_VALUE
        val varianzas = ArrayList<Double>()
        for (by in 1..(h - 1 - bloque) step bloque) for (bx in 1..(w - 1 - bloque) step bloque) {
            var s = 0.0
            var s2 = 0.0
            for (y in by until by + bloque) for (x in bx until bx + bloque) {
                val o = y * w + x
                val v = (4 * l[o] - l[o - 1] - l[o + 1] - l[o - w] - l[o + w]).toDouble()
                s += v
                s2 += v * v
            }
            val n = (bloque * bloque).toDouble()
            varianzas += s2 / n - (s / n) * (s / n)
        }
        varianzas.sortDescending()
        return varianzas.take(maxOf(1, varianzas.size / 8)).average().toInt()
    }
}
