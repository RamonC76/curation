package mx.cormendata.curation.domain

enum class Grupo(val titulo: String, val detalle: String) {
    REPETIDAS("Fotos repetidas", "Tomas casi iguales; conservamos la más nítida"),
    BORROSAS("Borrosas", "Movidas o fuera de foco"),
    CAPTURAS("Capturas viejas", "Con más de 30 días"),
    PESADAS("Las más pesadas", "De 20 MB o más"),
}

object Limpieza {
    private const val HORA = 3_600_000L
    private const val DIA = 24 * HORA
    private const val MAX_DISTANCIA = 11
    const val PESADA = 20_000_000L

    /**
     * Agrupa tomas parecidas hechas en la misma hora y copias idénticas de cualquier fecha.
     * En cada grupo la primera es la mejor. Solo compara dentro de la ventana de tiempo,
     * así que galerías de miles de fotos siguen siendo rápidas.
     */
    fun repetidas(fotos: List<FotoInfo>): List<List<FotoInfo>> {
        // Una imagen lisa da huella 0 y se parecería a todas las demás lisas.
        val a = fotos.filter { !it.foto.esVideo && it.hash != null && it.hash != 0L }.sortedByDescending { it.foto.fecha }
        val iguales = a.groupBy { it.hash }
        val usadas = HashSet<Long>()
        val grupos = ArrayList<List<FotoInfo>>()
        a.forEachIndexed { i, f ->
            if (f.id in usadas) return@forEachIndexed
            val g = linkedSetOf(f)
            var j = i + 1
            while (j < a.size && f.foto.fecha - a[j].foto.fecha <= HORA) {
                val o = a[j++]
                if (o.id !in usadas && Analisis.distancia(f.hash!!, o.hash!!) <= MAX_DISTANCIA) g += o
            }
            iguales.getValue(f.hash).filterTo(g) { it.id !in usadas }
            if (g.size > 1) {
                g.forEach { usadas += it.id }
                grupos += g.sortedWith(
                    compareByDescending<FotoInfo> { it.favorita }
                        .thenByDescending { (it.nitidez ?: 0).toDouble() * it.foto.bytes },
                )
            }
        }
        return grupos
    }

    fun candidatas(grupo: Grupo, fotos: List<FotoInfo>, ahora: Long): List<FotoInfo> = when (grupo) {
        // Nunca propone borrar una favorita.
        Grupo.REPETIDAS -> repetidas(fotos).flatMap { it.drop(1) }.filter { !it.favorita }
        Grupo.BORROSAS -> fotos.filter {
            !it.foto.esVideo && !it.foto.esCaptura && !it.favorita && (it.nitidez ?: Int.MAX_VALUE) < Analisis.UMBRAL_BORROSA
        }
        Grupo.CAPTURAS -> fotos.filter { it.foto.esCaptura && !it.favorita && ahora - it.foto.fecha > 30 * DIA }
        Grupo.PESADAS -> fotos.filter { it.foto.bytes >= PESADA }.sortedByDescending { it.foto.bytes }
    }
}
