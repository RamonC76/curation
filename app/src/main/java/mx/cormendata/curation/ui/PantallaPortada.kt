package mx.cormendata.curation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.AlbumInfo.Companion.MAXIMO_PORTADA
import mx.cormendata.curation.domain.FotoInfo

/** Elegir hasta tres fotos de un álbum para su portada, viendo cómo queda. */
@Composable
fun PantallaPortada(a: AlbumInfo, fotos: List<FotoInfo>, columnas: Int, vm: CurationViewModel, alCerrar: () -> Unit) {
    var elegidas by rememberSaveable(a.id) { mutableStateOf(a.portada.filter { id -> fotos.any { it.id == id } }.toLongArray()) }
    BackHandler(onBack = alCerrar)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Barra {
            IconButton(alCerrar) { Icon(Icons.Default.Close, "Cancelar portada") }
            Titulo("Portada", a.nombre)
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Portada(a.copy(portada = elegidas.toList()).fotosDePortada(fotos), Modifier.width(150.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text(if (elegidas.isEmpty()) "Automática" else "${elegidas.size} de $MAXIMO_PORTADA", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (elegidas.isEmpty()) "Muestra las fotos más recientes. Toca hasta $MAXIMO_PORTADA para elegirlas tú." else "La número 1 se ve más grande.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(columnas), Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(fotos, key = { it.id }) { f ->
                val lugar = elegidas.indexOf(f.id)
                Celda(f.foto, lugar >= 0, numero = if (lugar >= 0) lugar + 1 else null) {
                    when {
                        lugar >= 0 -> elegidas = elegidas.filter { it != f.id }.toLongArray()
                        elegidas.size < MAXIMO_PORTADA -> elegidas += f.id
                        else -> vm.avisar("Hasta $MAXIMO_PORTADA fotos; toca una elegida para quitarla")
                    }
                }
            }
        }
        Surface {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (elegidas.isNotEmpty()) TextButton({ elegidas = longArrayOf() }) { TextoAccion("Automática") }
                Button({ vm.portada(a.id, elegidas.toList()); alCerrar() }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Guardar portada") }
            }
        }
    }
}
