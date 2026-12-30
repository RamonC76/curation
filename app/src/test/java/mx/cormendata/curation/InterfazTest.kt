package mx.cormendata.curation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.swipe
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
import mx.cormendata.curation.ui.Video
import mx.cormendata.curation.ui.compartirPrivadas
import mx.cormendata.curation.ui.theme.CurationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    private lateinit var fuente: FuenteFalsa
    private lateinit var prefs: Preferencias

    @Before fun preparar() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(c).allowHardware(false).imageDecoderEnabled(false).coroutineContext(Dispatchers.Main.immediate).build())
        val dir = System.getProperty("curation.fotos")?.let(::File) ?: imagenesDePrueba()
        prefs = Preferencias(c)
        val fotos = fotosDeCarpeta(dir).let { l -> l + l.last().copy(id = 999, nombre = "clip.mp4", fecha = l.minOf { it.fecha } - 1, esVideo = true) }.mapIndexed { i, f -> f.copy(ruta = if (i == 5) "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/" else "DCIM/${f.carpeta}/") }
        val lugares = fotos.mapNotNull { f ->
            LUGARES.entries.firstOrNull { f.nombre.startsWith(it.key) }?.let { f.id to it.value }
        }.toMap()
        fuente = FuenteFalsa(fotos, lugares, ::leer)
        val dao = Room.inMemoryDatabaseBuilder(c, BaseDatos::class.java).build().dao()
        vm = CurationViewModel(fuente, dao, prefs, analizador(fuente, dao, lectorReal()), File(c.filesDir, "privada").apply { mkdirs() })
        vm.cargar()
        espera { vm.estado.value?.let { it.fotos.isNotEmpty() && it.sinAnalizar == 0 } == true }
    }

    private fun imagenesDePrueba() = File(c.cacheDir, "fotos").apply {
        mkdirs()
        repeat(12) { i ->
            val b = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
            for (y in 0 until 320) for (x in 0 until 240) b.setPixel(x, y, Color.HSVToColor(floatArrayOf((i * 30 + x / 4) % 360f, .6f, if ((x / (4 + i) + y / 9) % 2 == 0) .9f else .5f)))
            File(this, "${i / 3}_${i % 3}_${if (i % 4 == 3) "Screenshots" else "Camera"}_foto$i.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }

    private fun espera(cond: () -> Boolean) = regla.waitUntil(50_000) {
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

    /** Los diálogos viven en otra ventana, que [captura] no dibuja. */
    private fun capturaDialogo(nombre: String) {
        captura(nombre)
        val vista = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        val b = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
        regla.runOnUiThread { vista.draw(Canvas(b)) }
        File("build/capturas/$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun mostrar(inicio: Boolean = false) {
        val tema = prefs.ajustes.value.tema
        regla.setContent { CurationTheme(tema) { Principal(vm) } }
        if (!inicio) regla.onNodeWithText("Fotos").performClick()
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
        espera { vm.estado.value!!.fotos.count { it.album != null } == 3 }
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
        espera { vm.estado.value!!.fotos.count { it.album != null } == 4 }
        captura("8-album")
    }

    @Test fun `el album mueve sus fotos y avisa de las de whatsapp`() {
        vm.crearAlbum("Fin de semana")
        espera { vm.estado.value!!.albumes.size == 1 }
        val a = vm.estado.value!!.albumes[0]
        mostrar()
        regla.onNodeWithText("Ordenar").performClick()
        val primera = vm.estado.value!!.pendientes[0].id
        repeat(2) { n ->
            regla.onNodeWithText("Fin de semana").performScrollTo().performClick()
            espera { vm.estado.value!!.porMover.size == n + 1 }
        }
        captura("23-ordenar-album")
        regla.onNodeWithText("Álbumes").performClick()
        captura("24-por-mover")
        regla.onNodeWithText("Mover").performClick()
        espera { vm.estado.value!!.porMover.isEmpty() }
        assertEquals(a.ruta, vm.estado.value!!.porId[primera]!!.foto.ruta)
        val ajena = vm.estado.value!!.fotos.first { it.foto.esDeOtraApp }.id
        vm.agregarA(a, listOf(ajena))
        regla.onNodeWithText("Una foto es de WhatsApp u otra app").assertExists()
        capturaDialogo("25-ajena")
        regla.onNodeWithText("Mover").performClick()
        espera { vm.estado.value!!.porId[ajena]!!.foto.ruta == a.ruta }
    }

    @Test fun `activar mover sin preguntar`() {
        mostrar()
        regla.onNodeWithContentDescription("Ajustes").performClick()
        regla.onNodeWithText("Mover sin preguntar").performScrollTo().performClick()
        val i = shadowOf(regla.activity).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA, i.action)
        assertEquals("package:" + c.packageName, i.dataString)
        fuente.administra = true
        vm.cargar()
        regla.waitForIdle()
        regla.onNodeWithText("Activado.", substring = true).assertExists()
        capturaDialogo("26-ajustes")
        vm.borrar(vm.estado.value!!.fotos.take(2).map { it.foto })
        regla.onNodeWithText("¿Borrar 2 fotos para siempre?").assertExists()
        regla.onNodeWithText("Cancelar").performClick()
        assertNull(vm.porBorrar)
    }

    @Test fun `abre en los albumes y recuerda su orden`() {
        val f = vm.estado.value!!.fotos.filter { !it.foto.esDeOtraApp }.map { it.id }
        for ((n, ids) in listOf("Zoo" to f.take(1), "Boda" to f.subList(1, 4), "Playa" to f.subList(4, 6))) {
            vm.crearAlbum(n, ids)
            espera { vm.estado.value!!.let { e -> e.porMover.isEmpty() && e.albumes.any { it.nombre == n && e.deAlbum(it.id).size == ids.size } } }
        }
        fun visibles() = listOf("Zoo", "Boda", "Playa").sortedBy { n -> regla.onNodeWithText(n).fetchSemanticsNode().boundsInRoot.let { it.top * 10 + it.left } }
        mostrar(inicio = true)
        regla.onNodeWithText("Tus álbumes").assertIsDisplayed()
        assertEquals("el último modificado primero", listOf("Playa", "Boda", "Zoo"), visibles())
        fun elegir(t: String) {
            regla.onNodeWithContentDescription("Ordenar álbumes").performClick()
            regla.onNodeWithText(t).performClick()
            regla.waitForIdle()
        }
        elegir("Nombre, de la A a la Z")
        assertEquals(listOf("Boda", "Playa", "Zoo"), visibles())
        captura("27-inicio")
        elegir("Invertir orden")
        assertEquals(listOf("Zoo", "Playa", "Boda"), visibles())
        elegir("Con más fotos")
        assertEquals(listOf("Boda", "Playa", "Zoo"), visibles())
        assertEquals("se recuerda al reabrir", mx.cormendata.curation.domain.OrdenAlbum.CANTIDAD, Preferencias(c).ajustes.value.orden)
    }

    @Test fun `elegir las fotos de portada`() {
        val f = vm.estado.value!!.fotos.filter { !it.foto.esDeOtraApp }.map { it.id }.take(6)
        vm.crearAlbum("Playa", f)
        espera { vm.estado.value!!.let { it.porMover.isEmpty() && it.albumes.size == 1 && it.deAlbum(it.albumes[0].id).size == 6 } }
        mostrar(inicio = true)
        fun menu() {
            regla.onNodeWithContentDescription("Opciones del álbum").performClick()
            regla.onNodeWithText("Elegir portada").performClick()
            regla.waitForIdle()
        }
        regla.onNodeWithText("Playa").performClick()
        val fotos = regla.onAllNodesWithContentDescription("Foto,", substring = true)
        val detras = fotos.fetchSemanticsNodes().size
        menu()
        regla.onAllNodesWithText("Automática")[0].assertExists()
        for (n in listOf(4, 1, 5, 0)) fotos[detras + n].performClick()
        regla.onNodeWithText("3 de 3").assertExists()
        captura("28-portada")
        regla.onNodeWithText("Guardar portada").performClick()
        espera { vm.estado.value!!.albumes[0].portada == listOf(f[4], f[1], f[5]) }
        menu()
        regla.onNodeWithText("Automática").performClick()
        regla.onNodeWithText("Guardar portada").performClick()
        espera { vm.estado.value!!.albumes[0].portada.isEmpty() }
        assertNull(vm.seleccion)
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

    @Test fun `buscar por el texto de una foto`() {
        espera { vm.estado.value!!.fotos.all { it.texto != null || it.foto.esVideo } }
        mostrar()
        regla.onNodeWithContentDescription("Buscar").performClick()
        if (System.getProperty("curation.fotos") != null) {
            regla.onNodeWithTag("buscar").performTextInput("laurel 24")
            regla.waitUntilAtLeastOneExists(hasText("1 resultado"), 10_000)
            captura("13-buscar-texto")
            regla.onAllNodesWithContentDescription("Foto,", substring = true).onLast().performClick()
            regla.onNodeWithText("Detalles").performClick()
            regla.onNodeWithText("Texto en la foto").assertExists()
            regla.onNode(hasText("Laurel 24", substring = true) and !hasSetTextAction()).assertExists()
        }
    }

    @Test fun `lugares y etiquetas en albumes`() {
        val ids = vm.estado.value!!.fotos.take(2).map { it.id }
        vm.etiquetar(ids, "familia")
        espera { vm.estado.value!!.etiquetas.isNotEmpty() }
        mostrar()
        regla.onNodeWithText("Álbumes").performClick()
        captura("14-lugares")
        regla.onNodeWithText("familia · 2").performClick()
        regla.waitForIdle()
        regla.onNodeWithText("Familia").assertExists()
    }

    @Test fun `editor`() {
        mostrar()
        regla.onAllNodesWithContentDescription("Foto,", substring = true)[1].performClick()
        regla.onNodeWithText("Editar").performClick()
        espera { regla.onAllNodesWithText("1:1").fetchSemanticsNodes().isNotEmpty() }
        regla.onNodeWithText("3:4").performClick()
        regla.onNodeWithText("Girar").performClick()
        regla.onNodeWithText("1:1").performClick()
        regla.onNodeWithTag("recorte").performTouchInput { swipe(center, center + Offset(0f, 120f)) }
        captura("15-editor-recorte")
        regla.onNodeWithText("Filtros").performClick()
        regla.onNodeWithText("B y N").performScrollTo().performClick()
        captura("16-editor-filtros")
        regla.onNodeWithText("Ajustar").performClick()
        captura("17-editor-ajustar")
        val total = vm.estado.value!!.fotos.size
        regla.onNodeWithText("Guardar copia").performClick()
        espera { vm.estado.value!!.fotos.size == total + 1 && vm.editando == null }
        val p = fuente.ultimaCopia!!.let { it.getPixel(it.width / 2, it.height / 2) }
        assertEquals("se guardó en blanco y negro", Color.red(p), Color.blue(p))
        assertEquals("se guardó cuadrada", fuente.ultimaCopia!!.width.toFloat(), fuente.ultimaCopia!!.height.toFloat(), 2f)
    }

    @Test fun `acerca de y licencias`() {
        mostrar()
        regla.onNodeWithContentDescription("Ajustes").performClick()
        regla.onNodeWithText("Acerca de Curation").performScrollTo().performClick()
        captura("18-acerca")
        regla.onNodeWithText("Hecha por CorMen Data").assertExists()
        regla.onNodeWithText("Licencias").performScrollTo().performClick()
        captura("19-licencias")
        regla.onNodeWithContentDescription("Regresar").performClick()
        regla.onNodeWithContentDescription("Regresar").performClick()
        regla.onNodeWithText("Todas").assertExists()
    }

    @Test fun `carpeta privada`() {
        mostrar()
        val total = vm.estado.value!!.fotos.size
        vm.aPrivada(vm.estado.value!!.fotos.take(2).map { it.id })
        espera { vm.privadas.value.size == 2 && vm.estado.value!!.fotos.size == total - 2 }
        vm.privadaAbierta = true
        captura("20-privada")
        assertTrue(regla.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        regla.onNodeWithContentDescription("Bloquear").performClick()
        regla.waitForIdle()
        assertTrue(regla.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
    }

    @Test fun `mover un album completo y ver su carpeta privada`() {
        shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(true)
        val f = vm.estado.value!!.fotos.filter { !it.foto.esDeOtraApp }.map { it.id }
        vm.aPrivada(f.takeLast(2))
        espera { vm.privadas.value.size == 2 }
        vm.crearCarpetaPrivada("Papeles")
        vm.crearAlbum("Playa", f.take(3))
        espera { vm.estado.value!!.let { it.porMover.isEmpty() && it.albumes.size == 1 && it.deAlbum(it.albumes[0].id).size == 3 } }
        mostrar(inicio = true)
        regla.onNodeWithText("Playa").performClick()
        regla.onNodeWithContentDescription("Opciones del álbum").performClick()
        regla.onNodeWithText("Mover a la carpeta privada").performClick()
        regla.onNodeWithText("Guardar en: Playa").assertExists()
        regla.onAllNodesWithText("Papeles").fetchSemanticsNodes().let { assertTrue("no revela carpetas privadas", it.isEmpty()) }
        capturaDialogo("29-album-privado")
        regla.onNodeWithText("Mover").performClick()
        espera { vm.privadas.value.size == 5 && vm.estado.value!!.albumes.isEmpty() }
        regla.waitForIdle()
        regla.onNodeWithText("Tus álbumes").assertExists()
        vm.privadaAbierta = true
        captura("30-carpetas-privadas")
        regla.onAllNodesWithText("Playa").onLast().performClick()
        regla.waitForIdle()
        regla.onNodeWithText("3 fotos ·", substring = true).assertExists()
        regla.onAllNodesWithContentDescription("Foto,", substring = true).onLast().performTouchInput { longClick() }
        regla.onNodeWithText("Carpeta").performClick()
        regla.onNodeWithText("Papeles").performClick()
        espera { vm.privadas.value.count { p -> p.dentro == vm.carpetasPrivadas.value.first { it.nombre == "Papeles" }.id } == 1 }
        regla.onNodeWithContentDescription("Opciones de la carpeta").performClick()
        regla.onNodeWithText("Eliminar carpeta").performClick()
        regla.onNodeWithText("Eliminar").performClick()
        espera { vm.carpetasPrivadas.value.size == 1 }
        assertEquals("no se borra ninguna foto", 5, vm.privadas.value.size)
    }

    @Test fun `ordenar hacia la carpeta privada y hacia otra boveda`() {
        mostrar()
        regla.onNodeWithText("Ordenar").performClick()
        regla.onNodeWithText("Privada").performClick()
        espera { vm.estado.value!!.paraPrivada.size == 1 }
        regla.onNodeWithText("Mover 1 a la carpeta privada").assertExists()
        captura("21-ordenar-privada")
        val id = vm.estado.value!!.pendientes.first().id
        regla.onNodeWithText("Otra bóveda").performClick()
        val hoja = shadowOf(regla.activity).nextStartedActivityForResult
        val envio = hoja.intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, envio.action)
        assertEquals(vm.estado.value!!.porId[id]!!.foto.uri, envio.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java))
        shadowOf(regla.activity).receiveResult(hoja.intent, Activity.RESULT_CANCELED, null)
        regla.onNodeWithText("¿Ya se guardó en la otra app?").assertExists()
        regla.onNodeWithText("Sí, quitar").performClick()
        espera { vm.estado.value!!.papelera.map { it.id } == listOf(id) }
    }

    @Test fun `abre el video dentro de la app`() {
        mostrar()
        regla.onNodeWithText("Videos").performClick()
        regla.onNodeWithContentDescription("Video,", substring = true).performClick()
        captura("22-video")
        regla.onNodeWithContentDescription("Reproducir video").assertIsDisplayed().performClick()
        regla.waitForIdle()
        assertEquals("clip.mp4", vm.video!!.nombre)
        assertNull("no sale a otra app", shadowOf(regla.activity).nextStartedActivity)
        regla.onNodeWithContentDescription("Cerrar video").performClick()
        assertNull(vm.video)
        vm.visor = null
        vm.estado.value!!.fotos.filter { !it.foto.esVideo }.forEach { vm.decidir(it.id, true) }
        espera { vm.estado.value!!.pendientes.size == 1 }
        regla.onNodeWithText("Ordenar").performClick()
        regla.onNodeWithTag("carta").performClick()
        assertEquals("también desde Ordenar", "clip.mp4", vm.video!!.nombre)
        // Salir de la app cierra un video privado, pero no uno de la galería.
        vm.video = Video(android.net.Uri.EMPTY, "a.mp4")
        vm.bloquear()
        assertEquals("a.mp4", vm.video!!.nombre)
        vm.video = Video(android.net.Uri.EMPTY, "a.mp4", privado = true)
        vm.bloquear()
        assertNull(vm.video)
    }

    @Test fun `los videos privados tienen su boton de reproducir`() {
        mostrar()
        vm.aPrivada(listOf(999))
        espera { vm.privadas.value.size == 1 }
        vm.privadaAbierta = true
        regla.onNodeWithContentDescription("Video,", substring = true).performClick()
        regla.onNodeWithContentDescription("Reproducir video").assertIsDisplayed().performClick()
        assertTrue(vm.video!!.privado)
    }

    @Test fun `compartir desde la carpeta privada`() {
        mostrar()
        vm.aPrivada(vm.estado.value!!.fotos.take(1).map { it.id })
        espera { vm.privadas.value.size == 1 }
        val p = vm.privadas.value[0]
        // El proveedor de archivos verdadero, con las rutas que declara la app.
        compartirPrivadas(regla.activity, listOf(p), vm)
        val envio = shadowOf(regla.activity).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        val uri = envio.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
        assertEquals(c.packageName + ".archivos", uri.authority)
        assertEquals(p.nombre, uri.getQueryParameter("displayName"))
        assertTrue(envio.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    private companion object {
        val LUGARES = mapOf(
            "playa" to doubleArrayOf(15.77, -96.13), "mont" to doubleArrayOf(-50.34, -72.26), "lago" to doubleArrayOf(-50.34, -72.26),
            "cafe" to doubleArrayOf(21.12, -101.68), "ciudad" to doubleArrayOf(19.43, -99.13), "templo" to doubleArrayOf(35.01, 135.76),
        )
    }
}
