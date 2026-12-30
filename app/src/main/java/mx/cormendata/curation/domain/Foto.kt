package mx.cormendata.curation.domain

import android.net.Uri

/** Una foto o un video tal como lo entrega el dispositivo. */
data class Foto(
    val id: Long,
    val uri: Uri,
    val nombre: String,
    /** Milisegundos desde 1970: fecha de captura o, si falta, de modificación. */
    val fecha: Long,
    val bytes: Long,
    val ancho: Int,
    val alto: Int,
    val carpeta: String,
    val esVideo: Boolean = false,
    /** Solo en la papelera: momento en que el sistema la borrará. */
    val caduca: Long? = null,
    /** Carpeta completa, por ejemplo `DCIM/Camera/`. */
    val ruta: String = "",
    /** Número que Android aumenta cada vez que agrega, mueve o edita un archivo: a mayor, más reciente. */
    val cambio: Long = 0,
) {
    /** Está donde la guarda otra app (WhatsApp, por ejemplo): si se mueve, esa app deja de encontrarla. */
    val esDeOtraApp get() = ruta.startsWith("Android/", true) || ruta.contains("whatsapp", true)

    val esCaptura: Boolean
        get() = listOf("screenshot", "captura").any { it in carpeta.lowercase() || nombre.lowercase().startsWith(it) }
}

/** La foto junto con lo que Curation sabe de ella. */
data class FotoInfo(
    val foto: Foto,
    val favorita: Boolean = false,
    val revisada: Boolean = false,
    /** Descartada al ordenar; espera la confirmación del sistema para ir a la papelera. */
    val descartada: Boolean = false,
    /** Álbum en cuya carpeta está o al que va a pasar. */
    val album: Long? = null,
    /** Asignada a [album], pero todavía fuera de su carpeta: Android debe autorizar el cambio. */
    val porMover: Boolean = false,
    val hash: Long? = null,
    val nitidez: Int? = null,
    val etiquetas: Set<String> = emptySet(),
    /** Texto leído en la imagen; `null` si aún no se lee. */
    val texto: String? = null,
    /** Ciudad y estado o país, si la foto guarda dónde se tomó. */
    val lugar: String? = null,
    /** Elegida al ordenar para la carpeta privada; espera la confirmación del sistema. */
    val paraPrivada: Boolean = false,
) {
    val id get() = foto.id

    /** Una foto (no captura) con bastante texto: tickets, notas, garantías. */
    val esDocumento get() = !foto.esCaptura && !foto.esVideo && (texto?.count(Char::isLetterOrDigit) ?: 0) >= 60
}

/** Un álbum es una carpeta del teléfono: contiene exactamente lo que hay en ella. */
data class AlbumInfo(
    val id: Long,
    val nombre: String,
    /** Fotos elegidas para la portada, la principal primero; vacía si se elige sola. */
    val portada: List<Long> = emptyList(),
) {
    /** Nombre de su carpeta, sin lo que Android no admite. Un punto al inicio la dejaría oculta. */
    val carpeta = nombre.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").replace(Regex(" +"), " ").trim(' ', '.').take(60).trimEnd(' ', '.').ifEmpty { "Álbum $id" }

    /** Android solo permite fotos y videos juntos en `Pictures` y `DCIM`. */
    val ruta = "Pictures/$carpeta/"

    /** Para las fotos que no pueden estar en la carpeta. */
    val etiqueta = nombre.trim().lowercase(Textos.ES)

    /** Android no distingue mayúsculas en los nombres de carpeta. */
    fun contiene(f: Foto) = f.ruta.equals(ruta, true)

    /** Lo elegido que siga en el álbum; si no queda nada, las más recientes. */
    fun fotosDePortada(fotos: List<FotoInfo>): List<FotoInfo> =
        portada.mapNotNull { id -> fotos.firstOrNull { it.id == id } }.ifEmpty { fotos }.take(MAXIMO_PORTADA)

    companion object {
        const val MAXIMO_PORTADA = 3
    }
}
