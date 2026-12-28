package mx.cormendata.curation

import android.app.Application
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import mx.cormendata.curation.data.BaseDatos
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.data.FuenteMediaStore
import mx.cormendata.curation.data.Preferencias

class CurationApp : Application(), SingletonImageLoader.Factory {
    val base by lazy { Room.databaseBuilder(this, BaseDatos::class.java, "curation.db").build() }
    val fuente: FuenteFotos by lazy { FuenteMediaStore(this) }
    val preferencias by lazy { Preferencias(this) }

    override fun newImageLoader(context: PlatformContext) =
        ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.crossfade(150).build()
}
