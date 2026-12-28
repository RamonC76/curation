package mx.cormendata.curation.domain

/** Zona que se conserva, en fracciones (0 a 1) de la imagen ya girada. */
data class Recorte(val izq: Float = 0f, val arr: Float = 0f, val der: Float = 1f, val aba: Float = 1f) {
    val ancho get() = der - izq
    val alto get() = aba - arr
    val completo get() = izq <= 0f && arr <= 0f && der >= 1f && aba >= 1f

    fun mover(dx: Float, dy: Float): Recorte {
        val x = dx.coerceIn(-izq, 1 - der)
        val y = dy.coerceIn(-arr, 1 - aba)
        return Recorte(izq + x, arr + y, der + x, aba + y)
    }

    /**
     * Mueve una esquina dejando fija la opuesta. [proporcion] es ancho entre alto en estas mismas
     * fracciones; con ella, el alto sigue al ancho.
     */
    fun esquina(derecha: Boolean, abajo: Boolean, dx: Float, dy: Float, proporcion: Float? = null): Recorte {
        val maxAncho = if (derecha) 1 - izq else der
        val maxAlto = if (abajo) 1 - arr else aba
        var w = (ancho + if (derecha) dx else -dx).coerceIn(MIN, maxAncho)
        var h = (alto + if (abajo) dy else -dy).coerceIn(MIN, maxAlto)
        if (proporcion != null) {
            w = w.coerceAtMost(maxAlto * proporcion).coerceAtLeast(MIN * maxOf(1f, proporcion)).coerceAtMost(maxAncho)
            h = w / proporcion
        }
        val x = if (derecha) izq else der - w
        val y = if (abajo) arr else aba - h
        return Recorte(x, y, x + w, y + h)
    }

    /** Lo mismo tras girar la imagen un cuarto de vuelta a la derecha. */
    fun girado() = Recorte(1 - aba, izq, 1 - arr, der)
    fun reflejado() = Recorte(1 - der, arr, 1 - izq, aba)

    companion object {
        const val MIN = .1f

        /** El recorte centrado más grande con esa proporción (ancho entre alto, en píxeles). */
        fun centrado(proporcion: Float, anchoImagen: Int, altoImagen: Int): Recorte {
            val p = proporcion * altoImagen / anchoImagen
            val w = minOf(1f, p)
            val h = minOf(1f, 1 / p)
            return Recorte((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
        }
    }
}

enum class Filtro(val titulo: String, val contraste: Int = 0, val saturacion: Int = 0, val calidez: Int = 0, val brillo: Int = 0) {
    ORIGINAL("Original"),
    VIVO("Vivo", 14, 38),
    CALIDO("Cálido", 0, 10, 34, 3),
    FRIO("Frío", 6, 0, -32),
    SUAVE("Suave", -20, -12, 0, 9),
    BYN("B y N", 12, -100),
    RETRO("Retro", -12, -35, 26, 6),
}

/** Cambios sobre una foto. Los valores de luz y color van de -100 a 100. */
data class Edicion(
    /** Cuartos de vuelta a la derecha, aplicados después de reflejar. */
    val giro: Int = 0,
    val espejo: Boolean = false,
    val recorte: Recorte = Recorte(),
    val filtro: Filtro = Filtro.ORIGINAL,
    val brillo: Int = 0,
    val contraste: Int = 0,
    val saturacion: Int = 0,
    val calidez: Int = 0,
) {
    val conCambios get() = this != Edicion()

    fun girar() = copy(giro = (giro + 1) % 4, recorte = recorte.girado())

    /** Refleja lo que se ve: con la imagen de lado, el eje original cambia y hay que compensar el giro. */
    fun reflejar() = copy(espejo = !espejo, giro = (4 - giro) % 4, recorte = recorte.reflejado())

    /** Matriz de color 4×5 (rojo, verde, azul, alfa y constante de 0 a 255). */
    fun color(): FloatArray {
        val c = 1 + (contraste + filtro.contraste).coerceIn(-100, 100) / 100f
        val s = 1 + (saturacion + filtro.saturacion).coerceIn(-100, 100) / 100f
        val k = (calidez + filtro.calidez).coerceIn(-100, 100) / 100f * .3f
        val b = (brillo + filtro.brillo).coerceIn(-100, 100) * 1.1f + 128 * (1 - c)
        val gris = floatArrayOf(.213f, .715f, .072f)
        val tono = floatArrayOf(1 + k, 1 + k * .15f, 1 - k)
        val m = FloatArray(20)
        for (f in 0..2) {
            for (i in 0..2) m[f * 5 + i] = (gris[i] * (1 - s) + if (i == f) s else 0f) * c * tono[f]
            m[f * 5 + 4] = b
        }
        m[18] = 1f
        return m
    }
}
