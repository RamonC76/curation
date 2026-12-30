package mx.cormendata.curation.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import mx.cormendata.curation.data.CarpetaPrivada
import mx.cormendata.curation.data.Privada
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenNavyDeep

fun hayBloqueo(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure

/** Huella, rostro o el bloqueo del teléfono, lo que la persona tenga. */
fun autenticar(a: Activity, alEntrar: () -> Unit) {
    BiometricPrompt.Builder(a).setTitle("Carpeta privada").setSubtitle("Confirma que eres tú")
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build()
        .authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) = alEntrar()
        })
}

/**
 * Aviso previo a guardar en privado: dice qué pasa con las fotos y, si hace falta, qué se pierde.
 * Los nombres de las carpetas privadas no se muestran hasta comprobar quién es.
 */
@Composable
fun DialogoPrivada(n: Int, album: String?, vm: CurationViewModel, alCerrar: () -> Unit, alAceptar: (carpeta: String?) -> Unit) {
    val seguro = hayBloqueo(LocalContext.current)
    val actividad = LocalActivity.current
    val carpetas by vm.carpetasPrivadas.collectAsStateWithLifecycle()
    var carpeta by rememberSaveable { mutableStateOf(album) }
    var revelar by remember { mutableStateOf(false) }
    var nueva by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { revelar = false }
    AlertDialog(
        alCerrar,
        title = {
            Text(
                when {
                    !seguro -> "Primero protege tu teléfono"
                    album != null -> "¿Mover el álbum «$album» a la carpeta privada?"
                    else -> "¿Mover ${Textos.cuenta(n, "foto")} a la carpeta privada?"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (!seguro) {
                    Text("La carpeta privada se abre con tu huella, rostro o PIN. Activa un bloqueo de pantalla en los ajustes del teléfono.")
                    return@Column
                }
                Text(
                    (if (album != null) "${Textos.cuenta(n, "foto saldrá", "fotos saldrán")} de tu galería y el álbum dejará de verse; si las sacas, vuelve. " else "Saldrán de tu galería. ") +
                        "Solo se verán aquí, con tu huella, rostro o PIN." + if (vm.administra) "" else " Android te pedirá permiso para borrar las originales.",
                )
                Text("Importante: si desinstalas Curation o borras sus datos, estas fotos se pierden.")
                if (!vm.puedeUbicar()) Text("Sin el permiso de ubicación de fotos, perderán el dato de dónde se tomaron.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Guardar en: ${carpeta ?: "sin carpeta"}", Modifier.weight(1f), MaterialTheme.colorScheme.onSurface)
                    if (!revelar) TextButton({ actividad?.let { autenticar(it) { revelar = true } } }) { TextoAccion("Cambiar") }
                }
                if (revelar) ElegirCarpeta(carpetas, carpetas.firstOrNull { it.nombre.equals(carpeta, true) }?.id, { nueva = true }) { carpeta = it?.nombre }
            }
        },
        confirmButton = { TextButton({ alCerrar(); if (seguro) alAceptar(carpeta) }) { TextoAccion(if (seguro) "Mover" else "Entendido") } },
        dismissButton = { if (seguro) TextButton(alCerrar) { TextoAccion("Cancelar") } },
    )
    if (nueva) DialogoTexto("Nueva carpeta privada", alCerrar = { nueva = false }) { carpeta = it.trim() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElegirCarpeta(carpetas: List<CarpetaPrivada>, actual: Long?, alNueva: () -> Unit, alElegir: (CarpetaPrivada?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(false, alNueva, { Text("Nueva carpeta") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
        FilterChip(actual == null, { alElegir(null) }, { Text("Sin carpeta") })
        carpetas.forEach { FilterChip(it.id == actual, { alElegir(it) }, { Text(it.nombre) }) }
    }
}

private fun Privada.comoFoto(vm: CurationViewModel) =
    Foto(id, Uri.fromFile(vm.archivo(this)), nombre, fecha, bytes, ancho, alto, carpeta, esVideo)

/** Comparte con el nombre original; la otra app solo puede leer estos archivos. */
fun compartirPrivadas(c: Context, lista: List<Privada>, vm: CurationViewModel) {
    if (lista.size > MAXIMO_COMPARTIR) return vm.avisar("Envía hasta $MAXIMO_COMPARTIR fotos a la vez")
    compartir(c, lista.map { it.comoFoto(vm).copy(uri = FileProvider.getUriForFile(c, c.packageName + ".archivos", vm.archivo(it), it.nombre)) })
}

@Composable
fun PantallaPrivada(vm: CurationViewModel, columnas: Int) {
    val todas by vm.privadas.collectAsStateWithLifecycle()
    val carpetas by vm.carpetasPrivadas.collectAsStateWithLifecycle()
    var abierta by remember { mutableStateOf<Long?>(null) }
    val carpeta = carpetas.firstOrNull { it.id == abierta }
    val porCarpeta = remember(todas) { todas.groupBy { it.dentro } }
    val lista = porCarpeta[carpeta?.id].orEmpty()
    var nueva by remember { mutableStateOf(false) }
    var ubicar by remember { mutableStateOf<List<Privada>?>(null) }
    var sel by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var viendo by remember { mutableStateOf<Long?>(null) }
    var borrar by remember { mutableStateOf<List<Privada>?>(null) }
    val actividad = LocalActivity.current
    val c = LocalContext.current
    // Ni capturas de pantalla ni vista previa en «recientes» mientras está abierta.
    DisposableEffect(actividad) {
        actividad?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { actividad?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    BackHandler { if (viendo != null) viendo = null else if (sel.isNotEmpty()) sel = emptySet() else if (carpeta != null) abierta = null else vm.privadaAbierta = false }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Barra {
                if (sel.isEmpty()) {
                    IconButton({ if (carpeta != null) abierta = null else vm.privadaAbierta = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
                    val f = if (carpeta != null) lista else todas
                    Titulo(carpeta?.nombre ?: "Carpeta privada", "${Textos.cuenta(f.size, "foto")} · ${Textos.peso(f.sumOf { it.bytes })}")
                    if (carpeta == null) IconButton({ nueva = true }) { Icon(Icons.Outlined.CreateNewFolder, "Nueva carpeta") }
                    else MenuCarpeta(carpeta, lista, vm) { abierta = null }
                    IconButton({ vm.privadaAbierta = false }) { Icon(Icons.Outlined.Lock, "Bloquear") }
                } else {
                    IconButton({ sel = emptySet() }) { Icon(Icons.Default.Close, "Cancelar selección") }
                    Titulo(Textos.cuenta(sel.size, "seleccionada"), Textos.peso(lista.filter { it.id in sel }.sumOf { it.bytes }))
                }
            }
            if (carpeta != null && lista.isEmpty()) {
                Vacio(Icons.Outlined.Folder, "Carpeta vacía", "Selecciona fotos de tu carpeta privada y elige «Carpeta» para traerlas aquí.")
            } else if (todas.isEmpty() && carpetas.isEmpty()) {
                Vacio(Icons.Outlined.Lock, "Nada por aquí", "En tu galería, selecciona fotos y elige «Más», «Mover a privada». Un álbum completo se mueve desde su menú.")
            } else LazyVerticalGrid(
                GridCells.Fixed(columnas), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Viven solo dentro de Curation: sácalas antes de desinstalarla.", Modifier.padding(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (carpeta == null && sel.isEmpty()) items(carpetas, key = { "c${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { x ->
                    val f = porCarpeta[x.id].orEmpty()
                    FilaOpcion(Icons.Outlined.Folder, x.nombre, Textos.cuenta(f.size, "foto"), {
                        f.firstOrNull()?.let { Miniatura(it.comoFoto(vm), Modifier.size(44.dp).clip(MaterialTheme.shapes.small)) }
                    }) { abierta = x.id }
                }
                items(lista, key = { it.id }) { p ->
                    val alternar = { sel = if (p.id in sel) sel - p.id else sel + p.id }
                    Celda(p.comoFoto(vm), if (sel.isEmpty()) null else p.id in sel, favorita = p.favorita, alMantener = alternar) { if (sel.isEmpty()) viendo = p.id else alternar() }
                }
            }
            if (sel.isNotEmpty()) Surface {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp), Arrangement.SpaceEvenly) {
                    val elegidas = lista.filter { it.id in sel }
                    Accion(Icons.Outlined.Share, "Compartir") { compartirPrivadas(c, elegidas, vm) }
                    Accion(Icons.Outlined.Folder, "Carpeta") { ubicar = elegidas }
                    Accion(Icons.Outlined.LockOpen, "Sacar") { vm.sacarPrivadas(elegidas); sel = emptySet() }
                    Accion(Icons.Outlined.DeleteForever, "Borrar") { borrar = elegidas }
                }
            }
        }
        viendo?.let { id -> VisorPrivado(lista, id, vm, { viendo = null }, { ubicar = listOf(it) }) { borrar = listOf(it) } }
    }
    if (nueva) DialogoTexto("Nueva carpeta", alCerrar = { nueva = false }) { vm.crearCarpetaPrivada(it) }
    ubicar?.let { l ->
        var creando by remember { mutableStateOf(false) }
        val fin = { ubicar = null; sel = emptySet(); viendo = null }
        if (creando) {
            DialogoTexto("Nueva carpeta", alCerrar = { ubicar = null }) { n -> vm.crearCarpetaPrivada(n, l.map { it.id }); fin() }
        } else {
            AlertDialog(
                { ubicar = null }, title = { Text("Mover ${Textos.cuenta(l.size, "foto")} a") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ElegirCarpeta(carpetas, carpeta?.id, { creando = true }) { x -> vm.ponerEnCarpeta(l.map { it.id }, x?.id); fin() }
                    }
                },
                confirmButton = { TextButton({ ubicar = null }) { TextoAccion("Cancelar") } },
            )
        }
    }
    borrar?.let { b ->
        AlertDialog(
            { borrar = null }, title = { Text("¿Borrar ${Textos.cuenta(b.size, "foto")} para siempre?") },
            text = { Text("No pasan por la papelera: no se podrán recuperar.") },
            confirmButton = { TextButton({ vm.borrarPrivadas(b); borrar = null; sel = emptySet() }) { TextoAccion("Borrar") } },
            dismissButton = { TextButton({ borrar = null }) { TextoAccion("Cancelar") } },
        )
    }
}

@Composable
private fun MenuCarpeta(x: CarpetaPrivada, fotos: List<Privada>, vm: CurationViewModel, alSalir: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    var renombrar by remember { mutableStateOf(false) }
    var eliminar by remember { mutableStateOf(false) }
    Box {
        IconButton({ abierto = true }) { Icon(Icons.Default.MoreVert, "Opciones de la carpeta") }
        DropdownMenu(abierto, { abierto = false }) {
            DropdownMenuItem({ Text("Cambiar nombre") }, { abierto = false; renombrar = true })
            DropdownMenuItem({ Text("Sacar todas las fotos") }, { abierto = false; vm.sacarPrivadas(fotos) }, enabled = fotos.isNotEmpty())
            DropdownMenuItem({ Text("Eliminar carpeta") }, { abierto = false; if (fotos.isEmpty()) { alSalir(); vm.eliminarCarpetaPrivada(x.id) } else eliminar = true })
        }
    }
    if (renombrar) DialogoTexto("Cambiar nombre", x.nombre, { renombrar = false }) { vm.renombrarCarpetaPrivada(x.id, it) }
    if (eliminar) AlertDialog(
        { eliminar = false }, title = { Text("¿Eliminar «${x.nombre}»?") }, text = { Text("Sus fotos no se borran: quedan en la carpeta privada, sin carpeta.") },
        confirmButton = { TextButton({ eliminar = false; alSalir(); vm.eliminarCarpetaPrivada(x.id) }) { TextoAccion("Eliminar") } },
        dismissButton = { TextButton({ eliminar = false }) { TextoAccion("Cancelar") } },
    )
}

@Composable
private fun VisorPrivado(lista: List<Privada>, inicio: Long, vm: CurationViewModel, alCerrar: () -> Unit, alUbicar: (Privada) -> Unit, alBorrar: (Privada) -> Unit) {
    if (lista.isEmpty()) {
        LaunchedEffect(Unit) { alCerrar() }
        return
    }
    val c = LocalContext.current
    val pagina = rememberPagerState(remember { lista.indexOfFirst { it.id == inicio }.coerceAtLeast(0) }) { lista.size }
    val actual = lista[pagina.currentPage.coerceIn(lista.indices)]
    var ampliada by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pagina, Modifier.fillMaxSize(), key = { lista[it].id }, userScrollEnabled = !ampliada, pageSpacing = 12.dp) { i ->
            val p = lista[i]
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Ampliable(p.comoFoto(vm), i == pagina.currentPage, { ampliada = it }) {}
                if (p.esVideo) BotonReproducir { vm.video = Video(Uri.fromFile(vm.archivo(p)), p.nombre, privado = true) }
            }
        }
        Row(Modifier.fillMaxWidth().background(CormenNavyDeep.copy(alpha = .8f)).statusBarsPadding().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(alCerrar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(Textos.tituloDia(Textos.fecha(actual.fecha), LocalDate.now()), color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text("${pagina.currentPage + 1} de ${lista.size}", color = Color(0xFFD3D8EC), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(CormenNavyDeep.copy(alpha = .8f)).navigationBarsPadding().padding(vertical = 6.dp), Arrangement.SpaceEvenly) {
            Accion(Icons.Outlined.Share, "Compartir", Color.White) { compartirPrivadas(c, listOf(actual), vm) }
            Accion(Icons.Outlined.Folder, "Carpeta", Color.White) { alUbicar(actual) }
            Accion(Icons.Outlined.LockOpen, "Sacar", Color.White) { vm.sacarPrivadas(listOf(actual)) }
            Accion(Icons.Outlined.DeleteForever, "Borrar", Color.White) { alBorrar(actual) }
        }
    }
}

/** Abre otra app; si no hay ninguna que sirva, lo dice en vez de cerrarse. */
fun abrir(c: Context, i: Intent, vm: CurationViewModel) = try {
    c.startActivity(i)
} catch (_: android.content.ActivityNotFoundException) {
    vm.avisar("No hay una app para abrir este archivo")
}
