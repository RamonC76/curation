package mx.cormendata.curation

import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.data.Analizador
import mx.cormendata.curation.data.CurationDao
import mx.cormendata.curation.data.LectorOnnx
import mx.cormendata.curation.data.LectorTexto
import mx.cormendata.curation.data.Privada
import mx.cormendata.curation.domain.Ciudades
import java.io.File
import java.io.IOException

/** Galería en memoria: aplica los cambios al momento, sin diálogo del sistema. */
class FuenteFalsa(iniciales: List<Foto>, private val lugares: Map<Long, DoubleArray> = emptyMap(), private val imagen: (Foto) -> Bitmap?) : FuenteFotos {
    /** Con un valor, simula el diálogo del sistema: el cambio espera a que la prueba lo aplique. */
    var dialogo: IntentSender? = null
    var alAceptar: () -> Unit = {}
    var fallaAlCopiar: Long? = null
    var ultimaCopia: Bitmap? = null
    private val vivas = iniciales.toMutableList()
    private val basura = mutableListOf<Foto>()
    override val cambios = MutableSharedFlow<Unit>()
    /** Retiene una lectura ya hecha, como cuando el teléfono tarda en responder. */
    var retener: CompletableDeferred<Unit>? = null
    override suspend fun fotos() = vivas.sortedByDescending { it.fecha }.also {
        val r = retener
        retener = null
        r?.await()
    }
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
        alAceptar = {
            basura.removeAll { it.uri in uris }
            vivas.removeAll { it.uri in uris }
        }
        if (dialogo == null) alAceptar()
        return dialogo
    }

    var fallaAlMover: Long? = null

    var administra = false
    override fun administra() = administra
    override fun pedirEscritura(uris: List<Uri>) = dialogo

    override suspend fun mover(foto: Foto, ruta: String): Boolean {
        val i = vivas.indexOfFirst { it.id == foto.id }
        if (i < 0 || foto.id == fallaAlMover) return false
        vivas[i] = vivas[i].copy(ruta = ruta, carpeta = ruta.trimEnd('/').substringAfterLast('/'), cambio = vivas.maxOf { it.cambio } + 1)
        return true
    }

    override suspend fun imagen(foto: Foto, maximo: Int) = imagen(foto)
    override fun puedeUbicar() = true
    override suspend fun ubicacion(foto: Foto) = lugares[foto.id]

    private fun agregar(f: Foto): Long {
        val id = (vivas + basura).maxOf { it.id } + 100
        vivas += f.copy(id = id, uri = Uri.parse("content://nueva/$id"))
        return id
    }

    override suspend fun guardarCopia(imagen: Bitmap, original: Foto): Long {
        ultimaCopia = imagen
        return agregar(original.copy(nombre = "editada.jpg"))
    }

    override suspend fun copiar(foto: Foto, destino: File) {
        destino.writeText("foto ${foto.id}")
        if (foto.id == fallaAlCopiar) throw IOException("sin espacio")
    }

    override suspend fun publicar(archivo: File, p: Privada): Long {
        check(archivo.readText() == "foto ${p.original}")
        return agregar(Foto(0, Uri.EMPTY, p.nombre, p.fecha, p.bytes, p.ancho, p.alto, p.carpeta, p.esVideo, ruta = p.ruta))
    }
}

/** Lee fotos llamadas `dias_minutos_carpeta_nombre.jpg` para dibujar la app con imágenes reales. */
fun fotosDeCarpeta(dir: File): List<Foto> = dir.listFiles { f -> f.extension == "jpg" }!!.sorted().mapIndexed { i, f ->
    val (dias, min, carpeta, nombre) = f.nameWithoutExtension.split('_', limit = 4)
    Foto(i + 1L, Uri.fromFile(f), "$nombre.jpg", System.currentTimeMillis() - (dias.toLong() * 1440 + min.toLong()) * 60_000, f.length() * 45, 3000, 4000, carpeta)
}

fun leer(f: Foto): Bitmap? = BitmapFactory.decodeFile(f.uri.path)

val ciudades by lazy { Ciudades(File("src/main/assets/ciudades.bin").inputStream()) }

/** El lector verdadero, con los mismos modelos que lleva la app. */
fun lectorReal() = LectorOnnx { File("src/main/assets/$it").readBytes() }

class LectorFalso(private val texto: String = "") : LectorTexto {
    override fun leer(imagen: Bitmap) = texto
    override fun liberar() = Unit
}

fun analizador(f: FuenteFotos, dao: CurationDao, lector: LectorTexto = LectorFalso()) = Analizador(f, dao, lector, lazy { ciudades })
