package mx.cormendata.curation.data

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

/** Lo que Curation guarda de cada foto. La foto en sí se queda en MediaStore. */
@Entity(tableName = "meta")
data class Meta(
    @PrimaryKey val fotoId: Long,
    val favorita: Boolean = false,
    val revisada: Boolean = false,
    val descartada: Boolean = false,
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
data class Album(@PrimaryKey(autoGenerate = true) val id: Long = 0, val nombre: String, val portada: Long? = null)

@Entity(
    tableName = "album_foto",
    primaryKeys = ["albumId", "fotoId"],
    foreignKeys = [ForeignKey(entity = Album::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("fotoId")],
)
data class AlbumFoto(val albumId: Long, val fotoId: Long)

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
    @Query("UPDATE album SET portada = :foto WHERE id = :id") suspend fun portada(id: Long, foto: Long)
    @Query("DELETE FROM album WHERE id = :id") suspend fun eliminarAlbum(id: Long)

    @Query("SELECT * FROM album_foto") fun relaciones(): Flow<List<AlbumFoto>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun agregar(r: List<AlbumFoto>)
    @Query("DELETE FROM album_foto WHERE albumId = :album AND fotoId = :foto") suspend fun quitar(album: Long, foto: Long)

    /** Cambia la decisión sobre varias fotos sin perder el resto de sus datos. */
    @Transaction
    suspend fun cambiar(ids: Collection<Long>, cambio: (Meta) -> Meta) = guardar(ids.map { cambio(meta(it) ?: Meta(it)) })
}

@Database(entities = [Meta::class, AnalisisFoto::class, Album::class, AlbumFoto::class], version = 1)
abstract class BaseDatos : RoomDatabase() {
    abstract fun dao(): CurationDao
}
