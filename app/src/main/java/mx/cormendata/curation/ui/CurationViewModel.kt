package mx.cormendata.curation.ui

import android.content.IntentSender
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mx.cormendata.curation.CurationApp
import mx.cormendata.curation.data.Ajustes
import mx.cormendata.curation.data.Album
import mx.cormendata.curation.data.AlbumFoto
import mx.cormendata.curation.data.AnalisisFoto
import mx.cormendata.curation.data.CurationDao
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.data.Meta
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.Analisis
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Gris
import mx.cormendata.curation.domain.Grupo
import mx.cormendata.curation.domain.Limpieza
import mx.cormendata.curation.domain.Textos

/** Todo lo que las pantallas necesitan, ya cruzado. */
data class Estado(
    val fotos: List<FotoInfo>,
    val papelera: List<Foto>,
    val albumes: List<AlbumInfo>,
    val repetidas: List<List<FotoInfo>>,
    val candidatas: Map<Grupo, List<FotoInfo>>,
) {
    val porId = fotos.associateBy { it.id }
    val pendientes = fotos.filter { !it.revisada && !it.descartada }
    val descartadas = fotos.filter { it.descartada }
    val sinAnalizar = fotos.count { it.hash == null && !it.foto.esVideo }
    fun deAlbum(id: Long) = fotos.filter { id in it.albumes }
    val nombres = albumes.associate { it.id to it.nombre }
}

/** Mensaje breve; con [deshacer] ofrece revertir la acción. */
class Aviso(val texto: String, val deshacer: (suspend () -> Unit)? = null)

/** Confirmación que solo el sistema puede mostrar (mover a la papelera, borrar). */
class Solicitud(val intent: IntentSender, val alAprobar: suspend () -> Unit)

private data class Decision(val previa: Meta, val album: Long?)

@OptIn(FlowPreview::class)
class CurationViewModel(
    private val fuente: FuenteFotos,
    private val dao: CurationDao,
    private val preferencias: Preferencias,
    private val calculo: CoroutineDispatcher = Dispatchers.Default,
    private val ahora: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val ajustes: StateFlow<Ajustes> = preferencias.ajustes

    private val dispositivo = MutableStateFlow<Pair<List<Foto>, List<Foto>>?>(null)
    val estado: StateFlow<Estado?> = combine(
        dispositivo.filterNotNull(), dao.metas(), dao.analisis(), dao.albumes(), dao.relaciones(),
    ) { (fotos, papelera), metas, analisis, albumes, relaciones ->
        val m = metas.associateBy { it.fotoId }
        val an = analisis.associateBy { it.fotoId }
        val r = relaciones.groupBy({ it.fotoId }, { it.albumId })
        val info = fotos.map { f ->
            val x = m[f.id]
            val a = an[f.id]?.takeIf { it.bytes == f.bytes }
            FotoInfo(f, x?.favorita == true, x?.revisada == true, x?.descartada == true, r[f.id]?.toSet().orEmpty(), a?.hash, a?.nitidez)
        }
        // Lo ya descartado se maneja en Ordenar; no se propone dos veces.
        val limpiables = info.filter { !it.descartada }
        Estado(
            fotos = info,
            papelera = papelera,
            albumes = albumes.map { AlbumInfo(it.id, it.nombre, it.portada) },
            repetidas = Limpieza.repetidas(limpiables),
            candidatas = Grupo.entries.associateWith { Limpieza.candidatas(it, limpiables, ahora()) },
        )
    }.flowOn(calculo).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val canalAvisos = Channel<Aviso>(Channel.BUFFERED)
    val avisos = canalAvisos.receiveAsFlow()
    private val canalSolicitudes = Channel<Solicitud>(Channel.BUFFERED)
    val solicitudes = canalSolicitudes.receiveAsFlow()

    /** Selección múltiple: `null` cuando no está activa. */
    var seleccion by mutableStateOf<Set<Long>?>(null)
    /** Álbum al que se están añadiendo fotos desde la cuadrícula. */
    var destino by mutableStateOf<Long?>(null)
    /** Fotos abiertas a pantalla completa y con cuál empezar. */
    var visor by mutableStateOf<Pair<List<Long>, Long>?>(null)

    private val historial = mutableStateListOf<Decision>()
    val puedeDeshacer get() = historial.isNotEmpty()

    private var escucha: Job? = null
    private var analizando: Job? = null

    /** Se llama al obtener permiso y cada vez que la app vuelve al frente. */
    fun cargar() {
        viewModelScope.launch { recargar() }
        if (escucha == null) {
            escucha = viewModelScope.launch { fuente.cambios.debounce(700).collect { recargar() } }
        }
    }

    private suspend fun recargar() {
        dispositivo.value = fuente.fotos() to fuente.papelera()
        if (analizando?.isActive != true) analizando = viewModelScope.launch(calculo) { analizar() }
    }

    /** Calcula huella y nitidez de lo que falte, por lotes para no redibujar en cada foto. */
    private suspend fun analizar() {
        val hechas = dao.analisis().first().associateBy { it.fotoId }
        val lote = ArrayList<AnalisisFoto>()
        for (f in dispositivo.value?.first.orEmpty()) {
            if (f.esVideo || hechas[f.id]?.bytes == f.bytes) continue
            val b = fuente.miniatura(f)
            // Sin miniatura (archivo dañado) se anota como nítida y sin huella: así no se reintenta ni se propone borrar.
            lote += if (b == null) AnalisisFoto(f.id, 0, Int.MAX_VALUE, f.bytes) else {
                val g = b.aGris()
                AnalisisFoto(f.id, Analisis.huella(g), Analisis.nitidez(g), f.bytes)
            }
            if (lote.size >= 40) {
                dao.guardarAnalisis(lote.toList())
                lote.clear()
            }
        }
        if (lote.isNotEmpty()) dao.guardarAnalisis(lote)
    }

    fun guardarAjustes(a: Ajustes) = preferencias.guardar(a)

    // ---- Selección ----
    fun alternar(id: Long) {
        val s = seleccion ?: emptySet()
        val n = if (id in s) s - id else s + id
        seleccion = if (n.isEmpty() && destino == null) null else n
    }

    fun alternarVarias(ids: List<Long>) {
        val s = seleccion ?: emptySet()
        seleccion = if (s.containsAll(ids)) s - ids.toSet() else s + ids
    }

    fun terminarSeleccion() {
        seleccion = null
        destino = null
    }

    // ---- Organizar ----
    private fun hacer(bloque: suspend () -> Unit) {
        viewModelScope.launch { bloque() }
    }

    fun avisar(texto: String) {
        canalAvisos.trySend(Aviso(texto))
    }

    fun favoritas(ids: Collection<Long>) = hacer {
        val porId = estado.value?.porId ?: return@hacer
        val quitar = ids.all { porId[it]?.favorita == true }
        dao.cambiar(ids) { it.copy(favorita = !quitar) }
        if (ids.size > 1) avisar(if (quitar) "Quitadas de favoritas" else "Añadidas a favoritas")
    }

    fun crearAlbum(nombre: String, ids: Collection<Long> = emptyList(), alCrear: (Long) -> Unit = {}) = hacer {
        val id = dao.crear(Album(nombre = nombre.trim()))
        if (ids.isNotEmpty()) guardarEn(id, nombre.trim(), ids)
        alCrear(id)
    }

    fun agregarA(album: AlbumInfo, ids: Collection<Long>) = hacer { guardarEn(album.id, album.nombre, ids) }

    private suspend fun guardarEn(id: Long, nombre: String, ids: Collection<Long>) {
        val nuevas = ids.filter { id !in (estado.value?.porId?.get(it)?.albumes ?: emptySet()) }
        dao.agregar(nuevas.map { AlbumFoto(id, it) })
        dao.cambiar(ids) { it.copy(revisada = true) }
        canalAvisos.trySend(Aviso("Guardado en $nombre") { nuevas.forEach { dao.quitar(id, it) } })
    }

    fun quitarDe(album: AlbumInfo, ids: Collection<Long>) = hacer {
        ids.forEach { dao.quitar(album.id, it) }
        canalAvisos.trySend(Aviso("Quitado de ${album.nombre}") { dao.agregar(ids.map { AlbumFoto(album.id, it) }) })
    }

    fun renombrarAlbum(id: Long, nombre: String) = hacer { dao.renombrar(id, nombre.trim()) }
    fun portada(album: Long, foto: Long) = hacer {
        dao.portada(album, foto)
        avisar("Portada actualizada")
    }
    fun eliminarAlbum(id: Long) = hacer {
        dao.eliminarAlbum(id)
        avisar("Álbum eliminado; las fotos siguen en tu galería")
    }

    // ---- Ordenar deslizando ----
    private val turno = Mutex()
    private fun enOrden(bloque: suspend () -> Unit) = hacer { turno.withLock { bloque() } }

    fun decidir(id: Long, conservar: Boolean, favorita: Boolean = false, album: Long? = null) = enOrden {
        val previa = dao.meta(id) ?: Meta(id)
        // Un doble toque rápido no debe decidir (ni registrar) dos veces la misma foto.
        if (previa.revisada || previa.descartada) return@enOrden
        val nueva = album != null && album !in (estado.value?.porId?.get(id)?.albumes ?: emptySet())
        if (nueva) dao.agregar(listOf(AlbumFoto(album, id)))
        dao.guardar(listOf(previa.copy(revisada = conservar, descartada = !conservar, favorita = previa.favorita || favorita)))
        historial += Decision(previa, album.takeIf { nueva })
    }

    fun deshacerDecision() = enOrden {
        val d = historial.removeLastOrNull() ?: return@enOrden
        d.album?.let { dao.quitar(it, d.previa.fotoId) }
        dao.guardar(listOf(d.previa))
    }

    fun rescatarDescartadas() = hacer {
        dao.cambiar(estado.value?.descartadas.orEmpty().map { it.id }) { it.copy(descartada = false, revisada = true) }
        historial.clear()
    }

    // ---- Papelera del sistema ----
    private suspend fun pedir(uris: List<android.net.Uri>, intent: (List<android.net.Uri>) -> IntentSender?, alAprobar: suspend () -> Unit) {
        if (uris.isEmpty()) return
        val i = runCatching { intent(uris) }.getOrElse {
            avisar("El sistema no permitió este cambio")
            return
        }
        if (i == null) {
            alAprobar()
        } else {
            enCurso = Solicitud(i, alAprobar).also { canalSolicitudes.send(it) }
        }
    }

    /** Vive aquí, y no en la pantalla, para no perder la respuesta si se gira el teléfono con el diálogo abierto. */
    private var enCurso: Solicitud? = null

    fun responder(aprobada: Boolean) = hacer {
        val s = enCurso ?: return@hacer
        enCurso = null
        if (aprobada) s.alAprobar() else avisar("No se cambió nada")
    }

    fun aPapelera(ids: Collection<Long>) = hacer {
        // Android rechaza solicitudes con más de 2000 archivos.
        val fotos = ids.mapNotNull { estado.value?.porId?.get(it) }.take(2000)
        pedir(fotos.map { it.foto.uri }, { fuente.pedirPapelera(it, true) }) {
            dao.cambiar(fotos.map { it.id }) { it.copy(descartada = false, revisada = true) }
            historial.clear()
            terminarSeleccion()
            recargar()
            avisar("${Textos.cuenta(fotos.size, "foto")} en la papelera · ${Textos.peso(fotos.sumOf { it.foto.bytes })}")
        }
    }

    fun restaurar(fotos: List<Foto>) = hacer {
        pedir(fotos.take(2000).map { it.uri }, { fuente.pedirPapelera(it, false) }) {
            terminarSeleccion()
            recargar()
            avisar(Textos.cuenta(minOf(fotos.size, 2000), "foto restaurada", "fotos restauradas"))
        }
    }

    fun borrar(fotos: List<Foto>) = hacer {
        pedir(fotos.take(2000).map { it.uri }, fuente::pedirBorrado) {
            terminarSeleccion()
            recargar()
            avisar("${Textos.peso(fotos.take(2000).sumOf { it.bytes })} liberados")
        }
    }

    suspend fun buscar(consulta: String): List<FotoInfo> = withContext(calculo) {
        estado.value?.let { Textos.buscar(it.fotos, it.nombres, consulta) }.orEmpty()
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val app = this[androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as CurationApp
                CurationViewModel(app.fuente, app.base.dao(), app.preferencias)
            }
        }
    }
}

private fun Bitmap.aGris(): Gris {
    // loadThumbnail puede devolver un mapa en memoria gráfica, del que no se leen píxeles.
    val b = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val px = IntArray(b.width * b.height)
    b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    return Gris.deArgb(b.width, b.height, px)
}
