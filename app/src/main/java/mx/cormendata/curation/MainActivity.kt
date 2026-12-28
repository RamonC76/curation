package mx.cormendata.curation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.cormendata.curation.ui.CurationViewModel
import mx.cormendata.curation.ui.Raiz
import mx.cormendata.curation.ui.theme.CurationTheme

class MainActivity : ComponentActivity() {
    private val vm: CurationViewModel by viewModels { CurationViewModel.Fabrica }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La cabecera siempre es azul marino: los iconos de la barra de estado van en blanco.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val ajustes by vm.ajustes.collectAsStateWithLifecycle()
            CurationTheme(ajustes.tema) { Raiz(vm) }
        }
    }

    override fun onStop() {
        super.onStop()
        // Al salir de la app la carpeta privada se cierra; girar la pantalla no cuenta como salir.
        if (!isChangingConfigurations) vm.privadaAbierta = false
    }
}
