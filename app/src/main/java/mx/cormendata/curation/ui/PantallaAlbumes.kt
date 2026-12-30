package mx.cormendata.curation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.data.Ajustes
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.OrdenAlbum
import mx.cormendata.curation.domain.Textos

/** Colecciones que se llenan solas. */
enum class Coleccion(val titulo: String, val pasa: (FotoInfo) -> Boolean) {
    FAVORITAS("Favoritas", { it.favorita }),
    CAPTURAS("Capturas", { it.foto.esCaptura }),
    VIDEOS("Videos", { it.foto.esVideo }),
    DOCUMENTOS("Documentos", { it.esDocumento }),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaAlbumes(e: Estado, albumes: List<AlbumInfo>, ajustes: Ajustes, alOrdenar: (OrdenAlbum, Boolean) -> Unit, sinUbicacion: Boolean, alUbicar: () -> Unit, alPrivada: () -> Unit, sinPreguntar: Boolean, alMover: () -> Unit, alDejar: () -> Unit, alNuevo: () -> Unit, alAbrir: (Destino) -> Unit) {
    val carpetas = remember(e, ajustes.orden, ajustes.inverso) {
        e.fotos.filter { f -> e.albumes.none { it.contiene(f.foto) } }.groupBy { it.foto.carpeta }.filterKeys { it.isNotEmpty() }.toList()
            .let { l -> ajustes.orden.ordenar(l, ajustes.inverso, { it.first }) { it.second } }
    }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val ancho: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        item(span = ancho) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Tus álbumes", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                MenuOrden(ajustes, alOrdenar)
                TextButton(alNuevo) {
                    Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onSurface)
                    TextoAccion(" Nuevo")
                }
            }
        }
        if (e.porMover.isNotEmpty()) item(span = ancho) {
            Surface(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Text("${Textos.cuenta(e.porMover.size, "foto")} por mover", style = MaterialTheme.typography.titleSmall)
                    Text("Los álbumes son carpetas de tu teléfono. Falta pasar estas fotos a la suya" + if (sinPreguntar) "." else "; Android te pedirá confirmarlo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(alMover) { Text("Mover") }
                        TextButton(alDejar) { TextoAccion("Dejar donde están") }
                    }
                }
            }
        }
        if (e.albumes.isEmpty()) item(span = ancho) {
            Text("Cada álbum es una carpeta de tu teléfono. Al guardar una foto en él, se mueve ahí y la ves también desde otras apps.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(albumes, key = { it.id }) { a ->
            val f = remember(e) { e.deAlbum(a.id) }
            val portada = f.firstOrNull { it.id == a.portada } ?: f.firstOrNull()
            Column(Modifier.clip(MaterialTheme.shapes.medium).clickable { alAbrir(Destino.DeAlbum(a.id)) }) {
                Portada(portada, f.filter { it != portada }.take(2))
                Text(a.nombre, Modifier.padding(start = 6.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Textos.cuenta(f.size, "foto"), Modifier.padding(start = 6.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (e.lugares.isNotEmpty() || sinUbicacion) {
            item(span = ancho) { Text("Lugares", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
            item(span = ancho) {
                if (sinUbicacion) {
                    Surface(shape = MaterialTheme.shapes.medium) {
                        FilaOpcion(Icons.Outlined.Place, "Ver tus fotos por ciudad", "Permite leer dónde se tomaron. El dato no sale del teléfono.", alTocar = alUbicar)
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(e.lugares, key = { it.first }) { (nombre, f) ->
                            Column(Modifier.width(132.dp).clip(MaterialTheme.shapes.medium).clickable { alAbrir(Destino.DeLugar(nombre)) }) {
                                Miniatura((f.firstOrNull { it.favorita } ?: f[0]).foto, Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium))
                                Text(nombre.substringBefore(','), Modifier.padding(start = 6.dp, top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Textos.cuenta(f.size, "foto"), Modifier.padding(start = 6.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if (e.etiquetas.isNotEmpty()) {
            item(span = ancho) { Text("Etiquetas", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
            item(span = ancho) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    e.etiquetas.forEach { (t, f) -> SuggestionChip({ alAbrir(Destino.DeEtiqueta(t)) }, { Text("$t · ${f.size}") }) }
                }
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
                            Coleccion.DOCUMENTOS -> Icons.Outlined.Description
                        }
                        FilaOpcion(icono, c.titulo, if (c == Coleccion.DOCUMENTOS) "Tickets, notas y garantías" else null, fin = { Text("${e.fotos.count(c.pasa)}") }) { alAbrir(Destino.DeColeccion(c)) }
                    }
                    FilaOpcion(Icons.Outlined.Lock, "Carpeta privada", "Con tu huella, rostro o PIN", alTocar = alPrivada)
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
private fun MenuOrden(a: Ajustes, alOrdenar: (OrdenAlbum, Boolean) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        IconButton({ abierto = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Ordenar álbumes") }
        DropdownMenu(abierto, { abierto = false }) {
            OrdenAlbum.entries.forEach { o ->
                val actual = o == a.orden
                DropdownMenuItem(
                    { Text(o.titulo(actual && a.inverso)) }, { abierto = false; alOrdenar(o, false) },
                    trailingIcon = { if (actual) Icon(Icons.Default.Check, "Orden actual") },
                )
            }
            HorizontalDivider()
            DropdownMenuItem({ Text("Invertir orden") }, { abierto = false; alOrdenar(a.orden, !a.inverso) }, trailingIcon = { Icon(Icons.Default.SwapVert, null) })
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
