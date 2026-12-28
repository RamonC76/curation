package mx.cormendata.curation.data

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import mx.cormendata.curation.domain.Foto

/** Acceso a las fotos del dispositivo; las pruebas usan una versión en memoria. */
interface FuenteFotos {
    val cambios: Flow<Unit>
    suspend fun fotos(): List<Foto>
    suspend fun papelera(): List<Foto>
    suspend fun miniatura(foto: Foto): Bitmap?

    /** Diálogo del sistema que confirma el cambio; `null` si ya se aplicó sin preguntar. */
    fun pedirPapelera(uris: List<Uri>, mover: Boolean): IntentSender?
    fun pedirBorrado(uris: List<Uri>): IntentSender?
}

class FuenteMediaStore(private val contexto: Context) : FuenteFotos {
    private val cr get() = contexto.contentResolver
    private val coleccion = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    override val cambios: Flow<Unit> = callbackFlow {
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        cr.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, o)
        cr.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, o)
        awaitClose { cr.unregisterContentObserver(o) }
    }

    override suspend fun fotos() = consultar(false)
    override suspend fun papelera() = consultar(true)

    private suspend fun consultar(papelera: Boolean): List<Foto> = withContext(Dispatchers.IO) {
        val c = MediaStore.Files.FileColumns._ID
        val columnas = arrayOf(
            c, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.DATE_EXPIRES,
        )
        val args = Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE},${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})",
            )
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (papelera) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
        }
        buildList {
            cr.query(coleccion, columnas, args, null)?.use { q ->
                while (q.moveToNext()) {
                    val id = q.getLong(0)
                    val video = q.getInt(8) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    add(
                        Foto(
                            id = id,
                            uri = ContentUris.withAppendedId(base, id),
                            nombre = q.getString(1).orEmpty(),
                            fecha = q.getLong(2).takeIf { it > 0 } ?: (q.getLong(3) * 1000),
                            bytes = q.getLong(4),
                            ancho = q.getInt(5),
                            alto = q.getInt(6),
                            carpeta = q.getString(7).orEmpty(),
                            esVideo = video,
                            caduca = if (papelera && !q.isNull(9)) q.getLong(9) * 1000 else null,
                        ),
                    )
                }
            }
        }.sortedByDescending { it.fecha }
    }

    override suspend fun miniatura(foto: Foto): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { cr.loadThumbnail(foto.uri, Size(320, 320), null) }.getOrNull()
    }

    override fun pedirPapelera(uris: List<Uri>, mover: Boolean) = MediaStore.createTrashRequest(cr, uris, mover).intentSender
    override fun pedirBorrado(uris: List<Uri>) = MediaStore.createDeleteRequest(cr, uris).intentSender
}
