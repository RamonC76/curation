package mx.cormendata.curation

import android.app.Application
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import mx.cormendata.curation.data.Analizador
import mx.cormendata.curation.data.BaseDatos
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.data.FuenteMediaStore
import mx.cormendata.curation.data.LectorOnnx
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.domain.Ciudades
import java.io.File

class CurationApp : Application(), SingletonImageLoader.Factory {
    val base by lazy { Room.databaseBuilder(this, BaseDatos::class.java, "curation.db").build() }
    val fuente: FuenteFotos by lazy { FuenteMediaStore(this) }
    val preferencias by lazy { Preferencias(this) }

    /** Fuera de la galería y del respaldo de Android; ninguna otra app puede leerla. */
    val carpetaPrivada by lazy { File(filesDir, "privada").apply { mkdirs() } }
    val analizador by lazy {
        Analizador(fuente, base.dao(), LectorOnnx { n -> assets.open(n).use { it.readBytes() } }, lazy { Ciudades(assets.open("ciudades.bin")) })
    }

    override fun newImageLoader(context: PlatformContext) =
        ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.crossfade(150).build()
}
