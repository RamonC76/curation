package mx.cormendata.curation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mx.cormendata.curation.data.BaseDatos
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.domain.Edicion
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.Recorte
import mx.cormendata.curation.ui.CurationViewModel
import mx.cormendata.curation.ui.Estado
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ViewModelTest {
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var base: BaseDatos
    private lateinit var vm: CurationViewModel
    private lateinit var fuente: FuenteFalsa
    private val privada = File(c.filesDir, "privada")

    @Before fun preparar() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        base = Room.inMemoryDatabaseBuilder(c, BaseDatos::class.java).build()
        val fotos = (1L..5L).map { Foto(it, Uri.parse("content://f/$it"), "IMG_$it.jpg", 1_790_000_000_000 - it * 86_400_000, it * 1_000_000, 100, 100, "Camera", ruta = "DCIM/Camera/") }
        fuente = FuenteFalsa(fotos, mapOf(1L to doubleArrayOf(21.12, -101.68))) { Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888) }
        privada.deleteRecursively()
        privada.mkdirs()
        vm = nuevoVm()
        vm.cargar()
    }

    private fun nuevoVm() = CurationViewModel(fuente, base.dao(), Preferencias(c), analizador(fuente, base.dao(), LectorFalso("Laurel 24")), privada)

    @After fun cerrar() {
        Dispatchers.resetMain()
        base.close()
    }

    private fun espera(condicion: (Estado) -> Boolean): Estado = runBlocking { withTimeout(8000) { vm.estado.filterNotNull().first(condicion) } }

    @Test fun `ordenar conserva, descarta, deshace y confirma en la papelera`() {
        espera { it.pendientes.size == 5 }
        vm.decidir(1, true)
        espera { it.pendientes.size == 4 }
        vm.decidir(2, false)
        val e = espera { it.descartadas.size == 1 }
        assertEquals("sigue en el teléfono hasta confirmar", 5, e.fotos.size)
        vm.deshacerDecision()
        espera { it.descartadas.isEmpty() && it.pendientes.size == 4 }
        vm.decidir(2, false)
        espera { it.descartadas.size == 1 }
        vm.aPapelera(listOf(2))
        val f = espera { it.papelera.size == 1 }
        assertEquals(4, f.fotos.size)
        assertFalse("no se puede deshacer algo que ya está en la papelera", vm.puedeDeshacer)
        vm.restaurar(f.papelera)
        // No vuelve a aparecer como descartada ni como pendiente.
        espera { it.fotos.size == 5 && it.descartadas.isEmpty() && it.pendientes.size == 3 }
    }

    @Test fun `un doble toque decide una sola vez`() {
        espera { it.pendientes.size == 5 }
        vm.decidir(1, false)
        vm.decidir(1, true)
        espera { it.descartadas.size == 1 }
        vm.deshacerDecision()
        espera { it.pendientes.size == 5 }
        assertFalse(vm.puedeDeshacer)
    }

    @Test fun `guardar en album al ordenar y deshacer lo quita del album`() {
        espera { it.pendientes.size == 5 }
        vm.crearAlbum("Viaje")
        val id = espera { it.albumes.size == 1 }.albumes[0].id
        vm.decidir(3, true, album = id)
        espera { it.deAlbum(id).size == 1 && it.pendientes.size == 4 }
        vm.deshacerDecision()
        espera { it.deAlbum(id).isEmpty() && it.pendientes.size == 5 }
    }

    @Test fun `album con varias fotos, deshacer solo quita las nuevas`() {
        espera { it.fotos.size == 5 }
        vm.crearAlbum("Uno", listOf(1))
        val a = espera { it.albumes.size == 1 && it.deAlbum(it.albumes[0].id).size == 1 }.albumes[0]
        vm.agregarA(a, listOf(1, 2))
        espera { it.deAlbum(a.id).size == 2 }
        runBlocking {
            withTimeout(8000) {
                vm.avisos.first() // el de crear el álbum
                vm.avisos.first().deshacer!!()
            }
        }
        assertEquals(listOf(1L), espera { it.deAlbum(a.id).size == 1 }.deAlbum(a.id).map { it.id })
        vm.eliminarAlbum(a.id)
        assertEquals("eliminar el álbum no toca las fotos", 5, espera { it.albumes.isEmpty() && it.fotos.all { f -> f.albumes.isEmpty() } }.fotos.size)
    }

    @Test fun `favoritas y seleccion`() {
        espera { it.fotos.size == 5 }
        vm.alternar(1)
        vm.alternarVarias(listOf(1, 2, 3))
        assertEquals(setOf(1L, 2L, 3L), vm.seleccion)
        vm.favoritas(vm.seleccion!!)
        espera { e -> e.fotos.count { it.favorita } == 3 }
        vm.favoritas(listOf(1, 2, 3))
        espera { e -> e.fotos.none { it.favorita } }
        vm.alternarVarias(listOf(1, 2, 3))
        vm.alternar(4)
        vm.alternar(4)
        assertEquals("se cierra al quedar vacía", null, vm.seleccion)
    }

    @Test fun `el analisis termina`() {
        assertEquals(5, espera { it.sinAnalizar == 0 && it.fotos.isNotEmpty() }.fotos.size)
    }

    private fun espera(que: String, condicion: () -> Boolean) = runBlocking {
        repeat(400) {
            if (condicion()) return@runBlocking
            kotlinx.coroutines.delay(20)
        }
        throw AssertionError(que)
    }

    private fun conDialogo() {
        fuente.dialogo = PendingIntent.getActivity(c, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE).intentSender
    }

    private fun archivos() = privada.list()!!.size

    @Test fun `mover a privada y sacar conserva favorita, album y etiquetas`() {
        espera { it.fotos.size == 5 }
        vm.crearAlbum("Viaje", listOf(2))
        vm.favoritas(listOf(2))
        vm.etiquetar(listOf(2), " Familia ")
        espera { e -> e.porId[2]!!.let { it.favorita && it.etiquetas == setOf("familia") && it.albumes.size == 1 } }
        vm.aPrivada(listOf(2))
        espera("no llegó a privada") { vm.privadas.value.size == 1 }
        espera { it.fotos.size == 4 && it.albumes[0].let { a -> it.deAlbum(a.id).isEmpty() } }
        assertEquals("se olvida el texto leído en la foto", null, runBlocking { base.dao().textos().first() }.find { it.fotoId == 2L })
        vm.sacarPrivadas(vm.privadas.value)
        val f = espera { it.fotos.size == 5 && it.fotos.any { x -> x.id > 5 && x.albumes.isNotEmpty() && x.etiquetas.isNotEmpty() } }.fotos.first { it.id > 5 }
        assertEquals("IMG_2.jpg", f.foto.nombre)
        assertEquals(true, f.favorita)
        espera("quedó una copia privada") { vm.privadas.value.isEmpty() && archivos() == 0 }
    }

    @Test fun `si se rechaza el dialogo la foto sigue en la galeria y no queda copia`() {
        espera { it.fotos.size == 5 }
        conDialogo()
        vm.aPrivada(listOf(1, 2))
        espera("no pidió confirmación") { archivos() == 2 && vm.moviendo == null }
        vm.cargar() // una recarga con el diálogo abierto no debe tocar las copias
        Thread.sleep(200)
        assertEquals(2, archivos())
        vm.responder(false)
        espera("quedaron copias") { archivos() == 0 }
        assertEquals(5, vm.estado.value!!.fotos.size)
        assertEquals(0, vm.privadas.value.size)
    }

    @Test fun `si la app muere con el dialogo abierto no se pierde ninguna foto`() {
        espera { it.fotos.size == 5 }
        conDialogo()
        vm.aPrivada(listOf(3))
        espera("no pidió confirmación") { archivos() == 1 && vm.moviendo == null }
        fuente.alAceptar() // el sistema borró la original, pero la app nunca se enteró
        vm = nuevoVm()
        vm.cargar()
        espera("la copia debía conservarse") { vm.privadas.value.size == 1 }
        assertEquals(1, archivos())
    }

    @Test fun `una copia fallida no borra la original`() {
        espera { it.fotos.size == 5 }
        fuente.fallaAlCopiar = 1
        vm.aPrivada(listOf(1, 2))
        espera("no movió la otra") { vm.privadas.value.map { it.original } == listOf(2L) }
        assertEquals(listOf(1L, 3L, 4L, 5L), espera { it.fotos.size == 4 }.fotos.map { it.id })
        assertEquals(1, archivos())
    }

    @Test fun `lugar y texto se encuentran al buscar`() {
        espera { it.porId[1]!!.lugar == "León, Guanajuato" && it.fotos.all { f -> f.texto == "Laurel 24" } }
        assertEquals(listOf(1L), runBlocking { vm.buscar("leon laurel") }.map { it.id })
    }

    @Test fun `editar guarda una copia aparte`() {
        espera { it.fotos.size == 5 }
        val f = vm.estado.value!!.porId[1]!!
        vm.guardarEdicion(f, Edicion().girar().copy(recorte = Recorte(0f, 0f, .5f, 1f)))
        // La foto nueva y su marca de revisada llegan por separado; la copia no debe quedar propuesta para ordenar.
        espera { it.fotos.size == 6 && it.pendientes.size == 5 }
        assertEquals("320x240 girada y a la mitad de ancho", 120 to 320, fuente.ultimaCopia!!.let { it.width to it.height })
    }

    @Test fun `actualizar desde la version 1 conserva albumes y decisiones`() {
        val nombre = "vieja.db"
        val v1 = JSONObject(File("schemas/mx.cormendata.curation.data.BaseDatos/1.json").readText()).getJSONObject("database")
        c.openOrCreateDatabase(nombre, 0, null).use { d ->
            val tablas = v1.getJSONArray("entities")
            for (i in 0 until tablas.length()) {
                val t = tablas.getJSONObject(i)
                d.execSQL(t.getString("createSql").replace("\${TABLE_NAME}", t.getString("tableName")))
                t.optJSONArray("indices")?.let { x -> for (j in 0 until x.length()) d.execSQL(x.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", t.getString("tableName"))) }
            }
            val q = v1.getJSONArray("setupQueries")
            for (i in 0 until q.length()) d.execSQL(q.getString(i))
            d.execSQL("INSERT INTO album VALUES (7, 'Viaje', NULL)")
            d.execSQL("INSERT INTO album_foto VALUES (7, 3)")
            d.execSQL("INSERT INTO meta VALUES (3, 1, 1, 0)")
            d.version = 1
        }
        val nueva = Room.databaseBuilder(c, BaseDatos::class.java, nombre).build()
        runBlocking {
            assertEquals("Viaje", nueva.dao().albumes().first().single().nombre)
            assertEquals(3L, nueva.dao().relaciones().first().single().fotoId)
            assertEquals(true, nueva.dao().meta(3)!!.favorita)
            assertEquals(0, nueva.dao().privadas().first().size)
        }
        nueva.close()
    }

    @Test fun `ordenar aparta para la carpeta privada y se puede deshacer`() {
        espera { it.pendientes.size == 5 }
        vm.decidir(1, true, privada = true)
        espera { it.paraPrivada.size == 1 && it.pendientes.size == 4 }
        assertEquals("sigue en la galería hasta confirmar", 5, vm.estado.value!!.fotos.size)
        vm.deshacerDecision()
        espera { it.paraPrivada.isEmpty() && it.pendientes.size == 5 }
        vm.decidir(1, true, privada = true)
        vm.decidir(2, true, privada = true)
        espera { it.paraPrivada.size == 2 }
        vm.aPrivada(listOf(1, 2))
        espera("no llegaron") { vm.privadas.value.size == 2 }
        espera { it.fotos.size == 3 && it.paraPrivada.isEmpty() }
        assertFalse(vm.puedeDeshacer)
    }

    @Test fun `al rechazar el dialogo las apartadas siguen esperando`() {
        espera { it.pendientes.size == 5 }
        vm.decidir(1, true, privada = true)
        espera { it.paraPrivada.size == 1 }
        conDialogo()
        vm.aPrivada(listOf(1))
        espera("no pidió confirmación") { archivos() == 1 && vm.moviendo == null }
        vm.responder(false)
        espera("quedó una copia") { archivos() == 0 }
        assertEquals(1, espera { it.fotos.size == 5 }.paraPrivada.size)
    }

    @Test fun `tras enviar a otra boveda pregunta y no quita nada por su cuenta`() {
        espera { it.fotos.size == 5 }
        vm.alVolverDeEnviar()
        assertEquals(null, vm.porQuitar)
        vm.alEnviar(listOf(3, 99))
        vm.alVolverDeEnviar()
        assertEquals("omite las que ya no existen", listOf(3L), vm.porQuitar)
        assertEquals(5, vm.estado.value!!.fotos.size)
    }

    @Test fun `convertir un album en carpeta mueve sus fotos y se puede deshacer`() {
        espera { it.fotos.size == 5 }
        vm.crearAlbum("Viaje", listOf(1, 2, 3))
        val a = espera { it.albumes.size == 1 && it.deAlbum(it.albumes[0].id).size == 3 }.albumes[0]
        fuente.fallaAlMover = 3
        vm.convertirEnCarpeta(a, listOf(1, 2, 3))
        val e = espera { it.fotos.count { f -> f.foto.carpeta == "Viaje" } == 2 }
        assertEquals("siguen en el álbum", 3, e.deAlbum(a.id).size)
        assertEquals("no se duplican", 5, e.fotos.size)
        assertEquals("la que falló no se movió", "DCIM/Camera/", e.porId[3]!!.foto.ruta)
        assertEquals(null, vm.moviendo)
        runBlocking {
            withTimeout(8000) {
                vm.avisos.first() // el de crear el álbum
                val aviso = vm.avisos.first()
                assertEquals("2 en Pictures/Viaje; faltan 1", aviso.texto)
                aviso.deshacer!!()
            }
        }
        espera { it.fotos.all { f -> f.foto.ruta == "DCIM/Camera/" } }
        // Al repetir solo se piden las que faltan.
        fuente.fallaAlMover = null
        vm.convertirEnCarpeta(a, listOf(1, 2, 3))
        espera { it.deAlbum(a.id).all { f -> a.contiene(f.foto) } }
    }

    @Test fun `sin permiso del sistema no se mueve nada`() {
        espera { it.fotos.size == 5 }
        vm.crearAlbum("Viaje", listOf(1))
        val a = espera { it.albumes.size == 1 }.albumes[0]
        conDialogo()
        vm.convertirEnCarpeta(a, listOf(1))
        assertEquals("DCIM/Camera/", vm.estado.value!!.porId[1]!!.foto.ruta)
        vm.responder(false)
        assertEquals("DCIM/Camera/", vm.estado.value!!.porId[1]!!.foto.ruta)
        vm.convertirEnCarpeta(a, listOf(1))
        vm.responder(true)
        espera { it.porId[1]!!.foto.ruta == "Pictures/Viaje/" }
    }
}
