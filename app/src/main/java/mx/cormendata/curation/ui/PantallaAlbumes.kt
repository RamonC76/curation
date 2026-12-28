package mx.cormendata.curation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Textos

/** Colecciones que se llenan solas. */
enum class Coleccion(val titulo: String, val pasa: (FotoInfo) -> Boolean) {
    FAVORITAS("Favoritas", { it.favorita }),
    CAPTURAS("Capturas", { it.foto.esCaptura }),
    VIDEOS("Videos", { it.foto.esVideo }),
}

@Composable
fun PantallaAlbumes(e: Estado, alNuevo: () -> Unit, alAbrir: (Destino) -> Unit) {
    val carpetas = remember(e) { e.fotos.groupBy { it.foto.carpeta }.filterKeys { it.isNotEmpty() }.toList().sortedByDescending { it.second.size } }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val ancho: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        item(span = ancho) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Tus álbumes", style = MaterialTheme.typography.titleMedium)
                TextButton(alNuevo) {
                    Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onSurface)
                    TextoAccion(" Nuevo")
                }
            }
        }
        if (e.albumes.isEmpty()) item(span = ancho) {
            Text("Crea uno y guarda en él las fotos que elijas. No se copian ni se mueven de su carpeta.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(e.albumes, key = { it.id }) { a ->
            val f = remember(e) { e.deAlbum(a.id) }
            val portada = f.firstOrNull { it.id == a.portada } ?: f.firstOrNull()
            Column(Modifier.clip(MaterialTheme.shapes.medium).clickable { alAbrir(Destino.DeAlbum(a.id)) }) {
                Portada(portada, f.filter { it != portada }.take(2))
                Text(a.nombre, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Textos.cuenta(f.size, "foto"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(span = ancho) { Text("Colecciones", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        item(span = ancho) {
            Surface(shape = MaterialTheme.shapes.medium) {
                Column {
                    Coleccion.entries.forEach { c ->
                        val icono = when (c) {
                            Coleccion.FAVORITAS -> Icons.Outlined.FavoriteBorder
                            Coleccion.CAPTURAS -> Icons.Outlined.Screenshot
                            Coleccion.VIDEOS -> Icons.Outlined.PlayCircle
                        }
                        FilaOpcion(icono, c.titulo, fin = { Text("${e.fotos.count(c.pasa)}") }) { alAbrir(Destino.DeColeccion(c)) }
                    }
                    FilaOpcion(Icons.Outlined.Delete, "Papelera", "Android la vacía a los 30 días", { Text("${e.papelera.size}") }) { alAbrir(Destino.Papelera) }
                }
            }
        }
        item(span = ancho) { Text("En tu teléfono", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        item(span = ancho) {
            Surface(shape = MaterialTheme.shapes.medium) {
                Column {
                    carpetas.forEach { (nombre, f) ->
                        FilaOpcion(Icons.Outlined.Folder, nombre, "${Textos.cuenta(f.size, "foto")} · ${Textos.peso(f.sumOf { it.foto.bytes })}", {
                            Miniatura(f.first().foto, Modifier.size(44.dp).clip(MaterialTheme.shapes.small))
                        }) { alAbrir(Destino.DeCarpeta(nombre)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Portada(principal: FotoInfo?, otras: List<FotoInfo>) {
    Surface(Modifier.fillMaxWidth().aspectRatio(1.15f), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        if (principal == null) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PhotoAlbum, null, Modifier.size(36.dp), MaterialTheme.colorScheme.secondary) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Miniatura(principal.foto, Modifier.weight(2f).fillMaxSize())
                if (otras.size == 2) Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    otras.forEach { Miniatura(it.foto, Modifier.weight(1f).fillMaxSize()) }
                }
            }
        }
    }
}
