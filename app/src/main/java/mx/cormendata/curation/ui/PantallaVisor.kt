package mx.cormendata.curation.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenCoral
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import java.time.LocalDate

/** Máximo por envío: con más direcciones, el mensaje entre apps no cabe y Android lo rechaza. */
const val MAXIMO_COMPARTIR = 500

fun compartir(c: Context, fotos: List<Foto>) = c.startActivity(intentCompartir(fotos))

fun intentCompartir(todas: List<Foto>, titulo: String? = null): Intent {
    val fotos = todas.take(MAXIMO_COMPARTIR)
    val i = Intent(if (fotos.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = when {
            fotos.none { it.esVideo } -> "image/*"
            fotos.all { it.esVideo } -> "video/*"
            else -> "*/*"
        }
        if (fotos.size == 1) putExtra(Intent.EXTRA_STREAM, fotos[0].uri) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(fotos.map { it.uri }))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(i, titulo)
}

@Composable
fun PantallaVisor(e: Estado, vm: CurationViewModel, alPrivada: (List<Long>) -> Unit, alBoveda: (List<Long>) -> Unit, alAlbum: (List<Long>) -> Unit) {
    val (ids, inicio) = vm.visor ?: return
    // Si una foto se borra desaparece de la lista y se muestra la siguiente.
    val fotos = ids.mapNotNull(e.porId::get)
    if (fotos.isEmpty()) {
        LaunchedEffect(Unit) { vm.visor = null }
        return
    }
    val c = LocalContext.current
    val pagina = rememberPagerState(remember { fotos.indexOfFirst { it.id == inicio }.coerceAtLeast(0) }) { fotos.size }
    val actual = fotos[pagina.currentPage.coerceIn(fotos.indices)]
    var limpio by remember { mutableStateOf(false) }
    var ampliada by remember { mutableStateOf(false) }
    var detalles by remember { mutableStateOf(false) }
    BackHandler { vm.visor = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pagina, Modifier.fillMaxSize(), key = { fotos[it].id }, userScrollEnabled = !ampliada, pageSpacing = 12.dp) { i ->
            // Una sola caja por página: el paginador pone lado a lado los elementos sueltos.
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Ampliable(fotos[i].foto, i == pagina.currentPage, { ampliada = it }) { limpio = !limpio }
                if (fotos[i].foto.esVideo) BotonReproducir { vm.video = fotos[i].foto.let { Video(it.uri, it.nombre) } }
            }
        }
        if (!limpio) {
            Row(Modifier.fillMaxWidth().background(CormenNavyDeep.copy(alpha = .8f)).statusBarsPadding().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ vm.visor = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(Textos.tituloDia(Textos.fecha(actual.foto.fecha), LocalDate.now()), color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text("${Textos.hora(actual.foto.fecha)} · ${pagina.currentPage + 1} de ${fotos.size}", color = Color(0xFFD3D8EC), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton({ vm.favoritas(listOf(actual.id)) }) {
                    if (actual.favorita) Icon(Icons.Default.Favorite, "Quitar de favoritas", tint = CormenCoral) else Icon(Icons.Default.FavoriteBorder, "Marcar favorita", tint = Color.White)
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton({ menu = true }) { Icon(Icons.Outlined.Lock, "Guardar en privado", tint = Color.White) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Mover a la carpeta privada") }, { menu = false; alPrivada(listOf(actual.id)) })
                        DropdownMenuItem({ Text("Enviar a otra bóveda") }, { menu = false; alBoveda(listOf(actual.id)) })
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(CormenNavyDeep.copy(alpha = .8f)).navigationBarsPadding().padding(vertical = 6.dp), Arrangement.SpaceEvenly) {
                Accion(Icons.Outlined.Share, "Compartir", Color.White) { compartir(c, listOf(actual.foto)) }
                if (!actual.foto.esVideo) Accion(Icons.Outlined.Edit, "Editar", Color.White) { vm.editando = actual.id }
                Accion(Icons.Outlined.PhotoAlbum, "Álbum", Color.White) { alAlbum(listOf(actual.id)) }
                Accion(Icons.Outlined.Info, "Detalles", Color.White) { detalles = true }
                Accion(Icons.Outlined.Delete, "Papelera", Color.White) { vm.aPapelera(listOf(actual.id)) }
            }
        }
    }
    if (detalles) Detalles(actual, e, vm) { detalles = false }
}

@Composable
fun Accion(icono: ImageVector, t: String, color: Color = MaterialTheme.colorScheme.onSurface, activa: Boolean = true, alTocar: () -> Unit) {
    Column(
        Modifier.clickable(activa, onClick = alTocar).padding(horizontal = 10.dp, vertical = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        val c = if (activa) color else color.copy(alpha = .4f)
        Icon(icono, null, tint = c)
        Text(t, color = c, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun BotonReproducir(alTocar: () -> Unit) {
    // Con fondo propio, para que se distinga también sobre un video claro.
    IconButton(alTocar, Modifier.size(80.dp).background(CormenNavyDeep.copy(alpha = .6f), CircleShape)) {
        Icon(Icons.Default.PlayArrow, "Reproducir video", Modifier.size(52.dp), Color.White)
    }
}

/** Pellizcar o tocar dos veces amplía; mientras está ampliada, arrastrar mueve la foto y no cambia de página. */
@Composable
fun Ampliable(foto: Foto, visible: Boolean, alAmpliar: (Boolean) -> Unit, alTocar: () -> Unit) {
    var escala by remember { mutableFloatStateOf(1f) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    fun poner(e: Float, p: Offset, t: IntSize) {
        escala = e.coerceIn(1f, 5f)
        val mx = t.width * (escala - 1) / 2
        val my = t.height * (escala - 1) / 2
        pos = Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
        alAmpliar(escala > 1f)
    }
    LaunchedEffect(visible) { if (!visible) { escala = 1f; pos = Offset.Zero } else alAmpliar(escala > 1f) }
    AsyncImage(
        foto.uri, foto.nombre,
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        if (escala > 1f || ev.changes.count { it.pressed } > 1) {
                            poner(escala * ev.calculateZoom(), pos + ev.calculatePan(), size)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { o -> if (escala > 1f) poner(1f, Offset.Zero, size) else poner(2.5f, Offset(size.width / 2f - o.x, size.height / 2f - o.y) * 1.5f, size) },
                    onTap = { alTocar() },
                )
            }
            .graphicsLayer { scaleX = escala; scaleY = escala; translationX = pos.x; translationY = pos.y },
        contentScale = ContentScale.Fit,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Detalles(f: FotoInfo, e: Estado, vm: CurationViewModel, alCerrar: () -> Unit) {
    val c = LocalContext.current
    var nueva by remember { mutableStateOf(false) }
    ModalBottomSheet(alCerrar) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp), Arrangement.spacedBy(12.dp)) {
            Text("Detalles", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                f.etiquetas.sorted().forEach { t ->
                    InputChip(true, { vm.quitarEtiqueta(f.id, t) }, { Text(t) }, trailingIcon = { Icon(Icons.Default.Close, "Quitar etiqueta $t", Modifier.size(18.dp)) })
                }
                AssistChip({ nueva = true }, { Text("Etiqueta") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
            }
            listOfNotNull(
                "Nombre" to f.foto.nombre,
                "Fecha" to "${Textos.tituloDia(Textos.fecha(f.foto.fecha), LocalDate.now())}, ${Textos.hora(f.foto.fecha)}",
                f.lugar?.let { "Lugar" to it },
                "Tamaño" to Textos.peso(f.foto.bytes),
                ("Resolución" to "${f.foto.ancho} × ${f.foto.alto}").takeIf { f.foto.ancho > 0 },
                "Carpeta" to f.foto.carpeta,
                ("Álbumes" to f.albumes.mapNotNull(e.nombres::get).joinToString()).takeIf { f.albumes.isNotEmpty() },
            ).forEach { (k, v) ->
                Column {
                    Text(k, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Text(v, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (!f.foto.esVideo) TextoLeido(f, vm, c)
        }
    }
    if (nueva) DialogoTexto("Nueva etiqueta", alCerrar = { nueva = false }) { vm.etiquetar(listOf(f.id), it) }
}

@Composable
private fun TextoLeido(f: FotoInfo, vm: CurationViewModel, c: Context) {
    val t = f.texto
    if (t.isNullOrEmpty()) {
        if (t == null) TextButton({ vm.leerAhora(f) }, enabled = !vm.leyendo) { TextoAccion(if (vm.leyendo) "Leyendo…" else "Leer el texto de esta foto") }
        return
    }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Texto en la foto", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton({ c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Texto de la foto", t)) }) { TextoAccion("Copiar") }
            }
            SelectionContainer { Text(t) }
        }
    }
}
