package mx.cormendata.curation.ui

import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.PowerManager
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
import mx.cormendata.curation.data.Analizador
import mx.cormendata.curation.data.CurationDao
import mx.cormendata.curation.data.Etiqueta
import mx.cormendata.curation.data.FuenteFotos
import mx.cormendata.curation.data.LugarFoto
import mx.cormendata.curation.data.Meta
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.data.Privada
import mx.cormendata.curation.data.TextoFoto
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.Edicion
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Grupo
import mx.cormendata.curation.domain.Limpieza
import mx.cormendata.curation.domain.Textos
import java.io.File
import java.io.IOException
import java.util.UUID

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
    val paraPrivada = fotos.filter { it.paraPrivada }
    val sinAnalizar = fotos.count { it.hash == null && !it.foto.esVideo }
    val lugares = fotos.filter { it.lugar != null }.groupBy { it.lugar!! }.toList().sortedByDescending { it.second.size }
    val etiquetas = fotos.flatMap { f -> f.etiquetas.map { it to f } }.groupBy({ it.first }, { it.second }).toList().sortedByDescending { it.second.size }
    fun deAlbum(id: Long) = fotos.filter { id in it.albumes }
    val nombres = albumes.associate { it.id to it.nombre }
}

/** Mensaje breve; con [deshacer] ofrece revertir la acción. */
class Aviso(val texto: String, val deshacer: (suspend () -> Unit)? = null)

/** Confirmación que solo el sistema puede mostrar (mover a la papelera, borrar). */
class Solicitud(val intent: IntentSender, val alAprobar: suspend () -> Unit, val alRechazar: suspend () -> Unit)

/** Lo que Curation averiguó o anotó de cada foto, aparte de las decisiones. */
private data class Anotado(val etiquetas: Map<Long, Set<String>>, val textos: Map<Long, TextoFoto>, val lugares: Map<Long, LugarFoto>)

private data class Decision(val previa: Meta, val album: Long?)

@OptIn(FlowPreview::class)
class CurationViewModel(
    private val fuente: FuenteFotos,
    private val dao: CurationDao,
    private val preferencias: Preferencias,
    private val analizador: Analizador,
    private val carpetaPrivada: File,
    /** Leer texto es pesado: se pausa cuando el teléfono pide ahorrar batería. */
    private val hayEnergia: () -> Boolean = { true },
    private val calculo: CoroutineDispatcher = Dispatchers.Default,
    private val ahora: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val ajustes: StateFlow<Ajustes> = preferencias.ajustes

    private val dispositivo = MutableStateFlow<Pair<List<Foto>, List<Foto>>?>(null)
    private val anotado = combine(dao.etiquetas(), dao.textos(), dao.lugares()) { e, t, l ->
        Anotado(e.groupBy({ it.fotoId }, { it.nombre }).mapValues { it.value.toSet() }, t.associateBy { it.fotoId }, l.associateBy { it.fotoId })
    }
    private val albumes = combine(dao.albumes(), dao.relaciones(), ::Pair)
    val estado: StateFlow<Estado?> = combine(
        dispositivo.filterNotNull(), dao.metas(), dao.analisis(), albumes, anotado,
    ) { (fotos, papelera), metas, analisis, (albumes, relaciones), notas ->
        val m = metas.associateBy { it.fotoId }
        val an = analisis.associateBy { it.fotoId }
        val r = relaciones.groupBy({ it.fotoId }, { it.albumId })
        val info = fotos.map { f ->
            val x = m[f.id]
            val a = an[f.id]?.takeIf { it.bytes == f.bytes }
            FotoInfo(
                f, x?.favorita == true, x?.revisada == true, x?.descartada == true, r[f.id]?.toSet().orEmpty(), a?.hash, a?.nitidez,
                notas.etiquetas[f.id].orEmpty(), notas.textos[f.id]?.takeIf { it.bytes == f.bytes }?.texto, notas.lugares[f.id]?.nombre,
                x?.paraPrivada == true,
            )
        }
        // Lo ya descartado se maneja en Ordenar; no se propone dos veces.
        val limpiables = info.filter { !it.descartada && !it.paraPrivada }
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

    var video by mutableStateOf<Video?>(null)

    /** Cierra la carpeta privada y lo que se esté viendo de ella. */
    fun bloquear() {
        privadaAbierta = false
        if (video?.privado == true) video = null
    }

    private val historial = mutableStateListOf<Decision>()
    val puedeDeshacer get() = historial.isNotEmpty()

    private var escucha: Job? = null
    private var huellas: Job? = null
    private var lugares: Job? = null
    private var lectura: Job? = null

    /** Se llama al obtener permiso y cada vez que la app vuelve al frente. */
    fun cargar() {
        viewModelScope.launch { recargar() }
        if (escucha == null) {
            escucha = viewModelScope.launch { fuente.cambios.debounce(700).collect { recargar() } }
        }
    }

    private suspend fun recargar() {
        dispositivo.value = fuente.fotos() to fuente.papelera()
        conciliarPrivadas()
        analizar()
    }

    private fun analizar() {
        val fotos = { dispositivo.value?.first.orEmpty() }
        if (huellas?.isActive != true) huellas = viewModelScope.launch(calculo) { analizador.huellas(fotos) }
        if (lugares?.isActive != true) lugares = viewModelScope.launch(calculo) { analizador.lugares(fotos) }
        if (lectura?.isActive != true) lectura = viewModelScope.launch(calculo) {
            // Lo ligero primero; leer texto tarda mucho más.
            huellas?.join()
            lugares?.join()
            analizador.textos(fotos, { ajustes.value.lectura }, hayEnergia)
        }
    }

    fun guardarAjustes(a: Ajustes) {
        val cambio = a.lectura != ajustes.value.lectura
        preferencias.guardar(a)
        if (cambio) analizar()
    }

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

    /**
     * Mueve las fotos a la carpeta del álbum, visible desde cualquier app. El álbum sigue igual en Curation.
     * Cada archivo se mueve por separado: si algo se interrumpe, basta repetirlo con las que falten.
     */
    fun convertirEnCarpeta(album: AlbumInfo, ids: Collection<Long>) = hacer {
        if (moviendo != null || enTraslado) return@hacer
        val todas = ids.mapNotNull { estado.value?.porId?.get(it)?.foto }.filterNot(album::contiene)
        // Android rechaza solicitudes con más de 2000 archivos.
        val fotos = todas.take(2000)
        pedir(fotos.map { it.uri }, fuente::pedirEscritura) {
            val listas = mover(fotos) { album.ruta }
            val faltan = todas.size - listas.size
            val texto = when {
                listas.isEmpty() -> "No se pudieron mover las fotos"
                faltan > 0 -> "${listas.size} en ${album.ruta.dropLast(1)}; faltan $faltan"
                else -> Textos.cuenta(listas.size, "foto") + " en ${album.ruta.dropLast(1)}"
            }
            // Android no deja devolver fotos a otras carpetas, como Descargas o la de WhatsApp.
            val regresan = listas.isNotEmpty() && listas.all { it.ruta.startsWith("DCIM/") || it.ruta.startsWith("Pictures/") }
            canalAvisos.trySend(Aviso(texto, if (!regresan) null else suspend {
                val n = mover(listas) { it.ruta }.size
                avisar(if (n == listas.size) "De vuelta en sus carpetas" else "${listas.size - n} no se pudieron devolver")
            }))
        }
    }

    /** Devuelve las que sí se movieron. */
    private suspend fun mover(fotos: List<Foto>, ruta: (Foto) -> String): List<Foto> {
        val listas = ArrayList<Foto>()
        try {
            tituloAvance = "Moviendo…"
            fotos.forEachIndexed { i, f ->
                moviendo = i to fotos.size
                if (fuente.mover(f, ruta(f))) listas += f
            }
        } finally {
            moviendo = null
        }
        recargar()
        return listas
    }

    fun etiquetar(ids: Collection<Long>, texto: String) = hacer {
        val nombre = texto.trim().lowercase(Textos.ES)
        if (nombre.isEmpty()) return@hacer
        val nuevas = ids.filter { nombre !in (estado.value?.porId?.get(it)?.etiquetas ?: emptySet()) }
        dao.etiquetar(nuevas.map { Etiqueta(it, nombre) })
        if (ids.size > 1) canalAvisos.trySend(Aviso("Etiqueta «$nombre» añadida") { nuevas.forEach { dao.quitarEtiqueta(it, nombre) } })
    }

    fun quitarEtiqueta(id: Long, nombre: String) = hacer { dao.quitarEtiqueta(id, nombre) }

    var leyendo by mutableStateOf(false)
        private set

    /** Lectura a petición, aunque los ajustes no incluyan esta foto. */
    fun leerAhora(f: FotoInfo) = hacer {
        if (leyendo) return@hacer
        leyendo = true
        val t = withContext(calculo) { analizador.leer(f.foto) }
        dao.guardarTextos(listOf(t))
        leyendo = false
        if (t.texto.isEmpty()) avisar("No encontramos texto en esta foto")
    }

    // ---- Editor ----
    /** Foto abierta en el editor. */
    var editando by mutableStateOf<Long?>(null)
    var guardando by mutableStateOf(false)
        private set

    suspend fun imagen(foto: Foto, maximo: Int): Bitmap? = fuente.imagen(foto, maximo)

    /** Guarda la edición como una foto nueva; la original no se toca. */
    fun guardarEdicion(f: FotoInfo, edicion: Edicion) = hacer {
        if (guardando) return@hacer
        guardando = true
        try {
            val id = withContext(calculo) {
                // Una foto enorme puede no caber en memoria al tamaño completo.
                val lista = try {
                    fuente.imagen(f.foto, 0)?.editada(edicion)
                } catch (_: OutOfMemoryError) {
                    fuente.imagen(f.foto, 4000)?.editada(edicion)
                } ?: throw IOException("No se pudo abrir la foto")
                fuente.guardarCopia(lista, f.foto)
            }
            dao.guardar(listOf(Meta(id, revisada = true)))
            dao.agregar(f.albumes.map { AlbumFoto(it, id) })
            dao.etiquetar(f.etiquetas.map { Etiqueta(id, it) })
            recargar()
            editando = null
            visor?.let { (ids, _) -> visor = (listOf(id) + ids) to id }
            avisar("Copia guardada; la original sigue igual")
        } catch (_: Exception) {
            avisar("No se pudo guardar la copia")
        } finally {
            guardando = false
        }
    }

    // ---- Otra app de bóveda ----
    /** Fotos compartidas con otra bóveda, mientras la persona está en esa app. */
    private var enviadas: List<Long>? = null
    /** Al volver: fotos que quizá ya no hagan falta en la galería. */
    var porQuitar by mutableStateOf<List<Long>?>(null)

    fun alEnviar(ids: List<Long>) {
        enviadas = ids
    }

    /** Compartir solo entrega una copia y Android no avisa si la otra app la guardó: hay que preguntar. */
    fun alVolverDeEnviar() {
        porQuitar = enviadas?.filter { it in (estado.value?.porId?.keys ?: emptySet()) }?.ifEmpty { null }
        enviadas = null
    }

    // ---- Carpeta privada ----
    val privadas = dao.privadas().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var privadaAbierta by mutableStateOf(false)
    /** Avance al copiar: hechas y total. */
    var moviendo by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var tituloAvance by mutableStateOf("")
        private set
    private var enTraslado = false

    fun archivo(p: Privada) = File(carpetaPrivada, p.archivo)
    fun puedeUbicar() = fuente.puedeUbicar()

    /**
     * Copia a la carpeta privada y pide al sistema borrar las originales. Cada copia queda anotada como
     * «por confirmar» antes de empezar, así que un cierre inesperado nunca deja una foto sin rastro.
     */
    fun aPrivada(ids: Collection<Long>) = hacer {
        val fotos = ids.mapNotNull { estado.value?.porId?.get(it) }.take(2000)
        if (fotos.isEmpty() || enTraslado) return@hacer
        enTraslado = true
        val listas = ArrayList<FotoInfo>()
        try {
            if (carpetaPrivada.usableSpace < fotos.sumOf { it.foto.bytes } + 50_000_000) {
                avisar("No hay espacio suficiente en el teléfono")
                return@hacer
            }
            tituloAvance = "Copiando…"
            moviendo = 0 to fotos.size
            for (f in fotos) {
                val x = f.foto
                val p = Privada(
                    archivo = UUID.randomUUID().toString() + "." + x.nombre.substringAfterLast('.', "bin").lowercase(), nombre = x.nombre, fecha = x.fecha,
                    bytes = x.bytes, ancho = x.ancho, alto = x.alto, carpeta = x.carpeta, ruta = x.ruta, esVideo = x.esVideo, original = x.id,
                    favorita = f.favorita, albumes = f.albumes.joinToString(","), etiquetas = f.etiquetas.joinToString("\n"),
                )
                val id = dao.guardarPrivada(p)
                try {
                    fuente.copiar(x, archivo(p))
                    listas += f
                } catch (_: Exception) {
                    archivo(p).delete()
                    dao.quitarPrivada(id)
                }
                moviendo = moviendo?.copy(first = listas.size)
            }
        } finally {
            moviendo = null
            if (listas.isEmpty()) enTraslado = false
        }
        if (listas.isEmpty()) return@hacer avisar("No se pudieron copiar las fotos")
        val fin: suspend () -> Unit = {
            enTraslado = false
            recargar()
        }
        pedir(listas.map { it.foto.uri }, fuente::pedirBorrado, alRechazar = fin) {
            historial.clear()
            terminarSeleccion()
            fin()
            avisar(Textos.cuenta(listas.size, "foto movida", "fotos movidas") + " a la carpeta privada")
        }
    }

    /** Decide qué hacer con las copias por confirmar: si la original sigue en la galería, sobra la copia. */
    private suspend fun conciliarPrivadas() {
        if (enTraslado) return
        val (vivas, papelera) = dispositivo.value ?: return
        val presentes = (vivas + papelera).mapTo(HashSet()) { it.id }
        for (p in dao.porConfirmar()) {
            if (p.original in presentes || !archivo(p).exists()) {
                archivo(p).delete()
                dao.quitarPrivada(p.id)
            } else {
                dao.confirmarPrivada(p.id)
                dao.olvidar(listOf(p.original))
            }
        }
    }

    fun sacarPrivadas(lista: List<Privada>) = hacer {
        if (moviendo != null) return@hacer
        tituloAvance = "Copiando…"
        moviendo = 0 to lista.size
        var bien = 0
        val existentes = estado.value?.nombres?.keys.orEmpty()
        for (p in lista) {
            val id = try {
                fuente.publicar(archivo(p), p)
            } catch (_: Exception) {
                continue
            }
            // La copia privada se borra solo cuando la foto ya está completa en la galería.
            dao.guardar(listOf(Meta(id, favorita = p.favorita, revisada = true)))
            dao.agregar(p.albumes.split(',').mapNotNull(String::toLongOrNull).filter { it in existentes }.map { AlbumFoto(it, id) })
            dao.etiquetar(p.etiquetas.split('\n').filter(String::isNotEmpty).map { Etiqueta(id, it) })
            archivo(p).delete()
            dao.quitarPrivada(p.id)
            bien++
            moviendo = bien to lista.size
        }
        moviendo = null
        recargar()
        avisar(if (bien == lista.size) "De vuelta en tu galería" else "${lista.size - bien} no se pudieron sacar; siguen en la carpeta privada")
    }

    fun borrarPrivadas(lista: List<Privada>) = hacer {
        lista.forEach {
            archivo(it).delete()
            dao.quitarPrivada(it.id)
        }
        avisar("${Textos.peso(lista.sumOf { it.bytes })} liberados")
    }

    // ---- Ordenar deslizando ----
    private val turno = Mutex()
    private fun enOrden(bloque: suspend () -> Unit) = hacer { turno.withLock { bloque() } }

    fun decidir(id: Long, conservar: Boolean, favorita: Boolean = false, album: Long? = null, privada: Boolean = false) = enOrden {
        val previa = dao.meta(id) ?: Meta(id)
        // Un doble toque rápido no debe decidir (ni registrar) dos veces la misma foto.
        if (previa.revisada || previa.descartada) return@enOrden
        val nueva = album != null && album !in (estado.value?.porId?.get(id)?.albumes ?: emptySet())
        if (nueva) dao.agregar(listOf(AlbumFoto(album, id)))
        dao.guardar(listOf(previa.copy(revisada = conservar, descartada = !conservar, favorita = previa.favorita || favorita, paraPrivada = privada)))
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

    fun dejarEnGaleria() = hacer {
        dao.cambiar(estado.value?.paraPrivada.orEmpty().map { it.id }) { it.copy(paraPrivada = false) }
        historial.clear()
    }

    // ---- Papelera del sistema ----
    private suspend fun pedir(uris: List<Uri>, intent: (List<Uri>) -> IntentSender?, alRechazar: suspend () -> Unit = {}, alAprobar: suspend () -> Unit) {
        if (uris.isEmpty()) return
        val i = runCatching { intent(uris) }.getOrElse {
            avisar("El sistema no permitió este cambio")
            alRechazar()
            return
        }
        if (i == null) {
            alAprobar()
        } else {
            enCurso = Solicitud(i, alAprobar, alRechazar).also { canalSolicitudes.send(it) }
        }
    }

    /** Vive aquí, y no en la pantalla, para no perder la respuesta si se gira el teléfono con el diálogo abierto. */
    private var enCurso: Solicitud? = null

    fun responder(aprobada: Boolean) = hacer {
        val s = enCurso ?: return@hacer
        enCurso = null
        if (aprobada) {
            s.alAprobar()
        } else {
            avisar("No se cambió nada")
            s.alRechazar()
        }
    }

    fun aPapelera(ids: Collection<Long>) = hacer {
        // Android rechaza solicitudes con más de 2000 archivos.
        val fotos = ids.mapNotNull { estado.value?.porId?.get(it) }.take(2000)
        pedir(fotos.map { it.foto.uri }, { fuente.pedirPapelera(it, true) }) {
            dao.cambiar(fotos.map { it.id }) { it.copy(descartada = false, revisada = true, paraPrivada = false) }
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
            dao.olvidar(fotos.take(2000).map { it.id })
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
                CurationViewModel(
                    app.fuente, app.base.dao(), app.preferencias, app.analizador, app.carpetaPrivada,
                    hayEnergia = { !app.getSystemService(PowerManager::class.java).isPowerSaveMode },
                )
            }
        }
    }
}
