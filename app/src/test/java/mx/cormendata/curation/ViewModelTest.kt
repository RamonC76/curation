package mx.cormendata.curation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mx.cormendata.curation.data.Album
import mx.cormendata.curation.data.AlbumFoto
import mx.cormendata.curation.data.BaseDatos
import mx.cormendata.curation.data.Preferencias
import mx.cormendata.curation.domain.AlbumInfo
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
        val e = espera { it.porMover.size == 1 && it.deAlbum(id).size == 1 && it.pendientes.size == 4 }
        assertEquals("se mueve hasta confirmar", "DCIM/Camera/", e.porId[3]!!.foto.ruta)
        vm.deshacerDecision()
        espera { it.deAlbum(id).isEmpty() && it.pendientes.size == 5 }
        vm.decidir(3, true, album = id)
        vm.decidir(4, true, album = id)
        espera { it.porMover.size == 2 }
        vm.moverPendientes()
        espera { it.porMover.isEmpty() && it.deAlbum(id).all { f -> f.foto.ruta == "Pictures/Viaje/" } }
        assertFalse(vm.puedeDeshacer)
    }

    @Test fun `album con varias fotos, deshacer solo quita las nuevas`() {
        espera { it.fotos.size == 5 }
        val a = crear("Uno", 1)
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
        assertEquals("eliminar el álbum no toca las fotos", 5, espera { it.albumes.isEmpty() && it.fotos.all { f -> f.album == null } }.fotos.size)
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
        espera { e -> e.porId[2]!!.let { it.favorita && it.etiquetas == setOf("familia") && it.album != null && !it.porMover } }
        vm.aPrivada(listOf(2))
        espera("no llegó a privada") { vm.privadas.value.size == 1 }
        espera { it.fotos.size == 4 && it.albumes[0].let { a -> it.deAlbum(a.id).isEmpty() } }
        assertEquals("se olvida el texto leído en la foto", null, runBlocking { base.dao().textos().first() }.find { it.fotoId == 2L })
        vm.sacarPrivadas(vm.privadas.value)
        val f = espera { it.fotos.size == 5 && it.fotos.any { x -> x.id > 5 && x.album != null && x.etiquetas.isNotEmpty() } }.fotos.first { it.id > 5 }
        assertEquals("IMG_2.jpg", f.foto.nombre)
        assertEquals(true, f.favorita)
        espera("quedó una copia privada") { vm.privadas.value.isEmpty() && archivos() == 0 }
    }

    @Test fun `una lectura vieja de la galeria no borra la copia privada`() {
        espera { it.fotos.size == 5 }
        val lectura = CompletableDeferred<Unit>()
        fuente.retener = lectura
        vm.cargar()
        vm.aPrivada(listOf(1))
        espera("no se copió") { archivos() == 1 && vm.moviendo == null && runBlocking { fuente.fotos() }.size == 4 }
        Thread.sleep(200)
        lectura.complete(Unit)
        espera("se perdió la foto") { vm.privadas.value.size == 1 }
        Thread.sleep(200)
        assertEquals(1, archivos())
        espera { it.fotos.size == 4 }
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
            d.execSQL("INSERT INTO album VALUES (7, 'Viaje', 3)")
            d.execSQL("INSERT INTO album_foto VALUES (7, 3)")
            d.execSQL("INSERT INTO meta VALUES (3, 1, 1, 0)")
            d.version = 1
        }
        val nueva = Room.databaseBuilder(c, BaseDatos::class.java, nombre).build()
        runBlocking {
            assertEquals("Viaje", nueva.dao().albumes().first().single().nombre)
            assertEquals("conserva la portada", listOf(3L), nueva.dao().albumes().first().single().info().portada)
            assertEquals(AlbumFoto(7, 3), nueva.dao().relaciones().first().single())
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

    private fun crear(nombre: String, vararg ids: Long): AlbumInfo {
        vm.crearAlbum(nombre, ids.toList())
        return espera { e -> e.albumes.any { it.nombre == nombre && e.deAlbum(it.id).let { f -> f.size == ids.size && f.all { x -> !x.porMover || x.id == fuente.fallaAlMover } } } }.albumes.first { it.nombre == nombre }
    }

    private fun ruta(id: Long) = vm.estado.value!!.porId[id]!!.foto.ruta

    @Test fun `asignar mueve el archivo, cambiar de album tambien y quitar lo devuelve`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1, 2)
        assertEquals("Pictures/Viaje/", ruta(1))
        val b = crear("Casa")
        vm.agregarA(b, listOf(1))
        espera { it.deAlbum(b.id).size == 1 && it.porId[1]!!.foto.ruta == "Pictures/Casa/" }
        assertEquals("solo está en uno", listOf(2L), vm.estado.value!!.deAlbum(a.id).map { it.id })
        vm.quitarDe(b, listOf(1))
        espera { it.porId[1]!!.let { f -> f.album == null && f.foto.ruta == "DCIM/Camera/" } }
        assertEquals("nada se duplica", 5, vm.estado.value!!.fotos.size)
    }

    @Test fun `sin permiso del sistema no se asigna ni se mueve nada`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje")
        conDialogo()
        vm.agregarA(a, listOf(1))
        vm.responder(false)
        espera { it.porId[1]!!.album == null }
        assertEquals("DCIM/Camera/", ruta(1))
        vm.agregarA(a, listOf(1))
        vm.responder(true)
        espera { it.porId[1]!!.let { f -> f.album == a.id && !f.porMover && f.foto.ruta == a.ruta } }
    }

    @Test fun `lo que no se pudo mover queda pendiente y se retoma`() {
        espera { it.fotos.size == 5 }
        fuente.fallaAlMover = 2
        val a = crear("Viaje", 1, 2)
        espera { e -> e.porMover.map { it.id } == listOf(2L) }
        fuente.fallaAlMover = null
        vm.moverPendientes()
        espera { it.porMover.isEmpty() && it.porId[2]!!.foto.ruta == a.ruta }
    }

    @Test fun `el album es lo que hay en su carpeta aunque lo cambie otra app`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1)
        runBlocking {
            withTimeout(8000) { base.dao().relaciones().first { it.single().movida } }
            fuente.mover(vm.estado.value!!.porId[1]!!.foto, "DCIM/Otra/")
            fuente.mover(vm.estado.value!!.porId[2]!!.foto, "Pictures/viaje/")
        }
        vm.cargar()
        val e = espera { e -> e.deAlbum(a.id).map { it.id } == listOf(2L) }
        assertEquals("no insiste en regresar lo que se movió fuera", 0, e.porMover.size)
    }

    @Test fun `renombrar el album renombra su carpeta`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1, 2)
        crear("Casa")
        vm.renombrarAlbum(a.id, "casa")
        fuente.fallaAlMover = 2
        vm.renombrarAlbum(a.id, "Playa")
        val e = espera { it.nombres[a.id] == "Playa" && it.porId[1]!!.foto.ruta == "Pictures/Playa/" && it.porMover.size == 1 }
        assertEquals("la que falló sigue en el álbum", 2, e.deAlbum(a.id).size)
        // Conserva a dónde debe volver.
        vm.quitarDe(a.copy(nombre = "Playa"), listOf(1))
        espera { it.porId[1]!!.foto.ruta == "DCIM/Camera/" }
    }

    @Test fun `las fotos de whatsapp preguntan antes de moverse`() {
        val wa = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"
        espera { it.fotos.size == 5 }
        runBlocking { fuente.mover(vm.estado.value!!.porId[1]!!.foto, wa) }
        vm.cargar()
        espera { it.porId[1]!!.foto.ruta == wa }
        val a = crear("Viaje")
        vm.agregarA(a, listOf(1, 2))
        assertEquals(2, vm.consulta!!.size)
        assertEquals("nada antes de responder", "DCIM/Camera/", ruta(2))
        vm.responderConsulta(false)
        espera { it.porId[2]!!.foto.ruta == a.ruta && it.porId[1]!!.etiquetas == setOf("viaje") }
        assertEquals(wa, ruta(1))
        vm.agregarA(a, listOf(1))
        vm.responderConsulta(true)
        espera { it.porId[1]!!.foto.ruta == a.ruta }
        vm.quitarDe(a, listOf(1))
        espera { it.porId[1]!!.foto.ruta == "Pictures/Curation/" }
    }

    @Test fun `los albumes de antes se vuelven carpetas sin perder nada`() {
        espera { it.fotos.size == 5 }
        val dao = base.dao()
        val (a, b, repetido) = runBlocking {
            val ids = listOf("Viaje", "Casa", "viaje").map { dao.crear(Album(nombre = it)) }
            dao.relacionar(listOf(AlbumFoto(ids[0], 1), AlbumFoto(ids[1], 1), AlbumFoto(ids[0], 2), AlbumFoto(ids[2], 3)))
            ids
        }
        vm.cargar()
        val e = espera { it.albumes.size == 2 && it.porMover.size == 3 }
        assertFalse(e.albumes.any { it.id == repetido })
        assertEquals("los dos álbumes con la misma carpeta se juntan", setOf(2L, 3L), e.deAlbum(a).map { it.id }.toSet())
        assertEquals(listOf(1L), e.deAlbum(b).map { it.id })
        assertEquals("el otro álbum queda como etiqueta", setOf("viaje"), espera { it.porId[1]!!.etiquetas.isNotEmpty() }.porId[1]!!.etiquetas)
        assertEquals("nada se mueve sin pedirlo", "DCIM/Camera/", ruta(1))
        vm.moverPendientes()
        espera { it.porMover.isEmpty() && it.porId[1]!!.foto.ruta == "Pictures/Casa/" && it.porId[3]!!.foto.ruta == "Pictures/Viaje/" }
    }

    @Test fun `sin los dialogos de android la papelera se deshace y borrar pregunta`() {
        espera { it.fotos.size == 5 }
        fuente.administra = true
        vm.cargar()
        assertEquals(true, vm.administra)
        vm.aPapelera(listOf(1))
        espera { it.papelera.size == 1 }
        runBlocking { withTimeout(8000) { vm.avisos.first().deshacer!!() } }
        espera { it.papelera.isEmpty() && it.fotos.size == 5 }
        vm.aPapelera(listOf(1))
        val basura = espera { it.papelera.size == 1 }.papelera
        vm.borrar(basura)
        assertEquals("primero pregunta", basura, vm.porBorrar)
        assertEquals(1, runBlocking { fuente.papelera() }.size)
        vm.confirmarBorrado()
        espera { it.papelera.isEmpty() && it.fotos.size == 4 }
        assertEquals(null, vm.porBorrar)
    }

    @Test fun `con los dialogos de android no se pregunta dos veces`() {
        espera { it.fotos.size == 5 }
        vm.aPapelera(listOf(1))
        val basura = espera { it.papelera.size == 1 }.papelera
        assertEquals(null, runBlocking { withTimeout(8000) { vm.avisos.first() } }.deshacer)
        vm.borrar(basura)
        assertEquals(null, vm.porBorrar)
        espera { it.papelera.isEmpty() }
    }

    @Test fun `un album completo pasa a privada y se rehace al sacarlo`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1, 2)
        var salio = false
        vm.aPrivada(listOf(1, 2), "Viaje", a) { salio = true }
        espera("no llegó") { vm.privadas.value.size == 2 && salio }
        espera { it.albumes.isEmpty() && it.fotos.size == 3 }
        val carpeta = vm.carpetasPrivadas.value.single()
        assertEquals("Viaje", carpeta.nombre)
        assertEquals(listOf(carpeta.id, carpeta.id), vm.privadas.value.map { it.dentro })
        vm.sacarPrivadas(vm.privadas.value)
        val e = espera { it.fotos.size == 5 && it.albumes.size == 1 && it.deAlbum(it.albumes[0].id).size == 2 }
        assertEquals("Viaje", e.albumes[0].nombre)
        assertEquals("Pictures/Viaje/", e.deAlbum(e.albumes[0].id)[0].foto.ruta)
    }

    @Test fun `si se rechaza mover el album no cambia nada ni queda una carpeta vacia`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1, 2)
        conDialogo()
        vm.aPrivada(listOf(1, 2), "Viaje", a)
        espera("no pidió confirmación") { archivos() == 2 && vm.moviendo == null }
        vm.responder(false)
        espera("quedó una copia") { archivos() == 0 && vm.carpetasPrivadas.value.isEmpty() }
        assertEquals(2, espera { it.fotos.size == 5 }.deAlbum(a.id).size)
    }

    @Test fun `si una foto del album no se pudo copiar el album se queda con ella`() {
        espera { it.fotos.size == 5 }
        val a = crear("Viaje", 1, 2)
        fuente.fallaAlCopiar = 2
        vm.aPrivada(listOf(1, 2), "Viaje", a)
        espera("no llegó") { vm.privadas.value.size == 1 }
        assertEquals(listOf(2L), espera { it.fotos.size == 4 }.deAlbum(a.id).map { it.id })
    }

    @Test fun `carpetas dentro de la privada`() {
        espera { it.fotos.size == 5 }
        vm.aPrivada(listOf(1, 2, 3))
        espera("no llegaron") { vm.privadas.value.size == 3 }
        val ids = vm.privadas.value.map { it.id }
        vm.crearCarpetaPrivada("Papeles", ids.take(2))
        vm.crearCarpetaPrivada("papeles ")
        vm.crearCarpetaPrivada("Ámbar")
        espera("faltan carpetas") { vm.carpetasPrivadas.value.map { it.nombre } == listOf("Ámbar", "Papeles") }
        val (ambar, papeles) = vm.carpetasPrivadas.value
        espera("no entraron") { vm.privadas.value.count { it.dentro == papeles.id } == 2 }
        vm.renombrarCarpetaPrivada(ambar.id, "PAPELES")
        vm.ponerEnCarpeta(ids.take(1), ambar.id)
        espera("no cambió") { vm.privadas.value.count { it.dentro == ambar.id } == 1 }
        assertEquals("no se repiten nombres", 2, vm.carpetasPrivadas.value.map { it.nombre.lowercase() }.distinct().size)
        vm.eliminarCarpetaPrivada(papeles.id)
        espera("no se eliminó") { vm.carpetasPrivadas.value.size == 1 && vm.privadas.value.count { it.dentro == null } == 2 }
        assertEquals("eliminar la carpeta no borra fotos", 3, archivos())
    }
}
