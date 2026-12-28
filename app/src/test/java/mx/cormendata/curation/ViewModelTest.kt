package mx.cormendata.curation

import android.content.Context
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
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.ui.CurationViewModel
import mx.cormendata.curation.ui.Estado
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ViewModelTest {
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var base: BaseDatos
    private lateinit var vm: CurationViewModel

    @Before fun preparar() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        base = Room.inMemoryDatabaseBuilder(c, BaseDatos::class.java).build()
        val fotos = (1L..5L).map { Foto(it, Uri.parse("content://f/$it"), "IMG_$it.jpg", 1_790_000_000_000 - it * 86_400_000, it * 1_000_000, 100, 100, "Camera") }
        vm = CurationViewModel(FuenteFalsa(fotos) { Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888) }, base.dao(), Preferencias(c))
        vm.cargar()
    }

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
}
