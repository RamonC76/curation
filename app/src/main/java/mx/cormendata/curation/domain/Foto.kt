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
) {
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
    val albumes: Set<Long> = emptySet(),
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

data class AlbumInfo(val id: Long, val nombre: String, val portada: Long?)
