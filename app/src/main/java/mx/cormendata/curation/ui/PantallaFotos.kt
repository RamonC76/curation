package mx.cormendata.curation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.data.Ajustes
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenTeal
import mx.cormendata.curation.ui.theme.DegradadoMarca
import java.time.LocalDate

private enum class Filtro(val titulo: String, val pasa: (FotoInfo) -> Boolean) {
    TODAS("Todas", { true }),
    FAVORITAS("Favoritas", { it.favorita }),
    SIN_ALBUM("Sin álbum", { it.albumes.isEmpty() }),
    CAPTURAS("Capturas", { it.foto.esCaptura }),
    VIDEOS("Videos", { it.foto.esVideo }),
}

@Composable
fun PantallaFotos(e: Estado, ajustes: Ajustes, vm: CurationViewModel, parcial: Boolean, alElegirMas: () -> Unit, alOrdenar: () -> Unit, alAbrir: (List<Long>, Long) -> Unit) {
    var filtro by rememberSaveable { mutableStateOf(Filtro.TODAS) }
    val fotos = remember(e, filtro) { e.fotos.filter(filtro.pasa) }
    Cuadricula(fotos, ajustes, vm, alAbrir, vacio = {
        Vacio(Icons.Outlined.Photo, "No hay fotos aquí", if (filtro == Filtro.TODAS) "Las fotos que tomes aparecerán solas." else "Prueba con otro filtro.")
    }) {
        Column {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Filtro.entries.filter { f -> f == Filtro.TODAS || f == filtro || e.fotos.any(f.pasa) }
                    .forEach { f -> FilterChip(filtro == f, { filtro = f }, { Text(f.titulo) }) }
            }
            if (parcial) Banda("Curation solo ve las fotos que elegiste", "Toca para elegir más", null, alElegirMas)
            if (filtro == Filtro.TODAS && vm.destino == null && e.pendientes.isNotEmpty()) {
                Banda("${Textos.cuenta(e.pendientes.size, "foto")} por ordenar", "Decídelas deslizando", e.pendientes.first(), alOrdenar)
            }
        }
    }
}

@Composable
private fun Banda(titulo: String, detalle: String, foto: FotoInfo?, alTocar: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(DegradadoMarca).clickable(onClick = alTocar).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (foto != null) Miniatura(foto.foto, Modifier.size(52.dp).clip(MaterialTheme.shapes.small))
        Column(Modifier.weight(1f).padding(horizontal = if (foto != null) 14.dp else 4.dp)) {
            Text(titulo, color = Color.White, style = MaterialTheme.typography.titleSmall)
            Text(detalle, color = Color(0xFFD3D8EC), style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = CormenTeal)
    }
}

/** Fotos agrupadas por día o por mes, con selección múltiple. */
@Composable
fun Cuadricula(
    fotos: List<FotoInfo>,
    ajustes: Ajustes,
    vm: CurationViewModel,
    alAbrir: (List<Long>, Long) -> Unit,
    vacio: @Composable () -> Unit,
    cabecera: (@Composable () -> Unit)? = null,
) {
    val hoy = remember(fotos) { LocalDate.now() }
    val grupos = remember(fotos, ajustes.porMes, hoy) {
        fotos.groupBy { if (ajustes.porMes) Textos.tituloMes(Textos.mes(it.foto.fecha)) else Textos.tituloDia(Textos.fecha(it.foto.fecha), hoy) }
    }
    val sel = vm.seleccion
    LazyVerticalGrid(
        GridCells.Fixed(ajustes.columnas),
        Modifier.fillMaxSize(),
        state = rememberLazyGridState(),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (cabecera != null) item(key = "cabecera", span = { GridItemSpan(maxLineSpan) }) { cabecera() }
        if (fotos.isEmpty()) item(key = "vacio", span = { GridItemSpan(maxLineSpan) }) { vacio() }
        grupos.forEach { (titulo, g) ->
            item(key = "t$titulo", span = { GridItemSpan(maxLineSpan) }, contentType = "titulo") {
                Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (sel != null) IconButton({ vm.alternarVarias(g.map { it.id }) }) { Icon(Icons.Default.DoneAll, "Seleccionar $titulo") }
                }
            }
            items(g, key = { it.id }, contentType = { "foto" }) { f ->
                Celda(f.foto, sel?.contains(f.id), favorita = f.favorita, alMantener = { if (sel == null) vm.alternar(f.id) }) {
                    if (sel != null) vm.alternar(f.id) else alAbrir(fotos.map { it.id }, f.id)
                }
            }
        }
    }
}
