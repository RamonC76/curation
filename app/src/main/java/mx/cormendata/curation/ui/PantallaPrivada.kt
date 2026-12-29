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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.cormendata.curation.data.Privada
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import java.time.LocalDate

fun hayBloqueo(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure

/** Huella, rostro o el bloqueo del teléfono, lo que la persona tenga. */
fun autenticar(a: Activity, alEntrar: () -> Unit) {
    BiometricPrompt.Builder(a).setTitle("Carpeta privada").setSubtitle("Confirma que eres tú")
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build()
        .authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) = alEntrar()
        })
}

/** Aviso previo a guardar en privado: dice qué pasa con las fotos y, si hace falta, qué se pierde. */
@Composable
fun DialogoPrivada(n: Int, vm: CurationViewModel, alCerrar: () -> Unit, alAceptar: () -> Unit) {
    val seguro = hayBloqueo(LocalContext.current)
    AlertDialog(
        alCerrar,
        title = { Text(if (seguro) "¿Mover ${Textos.cuenta(n, "foto")} a la carpeta privada?" else "Primero protege tu teléfono") },
        text = {
            Text(
                if (!seguro) {
                    "La carpeta privada se abre con tu huella, rostro o PIN. Activa un bloqueo de pantalla en los ajustes del teléfono."
                } else {
                    "Saldrán de tu galería y solo se verán aquí, con tu huella, rostro o PIN." + (if (vm.administra) "" else " Android te pedirá permiso para borrar las originales.") + "\n\n" +
                        "Importante: si desinstalas Curation o borras sus datos, estas fotos se pierden." +
                        if (vm.puedeUbicar()) "" else "\n\nSin el permiso de ubicación de fotos, perderán el dato de dónde se tomaron."
                },
            )
        },
        confirmButton = { TextButton({ alCerrar(); if (seguro) alAceptar() }) { TextoAccion(if (seguro) "Mover" else "Entendido") } },
        dismissButton = { if (seguro) TextButton(alCerrar) { TextoAccion("Cancelar") } },
    )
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
    val lista by vm.privadas.collectAsStateWithLifecycle()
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
    BackHandler { if (viendo != null) viendo = null else if (sel.isNotEmpty()) sel = emptySet() else vm.privadaAbierta = false }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Barra {
                if (sel.isEmpty()) {
                    IconButton({ vm.privadaAbierta = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
                    Titulo("Carpeta privada", "${Textos.cuenta(lista.size, "foto")} · ${Textos.peso(lista.sumOf { it.bytes })}")
                    IconButton({ vm.privadaAbierta = false }) { Icon(Icons.Outlined.Lock, "Bloquear") }
                } else {
                    IconButton({ sel = emptySet() }) { Icon(Icons.Default.Close, "Cancelar selección") }
                    Titulo(Textos.cuenta(sel.size, "seleccionada"), Textos.peso(lista.filter { it.id in sel }.sumOf { it.bytes }))
                }
            }
            if (lista.isEmpty()) {
                Vacio(Icons.Outlined.Lock, "Nada por aquí", "En tu galería, selecciona fotos y elige «Más», «Mover a privada».")
            } else LazyVerticalGrid(
                GridCells.Fixed(columnas), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Viven solo dentro de Curation: sácalas antes de desinstalarla.", Modifier.padding(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Accion(Icons.Outlined.LockOpen, "Sacar") { vm.sacarPrivadas(elegidas); sel = emptySet() }
                    Accion(Icons.Outlined.DeleteForever, "Borrar") { borrar = elegidas }
                }
            }
        }
        viendo?.let { id -> VisorPrivado(lista, id, vm, { viendo = null }) { borrar = listOf(it) } }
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
private fun VisorPrivado(lista: List<Privada>, inicio: Long, vm: CurationViewModel, alCerrar: () -> Unit, alBorrar: (Privada) -> Unit) {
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
