package mx.cormendata.curation.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.ui.theme.CormenNavyDeep
import mx.cormendata.curation.ui.theme.CormenTeal

/** Video en reproducción. Los de la carpeta privada son archivos internos de la app. */
data class Video(val uri: Uri, val nombre: String, val privado: Boolean = false)

/** Reproductor a pantalla completa. */
@Composable
fun PantallaVideo(v: Video, vm: CurationViewModel) {
    val c = LocalContext.current
    val actividad = LocalActivity.current
    // Se guardan para seguir en el mismo punto al girar la pantalla o volver a la app.
    var posicion by rememberSaveable(v) { mutableIntStateOf(0) }
    var quiere by rememberSaveable(v) { mutableStateOf(true) }
    var mudo by rememberSaveable(v) { mutableStateOf(false) }
    var duracion by remember(v) { mutableIntStateOf(0) }
    var fallo by remember(v) { mutableStateOf(false) }
    var controles by remember(v) { mutableStateOf(true) }
    var arrastrando by remember(v) { mutableStateOf(false) }
    var reproductor by remember(v) { mutableStateOf<MediaPlayer?>(null) }
    var vista by remember(v) { mutableStateOf<VideoView?>(null) }
    val listo = duracion > 0
    val cerrar = { vm.video = null }
    BackHandler(onBack = cerrar)

    fun volumen(m: MediaPlayer) = (if (mudo) 0f else 1f).let { m.setVolume(it, it) }
    fun poner(reproducir: Boolean) {
        quiere = reproducir
        if (!listo) return
        if (reproducir) {
            if (posicion >= duracion - 300) {
                posicion = 0
                vista?.seekTo(0)
            }
            vista?.start()
        } else {
            vista?.pause()
        }
    }

    // Fuera de la pantalla Android suelta el video; al volver se prepara otra vez, en pausa y donde iba.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { poner(false) }
    LaunchedEffect(vista, listo, arrastrando) {
        while (listo && !arrastrando) {
            vista?.let { if (it.isPlaying) posicion = it.currentPosition }
            delay(200)
        }
    }
    LaunchedEffect(controles, quiere, arrastrando) {
        if (controles && quiere && !arrastrando) {
            delay(3500)
            controles = false
        }
    }
    DisposableEffect(controles) {
        val barras = actividad?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controles) barras?.show(WindowInsetsCompat.Type.systemBars()) else barras?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { barras?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Mostrar u ocultar controles") { controles = !controles },
        Alignment.Center,
    ) {
        if (!fallo) AndroidView(
            factory = { x ->
                VideoView(x).apply {
                    // Que un video privado no salga en capturas ni grabaciones de pantalla.
                    if (v.privado) setSecure(true)
                    setOnPreparedListener { m ->
                        reproductor = m
                        volumen(m)
                        duracion = m.duration.coerceAtLeast(1)
                        // Un milisegundo basta para que se vea la primera imagen aunque esté en pausa.
                        seekTo(posicion.coerceAtLeast(1))
                        if (quiere) start()
                    }
                    setOnCompletionListener {
                        posicion = duracion
                        quiere = false
                        controles = true
                    }
                    setOnErrorListener { _, _, _ ->
                        reproductor = null
                        fallo = true
                        true
                    }
                    setVideoURI(v.uri)
                    vista = this
                }
            },
            onRelease = { it.stopPlayback() },
            update = { it.keepScreenOn = quiere },
        )
        if (fallo) {
            Column(Modifier.padding(32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Text("Tu teléfono no pudo reproducir este video.", color = Color.White, textAlign = TextAlign.Center)
                Button({
                    val tipo = MimeTypeMap.getSingleton().getMimeTypeFromExtension(v.nombre.substringAfterLast('.').lowercase()) ?: "video/*"
                    val uri = if (v.privado) FileProvider.getUriForFile(c, c.packageName + ".archivos", v.uri.toFile(), v.nombre) else v.uri
                    abrir(c, Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), vm)
                }) { Text("Abrir con otra app") }
            }
        } else if (!listo) {
            CircularProgressIndicator()
        }
        if (controles || fallo) Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val fondo = Modifier.background(CormenNavyDeep.copy(alpha = .6f), CircleShape)
                IconButton(cerrar, fondo) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar video", tint = Color.White) }
                Box(Modifier.weight(1f))
                if (listo) IconButton({ mudo = !mudo; reproductor?.let(::volumen) }, fondo) {
                    Icon(if (mudo) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (mudo) "Activar sonido" else "Silenciar", tint = Color.White)
                }
            }
            if (listo && !fallo) {
                IconButton({ poner(!quiere) }, Modifier.align(Alignment.Center).size(80.dp).background(CormenNavyDeep.copy(alpha = .6f), CircleShape)) {
                    Icon(if (quiere) Icons.Default.Pause else Icons.Default.PlayArrow, if (quiere) "Pausar" else "Reproducir", Modifier.size(52.dp), Color.White)
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().background(CormenNavyDeep.copy(alpha = .7f), MaterialTheme.shapes.medium).padding(horizontal = 14.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Text(Textos.duracion(posicion), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Slider(
                        posicion.toFloat().coerceIn(0f, duracion.toFloat()),
                        { arrastrando = true; posicion = it.toInt(); vista?.seekTo(posicion) },
                        Modifier.weight(1f).semantics { contentDescription = "Avance del video" },
                        valueRange = 0f..duracion.toFloat(), onValueChangeFinished = { arrastrando = false },
                        colors = SliderDefaults.colors(thumbColor = CormenTeal, activeTrackColor = CormenTeal, inactiveTrackColor = Color(0xFF5A68A8)),
                    )
                    Text(Textos.duracion(duracion), color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
