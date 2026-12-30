package mx.cormendata.curation.data

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import mx.cormendata.curation.domain.AlbumInfo

/** Lo que Curation guarda de cada foto. La foto en sí se queda en MediaStore. */
@Entity(tableName = "meta")
data class Meta(
    @PrimaryKey val fotoId: Long,
    val favorita: Boolean = false,
    val revisada: Boolean = false,
    val descartada: Boolean = false,
    /** Elegida al ordenar para la carpeta privada; espera la confirmación del sistema. */
    @ColumnInfo(defaultValue = "0") val paraPrivada: Boolean = false,
)

/** Va aparte de [Meta] para que el análisis en segundo plano nunca pise una decisión del usuario. */
@Entity(tableName = "analisis")
data class AnalisisFoto(
    @PrimaryKey val fotoId: Long,
    val hash: Long,
    val nitidez: Int,
    /** Tamaño del archivo al analizarlo: si cambia, la foto se editó y hay que repetir. */
    val bytes: Long,
)

@Entity(tableName = "album")
data class Album(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nombre: String,
    val portada: Long? = null,
    /** Las demás fotos elegidas para la portada, separadas por comas. */
    @ColumnInfo(defaultValue = "") val otras: String = "",
) {
    fun info() = AlbumInfo(id, nombre, listOfNotNull(portada) + otras.split(',').mapNotNull(String::toLongOrNull))
}

@Entity(
    tableName = "album_foto",
    primaryKeys = ["albumId", "fotoId"],
    foreignKeys = [ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("fotoId")],
)
data class AlbumFoto(
    val albumId: Long,
    val fotoId: Long,
    /** Carpeta de la que salió, para devolverla ahí al quitarla del álbum. */
    @ColumnInfo(defaultValue = "") val origen: String = "",
    /** Falso mientras Android no autorice moverla a la carpeta del álbum. */
    @ColumnInfo(defaultValue = "0") val movida: Boolean = false,
)

@Entity(tableName = "etiqueta", primaryKeys = ["fotoId", "nombre"])
data class Etiqueta(val fotoId: Long, val nombre: String)

/** Texto leído en la foto; vacío si no tiene. */
@Entity(tableName = "texto")
data class TextoFoto(@PrimaryKey val fotoId: Long, val texto: String, val bytes: Long)

/** Lugar de la foto; `null` si se buscó y no lo guarda. */
@Entity(tableName = "lugar")
data class LugarFoto(@PrimaryKey val fotoId: Long, val nombre: String?, val bytes: Long)

/** Carpeta dentro de la carpeta privada. Solo existe en la app, así que su nombre no se ve en el teléfono. */
@Entity(tableName = "carpeta_privada")
data class CarpetaPrivada(@PrimaryKey(autoGenerate = true) val id: Long = 0, val nombre: String)

/** Archivo guardado en la carpeta privada, con lo necesario para devolverlo a la galería como estaba. */
@Entity(tableName = "privada")
data class Privada(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Nombre dentro del almacenamiento interno de la app. */
    val archivo: String,
    val nombre: String,
    val fecha: Long,
    val bytes: Long,
    val ancho: Int,
    val alto: Int,
    val carpeta: String,
    val ruta: String,
    val esVideo: Boolean,
    /** Foto de la que se copió: mientras exista en la galería, la copia aún no es la única. */
    val original: Long,
    val confirmada: Boolean = false,
    val favorita: Boolean = false,
    val albumes: String = "",
    val etiquetas: String = "",
    /** [CarpetaPrivada] en la que está; `null` si no está en ninguna. */
    val dentro: Long? = null,
    /** Si llegó con su álbum completo, el nombre de este, para rehacerlo al sacarla. */
    @ColumnInfo(defaultValue = "") val albumCompleto: String = "",
)

@Dao
interface CurationDao {
    @Query("SELECT * FROM meta") fun metas(): Flow<List<Meta>>
    @Query("SELECT * FROM meta WHERE fotoId = :id") suspend fun meta(id: Long): Meta?
    @Upsert suspend fun guardar(metas: List<Meta>)

    @Query("SELECT * FROM analisis") fun analisis(): Flow<List<AnalisisFoto>>
    @Upsert suspend fun guardarAnalisis(a: List<AnalisisFoto>)

    @Query("SELECT * FROM album ORDER BY id DESC") fun albumes(): Flow<List<Album>>
    @Insert suspend fun crear(album: Album): Long
    @Query("UPDATE album SET nombre = :nombre WHERE id = :id") suspend fun renombrar(id: Long, nombre: String)
    @Query("UPDATE album SET portada = :foto, otras = :otras WHERE id = :id") suspend fun portada(id: Long, foto: Long?, otras: String)
    @Query("DELETE FROM album WHERE id = :id") suspend fun eliminarAlbum(id: Long)

    @Query("SELECT * FROM album_foto") fun relaciones(): Flow<List<AlbumFoto>>
    @Query("SELECT * FROM album_foto") suspend fun listaRelaciones(): List<AlbumFoto>
    @Query("SELECT * FROM album_foto WHERE fotoId = :foto") suspend fun relacionesDe(foto: Long): List<AlbumFoto>
    @Query("SELECT * FROM album") suspend fun listaAlbumes(): List<Album>
    @Upsert suspend fun relacionar(r: List<AlbumFoto>)

    /** Una foto está en una sola carpeta, así que su álbum anterior se reemplaza. */
    @Transaction
    suspend fun asignar(foto: Long, r: List<AlbumFoto>) {
        olvidarAlbumes(foto)
        val vigentes = listaAlbumes().map { it.id }
        relacionar(r.filter { it.albumId in vigentes })
    }

    /**
     * Ajusta lo anotado a carpetas de verdad: junta los álbumes que comparten carpeta y deja cada foto en uno solo.
     * Los álbumes de los que sale (de cuando podía estar en varios) se conservan como etiquetas.
     */
    @Transaction
    suspend fun organizar(rutas: Map<Long, String>) {
        val info = listaAlbumes().map { it.info() }
        val porId = info.associateBy { it.id }
        val definitivo = info.groupBy { it.ruta.lowercase() }.values.flatMap { g -> g.map { it.id to g.minOf(AlbumInfo::id) } }.toMap()
        for ((foto, previas) in listaRelaciones().groupBy { it.fotoId }) {
            val r = previas.map { it.copy(albumId = definitivo.getValue(it.albumId)) }.distinctBy { it.albumId }
            fun dentro(x: AlbumFoto) = porId.getValue(x.albumId).ruta.equals(rutas[foto], true)
            val queda = (r.firstOrNull(::dentro) ?: r.maxBy { it.albumId }).let { if (dentro(it)) it.copy(movida = true) else it }
            if (listOf(queda) == previas) continue
            etiquetar(r.filter { it.albumId != queda.albumId }.map { Etiqueta(foto, porId.getValue(it.albumId).etiqueta) })
            olvidarAlbumes(foto)
            relacionar(listOf(queda))
        }
        definitivo.forEach { (id, final) -> if (id != final) eliminarAlbum(id) }
    }

    @Query("SELECT * FROM etiqueta") fun etiquetas(): Flow<List<Etiqueta>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun etiquetar(e: List<Etiqueta>)
    @Query("DELETE FROM etiqueta WHERE fotoId = :foto AND nombre = :nombre") suspend fun quitarEtiqueta(foto: Long, nombre: String)

    @Query("SELECT * FROM texto") fun textos(): Flow<List<TextoFoto>>
    @Upsert suspend fun guardarTextos(t: List<TextoFoto>)

    @Query("SELECT * FROM lugar") fun lugares(): Flow<List<LugarFoto>>
    @Upsert suspend fun guardarLugares(l: List<LugarFoto>)

    @Query("SELECT * FROM privada WHERE confirmada = 1 ORDER BY fecha DESC") fun privadas(): Flow<List<Privada>>
    @Query("SELECT * FROM privada WHERE confirmada = 0") suspend fun porConfirmar(): List<Privada>
    @Insert suspend fun guardarPrivada(p: Privada): Long
    @Query("UPDATE privada SET confirmada = 1 WHERE id = :id") suspend fun confirmarPrivada(id: Long)
    @Query("DELETE FROM privada WHERE id = :id") suspend fun quitarPrivada(id: Long)

    @Query("SELECT * FROM carpeta_privada") fun carpetasPrivadas(): Flow<List<CarpetaPrivada>>
    @Query("SELECT * FROM carpeta_privada") suspend fun listaCarpetasPrivadas(): List<CarpetaPrivada>
    @Insert suspend fun crearCarpetaPrivada(c: CarpetaPrivada): Long
    @Query("UPDATE carpeta_privada SET nombre = :nombre WHERE id = :id") suspend fun renombrarCarpetaPrivada(id: Long, nombre: String)
    @Query("DELETE FROM carpeta_privada WHERE id = :id AND NOT EXISTS (SELECT 1 FROM privada WHERE dentro = :id)") suspend fun quitarCarpetaVacia(id: Long)
    @Query("UPDATE privada SET dentro = :carpeta WHERE id = :id") suspend fun ponerEnCarpeta(id: Long, carpeta: Long?)
    @Query("UPDATE privada SET dentro = NULL WHERE dentro = :carpeta") suspend fun vaciarCarpeta(carpeta: Long)
    @Transaction suspend fun ponerEnCarpeta(ids: Collection<Long>, carpeta: Long?) = ids.forEach { ponerEnCarpeta(it, carpeta) }

    /** En una sola operación, para que un doble toque no cree dos iguales. */
    @Transaction
    suspend fun carpetaPrivadaLlamada(nombre: String): Long =
        listaCarpetasPrivadas().firstOrNull { it.nombre.equals(nombre.trim(), true) }?.id ?: crearCarpetaPrivada(CarpetaPrivada(nombre = nombre.trim()))

    /** Sus fotos se quedan en la carpeta privada. */
    @Transaction
    suspend fun eliminarCarpetaPrivada(id: Long) {
        vaciarCarpeta(id)
        quitarCarpetaVacia(id)
    }

    @Query("DELETE FROM meta WHERE fotoId = :id") suspend fun olvidarMeta(id: Long)
    @Query("DELETE FROM analisis WHERE fotoId = :id") suspend fun olvidarAnalisis(id: Long)
    @Query("DELETE FROM etiqueta WHERE fotoId = :id") suspend fun olvidarEtiquetas(id: Long)
    @Query("DELETE FROM texto WHERE fotoId = :id") suspend fun olvidarTexto(id: Long)
    @Query("DELETE FROM lugar WHERE fotoId = :id") suspend fun olvidarLugar(id: Long)
    @Query("DELETE FROM album_foto WHERE fotoId = :id") suspend fun olvidarAlbumes(id: Long)

    /** Borra todo lo que se sabe de fotos que ya no están: incluye el texto que se leyó en ellas. */
    @Transaction
    suspend fun olvidar(ids: Collection<Long>) = ids.forEach {
        olvidarMeta(it)
        olvidarAnalisis(it)
        olvidarEtiquetas(it)
        olvidarTexto(it)
        olvidarLugar(it)
        olvidarAlbumes(it)
    }

    /** Cambia la decisión sobre varias fotos sin perder el resto de sus datos. */
    @Transaction
    suspend fun cambiar(ids: Collection<Long>, cambio: (Meta) -> Meta) = guardar(ids.map { cambio(meta(it) ?: Meta(it)) })
}

@Database(
    entities = [
        Meta::class, AnalisisFoto::class, Album::class, AlbumFoto::class,
        Etiqueta::class, TextoFoto::class, LugarFoto::class, Privada::class, CarpetaPrivada::class,
    ],
    version = 6,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6)],
)
abstract class BaseDatos : RoomDatabase() {
    abstract fun dao(): CurationDao
}
