package mx.cormendata.curation.domain

import java.text.Collator

/** En qué orden se muestran los álbumes y las carpetas. [invertido] es el sentido contrario al habitual. */
enum class OrdenAlbum(val titulo: String, val invertido: String) {
    MODIFICACION("Última modificación", "Modificados hace más tiempo"),
    NOMBRE("Nombre, de la A a la Z", "Nombre, de la Z a la A"),
    RECIENTE("Con fotos más recientes", "Con fotos más antiguas"),
    CANTIDAD("Con más fotos", "Con menos fotos"),
    PESO("Los que más ocupan", "Los que menos ocupan"),
    ;

    fun titulo(inverso: Boolean) = if (inverso) invertido else titulo

    fun <T> ordenar(lista: List<T>, inverso: Boolean, nombre: (T) -> String, fotos: (T) -> List<FotoInfo>): List<T> {
        val porNombre = compareBy<Pair<T, Long>, String>(Collator.getInstance(Textos.ES)) { nombre(it.first) }
        val c = if (this == NOMBRE) {
            if (inverso) porNombre.reversed() else porNombre
        } else {
            // Los empates van siempre por nombre, en cualquier sentido.
            (if (inverso) compareBy<Pair<T, Long>> { it.second } else compareByDescending { it.second }).then(porNombre)
        }
        return lista.map { it to if (this == NOMBRE) 0 else medida(fotos(it)) }.sortedWith(c).map { it.first }
    }

    private fun medida(f: List<FotoInfo>): Long = when (this) {
        NOMBRE -> 0
        // Uno vacío suele estar recién creado: primero, para que se encuentre.
        MODIFICACION -> f.maxOfOrNull { it.foto.cambio } ?: Long.MAX_VALUE
        RECIENTE -> f.maxOfOrNull { it.foto.fecha } ?: 0
        CANTIDAD -> f.size.toLong()
        PESO -> f.sumOf { it.foto.bytes }
    }
}
