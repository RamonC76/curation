package mx.cormendata.curation.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import mx.cormendata.curation.domain.Foto
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

/** Acceso a las fotos del dispositivo; las pruebas usan una versión en memoria. */
interface FuenteFotos {
    val cambios: Flow<Unit>
    suspend fun fotos(): List<Foto>
    suspend fun papelera(): List<Foto>
    suspend fun miniatura(foto: Foto): Bitmap?

    /** Diálogo del sistema que confirma el cambio; `null` si ya se aplicó sin preguntar. */
    fun pedirPapelera(uris: List<Uri>, mover: Boolean): IntentSender?
    fun pedirBorrado(uris: List<Uri>): IntentSender?

    /** Permiso para cambiar de carpeta archivos que creó otra app. */
    fun pedirEscritura(uris: List<Uri>): IntentSender?

    /** La persona permitió a la app cambiar y borrar fotos sin que Android lo confirme cada vez. */
    fun administra(): Boolean

    /** Cambia la foto de carpeta sin copiarla; conserva su id. Devuelve si se pudo. */
    suspend fun mover(foto: Foto, ruta: String): Boolean

    /** Imagen derecha, en memoria normal, con el lado mayor de hasta [maximo] píxeles (0: tamaño completo). */
    suspend fun imagen(foto: Foto, maximo: Int): Bitmap?

    /** Android solo entrega dónde se tomó una foto con un permiso aparte. */
    fun puedeUbicar(): Boolean
    suspend fun ubicacion(foto: Foto): DoubleArray?

    /** Guarda una foto editada junto a la original, con su misma fecha y ubicación. Devuelve su id. */
    suspend fun guardarCopia(imagen: Bitmap, original: Foto): Long

    /** Copia el archivo íntegro; falla si no pudo copiarse completo. */
    suspend fun copiar(foto: Foto, destino: File)

    /** Devuelve a la galería un archivo de la carpeta privada. Devuelve su nuevo id. */
    suspend fun publicar(archivo: File, p: Privada): Long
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
            MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.GENERATION_MODIFIED,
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
                            ruta = q.getString(10).orEmpty(),
                            cambio = q.getLong(11),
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

    override fun pedirEscritura(uris: List<Uri>) = MediaStore.createWriteRequest(cr, uris).intentSender

    override fun administra() = Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(contexto)

    override suspend fun mover(foto: Foto, ruta: String) = withContext(Dispatchers.IO) {
        // Android lo renombra dentro del mismo almacenamiento y, si el nombre ya existe, le pone un número.
        runCatching { cr.update(foto.uri, ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, ruta) }, null, null) > 0 }.getOrDefault(false)
    }

    override suspend fun imagen(foto: Foto, maximo: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, foto.uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val mayor = max(info.size.width, info.size.height)
                if (maximo in 1 until mayor) {
                    d.setTargetSize(max(1, info.size.width * maximo / mayor), max(1, info.size.height * maximo / mayor))
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    override fun puedeUbicar() =
        ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Con permiso, la dirección que entrega el archivo sin ocultar la ubicación. */
    private fun integra(uri: Uri) = if (puedeUbicar()) MediaStore.setRequireOriginal(uri) else uri

    override suspend fun ubicacion(foto: Foto): DoubleArray? = withContext(Dispatchers.IO) {
        runCatching {
            if (foto.esVideo) {
                val r = MediaMetadataRetriever()
                try {
                    cr.openFileDescriptor(integra(foto.uri), "r")!!.use { r.setDataSource(it.fileDescriptor) }
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { t ->
                        Regex("[+-][0-9.]+").findAll(t).take(2).map { it.value.toDouble() }.toList().takeIf { it.size == 2 }?.toDoubleArray()
                    }
                } finally {
                    r.release()
                }
            } else {
                cr.openInputStream(integra(foto.uri))?.use { ExifInterface(it).latLong }
            }
        }.getOrNull()?.takeIf { it[0] != 0.0 || it[1] != 0.0 }
    }

    override suspend fun guardarCopia(imagen: Bitmap, original: Foto): Long = withContext(Dispatchers.IO) {
        insertar(original.nombre.substringBeforeLast('.') + "_editada.jpg", "image/jpeg", original.ruta, false) { uri ->
            cr.openOutputStream(uri, "w")!!.use { check(imagen.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            val previa = runCatching { cr.openInputStream(integra(original.uri))?.use { ExifInterface(it) } }.getOrNull()
            cr.openFileDescriptor(uri, "rw")!!.use { d ->
                val x = ExifInterface(d.fileDescriptor)
                DATOS_EXIF.forEach { k -> previa?.getAttribute(k)?.let { x.setAttribute(k, it) } }
                previa?.latLong?.let { x.setLatLong(it[0], it[1]) }
                ponerFecha(x, original.fecha)
                x.saveAttributes()
            }
        }
    }

    override suspend fun copiar(foto: Foto, destino: File) = withContext(Dispatchers.IO) {
        val total = cr.openFileDescriptor(foto.uri, "r")!!.use { it.statSize }
        cr.openInputStream(integra(foto.uri))!!.use { e ->
            FileOutputStream(destino).use { s ->
                val n = e.copyTo(s, 1 shl 16)
                // Antes de borrar la original, la copia debe estar completa y escrita en el disco.
                s.fd.sync()
                if (n == 0L || (total > 0 && n != total)) throw IOException("Copia incompleta")
            }
        }
    }

    override suspend fun publicar(archivo: File, p: Privada): Long = withContext(Dispatchers.IO) {
        val tipo = MimeTypeMap.getSingleton().getMimeTypeFromExtension(p.nombre.substringAfterLast('.', "").lowercase())
            ?: if (p.esVideo) "video/mp4" else "image/jpeg"
        insertar(p.nombre, tipo, p.ruta, p.esVideo) { uri ->
            val n = cr.openOutputStream(uri, "w")!!.use { s -> archivo.inputStream().use { it.copyTo(s, 1 shl 16) } }
            if (n != archivo.length()) throw IOException("Copia incompleta")
            // Sin fecha dentro del archivo (WhatsApp, por ejemplo), Android la pondría en el día de hoy.
            if (tipo in listOf("image/jpeg", "image/png", "image/webp")) runCatching {
                cr.openFileDescriptor(uri, "rw")!!.use { d ->
                    val x = ExifInterface(d.fileDescriptor)
                    if (ponerFecha(x, p.fecha)) x.saveAttributes()
                }
            }
        }
    }

    private fun ponerFecha(x: ExifInterface, fecha: Long): Boolean {
        if (x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) != null) return false
        val f = Instant.ofEpochMilli(fecha).atZone(ZoneId.systemDefault())
        x.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, f.format(DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)))
        x.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, f.format(DateTimeFormatter.ofPattern("xxx", Locale.ROOT)))
        return true
    }

    /** Crea el archivo oculto, lo llena y solo entonces lo muestra; si algo falla no deja restos. */
    private inline fun insertar(nombre: String, tipo: String, ruta: String, video: Boolean, llenar: (Uri) -> Unit): Long {
        val donde = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, tipo)
            // Android solo deja crear fotos y videos en estas carpetas.
            put(MediaStore.MediaColumns.RELATIVE_PATH, ruta.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") } ?: "Pictures/Curation")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(donde, v) ?: throw IOException("No se pudo crear el archivo")
        try {
            llenar(uri)
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
        return ContentUris.parseId(uri)
    }

    private companion object {
        val DATOS_EXIF = listOf(
            ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH,
        )
    }
}
