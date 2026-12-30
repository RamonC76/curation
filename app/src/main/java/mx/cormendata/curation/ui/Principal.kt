package mx.cormendata.curation.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mx.cormendata.curation.R
import mx.cormendata.curation.data.Ajustes
import mx.cormendata.curation.data.Lectura
import mx.cormendata.curation.data.Tema
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Grupo
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenCoral
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTealBright

enum class Pestana(val titulo: String, val icono: ImageVector) {
    ALBUMES("Álbumes", Icons.Outlined.PhotoAlbum),
    FOTOS("Fotos", Icons.Outlined.Photo),
    ORDENAR("Ordenar", Icons.AutoMirrored.Filled.PlaylistAddCheck),
    LIMPIAR("Limpiar", Icons.Outlined.CleaningServices),
}

/** Pantallas dentro de una pestaña. Se guardan como texto para sobrevivir al cierre del proceso. */
sealed interface Destino {
    data class DeAlbum(val id: Long) : Destino
    data class DeColeccion(val c: Coleccion) : Destino
    data class DeCarpeta(val nombre: String) : Destino
    data class DeLugar(val nombre: String) : Destino
    data class DeEtiqueta(val nombre: String) : Destino
    data class DeGrupo(val g: Grupo) : Destino
    data object Papelera : Destino

    fun clave() = when (this) {
        is DeAlbum -> "a:$id"
        is DeColeccion -> "c:${c.name}"
        is DeCarpeta -> "f:$nombre"
        is DeLugar -> "l:$nombre"
        is DeEtiqueta -> "e:$nombre"
        is DeGrupo -> "g:${g.name}"
        Papelera -> "p:"
    }

    companion object {
        fun de(clave: String): Destino = clave.drop(2).let { v ->
            when (clave[0]) {
                'a' -> DeAlbum(v.toLong())
                'c' -> DeColeccion(Coleccion.valueOf(v))
                'f' -> DeCarpeta(v)
                'l' -> DeLugar(v)
                'e' -> DeEtiqueta(v)
                'g' -> DeGrupo(Grupo.valueOf(v))
                else -> Papelera
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Principal(vm: CurationViewModel, parcial: Boolean = false, alElegirMas: () -> Unit = {}) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    val ajustes by vm.ajustes.collectAsStateWithLifecycle()
    var pestana by rememberSaveable { mutableStateOf(Pestana.ALBUMES) }
    var clave by rememberSaveable { mutableStateOf<String?>(null) }
    var buscando by rememberSaveable { mutableStateOf(false) }
    var verAjustes by rememberSaveable { mutableStateOf(false) }
    var nuevoAlbum by rememberSaveable { mutableStateOf(false) }
    var portadaDe by rememberSaveable { mutableStateOf<Long?>(null) }
    var verAcerca by rememberSaveable { mutableStateOf(false) }
    var paraPrivada by remember { mutableStateOf<List<Long>?>(null) }
    var albumPrivado by remember { mutableStateOf<AlbumInfo?>(null) }
    var paraEtiqueta by remember { mutableStateOf<List<Long>?>(null) }
    val actividad = LocalActivity.current
    var paraAlbum by remember { mutableStateOf<List<Long>?>(null) }
    val avisos = remember { SnackbarHostState() }
    val alcance = rememberCoroutineScope()

    LaunchedEffect(vm) {
        vm.avisos.collect { a ->
            avisos.currentSnackbarData?.dismiss()
            launch {
                val r = avisos.showSnackbar(a.texto, if (a.deshacer != null) "Deshacer" else null, duration = if (a.deshacer != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) a.deshacer?.invoke()
            }
        }
    }
    val sistema = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.responder(r.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(vm) {
        vm.solicitudes.collect {
            sistema.launch(IntentSenderRequest.Builder(it.intent).build())
        }
    }

    val boveda = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.alVolverDeEnviar() }

    val e = estado
    if (e == null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val destino = clave?.let(Destino::de)
    val albumes = remember(e, ajustes.orden, ajustes.inverso) { e.albumesEn(ajustes) }
    val ir = { p: Pestana, d: Destino? ->
        vm.terminarSeleccion()
        pestana = p
        clave = d?.clave()
    }
    val sel = vm.seleccion
    BackHandler(sel != null || destino != null || pestana != Pestana.ALBUMES) {
        when {
            sel != null -> vm.terminarSeleccion()
            destino != null -> clave = null
            else -> pestana = Pestana.ALBUMES
        }
    }
    val aBoveda = { ids: List<Long> ->
        if (ids.size > MAXIMO_COMPARTIR) {
            vm.avisar("Envía hasta $MAXIMO_COMPARTIR fotos a la vez")
        } else {
            vm.alEnviar(ids)
            boveda.launch(intentCompartir(ids.mapNotNull { e.porId[it]?.foto }, "Elige tu app de bóveda"))
        }
    }
    val abrir = { ids: List<Long>, id: Long -> vm.visor = ids to id }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                if (sel != null) {
                    BarraSeleccion(e, sel, vm)
                } else {
                    Cabecera(pestana, destino, e, { clave = null }) {
                        if (destino is Destino.DeAlbum) {
                            e.albumes.firstOrNull { it.id == destino.id }?.let { a ->
                                MenuAlbum(a, e.deAlbum(a.id).isNotEmpty(), vm, { portadaDe = a.id }, { albumPrivado = a }, { vm.destino = a.id; vm.seleccion = emptySet(); pestana = Pestana.FOTOS; clave = null }) { clave = null }
                            }
                        } else if (destino == null) {
                            IconButton({ buscando = true }) { Icon(Icons.Default.Search, "Buscar") }
                            IconButton({ verAjustes = true }) { Icon(Icons.Default.Tune, "Ajustes") }
                        }
                    }
                }
            },
            bottomBar = {
                if (sel == null) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        Pestana.entries.forEach { p ->
                            NavigationBarItem(
                                pestana == p, { ir(p, null) },
                                icon = {
                                    val n = e.pendientes.size
                                    BadgedBox({ if (p == Pestana.ORDENAR && n > 0) Badge(containerColor = CormenCoral, contentColor = CormenNavyDeep) { Text(if (n > 999) "999+" else "$n") } }) { Icon(p.icono, null) }
                                },
                                label = { Text(p.titulo) },
                                colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface),
                            )
                        }
                    }
                } else {
                    AccionesSeleccion(e, sel, destino, vm, { paraEtiqueta = it }, { paraPrivada = it }, aBoveda, { paraAlbum = it }) { ir(Pestana.ALBUMES, Destino.DeAlbum(it)) }
                }
            },
            snackbarHost = {
                // En Ordenar y en los grupos de limpieza abajo hay botones que el aviso no debe tapar.
                val botones = destino is Destino.DeGrupo || (destino == null && pestana == Pestana.ORDENAR)
                SnackbarHost(avisos, Modifier.padding(bottom = if (botones) 84.dp else 0.dp))
            },
        ) { p ->
            Box(Modifier.fillMaxSize().padding(p)) {
                when (destino) {
                    null -> when (pestana) {
                        Pestana.FOTOS -> PantallaFotos(e, ajustes, vm, parcial, alElegirMas, { ir(Pestana.ORDENAR, null) }, abrir)
                        Pestana.ALBUMES -> PantallaAlbumes(e, albumes, ajustes, { o, i -> vm.guardarAjustes(ajustes.copy(orden = o, inverso = i)) }, !vm.puedeUbicar(), alElegirMas, {
                            when {
                                actividad == null -> Unit
                                hayBloqueo(actividad) -> autenticar(actividad) { vm.privadaAbierta = true }
                                else -> vm.avisar("Activa un bloqueo de pantalla en tu teléfono para usarla")
                            }
                        }, vm.mueveSinPreguntar, vm::moverPendientes, { vm.dejarDondeEstan() }, { nuevoAlbum = true }) { clave = it.clave() }
                        Pestana.ORDENAR -> PantallaOrdenar(e, albumes, vm, { paraPrivada = it }, aBoveda) { abrir(listOf(it), it) }
                        Pestana.LIMPIAR -> PantallaLimpiar(e) { clave = it.clave() }
                    }
                    is Destino.DeGrupo -> PantallaGrupo(destino.g, e, vm)
                    Destino.Papelera -> PantallaPapelera(e.papelera, ajustes, vm)
                    else -> Cuadricula(fotosDe(destino, e), ajustes, vm, abrir, vacio = {
                        Vacio(Icons.Outlined.PhotoAlbum, "Todavía no hay fotos", "Mantén pulsada una foto en tu galería y elige «Álbum» para guardarla aquí.")
                    })
                }
            }
        }
        portadaDe?.let { id -> e.albumes.firstOrNull { it.id == id } }?.let { PantallaPortada(it, e.deAlbum(it.id), ajustes.columnas, vm) { portadaDe = null } }
        if (buscando) PantallaBuscar(vm, { buscando = false }, abrir)
        if (vm.visor != null) PantallaVisor(e, vm, { paraPrivada = it }, aBoveda) { paraAlbum = it }
        vm.editando?.let(e.porId::get)?.let { PantallaEditor(it, vm) }
        if (vm.privadaAbierta) PantallaPrivada(vm, ajustes.columnas)
        vm.video?.let { PantallaVideo(it, vm) }
        if (verAcerca) PantallaAcerca { verAcerca = false }
        // Con el visor o la búsqueda encima, los avisos del Scaffold quedarían tapados.
        if (buscando || vm.visor != null || vm.privadaAbierta || portadaDe != null) SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    if (nuevoAlbum) DialogoTexto("Nuevo álbum", alCerrar = { nuevoAlbum = false }) { n -> vm.crearAlbum(n) { id -> alcance.launch { clave = Destino.DeAlbum(id).clave() } } }
    paraAlbum?.let { ids -> HojaAlbum(e, albumes, ids, vm) { paraAlbum = null } }
    if (verAjustes) HojaAjustes(ajustes, vm, alElegirMas, { verAjustes = false; verAcerca = true }) { verAjustes = false }
    paraPrivada?.let { ids -> DialogoPrivada(ids.size, null, vm, { paraPrivada = null }) { vm.aPrivada(ids, it) } }
    albumPrivado?.let { a ->
        val ids = e.deAlbum(a.id).map { it.id }
        DialogoPrivada(ids.size, a.nombre, vm, { albumPrivado = null }) { vm.aPrivada(ids, it, a) { clave = null } }
    }
    vm.porBorrar?.let { f ->
        AlertDialog(
            { vm.porBorrar = null }, title = { Text("¿Borrar ${Textos.cuenta(f.size, "foto")} para siempre?") }, text = { Text("No se ${if (f.size == 1) "podrá" else "podrán"} recuperar.") },
            confirmButton = { TextButton(vm::confirmarBorrado) { TextoAccion("Borrar") } },
            dismissButton = { TextButton({ vm.porBorrar = null }) { TextoAccion("Cancelar") } },
        )
    }
    vm.consulta?.let { DialogoAjenas(it, vm) }
    vm.porQuitar?.let { ids ->
        val una = ids.size == 1
        AlertDialog(
            { vm.porQuitar = null },
            title = { Text(if (una) "¿Ya se guardó en la otra app?" else "¿Ya se guardaron en la otra app?") },
            text = { Text("La otra app recibió una copia. Compruébalo antes de quitar ${if (una) "la original" else "las originales"} de tu galería; ${if (una) "quedará" else "quedarán"} 30 días en la papelera.") },
            confirmButton = { TextButton({ vm.porQuitar = null; vm.aPapelera(ids) }) { TextoAccion("Sí, quitar") } },
            dismissButton = { TextButton({ vm.porQuitar = null; vm.terminarSeleccion() }) { TextoAccion("No, dejar aquí") } },
        )
    }
    paraEtiqueta?.let { ids -> DialogoTexto("Etiquetar ${Textos.cuenta(ids.size, "foto")}", alCerrar = { paraEtiqueta = null }) { vm.etiquetar(ids, it); vm.terminarSeleccion() } }
    vm.moviendo?.let { (n, total) ->
        AlertDialog({}, confirmButton = {}, title = { Text(vm.tituloAvance) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("$n de $total. No cierres la app.")
                LinearProgressIndicator({ n / total.toFloat() }, Modifier.fillMaxWidth())
            }
        })
    }
}

private fun fotosDe(d: Destino, e: Estado): List<FotoInfo> = when (d) {
    is Destino.DeAlbum -> e.deAlbum(d.id)
    is Destino.DeColeccion -> e.fotos.filter(d.c.pasa)
    is Destino.DeCarpeta -> e.fotos.filter { it.foto.carpeta == d.nombre }
    is Destino.DeLugar -> e.fotos.filter { it.lugar == d.nombre }
    is Destino.DeEtiqueta -> e.fotos.filter { d.nombre in it.etiquetas }
    else -> emptyList()
}

@Composable
fun Barra(contenido: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            Modifier.fillMaxWidth().background(CormenNavyDeep).statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, content = contenido,
        )
    }
}

@Composable
fun RowScope.Titulo(t: String, detalle: String?) {
    Column(Modifier.weight(1f).padding(start = 8.dp)) {
        Text(t, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detalle != null) Text(detalle, color = CormenTealBright, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Cabecera(pestana: Pestana, d: Destino?, e: Estado, alVolver: () -> Unit, acciones: @Composable RowScope.() -> Unit) = Barra {
    if (d != null) IconButton(alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
    else if (pestana == Pestana.ALBUMES) Image(painterResource(R.drawable.ic_curation_logo), null, Modifier.size(48.dp))
    fun resumen(f: List<FotoInfo>) = "${Textos.cuenta(f.size, "foto")} · ${Textos.peso(f.sumOf { it.foto.bytes })}"
    when (d) {
        null -> when (pestana) {
            Pestana.FOTOS -> Titulo("Fotos", resumen(e.fotos))
            Pestana.ALBUMES -> Titulo("Álbumes", Textos.cuenta(e.albumes.size, "álbum", "álbumes"))
            Pestana.ORDENAR -> Titulo("Ordenar", if (e.pendientes.isEmpty()) "Todo al día" else "${Textos.cuenta(e.pendientes.size, "foto")} por decidir")
            Pestana.LIMPIAR -> Titulo("Limpiar", null)
        }
        is Destino.DeGrupo -> Titulo(d.g.titulo, null)
        Destino.Papelera -> Titulo("Papelera", "${Textos.cuenta(e.papelera.size, "foto")} · ${Textos.peso(e.papelera.sumOf { it.bytes })}")
        else -> Titulo(
            when (d) {
                is Destino.DeAlbum -> e.nombres[d.id].orEmpty()
                is Destino.DeColeccion -> d.c.titulo
                is Destino.DeCarpeta -> d.nombre
                is Destino.DeLugar -> d.nombre
                is Destino.DeEtiqueta -> d.nombre.replaceFirstChar { it.titlecase(Textos.ES) }
                else -> ""
            },
            resumen(fotosDe(d, e)),
        )
    }
    acciones()
}

@Composable
private fun MenuAlbum(a: AlbumInfo, conFotos: Boolean, vm: CurationViewModel, alPortada: () -> Unit, alPrivada: () -> Unit, alAgregar: () -> Unit, alEliminar: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    var renombrar by remember { mutableStateOf(false) }
    var eliminar by remember { mutableStateOf(false) }
    IconButton(alAgregar) { Icon(Icons.Default.Add, "Añadir fotos") }
    Box {
        IconButton({ abierto = true }) { Icon(Icons.Default.MoreVert, "Opciones del álbum") }
        DropdownMenu(abierto, { abierto = false }) {
            DropdownMenuItem({ Text("Elegir portada") }, { abierto = false; alPortada() }, enabled = conFotos)
            DropdownMenuItem({ Text("Cambiar nombre") }, { abierto = false; renombrar = true })
            DropdownMenuItem({ Text("Mover a la carpeta privada") }, { abierto = false; alPrivada() }, enabled = conFotos)
            DropdownMenuItem({ Text("Eliminar álbum") }, { abierto = false; eliminar = true })
        }
    }
    if (renombrar) DialogoTexto("Cambiar nombre", a.nombre, { renombrar = false }) { vm.renombrarAlbum(a.id, it) }
    if (eliminar) AlertDialog(
        { eliminar = false }, title = { Text("¿Eliminar «${a.nombre}»?") }, text = { Text("Deja de ser un álbum en Curation. La carpeta ${a.ruta.dropLast(1)} y sus fotos se quedan en tu teléfono.") },
        confirmButton = { TextButton({ eliminar = false; alEliminar(); vm.eliminarAlbum(a.id) }) { TextoAccion("Eliminar") } },
        dismissButton = { TextButton({ eliminar = false }) { TextoAccion("Cancelar") } },
    )
}

/** Lo que guarda WhatsApp, por ejemplo, deja de encontrarse en el chat si cambia de carpeta. */
@Composable
private fun DialogoAjenas(t: Map<FotoInfo, AlbumInfo>, vm: CurationViewModel) {
    val n = t.keys.count { it.foto.esDeOtraApp }
    AlertDialog(
        { vm.consulta = null },
        title = { Text(if (n == 1) "Una foto es de WhatsApp u otra app" else "$n fotos son de WhatsApp u otra app") },
        text = {
            Text(
                "Si ${if (n == 1) "la mueves" else "las mueves"} a la carpeta del álbum, podría${if (n == 1) "" else "n"} dejar de verse en esa app.\n\n" +
                    "Si ${if (n == 1) "la dejas" else "las dejas"} donde ${if (n == 1) "está, llevará" else "están, llevarán"} el nombre del álbum como etiqueta.",
            )
        },
        confirmButton = { TextButton({ vm.responderConsulta(true) }) { TextoAccion("Mover") } },
        dismissButton = { TextButton({ vm.responderConsulta(false) }) { TextoAccion("Dejar ahí") } },
    )
}

@Composable
private fun BarraSeleccion(e: Estado, sel: Set<Long>, vm: CurationViewModel) = Barra {
    IconButton(vm::terminarSeleccion) { Icon(Icons.Default.Close, "Cancelar selección") }
    val n = Textos.cuenta(sel.size, "seleccionada")
    val album = vm.destino?.let(e.nombres::get)
    if (album != null) Titulo("Añadir a $album", n) else Titulo(n, Textos.peso(sel.sumOf { e.porId[it]?.foto?.bytes ?: e.papelera.firstOrNull { p -> p.id == it }?.bytes ?: 0 }))
}

@Composable
private fun AccionesSeleccion(e: Estado, sel: Set<Long>, destino: Destino?, vm: CurationViewModel, alEtiquetar: (List<Long>) -> Unit, alPrivada: (List<Long>) -> Unit, alBoveda: (List<Long>) -> Unit, alAlbum: (List<Long>) -> Unit, alTerminar: (Long) -> Unit) {
    val c = LocalContext.current
    val hay = sel.isNotEmpty()
    Surface {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = 72.dp).padding(horizontal = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            val album = e.albumes.firstOrNull { it.id == vm.destino }
            when {
                album != null -> Button({ vm.agregarA(album, sel); alTerminar(album.id) }, Modifier.weight(1f).padding(10.dp).heightIn(min = 48.dp), enabled = hay) { Text("Añadir ${sel.size}") }
                destino == Destino.Papelera -> {
                    val f = e.papelera.filter { it.id in sel }
                    Accion(Icons.Outlined.RestoreFromTrash, "Restaurar", activa = hay) { vm.restaurar(f) }
                    Accion(Icons.Outlined.DeleteForever, "Borrar ya", activa = hay) { vm.borrar(f) }
                }
                else -> {
                    Accion(Icons.Outlined.FavoriteBorder, "Favorita", activa = hay) { vm.favoritas(sel); vm.terminarSeleccion() }
                    val actual = (destino as? Destino.DeAlbum)?.let { d -> e.albumes.firstOrNull { it.id == d.id } }
                    if (actual != null) Accion(Icons.Outlined.RemoveCircleOutline, "Quitar", activa = hay) { vm.quitarDe(actual, sel); vm.terminarSeleccion() }
                    else Accion(Icons.Outlined.PhotoAlbum, "Álbum", activa = hay) { alAlbum(sel.toList()) }
                    Accion(Icons.Outlined.Share, "Compartir", activa = hay) { compartir(c, sel.mapNotNull { e.porId[it]?.foto }) }
                    Accion(Icons.Outlined.Delete, "Papelera", activa = hay) { vm.aPapelera(sel) }
                    Box {
                        var mas by remember { mutableStateOf(false) }
                        Accion(Icons.Default.MoreVert, "Más", activa = hay) { mas = true }
                        DropdownMenu(mas, { mas = false }) {
                            if (actual != null) DropdownMenuItem({ Text("Mover a otro álbum") }, { mas = false; alAlbum(sel.toList()) })
                            DropdownMenuItem({ Text("Etiquetar") }, { mas = false; alEtiquetar(sel.toList()) })
                            DropdownMenuItem({ Text("Mover a privada") }, { mas = false; alPrivada(sel.toList()) })
                            DropdownMenuItem({ Text("Enviar a otra bóveda") }, { mas = false; alBoveda(sel.toList()) })
                            if (actual != null && sel.size in 1..AlbumInfo.MAXIMO_PORTADA) DropdownMenuItem({ Text("Usar como portada") }, { mas = false; vm.portada(actual.id, sel.toList()); vm.terminarSeleccion() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PantallaPapelera(fotos: List<Foto>, ajustes: Ajustes, vm: CurationViewModel) {
    if (fotos.isEmpty()) {
        Vacio(Icons.Outlined.Delete, "La papelera está vacía", "Lo que descartes esperará aquí por si cambias de opinión.")
        return
    }
    val sel = vm.seleccion
    LazyVerticalGrid(GridCells.Fixed(ajustes.columnas), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Toca las que quieras restaurar o borrar.", Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ vm.alternarVarias(fotos.map { it.id }) }) { TextoAccion("Todas") }
            }
        }
        items(fotos, key = { it.id }) { f ->
            val dias = f.caduca?.let { ((it - System.currentTimeMillis()) / 86_400_000L).toInt().coerceAtLeast(1) }
            Celda(f, sel?.contains(f.id), etiqueta = dias?.let { Textos.cuenta(it, "día") }) { vm.alternar(f.id) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PantallaBuscar(vm: CurationViewModel, alCerrar: () -> Unit, alAbrir: (List<Long>, Long) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    // `null` mientras no se haya buscado: así no parpadea «Sin resultados».
    var r by remember { mutableStateOf<List<FotoInfo>?>(null) }
    val estado by vm.estado.collectAsStateWithLifecycle()
    val foco = remember { FocusRequester() }
    BackHandler(onBack = alCerrar)
    LaunchedEffect(Unit) { foco.requestFocus() }
    LaunchedEffect(q, estado) {
        delay(120)
        r = if (q.isBlank()) null else vm.buscar(q)
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        Barra {
            IconButton(alCerrar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar búsqueda") }
            TextField(
                q, { q = it }, Modifier.weight(1f).focusRequester(foco).testTag("buscar"), placeholder = { Text("Mes, ciudad, texto de un ticket…", color = Color(0xFFC3C9E2)) }, singleLine = true,
                trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Borrar", tint = Color.White) } },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    cursorColor = CormenTealBright, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        val hallazgos = r
        when {
            q.isBlank() -> Vacio(Icons.Outlined.Search, "¿Qué foto buscas?", "Escribe un mes, una ciudad, una etiqueta o las palabras de un ticket o un chat.") {
                val ideas = estado?.let { x -> x.etiquetas.take(6).map { it.first } + x.lugares.take(6).map { it.first.substringBefore(',') } }.orEmpty().distinct()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { ideas.forEach { t -> SuggestionChip({ q = t }, { Text(t) }) } }
            }
            hallazgos == null -> Unit
            hallazgos.isEmpty() -> Vacio(Icons.Outlined.Search, "Sin resultados", "Prueba con otra palabra, una carpeta o un mes.")
            else -> LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text(Textos.cuenta(hallazgos.size, "resultado"), Modifier.padding(16.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                items(hallazgos, key = { it.id }) { f -> Celda(f.foto, null, favorita = f.favorita) { alAbrir(hallazgos.map { it.id }, f.id) } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaAlbum(e: Estado, albumes: List<AlbumInfo>, ids: List<Long>, vm: CurationViewModel, alCerrar: () -> Unit) {
    var nuevo by remember { mutableStateOf(false) }
    if (nuevo) {
        DialogoTexto("Nuevo álbum", alCerrar = alCerrar) { vm.crearAlbum(it, ids); vm.terminarSeleccion() }
        return
    }
    ModalBottomSheet(alCerrar) {
        Text(if (ids.size == 1) "Mover al álbum" else "Mover ${ids.size} fotos a", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            FilaOpcion(Icons.Default.Add, "Nuevo álbum") { nuevo = true }
            albumes.forEach { a ->
                val dentro = ids.all { e.porId[it]?.album == a.id }
                FilaOpcion(Icons.Outlined.PhotoAlbum, a.nombre, if (dentro) "Ya está aquí; toca para quitarla" else Textos.cuenta(e.deAlbum(a.id).size, "foto"), { if (dentro) Icon(Icons.Default.Check, null) }) {
                    if (dentro) vm.quitarDe(a, ids) else vm.agregarA(a, ids)
                    vm.terminarSeleccion()
                    alCerrar()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaAjustes(a: Ajustes, vm: CurationViewModel, alUbicar: () -> Unit, alAcerca: () -> Unit, alCerrar: () -> Unit) {
    val c = LocalContext.current
    ModalBottomSheet(alCerrar) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            Text("Ajustes", style = MaterialTheme.typography.titleLarge)
            Opciones("Tema", Tema.entries.map { it to it.titulo }, a.tema) { vm.guardarAjustes(a.copy(tema = it)) }
            Opciones("Agrupar fotos", listOf(false to "Por día", true to "Por mes"), a.porMes) { vm.guardarAjustes(a.copy(porMes = it)) }
            Opciones("Fotos por fila", (2..5).map { it to "$it" }, a.columnas) { vm.guardarAjustes(a.copy(columnas = it)) }
            Opciones("Buscar texto en", Lectura.entries.map { it to it.titulo }, a.lectura) { vm.guardarAjustes(a.copy(lectura = it)) }
            Text(
                "Permite encontrar un ticket o un chat por sus palabras. Avanza mientras usas la app y se pausa con el ahorro de batería.",
                Modifier.padding(top = 4.dp, bottom = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
            if (Build.VERSION.SDK_INT >= 31) {
                val falta = vm.administra && !vm.puedeUbicar()
                FilaOpcion(
                    Icons.AutoMirrored.Outlined.DriveFileMove, "Mover sin preguntar",
                    when {
                        falta -> "Falta un permiso: toca para permitir la ubicación de las fotos."
                        vm.administra -> "Activado. Tampoco pregunta al enviar a la papelera; antes de borrar para siempre, sí."
                        else -> "Android dejará de confirmar cada cambio. Se activa en los ajustes del teléfono."
                    },
                    { if (vm.mueveSinPreguntar) Icon(Icons.Default.Check, "Activado") },
                ) {
                    if (falta) alUbicar() else abrir(c, Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.fromParts("package", c.packageName, null)), vm)
                }
            }
            FilaOpcion(Icons.Outlined.Info, "Acerca de Curation", "Versión, privacidad y licencias", alTocar = alAcerca)
        }
    }
}

@Composable
private fun <T> Opciones(titulo: String, opciones: List<Pair<T, String>>, actual: T, alElegir: (T) -> Unit) {
    Text(titulo, Modifier.padding(top = 18.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        opciones.forEach { (v, t) -> FilterChip(v == actual, { alElegir(v) }, { Text(t) }) }
    }
}
