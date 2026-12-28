package mx.cormendata.curation.data

import android.graphics.Bitmap
import kotlinx.coroutines.flow.first
import mx.cormendata.curation.domain.Analisis
import mx.cormendata.curation.domain.Ciudades
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.Gris

/** Trabajo de fondo sobre las fotos que faltan. Guarda por lotes para no redibujar la app en cada una. */
class Analizador(
    private val fuente: FuenteFotos,
    private val dao: CurationDao,
    private val lector: LectorTexto,
    private val ciudades: Lazy<Ciudades>,
) {
    /** Huella y nitidez, para encontrar repetidas y borrosas. */
    suspend fun huellas(fotos: () -> List<Foto>) {
        val hechas = dao.analisis().first().associate { it.fotoId to it.bytes }
        porLotes(fotos, hechas, 40, { !it.esVideo }, dao::guardarAnalisis) { f ->
            val b = fuente.miniatura(f)
            // Sin miniatura (archivo dañado) se anota como nítida y sin huella: ni se reintenta ni se propone borrar.
            if (b == null) {
                AnalisisFoto(f.id, 0, Int.MAX_VALUE, f.bytes)
            } else {
                val g = b.aGris()
                AnalisisFoto(f.id, Analisis.huella(g), Analisis.nitidez(g), f.bytes)
            }
        }
    }

    suspend fun lugares(fotos: () -> List<Foto>) {
        // Sin permiso Android oculta la ubicación: anotar «sin lugar» impediría buscarla después.
        if (!fuente.puedeUbicar()) return
        val hechas = dao.lugares().first().associate { it.fotoId to it.bytes }
        porLotes(fotos, hechas, 100, { !it.esCaptura }, dao::guardarLugares) { f ->
            LugarFoto(f.id, fuente.ubicacion(f)?.let { (la, lo) -> ciudades.value.cerca(la, lo) }, f.bytes)
        }
    }

    /** Primero las capturas, que casi siempre tienen texto. Se detiene si [seguir] deja de cumplirse. */
    suspend fun textos(fotos: () -> List<Foto>, lectura: () -> Lectura, seguir: () -> Boolean) {
        try {
            val hechas = dao.textos().first().associate { it.fotoId to it.bytes }
            porLotes(
                { if (seguir()) fotos().sortedByDescending { it.esCaptura } else emptyList() }, hechas, 5,
                { !it.esVideo && (lectura() == Lectura.TODAS || lectura() == Lectura.CAPTURAS && it.esCaptura) }, dao::guardarTextos,
            ) { leer(it) }
        } finally {
            lector.liberar()
        }
    }

    suspend fun leer(f: Foto): TextoFoto {
        val texto = try {
            fuente.imagen(f, 1920)?.let(lector::leer)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: ai.onnxruntime.OrtException) {
            null
        }
        // Una foto que no se puede leer se anota vacía, para no tropezar con ella cada vez.
        return TextoFoto(f.id, texto.orEmpty(), f.bytes)
    }

    /** Vuelve a pedir la lista en cada lote: así entran las fotos que llegan mientras trabaja. */
    private suspend fun <T> porLotes(
        fotos: () -> List<Foto>,
        hechas: Map<Long, Long>,
        lote: Int,
        sirve: (Foto) -> Boolean,
        guardar: suspend (List<T>) -> Unit,
        calcular: suspend (Foto) -> T,
    ) {
        val vistas = HashSet<Long>()
        while (true) {
            val tanda = fotos().asSequence().filter { it.id !in vistas && hechas[it.id] != it.bytes && sirve(it) }.take(lote).toList()
            if (tanda.isEmpty()) return
            guardar(tanda.map { calcular(it) })
            tanda.mapTo(vistas) { it.id }
        }
    }
}

private fun Bitmap.aGris(): Gris {
    // loadThumbnail puede devolver un mapa en memoria gráfica, del que no se leen píxeles.
    val b = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val px = IntArray(b.width * b.height)
    b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    return Gris.deArgb(b.width, b.height, px)
}
