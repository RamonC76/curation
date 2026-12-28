package mx.cormendata.curation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import coil3.request.allowHardware
import coil3.annotation.DelicateCoilApi
import kotlinx.coroutines.Dispatchers
import mx.cormendata.curation.data.Ajustes
import mx.cormendata.curation.data.BaseDatos
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.data.Tema
import mx.cormendata.curation.ui.Bienvenida
import mx.cormendata.curation.ui.CurationViewModel
import mx.cormendata.curation.ui.Principal
import mx.cormendata.curation.ui.theme.CurationTheme
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Recorre la app real y guarda capturas en `app/build/capturas`.
 * Con `CURATION_FOTOS=/ruta` usa fotos de esa carpeta; si no, dibuja imágenes de prueba.
 */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "es-w412dp-h892dp-xhdpi")
class InterfazTest {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var vm: CurationViewModel
    private lateinit var prefs: Preferencias

    @Before fun preparar() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(c).allowHardware(false).imageDecoderEnabled(false).coroutineContext(Dispatchers.Main.immediate).build())
        val dir = System.getProperty("curation.fotos")?.let(::File) ?: imagenesDePrueba()
        prefs = Preferencias(c)
        vm = CurationViewModel(FuenteFalsa(fotosDeCarpeta(dir), ::leer), Room.inMemoryDatabaseBuilder(c, BaseDatos::class.java).build().dao(), prefs)
        vm.cargar()
        espera { vm.estado.value?.let { it.fotos.isNotEmpty() && it.sinAnalizar == 0 } == true }
    }

    private fun imagenesDePrueba() = File(c.cacheDir, "fotos").apply {
        mkdirs()
        repeat(12) { i ->
            val b = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
            for (y in 0 until 320) for (x in 0 until 240) b.setPixel(x, y, android.graphics.Color.HSVToColor(floatArrayOf((i * 30 + x / 4) % 360f, .6f, if ((x / (4 + i) + y / 9) % 2 == 0) .9f else .5f)))
            File(this, "${i / 3}_${i % 3}_${if (i % 4 == 3) "Screenshots" else "Camera"}_foto$i.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }

    private fun espera(cond: () -> Boolean) = regla.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        cond()
    }

    private fun captura(nombre: String) {
        // Las fotos se decodifican en otros hilos: se les da tiempo real para llegar.
        repeat(12) {
            Thread.sleep(100)
            shadowOf(Looper.getMainLooper()).idle()
            regla.waitForIdle()
        }
        val vista = regla.activity.window.decorView
        val b = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
        regla.runOnUiThread { vista.draw(Canvas(b)) }
        File("build/capturas").apply { mkdirs() }.resolve("$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun mostrar() {
        val tema = prefs.ajustes.value.tema
        regla.setContent { CurationTheme(tema) { Principal(vm) } }
    }

    @Test fun `ordenar deslizando y enviar a la papelera`() {
        mostrar()
        captura("1-fotos")
        val total = vm.estado.value!!.fotos.size
        regla.onNodeWithText("Ordenar").performClick()
        captura("2-ordenar")
        regla.onNodeWithTag("carta").performTouchInput { swipeLeft() }
        espera { vm.estado.value!!.descartadas.size == 1 }
        regla.onNodeWithContentDescription("Conservar").performClick()
        espera { vm.estado.value!!.pendientes.size == total - 2 }
        captura("3-ordenar-descartada")
        regla.onNode(hasText("Mover 1 a la papelera", substring = true)).performClick()
        espera { vm.estado.value!!.papelera.size == 1 }
        regla.onNodeWithText("Limpiar").performClick()
        captura("4-limpiar")
        regla.onNodeWithText("Fotos repetidas").performClick()
        captura("5-repetidas")
    }

    /** En pantalla chica: con pantallas altas, Robolectric nunca termina de acomodar un diálogo con campo de texto. */
    @Test @Config(qualifiers = "w320dp-h470dp-mdpi") fun `crear un album con la seleccion`() {
        mostrar()
        regla.onAllNodesWithContentDescription("Foto,", substring = true)[0].performTouchInput { longClick() }
        regla.onNodeWithText("Álbum").performClick()
        regla.onNodeWithText("Nuevo álbum").performClick()
        regla.onNodeWithText("Nombre").performTextInput("Fin de semana")
        regla.onNodeWithText("Guardar").performClick()
        espera { vm.estado.value!!.let { e -> e.albumes.singleOrNull()?.nombre == "Fin de semana" && e.deAlbum(e.albumes[0].id).size == 1 } }
        assertNull(vm.seleccion)
    }

    @Test fun `seleccionar y anadir a un album`() {
        vm.crearAlbum("Fin de semana", vm.estado.value!!.fotos.take(3).map { it.id })
        espera { vm.estado.value!!.fotos.count { it.albumes.isNotEmpty() } == 3 }
        mostrar()
        val fotos = regla.onAllNodesWithContentDescription("Foto,", substring = true)
        fotos[0].performTouchInput { longClick() }
        fotos[1].performClick()
        regla.waitForIdle()
        regla.onNodeWithText("2 seleccionadas").assertExists()
        captura("6-seleccion")
        regla.onNodeWithContentDescription("Cancelar selección").performClick()
        regla.onNodeWithText("Álbumes").performClick()
        captura("7-albumes")
        regla.onNodeWithText("Fin de semana").performClick()
        regla.onNodeWithContentDescription("Añadir fotos").performClick()
        regla.waitForIdle()
        regla.onNodeWithText("Añadir a Fin de semana").assertExists()
        fotos[4].performClick()
        regla.onNodeWithText("Añadir 1").performClick()
        espera { vm.estado.value!!.fotos.count { it.albumes.isNotEmpty() } == 4 }
        captura("8-album")
    }

    @Test fun `visor, favorita y busqueda`() {
        mostrar()
        regla.onAllNodesWithContentDescription("Foto,", substring = true)[2].performClick()
        regla.onNodeWithContentDescription("Marcar favorita").performClick()
        espera { vm.estado.value!!.fotos.any { it.favorita } }
        captura("9-visor")
        regla.onNodeWithContentDescription("Cerrar").performClick()
        regla.onNodeWithContentDescription("Buscar").performClick()
        regla.onNodeWithTag("buscar").performTextInput("captura")
        regla.waitUntilAtLeastOneExists(hasText(" resultados", substring = true), 10_000)
        captura("10-buscar")
    }

    @Test fun `tema oscuro`() {
        prefs.guardar(Ajustes(tema = Tema.OSCURO, columnas = 4, porMes = true))
        mostrar()
        captura("11-oscuro")
        regla.onNodeWithText("Limpiar").performClick()
        captura("12-oscuro-limpiar")
        prefs.guardar(Ajustes())
    }

    @Test fun bienvenida() {
        regla.setContent { CurationTheme { Bienvenida(false, {}, {}) } }
        regla.onNode(hasText("Dar acceso", substring = true)).assertExists()
        captura("0-bienvenida")
    }
}
