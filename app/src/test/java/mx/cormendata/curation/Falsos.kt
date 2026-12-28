package mx.cormendata.curation

import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.flow.MutableSharedFlow
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.domain.Foto
import java.io.File

/** Galería en memoria: aplica los cambios al momento, sin diálogo del sistema. */
class FuenteFalsa(iniciales: List<Foto>, private val imagen: (Foto) -> Bitmap?) : FuenteFotos {
    private val vivas = iniciales.toMutableList()
    private val basura = mutableListOf<Foto>()
    override val cambios = MutableSharedFlow<Unit>()
    override suspend fun fotos() = vivas.sortedByDescending { it.fecha }
    override suspend fun papelera() = basura.toList()
    override suspend fun miniatura(foto: Foto) = imagen(foto)

    override fun pedirPapelera(uris: List<Uri>, mover: Boolean): IntentSender? {
        val (de, a) = if (mover) vivas to basura else basura to vivas
        val f = de.filter { it.uri in uris }
        de.removeAll(f)
        a.addAll(f.map { it.copy(caduca = if (mover) System.currentTimeMillis() + 30L * 86_400_000 else null) })
        return null
    }

    override fun pedirBorrado(uris: List<Uri>): IntentSender? {
        basura.removeAll { it.uri in uris }
        return null
    }
}

/** Lee fotos llamadas `dias_minutos_carpeta_nombre.jpg` para dibujar la app con imágenes reales. */
fun fotosDeCarpeta(dir: File): List<Foto> = dir.listFiles { f -> f.extension == "jpg" }!!.sorted().mapIndexed { i, f ->
    val (dias, min, carpeta, nombre) = f.nameWithoutExtension.split('_', limit = 4)
    Foto(i + 1L, Uri.fromFile(f), "$nombre.jpg", System.currentTimeMillis() - (dias.toLong() * 1440 + min.toLong()) * 60_000, f.length() * 45, 3000, 4000, carpeta)
}

fun leer(f: Foto): Bitmap? = BitmapFactory.decodeFile(f.uri.path)
