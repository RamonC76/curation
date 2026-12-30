package mx.cormendata.curation.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenCoral
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTeal
import kotlin.math.abs

@Composable
fun PantallaOrdenar(e: Estado, albumes: List<AlbumInfo>, vm: CurationViewModel, alPrivada: (List<Long>) -> Unit, alBoveda: (List<Long>) -> Unit, alAbrir: (Long) -> Unit) {
    var mes by rememberSaveable { mutableStateOf<String?>(null) }
    var creando by remember { mutableStateOf<Long?>(null) }
    val meses = remember(e) { e.pendientes.groupBy { Textos.tituloMes(Textos.mes(it.foto.fecha)) } }
    // Al terminar un mes se vuelve a mostrar todo lo pendiente.
    val lista = mes?.let(meses::get) ?: e.pendientes
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (e.descartadas.isNotEmpty()) {
            Button(
                { vm.aPapelera(e.descartadas.map { it.id }) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CormenCoral, contentColor = CormenNavyDeep),
            ) { Text("Mover ${e.descartadas.size} a la papelera · ${Textos.peso(e.descartadas.sumOf { it.foto.bytes })}") }
        }
        if (e.paraPrivada.isNotEmpty()) {
            Button({ alPrivada(e.paraPrivada.map { it.id }) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                Text("Mover ${e.paraPrivada.size} a la carpeta privada", Modifier.padding(start = 8.dp))
            }
        }
        if (e.porMover.isNotEmpty()) {
            Button({ vm.moverPendientes() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.PhotoAlbum, null, Modifier.size(18.dp))
                Text("Mover ${e.porMover.size} a ${e.porMover.map { it.album }.distinct().singleOrNull()?.let(e.nombres::get) ?: "sus álbumes"}", Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }
        if (lista.isEmpty()) {
            Vacio(
                Icons.Outlined.CheckCircle, "Galería en orden",
                if (e.descartadas.isEmpty() && e.paraPrivada.isEmpty() && e.porMover.isEmpty()) "No queda ninguna foto por decidir." else "Solo falta confirmar arriba lo que decidiste.",
            ) {
                if (e.descartadas.isNotEmpty()) TextButton(vm::rescatarDescartadas) { TextoAccion("Conservar las descartadas") }
                if (e.paraPrivada.isNotEmpty()) TextButton(vm::dejarEnGaleria) { TextoAccion("Dejar en la galería las privadas") }
                if (e.porMover.isNotEmpty()) TextButton({ vm.dejarDondeEstan() }) { TextoAccion("No mover las de álbumes") }
            }
            return@Column
        }
        Box {
            var abierto by remember { mutableStateOf(false) }
            TextButton({ abierto = true }) {
                TextoAccion("${mes?.takeIf(meses::containsKey) ?: "Todos los meses"} · ${lista.size}")
                Icon(Icons.Default.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(abierto, { abierto = false }) {
                DropdownMenuItem({ Text("Todos los meses · ${e.pendientes.size}") }, { mes = null; abierto = false })
                meses.forEach { (m, f) -> DropdownMenuItem({ Text("$m · ${f.size}") }, { mes = m; abierto = false }) }
            }
        }
        val actual = lista.first()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            lista.drop(1).take(2).reversed().forEachIndexed { i, f ->
                val fondo = if (lista.size > 2) 2 - i else 1
                key(f.id) {
                    Miniatura(
                        f.foto,
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = 1 - .05f * fondo
                            scaleY = scaleX
                            translationY = 14.dp.toPx() * fondo
                        }.clip(RoundedCornerShape(22.dp)),
                    )
                }
            }
            key(actual.id) { Carta(actual, { if (actual.foto.esVideo) vm.video = Video(actual.foto.uri, actual.foto.nombre) else alAbrir(actual.id) }) { ok, fav -> vm.decidir(actual.id, ok, fav) } }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip({ vm.decidir(actual.id, true, privada = true) }, { Text("Privada") }, leadingIcon = { Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp)) })
            AssistChip({ alBoveda(listOf(actual.id)) }, { Text("Otra bóveda") }, leadingIcon = { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)) })
            AssistChip({ creando = actual.id }, { Text("Nuevo álbum") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
            albumes.forEach { a ->
                AssistChip({ vm.decidir(actual.id, true, album = a.id) }, { Text(a.nombre) }, leadingIcon = { Icon(Icons.Outlined.PhotoAlbum, null, Modifier.size(18.dp)) })
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            OutlinedIconButton({ vm.deshacerDecision() }, Modifier.size(52.dp), enabled = vm.puedeDeshacer) { Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer la última") }
            FilledIconButton({ vm.decidir(actual.id, false) }, Modifier.size(62.dp), colors = IconButtonDefaults.filledIconButtonColors(CormenCoral, CormenNavyDeep)) { Icon(Icons.Default.DeleteOutline, "Descartar") }
            OutlinedIconButton({ vm.decidir(actual.id, true, true) }, Modifier.size(52.dp)) { Icon(Icons.Default.FavoriteBorder, "Favorita y conservar") }
            FilledIconButton({ vm.decidir(actual.id, true) }, Modifier.size(62.dp), colors = IconButtonDefaults.filledIconButtonColors(CormenTeal, CormenNavyDeep)) { Icon(Icons.Default.Check, "Conservar") }
        }
    }
    creando?.let { foto -> DialogoTexto("Nuevo álbum", alCerrar = { creando = null }) { n -> vm.crearAlbum(n) { vm.decidir(foto, true, album = it) } } }
}

/** Derecha conserva, izquierda descarta, arriba marca favorita. */
@Composable
private fun BoxScope.Carta(f: FotoInfo, alTocar: () -> Unit, alDecidir: (conservar: Boolean, favorita: Boolean) -> Unit) {
    val pos = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val alcance = rememberCoroutineScope()
    val limite = with(LocalDensity.current) { 100.dp.toPx() }
    Box(
        Modifier.fillMaxSize().testTag("carta")
            .graphicsLayer {
                translationX = pos.value.x
                translationY = pos.value.y
                rotationZ = pos.value.x / 50f
            }
            .clip(RoundedCornerShape(22.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragCancel = { alcance.launch { pos.animateTo(Offset.Zero) } },
                    onDragEnd = {
                        alcance.launch {
                            val (x, y) = pos.value
                            val arriba = -y > limite && -y > abs(x)
                            if (!arriba && abs(x) < limite) {
                                pos.animateTo(Offset.Zero)
                            } else {
                                pos.animateTo(if (arriba) Offset(x, -size.height * 1.3f) else Offset(size.width * 1.4f * if (x > 0) 1 else -1, y), tween(200))
                                alDecidir(arriba || x > 0, arriba)
                            }
                        }
                    },
                ) { cambio, d ->
                    cambio.consume()
                    alcance.launch { pos.snapTo(pos.value + d) }
                }
            }
            .clickable(onClickLabel = if (f.foto.esVideo) "Reproducir" else "Ver completa", onClick = alTocar),
    ) {
        Miniatura(f.foto, Modifier.fillMaxSize())
        if (f.foto.esVideo) {
            Icon(
                Icons.Default.PlayArrow, "Video", Modifier.align(Alignment.Center).background(CormenNavyDeep.copy(alpha = .6f), CircleShape).padding(14.dp).size(52.dp), Color.White,
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, CormenNavyDeep.copy(alpha = .87f))))
                .padding(start = 18.dp, end = 18.dp, top = 48.dp, bottom = 14.dp),
        ) {
            Text(Textos.tituloDia(Textos.fecha(f.foto.fecha), java.time.LocalDate.now()), color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text("${f.foto.carpeta} · ${Textos.peso(f.foto.bytes)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        val sube = { -pos.value.y > abs(pos.value.x) }
        Sello("Conservar", Icons.Default.Check, CormenTeal, Modifier.align(Alignment.TopStart)) { if (sube()) 0f else pos.value.x / limite }
        Sello("Descartar", Icons.Default.DeleteOutline, CormenCoral, Modifier.align(Alignment.TopEnd)) { if (sube()) 0f else -pos.value.x / limite }
        Sello("Favorita", Icons.Default.FavoriteBorder, Color.White, Modifier.align(Alignment.Center)) { if (sube()) -pos.value.y / limite else 0f }
    }
}

@Composable
private fun Sello(t: String, icono: ImageVector, color: Color, modifier: Modifier, opacidad: () -> Float) {
    Row(
        modifier.padding(20.dp).graphicsLayer { alpha = opacidad().coerceIn(0f, 1f) }.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icono, null, tint = CormenNavyDeep)
        Text(t, Modifier.padding(start = 8.dp), color = CormenNavyDeep, style = MaterialTheme.typography.titleMedium)
    }
}
