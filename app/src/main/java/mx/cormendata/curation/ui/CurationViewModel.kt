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
import kotlinx.coroutines.flow.map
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
import java.text.Collator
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
    val porMover = fotos.filter { it.porMover && !it.descartada && !it.paraPrivada }
    private val porAlbum = fotos.groupBy { it.album }
    fun deAlbum(id: Long) = porAlbum[id].orEmpty()
    val nombres = albumes.associate { it.id to it.nombre }
    fun albumesEn(a: Ajustes) = a.orden.ordenar(albumes, a.inverso, { it.nombre }) { deAlbum(it.id) }
}

/** Mensaje breve; con [deshacer] ofrece revertir la acción. */
class Aviso(val texto: String, val deshacer: (suspend () -> Unit)? = null)

/** Confirmación que solo el sistema puede mostrar (mover a la papelera, borrar). */
class Solicitud(val intent: IntentSender, val alAprobar: suspend () -> Unit, val alRechazar: suspend () -> Unit)

/** Lo que Curation averiguó o anotó de cada foto, aparte de las decisiones. */
private data class Anotado(val etiquetas: Map<Long, Set<String>>, val textos: Map<Long, TextoFoto>, val lugares: Map<Long, LugarFoto>)

/** [relaciones]: el álbum que tenía antes; `null` si la decisión no lo cambió. */
private data class Decision(val previa: Meta, val relaciones: List<AlbumFoto>?)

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
        val carpetas = albumes.map { it.info() }
        val porRuta = carpetas.associateBy { it.ruta.lowercase() }
        val r = relaciones.filter { !it.movida }.associate { it.fotoId to it.albumId }
        val info = fotos.map { f ->
            val x = m[f.id]
            val a = an[f.id]?.takeIf { it.bytes == f.bytes }
            val fisico = porRuta[f.ruta.lowercase()]?.id
            val album = r[f.id] ?: fisico
            FotoInfo(
                f, x?.favorita == true, x?.revisada == true, x?.descartada == true, album, album != fisico, a?.hash, a?.nitidez,
                notas.etiquetas[f.id].orEmpty(), notas.textos[f.id]?.takeIf { it.bytes == f.bytes }?.texto, notas.lugares[f.id]?.nombre,
                x?.paraPrivada == true,
            )
        }
        // Lo ya descartado se maneja en Ordenar; no se propone dos veces.
        val limpiables = info.filter { !it.descartada && !it.paraPrivada }
        Estado(
            fotos = info,
            papelera = papelera,
            albumes = carpetas,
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

    /** Sin diálogos de Android; entonces la app pregunta por su cuenta antes de borrar. */
    var administra by mutableStateOf(false)
        private set
    /** Para mover archivos, Android exige además el permiso de ubicación de las fotos. */
    val mueveSinPreguntar get() = administra && puedeUbicar()

    /** Se llama al obtener permiso y cada vez que la app vuelve al frente. */
    fun cargar() {
        administra = fuente.administra()
        viewModelScope.launch { recargar() }
        if (escucha == null) {
            escucha = viewModelScope.launch { fuente.cambios.debounce(700).collect { recargar() } }
        }
    }

    private val filaRecargar = Mutex()

    private suspend fun recargar() = filaRecargar.withLock {
        val antes = traslados
        val (fotos, papelera) = fuente.fotos() to fuente.papelera()
        dispositivo.value = fotos to papelera
        // Después: así una foto recién movida nunca aparece un instante fuera de su álbum.
        dao.organizar((fotos + papelera).associate { it.id to it.ruta })
        conciliarPrivadas(antes)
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

    /** Android crea la carpeta con la primera foto. Si ya existe una con ese nombre, el álbum es esa. */
    fun crearAlbum(nombre: String, ids: Collection<Long> = emptyList(), alCrear: (Long) -> Unit = {}) = hacer {
        val nuevo = AlbumInfo(0, nombre.trim())
        val id = dao.listaAlbumes().firstOrNull { it.info().ruta.equals(nuevo.ruta, true) }?.id ?: dao.crear(Album(nombre = nuevo.nombre))
        if (ids.isNotEmpty()) agregarA(AlbumInfo(id, nuevo.nombre), ids)
        alCrear(id)
    }

    /** Fotos de otra app a punto de moverse, con su álbum: hay que preguntar antes. */
    var consulta by mutableStateOf<Map<FotoInfo, AlbumInfo>?>(null)

    fun agregarA(album: AlbumInfo, ids: Collection<Long>) {
        val fotos = ids.mapNotNull { estado.value?.porId?.get(it) }.filterNot { it.album == album.id && !it.porMover }
        if (fotos.isEmpty()) avisar("Ya está en ${album.nombre}") else trasladar(fotos.associateWith { album })
    }

    /** Mueve lo asignado al ordenar, o en versiones donde los álbumes no eran carpetas. */
    fun moverPendientes() {
        val e = estado.value ?: return
        trasladar(e.porMover.mapNotNull { f -> e.albumes.firstOrNull { it.id == f.album }?.let { f to it } }.toMap())
    }

    fun dejarDondeEstan() = hacer {
        val e = estado.value ?: return@hacer
        soloEtiquetar(e.porMover.mapNotNull { f -> e.albumes.firstOrNull { it.id == f.album }?.let { f to it } }.toMap())
        historial.clear()
        avisar("Siguen en su carpeta, con el álbum como etiqueta")
    }

    fun responderConsulta(moverTodas: Boolean) {
        val t = consulta ?: return
        consulta = null
        if (moverTodas) return ejecutar(t)
        val (ajenas, propias) = t.entries.partition { it.key.foto.esDeOtraApp }
        hacer { soloEtiquetar(ajenas.associate { it.toPair() }) }
        if (propias.isNotEmpty()) ejecutar(propias.associate { it.toPair() }) else avisar("Siguen en su carpeta, con el álbum como etiqueta")
    }

    private suspend fun soloEtiquetar(t: Map<FotoInfo, AlbumInfo>) {
        dao.etiquetar(t.map { (f, a) -> Etiqueta(f.id, a.etiqueta) })
        // Quien ya estaba en la carpeta de otro álbum sigue en él.
        t.keys.forEach { f -> dao.asignar(f.id, emptyList()) }
    }

    private fun trasladar(t: Map<FotoInfo, AlbumInfo>) {
        if (t.keys.any { it.foto.esDeOtraApp }) consulta = t else ejecutar(t)
    }

    private fun origenDe(r: List<AlbumFoto>) = r.firstOrNull { it.origen.isNotEmpty() }?.origen.orEmpty()

    /** Android solo deja poner fotos y videos en estas carpetas. */
    private fun admitida(ruta: String) = ruta.startsWith("DCIM/", true) || ruta.startsWith("Pictures/", true)

    /**
     * Mueve cada foto a la carpeta de su álbum. Lo que no se pueda mover (o pase del límite) queda
     * anotado como pendiente, así que un corte a la mitad se retoma sin perder la asignación.
     */
    private fun ejecutar(t: Map<FotoInfo, AlbumInfo>) = hacer {
        if (t.isEmpty() || enTraslado) return@hacer
        val porId = t.mapKeys { it.key.id }
        // Android rechaza solicitudes con más de 2000 archivos.
        val fotos = t.keys.map { it.foto }.take(LIMITE)
        pedir(fotos.map { it.uri }, fuente::pedirEscritura) {
            val previas = t.keys.associate { it.id to dao.relacionesDe(it.id) }
            val origen = t.keys.associate { f -> f.id to origenDe(previas.getValue(f.id)).ifEmpty { if (f.album == null || f.porMover) f.foto.ruta else "" } }
            t.forEach { (f, a) -> dao.asignar(f.id, listOf(AlbumFoto(a.id, f.id, origen.getValue(f.id)))) }
            dao.cambiar(porId.keys) { it.copy(revisada = true) }
            historial.clear()
            val listas = mover(fotos, { porId.getValue(it.id).ruta })
            val nombre = t.values.distinctBy { it.id }.singleOrNull()?.nombre
            val faltan = t.size - listas.size
            val texto = when {
                listas.isEmpty() -> "No se pudieron mover; reintenta desde Álbumes"
                faltan > 0 -> Textos.cuenta(listas.size, "foto movida", "fotos movidas") + "; faltan $faltan"
                else -> (if (listas.size == 1) "Movida a " else "${listas.size} movidas a ") + (nombre ?: "sus álbumes")
            }
            // Android no deja devolver fotos a otras carpetas, como Descargas o la de WhatsApp.
            avisarDeshacer(texto, listas, previas)
        }
    }

    private fun avisarDeshacer(texto: String, listas: List<Foto>, previas: Map<Long, List<AlbumFoto>>) {
        val regresan = listas.isNotEmpty() && listas.all { admitida(it.ruta) }
        canalAvisos.trySend(Aviso(texto, if (!regresan) null else suspend {
            val n = mover(listas, { it.ruta }) { dao.asignar(it.id, previas.getValue(it.id)) }.size
            if (n < listas.size) avisar("${listas.size - n} no se pudieron devolver")
        }))
    }

    private val filaMover = Mutex()

    /** Mueve los archivos, uno por uno y un grupo a la vez. Devuelve los que sí se movieron; [CurationDao.organizar] los da por movidos al releer. */
    private suspend fun mover(fotos: List<Foto>, ruta: (Foto) -> String, alMover: suspend (Foto) -> Unit = {}): List<Foto> = filaMover.withLock {
        val listas = ArrayList<Foto>()
        try {
            tituloAvance = "Moviendo…"
            fotos.forEachIndexed { i, f ->
                moviendo = i to fotos.size
                if (fuente.mover(f, ruta(f))) {
                    alMover(f)
                    listas += f
                }
            }
        } finally {
            moviendo = null
        }
        recargar()
        listas
    }

    /** Devuelve las fotos a la carpeta de la que salieron. */
    fun quitarDe(album: AlbumInfo, ids: Collection<Long>) = hacer {
        if (enTraslado) return@hacer
        val (pendientes, dentro) = ids.mapNotNull { estado.value?.porId?.get(it) }.filter { it.album == album.id }.partition { it.porMover }
        val previas = (pendientes + dentro).associate { it.id to dao.relacionesDe(it.id) }
        pendientes.forEach { dao.asignar(it.id, emptyList()) }
        if (dentro.isEmpty()) {
            canalAvisos.trySend(Aviso("Quitada de ${album.nombre}") { pendientes.forEach { dao.asignar(it.id, previas.getValue(it.id)) } })
            return@hacer
        }
        val destino = dentro.associate { f ->
            f.id to (origenDe(previas.getValue(f.id)).takeIf { admitida(it) && !it.equals(album.ruta, true) } ?: "Pictures/Curation/")
        }
        val fotos = dentro.map { it.foto }.take(LIMITE)
        pedir(fotos.map { it.uri }, fuente::pedirEscritura) {
            val listas = mover(fotos, { destino.getValue(it.id) }) { dao.asignar(it.id, emptyList()) }
            val donde = listas.map { destino.getValue(it.id).trimEnd('/') }.distinct().singleOrNull()
            val faltan = dentro.size - listas.size
            val texto = if (listas.isEmpty()) "No se pudieron quitar" else
                (if (listas.size == 1) "Quitada" else "${listas.size} quitadas") + (donde?.let { "; ahora en $it" } ?: " de ${album.nombre}") + if (faltan > 0) "; faltan $faltan" else ""
            avisarDeshacer(texto, listas, previas)
        }
    }

    /** Cambia también el nombre de la carpeta, que para Android es mover sus fotos. */
    fun renombrarAlbum(id: Long, nombre: String) = hacer {
        val e = estado.value ?: return@hacer
        val actual = e.albumes.firstOrNull { it.id == id } ?: return@hacer
        val nuevo = AlbumInfo(id, nombre.trim(), actual.portada)
        if (e.albumes.any { it.id != id && it.ruta.equals(nuevo.ruta, true) }) return@hacer avisar("Ya tienes un álbum con ese nombre")
        val fotos = e.deAlbum(id).filter { !it.porMover }.map { it.foto }
        if (fotos.isEmpty() || nuevo.contiene(fotos[0])) return@hacer dao.renombrar(id, nuevo.nombre)
        if (enTraslado) return@hacer
        val primeras = fotos.take(LIMITE)
        pedir(primeras.map { it.uri }, fuente::pedirEscritura) {
            // Quedan como pendientes antes de renombrar: si algo se corta, siguen en el álbum y se retoma.
            val previas = fotos.associate { it.id to origenDe(dao.relacionesDe(it.id)) }
            dao.relacionar(fotos.map { AlbumFoto(id, it.id, previas.getValue(it.id)) })
            dao.renombrar(id, nuevo.nombre)
            val n = mover(primeras, { nuevo.ruta }).size
            avisar(if (n == fotos.size) "La carpeta ahora se llama ${nuevo.carpeta}" else "Faltan ${fotos.size - n} fotos por mover; continúa desde Álbumes")
        }
    }

    /** La primera es la principal; sin ninguna, la portada vuelve a ser automática. */
    fun portada(album: Long, fotos: List<Long>) = hacer {
        dao.portada(album, fotos.firstOrNull(), fotos.drop(1).joinToString(","))
        avisar(if (fotos.isEmpty()) "La portada se elegirá sola" else "Portada actualizada")
    }
    fun eliminarAlbum(id: Long) = hacer {
        dao.eliminarAlbum(id)
        avisar("Álbum eliminado; su carpeta sigue en tu teléfono")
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
            dao.asignar(id, dao.relacionesDe(f.id).map { it.copy(fotoId = id) })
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
    val carpetasPrivadas = dao.carpetasPrivadas().map { l -> l.sortedWith(compareBy(Collator.getInstance(Textos.ES)) { it.nombre }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var privadaAbierta by mutableStateOf(false)
    /** Avance al copiar: hechas y total. */
    var moviendo by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var tituloAvance by mutableStateOf("")
        private set
    private var enTraslado = false
        set(v) {
            field = v
            traslados++
        }

    /** Cambia al empezar y al terminar cada traslado a la carpeta privada. */
    private var traslados = 0

    fun archivo(p: Privada) = File(carpetaPrivada, p.archivo)
    fun puedeUbicar() = fuente.puedeUbicar()

    /**
     * Copia a la carpeta privada y pide al sistema borrar las originales. Cada copia queda anotada como
     * «por confirmar» antes de empezar, así que un cierre inesperado nunca deja una foto sin rastro.
     */
    fun aPrivada(ids: Collection<Long>, carpeta: String? = null, album: AlbumInfo? = null, alTerminar: () -> Unit = {}) = hacer {
        val fotos = ids.mapNotNull { estado.value?.porId?.get(it) }.take(LIMITE)
        if (fotos.isEmpty() || enTraslado) return@hacer
        enTraslado = true
        val previas = dao.listaCarpetasPrivadas().map { it.id }
        val dentro = carpeta?.let { dao.carpetaPrivadaLlamada(it) }
        val limpiar: suspend () -> Unit = { if (dentro != null && dentro !in previas) dao.quitarCarpetaVacia(dentro) }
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
                    favorita = f.favorita, albumes = f.album?.toString().orEmpty(), etiquetas = f.etiquetas.joinToString("\n"),
                    dentro = dentro, albumCompleto = album?.nombre.orEmpty(),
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
            if (listas.isEmpty()) {
                enTraslado = false
                limpiar()
            }
        }
        if (listas.isEmpty()) return@hacer avisar("No se pudieron copiar las fotos")
        val fin: suspend () -> Unit = {
            enTraslado = false
            recargar()
        }
        val rechazo: suspend () -> Unit = {
            fin()
            limpiar()
        }
        pedir(listas.map { it.foto.uri }, fuente::pedirBorrado, alRechazar = rechazo) {
            historial.clear()
            terminarSeleccion()
            fin()
            if (album != null && estaVacio(album)) {
                // Su nombre tampoco debe quedar a la vista; se rehace al sacar las fotos.
                dao.eliminarAlbum(album.id)
                alTerminar()
            }
            val faltan = ids.size - listas.size
            avisar(Textos.cuenta(listas.size, "foto movida", "fotos movidas") + " a la carpeta privada" + if (faltan > 0) "; faltan $faltan" else "")
        }
    }

    private suspend fun estaVacio(a: AlbumInfo): Boolean {
        val vivas = dispositivo.value?.first ?: return false
        val pendientes = dao.listaRelaciones().filter { it.albumId == a.id && !it.movida }.mapTo(HashSet()) { it.fotoId }
        return vivas.none { a.contiene(it) || it.id in pendientes }
    }

    fun crearCarpetaPrivada(nombre: String, fotos: Collection<Long> = emptyList()) = hacer { dao.ponerEnCarpeta(fotos, dao.carpetaPrivadaLlamada(nombre)) }

    /** [carpeta] nula: fuera de cualquier carpeta, pero siempre dentro de la privada. */
    fun ponerEnCarpeta(fotos: Collection<Long>, carpeta: Long?) = hacer { dao.ponerEnCarpeta(fotos, carpeta) }

    fun renombrarCarpetaPrivada(id: Long, nombre: String) = hacer {
        if (dao.listaCarpetasPrivadas().any { it.id != id && it.nombre.equals(nombre.trim(), true) }) avisar("Ya tienes una carpeta con ese nombre")
        else dao.renombrarCarpetaPrivada(id, nombre.trim())
    }

    fun eliminarCarpetaPrivada(id: Long) = hacer { dao.eliminarCarpetaPrivada(id) }

    /** El álbum al que vuelve una foto; si se guardó completo y ya no existe, se crea otra vez. */
    private suspend fun albumDeRegreso(p: Privada): AlbumInfo? {
        val albumes = dao.listaAlbumes().map { it.info() }
        p.albumes.split(',').mapNotNull(String::toLongOrNull).firstNotNullOfOrNull { x -> albumes.firstOrNull { it.id == x } }?.let { return it }
        if (p.albumCompleto.isEmpty()) return null
        return albumes.firstOrNull { it.ruta.equals(AlbumInfo(0, p.albumCompleto).ruta, true) }
            ?: AlbumInfo(dao.crear(Album(nombre = p.albumCompleto)), p.albumCompleto)
    }

    /**
     * Decide qué hacer con las copias por confirmar: si la original sigue en la galería, sobra la copia.
     * Solo vale con una lectura posterior al último traslado: una anterior todavía muestra originales
     * ya borradas, y se perdería la única copia.
     */
    private suspend fun conciliarPrivadas(antes: Int) {
        val porConfirmar = dao.porConfirmar()
        if (enTraslado || traslados != antes) return
        val (vivas, papelera) = dispositivo.value ?: return
        val presentes = (vivas + papelera).mapTo(HashSet()) { it.id }
        for (p in porConfirmar) {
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
        for (p in lista) {
            // Vuelve a la carpeta de su álbum, aunque mientras tanto haya cambiado de nombre.
            val a = albumDeRegreso(p)
            val id = try {
                fuente.publicar(archivo(p), if (a == null) p else p.copy(ruta = a.ruta, carpeta = a.carpeta))
            } catch (_: Exception) {
                continue
            }
            // La copia privada se borra solo cuando la foto ya está completa en la galería.
            dao.guardar(listOf(Meta(id, favorita = p.favorita, revisada = true)))
            if (a != null) dao.asignar(id, listOf(AlbumFoto(a.id, id, p.ruta.takeUnless { it.equals(a.ruta, true) }.orEmpty(), true)))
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
        // Solo se anota: las fotos se mueven juntas al confirmar, para no interrumpir con el diálogo de Android en cada una.
        val previas = if (album != null && album != estado.value?.porId?.get(id)?.album) dao.relacionesDe(id) else null
        if (previas != null) dao.asignar(id, listOf(AlbumFoto(album!!, id, origenDe(previas))))
        dao.guardar(listOf(previa.copy(revisada = conservar, descartada = !conservar, favorita = previa.favorita || favorita, paraPrivada = privada)))
        historial += Decision(previa, previas)
    }

    fun deshacerDecision() = enOrden {
        val d = historial.removeLastOrNull() ?: return@enOrden
        d.relaciones?.let { dao.asignar(d.previa.fotoId, it) }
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
            val texto = "${Textos.cuenta(fotos.size, "foto")} en la papelera · ${Textos.peso(fotos.sumOf { it.foto.bytes })}"
            // Si Android no preguntó, un toque accidental debe poder revertirse.
            canalAvisos.trySend(Aviso(texto, if (!fuente.administra()) null else suspend { restaurar(fotos.map { it.foto }) }))
        }
    }

    fun restaurar(fotos: List<Foto>) = hacer {
        pedir(fotos.take(2000).map { it.uri }, { fuente.pedirPapelera(it, false) }) {
            terminarSeleccion()
            recargar()
            avisar(Textos.cuenta(minOf(fotos.size, 2000), "foto restaurada", "fotos restauradas"))
        }
    }

    /** Fotos a punto de borrarse para siempre, cuando Android ya no lo confirma. */
    var porBorrar by mutableStateOf<List<Foto>?>(null)

    fun borrar(fotos: List<Foto>) {
        if (fuente.administra()) porBorrar = fotos.take(LIMITE) else borrarYa(fotos)
    }

    fun confirmarBorrado() {
        porBorrar?.let(::borrarYa)
        porBorrar = null
    }

    private fun borrarYa(fotos: List<Foto>) = hacer {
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
        private const val LIMITE = 2000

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
