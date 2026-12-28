package mx.cormendata.curation.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import mx.cormendata.curation.R
import mx.cormendata.curation.ui.theme.CormenTealBright
import mx.cormendata.curation.ui.theme.DegradadoMarca

enum class Acceso { NINGUNO, PARCIAL, TOTAL }

private val permisos = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION)
}

fun acceso(c: Context): Acceso {
    fun hay(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    return when {
        hay(permisos[0]) -> Acceso.TOTAL
        // Android 14+: la persona eligió solo algunas fotos.
        Build.VERSION.SDK_INT >= 34 && hay(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Acceso.PARCIAL
        else -> Acceso.NINGUNO
    }
}

/** Punto de entrada: pide acceso a las fotos y, con él, muestra la app. */
@Composable
fun Raiz(vm: CurationViewModel) {
    val c = LocalContext.current
    var acceso by remember { mutableStateOf(acceso(c)) }
    var negado by rememberSaveable { mutableStateOf(false) }
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        acceso = acceso(c)
        negado = acceso == Acceso.NINGUNO
        if (acceso != Acceso.NINGUNO) vm.cargar()
    }
    // El permiso puede cambiar en los ajustes del teléfono mientras la app está en segundo plano.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        acceso = acceso(c)
        if (acceso != Acceso.NINGUNO) vm.cargar()
    }
    if (acceso == Acceso.NINGUNO) {
        Bienvenida(negado, { lanzador.launch(permisos) }) {
            c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)))
        }
    } else {
        Principal(vm, acceso == Acceso.PARCIAL) { lanzador.launch(permisos) }
    }
}

@Composable
fun Bienvenida(negado: Boolean, alPermitir: () -> Unit, alAjustes: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(DegradadoMarca).safeDrawingPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_curation_logo), null, Modifier.size(150.dp))
        Text("Curation", style = MaterialTheme.typography.headlineLarge, color = Color.White)
        Text("Tu galería, bien elegida.", color = CormenTealBright, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(36.dp))
        Text(
            if (negado) "Sin acceso a tus fotos no hay nada que ordenar. Puedes activarlo en los permisos de la app."
            else "Para ordenar tu galería, Curation necesita ver tus fotos. Se analizan en este teléfono y nunca salen de él.",
            color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(28.dp))
        Button(if (negado) alAjustes else alPermitir, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (negado) "Abrir permisos" else "Dar acceso a mis fotos")
        }
        if (negado) TextButton(alPermitir, Modifier.heightIn(min = 48.dp)) { Text("Volver a intentar", color = Color.White) }
    }
}
