package mx.cormendata.curation.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTeal

@Composable
fun Miniatura(foto: Foto, modifier: Modifier = Modifier) {
    AsyncImage(foto.uri, null, modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
}

/** Celda de la cuadrícula. [marcada] es `null` fuera del modo de selección. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Celda(
    foto: Foto,
    marcada: Boolean?,
    modifier: Modifier = Modifier,
    favorita: Boolean = false,
    etiqueta: String? = null,
    /** Lugar en una selección con orden; reemplaza a la palomita. */
    numero: Int? = null,
    alMantener: (() -> Unit)? = null,
    alTocar: () -> Unit,
) {
    val descripcion = (if (foto.esVideo) "Video" else "Foto") + ", " + Textos.fecha(foto.fecha).let { "${it.dayOfMonth}/${it.monthValue}/${it.year}" }
    Box(
        modifier.aspectRatio(1f)
            .background(if (marcada == true) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .combinedClickable(onLongClick = alMantener, onClick = alTocar)
            .semantics {
                contentDescription = descripcion
                if (marcada != null) selected = marcada
            },
    ) {
        Miniatura(foto, Modifier.fillMaxSize().then(if (marcada == true) Modifier.padding(9.dp).clip(RoundedCornerShape(12.dp)) else Modifier))
        if (etiqueta != null) {
            Text(
                etiqueta,
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, CormenNavyDeep.copy(alpha = .85f))))
                    .padding(start = 7.dp, end = 7.dp, top = 18.dp, bottom = 5.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium,
            )
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(6.dp)) {
            if (foto.esVideo) Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp), Color.White)
            if (favorita) Icon(Icons.Default.Favorite, null, Modifier.size(18.dp), Color.White)
        }
        if (marcada != null) {
            Box(
                Modifier.padding(7.dp).size(24.dp).clip(CircleShape)
                    .background(if (marcada) CormenTeal else CormenNavyDeep.copy(alpha = .4f)).border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (numero != null) Text("$numero", color = CormenNavyDeep, style = MaterialTheme.typography.labelMedium)
                else if (marcada) Icon(Icons.Default.Check, null, Modifier.size(16.dp), CormenNavyDeep)
            }
        }
    }
}

@Composable
fun Vacio(icono: ImageVector, titulo: String, detalle: String, accion: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icono, null, Modifier.size(56.dp), MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(14.dp))
        Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(detalle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        accion()
    }
}

@Composable
fun DialogoTexto(titulo: String, inicial: String = "", alCerrar: () -> Unit, alGuardar: (String) -> Unit) {
    var t by rememberSaveable { mutableStateOf(inicial) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = { OutlinedTextField(t, { t = it.take(40) }, label = { Text("Nombre") }, singleLine = true) },
        confirmButton = { TextButton({ alCerrar(); alGuardar(t) }, enabled = t.isNotBlank()) { TextoAccion("Guardar") } },
        dismissButton = { TextButton(alCerrar) { TextoAccion("Cancelar") } },
    )
}

/** Texto de botón sin fondo: usa el color de texto, porque el turquesa sobre blanco no alcanza contraste. */
@Composable
fun TextoAccion(t: String) = Text(t, color = MaterialTheme.colorScheme.onSurface)

@Composable
fun FilaOpcion(icono: ImageVector, titulo: String, detalle: String? = null, fin: @Composable () -> Unit = {}, alTocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = alTocar).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icono, null, tint = MaterialTheme.colorScheme.secondary)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        fin()
    }
}
