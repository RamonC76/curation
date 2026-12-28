package mx.cormendata.curation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Grupo
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenCoral
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTeal
import mx.cormendata.curation.ui.theme.DegradadoMarca
import java.time.LocalDate

@Composable
fun PantallaLimpiar(e: Estado, alAbrir: (Destino) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(DegradadoMarca).padding(20.dp)) {
            Text(Textos.peso(e.fotos.sumOf { it.foto.bytes } + e.papelera.sumOf { it.bytes }), color = Color.White, style = MaterialTheme.typography.headlineLarge)
            val libera = remember(e) { Grupo.entries.filter { it != Grupo.PESADAS }.flatMap { e.candidatas.getValue(it) }.distinctBy { it.id }.sumOf { it.foto.bytes } }
            Text(
                when {
                    e.sinAnalizar > 0 -> "Analizando, ${if (e.sinAnalizar == 1) "falta" else "faltan"} ${Textos.cuenta(e.sinAnalizar, "foto")}…"
                    libera > 0 -> "Podrías liberar ${Textos.peso(libera)} en repetidas, borrosas y capturas viejas"
                    else -> "No encontramos fotos que sobren"
                },
                Modifier.padding(top = 4.dp, bottom = 16.dp), Color(0xFFD3D8EC),
            )
            if (e.sinAnalizar > 0) {
                val total = e.fotos.count { !it.foto.esVideo }
                LinearProgressIndicator({ 1f - e.sinAnalizar / total.toFloat() }, Modifier.fillMaxWidth().padding(bottom = 16.dp), color = CormenTeal, trackColor = Color(0xFF34427F))
            }
            Reparto(e)
        }
        Surface(shape = MaterialTheme.shapes.medium) {
            Column {
                Grupo.entries.forEach { g ->
                    val f = e.candidatas.getValue(g)
                    val icono = when (g) {
                        Grupo.REPETIDAS -> Icons.Default.ContentCopy
                        Grupo.BORROSAS -> Icons.Outlined.BlurOn
                        Grupo.CAPTURAS -> Icons.Outlined.Screenshot
                        Grupo.PESADAS -> Icons.Outlined.Inventory2
                    }
                    FilaOpcion(icono, g.titulo, if (f.isEmpty()) "Nada pendiente" else resumen(f), {
                        Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                            f.take(3).forEach { Miniatura(it.foto, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) }
                        }
                    }) { alAbrir(Destino.DeGrupo(g)) }
                }
            }
        }
        Surface(shape = MaterialTheme.shapes.medium) {
            FilaOpcion(
                Icons.Outlined.Delete, "Papelera",
                if (e.papelera.isEmpty()) "Vacía" else "${Textos.cuenta(e.papelera.size, "foto")} · ${Textos.peso(e.papelera.sumOf { it.bytes })} por recuperar",
            ) { alAbrir(Destino.Papelera) }
        }
    }
}

private fun resumen(f: List<FotoInfo>) = "${Textos.cuenta(f.size, "foto")} · ${Textos.peso(f.sumOf { it.foto.bytes })}"

@Composable
private fun Reparto(e: Estado) {
    val partes = remember(e) {
        val (capturas, resto) = e.fotos.partition { it.foto.esCaptura }
        val (videos, fotos) = resto.partition { it.foto.esVideo }
        listOf(
            Triple("Fotos", CormenTeal, fotos.sumOf { it.foto.bytes }), Triple("Videos", Color.White, videos.sumOf { it.foto.bytes }),
            Triple("Capturas", CormenCoral, capturas.sumOf { it.foto.bytes }), Triple("Papelera", Color(0xFF7C8BD6), e.papelera.sumOf { it.bytes }),
        ).filter { it.third > 0 }
    }
    val total = partes.sumOf { it.third }.toFloat()
    Row(Modifier.fillMaxWidth().height(14.dp), Arrangement.spacedBy(3.dp)) {
        partes.forEach { (_, c, b) -> Box(Modifier.weight((b / total).coerceAtLeast(.015f)).fillMaxHeight().background(c, RoundedCornerShape(4.dp))) }
    }
    Spacer(Modifier.height(10.dp))
    partes.forEach { (n, c, b) ->
        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(11.dp).background(c, CircleShape))
            Text(n, Modifier.weight(1f).padding(start = 10.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
            Text(Textos.peso(b), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Detalle de un grupo: viene preseleccionado, salvo las pesadas, que no tienen por qué sobrar. */
@Composable
fun PantallaGrupo(grupo: Grupo, e: Estado, vm: CurationViewModel) {
    val candidatas = e.candidatas.getValue(grupo)
    var cambiadas by remember(grupo) { mutableStateOf(emptySet<Long>()) }
    val base = if (grupo == Grupo.PESADAS) emptySet() else candidatas.map { it.id }.toSet()
    val grupos = if (grupo == Grupo.REPETIDAS) e.repetidas else emptyList()
    val visibles = if (grupo == Grupo.REPETIDAS) grupos.flatten() else candidatas
    val marcadas = visibles.filter { (it.id in base) != (it.id in cambiadas) }
    val alternar = { id: Long -> cambiadas = if (id in cambiadas) cambiadas - id else cambiadas + id }
    if (visibles.isEmpty()) {
        Vacio(Icons.Outlined.CheckCircle, "Listo, nada que limpiar", if (e.sinAnalizar > 0) "Seguimos analizando tus fotos." else "No quedan fotos en este grupo.")
        return
    }
    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("${grupo.detalle}. Toca para cambiar la selección.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (grupo == Grupo.REPETIDAS) grupos.forEach { g ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("${Textos.tituloDia(Textos.fecha(g[0].foto.fecha), LocalDate.now())} · ${g[0].foto.carpeta}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                }
                items(g, key = { it.id }) { f ->
                    Celda(f.foto, f in marcadas, Modifier.clip(RoundedCornerShape(12.dp)), f.favorita, if (f === g[0]) "La mejor" else Textos.peso(f.foto.bytes)) { alternar(f.id) }
                }
            } else {
                items(candidatas, key = { it.id }) { f ->
                    Celda(f.foto, f in marcadas, Modifier.clip(RoundedCornerShape(12.dp)), f.favorita, Textos.peso(f.foto.bytes)) { alternar(f.id) }
                }
            }
        }
        Button(
            { vm.aPapelera(marcadas.map { it.id }) }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp), enabled = marcadas.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = CormenCoral, contentColor = CormenNavyDeep),
        ) { Text(if (marcadas.isEmpty()) "Elige alguna foto" else "A la papelera ${marcadas.size} · ${Textos.peso(marcadas.sumOf { it.foto.bytes })}") }
    }
}
