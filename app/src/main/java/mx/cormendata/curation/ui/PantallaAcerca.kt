package mx.cormendata.curation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.R
import mx.cormendata.curation.ui.theme.CormenTealBright
import mx.cormendata.curation.ui.theme.DegradadoMarca

@Composable
fun PantallaAcerca(alCerrar: () -> Unit) {
    var licencias by rememberSaveable { mutableStateOf(false) }
    val volver = { if (licencias) licencias = false else alCerrar() }
    BackHandler(onBack = volver)
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Barra {
            IconButton(volver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
            Titulo(if (licencias) "Licencias" else "Acerca de", null)
        }
        if (licencias) {
            val parrafos = remember { c.resources.openRawResource(R.raw.licencias).bufferedReader().use { it.readText() }.split("\n\n").map(::sinCortes) }
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(parrafos) { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(16.dp)) {
            val version = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty() }
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(DegradadoMarca).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(painterResource(R.drawable.ic_curation_logo), null, Modifier.size(120.dp))
                Text("Curation", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                Text("Tu galería, bien elegida.", color = CormenTealBright)
                Text("Versión $version", Modifier.padding(top = 10.dp), Color(0xFFD3D8EC), style = MaterialTheme.typography.bodyMedium)
            }
            Text("Curation es «curaduría» en inglés: elegir qué vale la pena conservar. Eso hace esta app con tus fotos, y siempre decides tú.")
            Surface(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                    Text("Tus fotos son tuyas", style = MaterialTheme.typography.titleMedium)
                    Promesa(Icons.Outlined.WifiOff, "Sin internet", "La app no pide ese permiso: no puede enviar tus fotos a ningún lado.")
                    Promesa(Icons.Outlined.PhoneAndroid, "Todo pasa en tu teléfono", "Aquí se buscan las repetidas, se lee el texto y se reconocen los lugares.")
                    Promesa(Icons.Outlined.Lock, "Nada se borra sin preguntarte", "Android te pide confirmar cada vez que una foto sale de tu galería.")
                }
            }
            Surface(shape = MaterialTheme.shapes.medium) {
                FilaOpcion(Icons.Outlined.Description, "Licencias", "Tipografías, ciudades y programas de terceros") { licencias = true }
            }
            Text(
                "Hecha por CorMen Data", Modifier.fillMaxWidth().padding(bottom = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Las licencias traen renglones cortados a un ancho fijo; se unen para que fluyan en la pantalla. */
private fun sinCortes(parrafo: String) = parrafo.trim('\n').lines().filter { l -> !l.startsWith("----") }
    .fold(StringBuilder() to 0) { (s, previo), l -> (if (s.isEmpty()) s else s.append(if (previo >= 50) " " else "\n")).append(l.trim()) to l.length }.first.toString()

@Composable
private fun Promesa(icono: ImageVector, titulo: String, detalle: String) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icono, null, tint = MaterialTheme.colorScheme.secondary)
        Column {
            Text(titulo, fontWeight = FontWeight.SemiBold)
            Text(detalle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
