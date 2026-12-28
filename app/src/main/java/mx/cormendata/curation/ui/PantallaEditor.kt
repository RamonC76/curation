package mx.cormendata.curation.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.domain.Edicion
import mx.cormendata.curation.domain.Filtro
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Recorte
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTeal
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Panel(val titulo: String) { RECORTAR("Recortar"), FILTROS("Filtros"), LUZ("Ajustar") }

private val Proporciones = listOf("Libre" to null, "1:1" to 1f, "3:4" to 3 / 4f, "4:3" to 4 / 3f, "16:9" to 16 / 9f, "9:16" to 9 / 16f)

@Composable
fun PantallaEditor(f: FotoInfo, vm: CurationViewModel) {
    var e by remember { mutableStateOf(Edicion()) }
    var panel by remember { mutableStateOf(Panel.RECORTAR) }
    var proporcion by remember { mutableStateOf<Float?>(null) }
    var comparando by remember { mutableStateOf(false) }
    var saliendo by remember { mutableStateOf(false) }
    // `Result` distingue «cargando» (null) de «no se pudo abrir».
    val base by produceState<Result<Bitmap>?>(null, f.id) { value = runCatching { vm.imagen(f.foto, 1600)!! } }
    val cerrar = {
        when {
            vm.guardando -> Unit
            e.conCambios -> saliendo = true
            else -> vm.editando = null
        }
    }
    BackHandler(onBack = cerrar)

    Column(Modifier.fillMaxSize().background(CormenNavyDeep).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(cerrar) { Icon(Icons.Default.Close, "Cerrar editor", tint = Color.White) }
            Text("Editar", Modifier.weight(1f).padding(start = 8.dp), Color.White, style = MaterialTheme.typography.titleLarge)
            if (e.conCambios && !vm.guardando) TextButton({ e = Edicion(); proporcion = null }) { Text("Restablecer", color = Color.White) }
            Button({ vm.guardarEdicion(f, e) }, enabled = e.conCambios && !vm.guardando) {
                if (vm.guardando) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Text("Guardar copia")
            }
        }
        val b = base?.getOrNull()
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            when {
                base == null -> CircularProgressIndicator()
                b == null -> Text("No se pudo abrir esta foto", color = Color.White)
                else -> {
                    val girada = remember(b, e.giro, e.espejo) { b.girada(e) }
                    val vista = remember(girada) { girada.asImageBitmap() }
                    val filtro = remember(e, comparando) { if (comparando) null else ColorFilter.colorMatrix(ColorMatrix(e.color())) }
                    if (panel == Panel.RECORTAR) {
                        Recortador(vista, filtro, e.recorte, proporcion?.let { it * girada.height / girada.width }) { e = e.copy(recorte = it) }
                    } else {
                        Canvas(
                            Modifier.fillMaxSize().padding(16.dp).testTag("previa").semantics { contentDescription = "Vista previa. Mantén pulsado para ver la original" }
                                .pointerInput(Unit) { detectTapGestures(onPress = { comparando = true; tryAwaitRelease(); comparando = false }) },
                        ) { pintar(vista, e.recorte, filtro) }
                    }
                }
            }
        }
        if (b != null) {
            Column(Modifier.fillMaxWidth().height(168.dp).padding(horizontal = 16.dp), Arrangement.Center) {
                when (panel) {
                    Panel.RECORTAR -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Accion(Icons.AutoMirrored.Filled.RotateRight, "Girar", Color.White) { e = e.girar(); proporcion = null }
                            Accion(Icons.Default.Flip, "Reflejar", Color.White) { e = e.reflejar() }
                        }
                        Fichas(Proporciones.map { it.first }, Proporciones.first { it.second == proporcion }.first) { t ->
                            proporcion = Proporciones.first { it.first == t }.second
                            val lado = e.giro % 2 == 1
                            e = e.copy(recorte = proporcion?.let { Recorte.centrado(it, if (lado) b.height else b.width, if (lado) b.width else b.height) } ?: Recorte())
                        }
                    }
                    Panel.FILTROS -> {
                        val mini = remember(b) { Bitmap.createScaledBitmap(b, 160, 160 * b.height / b.width.coerceAtLeast(1).coerceAtMost(b.height * 160), true).asImageBitmap() }
                        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                            Filtro.entries.forEach { x ->
                                val elegido = x == e.filtro
                                Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { e = e.copy(filtro = x) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Canvas(Modifier.size(76.dp).clip(RoundedCornerShape(12.dp))) {
                                        val lado = min(mini.width, mini.height)
                                        drawImage(
                                            mini, IntOffset((mini.width - lado) / 2, (mini.height - lado) / 2), IntSize(lado, lado), dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                                            colorFilter = ColorFilter.colorMatrix(ColorMatrix(Edicion(filtro = x).color())),
                                        )
                                        if (elegido) drawRoundRect(CormenTeal, cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(6.dp.toPx()))
                                    }
                                    Text(x.titulo, Modifier.padding(top = 4.dp), if (elegido) CormenTeal else Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    Panel.LUZ -> {
                        Regla("Brillo", e.brillo) { e = e.copy(brillo = it) }
                        Regla("Contraste", e.contraste) { e = e.copy(contraste = it) }
                        Regla("Color", e.saturacion) { e = e.copy(saturacion = it) }
                        Regla("Calidez", e.calidez) { e = e.copy(calidez = it) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.Center) { Fichas(Panel.entries.map { it.titulo }, panel.titulo) { t -> panel = Panel.entries.first { it.titulo == t } } }
        }
    }
    if (saliendo) AlertDialog(
        { saliendo = false }, title = { Text("¿Salir sin guardar?") }, text = { Text("Se perderán los cambios de esta edición.") },
        confirmButton = { TextButton({ vm.editando = null }) { TextoAccion("Salir") } },
        dismissButton = { TextButton({ saliendo = false }) { TextoAccion("Seguir editando") } },
    )
}

@Composable
private fun Fichas(titulos: List<String>, actual: String, alElegir: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        titulos.forEach { t ->
            FilterChip(
                t == actual, { alElegir(t) }, { Text(t) },
                colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = CormenTeal, selectedLabelColor = CormenNavyDeep),
            )
        }
    }
}

@Composable
private fun Regla(titulo: String, valor: Int, alCambiar: (Int) -> Unit) {
    Row(Modifier.height(42.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.width(80.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
        Slider(
            valor.toFloat(), { alCambiar(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = titulo }, valueRange = -100f..100f,
            colors = SliderDefaults.colors(thumbColor = CormenTeal, activeTrackColor = CormenTeal, inactiveTrackColor = Color(0xFF34427F)),
        )
        Text(if (valor > 0) "+$valor" else "$valor", Modifier.width(44.dp).padding(start = 8.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Dibuja la zona [r] de la imagen tan grande como quepa y devuelve dónde quedó. */
private fun DrawScope.pintar(img: ImageBitmap, r: Recorte, filtro: ColorFilter?): Rect {
    val sw = (r.ancho * img.width).coerceAtLeast(1f)
    val sh = (r.alto * img.height).coerceAtLeast(1f)
    val z = min(size.width / sw, size.height / sh)
    val d = Rect(Offset((size.width - sw * z) / 2, (size.height - sh * z) / 2), Size(sw * z, sh * z))
    drawImage(
        img, IntOffset((r.izq * img.width).toInt(), (r.arr * img.height).toInt()), IntSize(sw.toInt().coerceAtLeast(1), sh.toInt().coerceAtLeast(1)),
        IntOffset(d.left.roundToInt(), d.top.roundToInt()), IntSize(d.width.roundToInt(), d.height.roundToInt()), colorFilter = filtro,
    )
    return d
}

/** Marco de recorte: arrastrar una esquina cambia el tamaño; arrastrar dentro lo mueve. */
@Composable
private fun Recortador(img: ImageBitmap, filtro: ColorFilter?, r: Recorte, proporcion: Float?, alCambiar: (Recorte) -> Unit) {
    val actual by rememberUpdatedState(r)
    val fija by rememberUpdatedState(proporcion)
    val cambiar by rememberUpdatedState(alCambiar)
    var marco by remember { mutableStateOf(Rect.Zero) }
    Canvas(
        Modifier.fillMaxSize().padding(24.dp).testTag("recorte").semantics { contentDescription = "Marco de recorte. Arrastra las esquinas" }
            .pointerInput(img) {
                var esquina: Pair<Boolean, Boolean>? = null
                var activo = false
                detectDragGestures(
                    onDragStart = { p ->
                        val x = (p.x - marco.left) / marco.width
                        val y = (p.y - marco.top) / marco.height
                        val cerca = 36.dp.toPx()
                        val derecha = abs(x - actual.der) < abs(x - actual.izq)
                        val abajo = abs(y - actual.aba) < abs(y - actual.arr)
                        val ex = marco.left + (if (derecha) actual.der else actual.izq) * marco.width
                        val ey = marco.top + (if (abajo) actual.aba else actual.arr) * marco.height
                        esquina = (derecha to abajo).takeIf { abs(p.x - ex) < cerca && abs(p.y - ey) < cerca }
                        activo = esquina != null || (x in actual.izq..actual.der && y in actual.arr..actual.aba)
                    },
                ) { c, d ->
                    c.consume()
                    if (activo && marco.width > 0) {
                        val dx = d.x / marco.width
                        val dy = d.y / marco.height
                        cambiar(esquina?.let { (der, aba) -> actual.esquina(der, aba, dx, dy, fija) } ?: actual.mover(dx, dy))
                    }
                }
            },
    ) {
        val m = pintar(img, Recorte(), filtro)
        marco = m
        val z = Rect(m.left + r.izq * m.width, m.top + r.arr * m.height, m.left + r.der * m.width, m.top + r.aba * m.height)
        val sombra = CormenNavyDeep.copy(alpha = .65f)
        drawRect(sombra, m.topLeft, Size(m.width, z.top - m.top))
        drawRect(sombra, Offset(m.left, z.bottom), Size(m.width, m.bottom - z.bottom))
        drawRect(sombra, Offset(m.left, z.top), Size(z.left - m.left, z.height))
        drawRect(sombra, Offset(z.right, z.top), Size(m.right - z.right, z.height))
        for (i in 1..2) {
            val linea = Color.White.copy(alpha = .4f)
            drawLine(linea, Offset(z.left + z.width * i / 3, z.top), Offset(z.left + z.width * i / 3, z.bottom))
            drawLine(linea, Offset(z.left, z.top + z.height * i / 3), Offset(z.right, z.top + z.height * i / 3))
        }
        drawRect(Color.White, z.topLeft, z.size, style = Stroke(1.5.dp.toPx()))
        val largo = 20.dp.toPx()
        val grueso = 4.dp.toPx()
        for (x in listOf(z.left to 1, z.right to -1)) for (y in listOf(z.top to 1, z.bottom to -1)) {
            val o = Offset(x.first, y.first)
            drawLine(CormenTeal, o, o + Offset(largo * x.second, 0f), grueso)
            drawLine(CormenTeal, o, o + Offset(0f, largo * y.second), grueso)
        }
    }
}
