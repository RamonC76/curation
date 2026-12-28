package mx.cormendata.curation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import mx.cormendata.curation.domain.Edicion
import mx.cormendata.curation.domain.Filtro
import mx.cormendata.curation.domain.Recorte
import mx.cormendata.curation.ui.editada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lector de texto, ciudades y edición, con los modelos y datos que lleva la app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class LecturaTest {
    private fun cartel(giro: Float, vararg renglones: String): Bitmap {
        val b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).run {
            drawColor(Color.rgb(240, 238, 230))
            rotate(giro, 600f, 450f)
            renglones.forEachIndexed { i, t -> drawText(t, 140f, 220f + i * 130, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 58f; color = Color.rgb(30, 30, 40) }) }
        }
        return b
    }

    @Test fun `lee espanol con acentos, en orden`() {
        val t = lectorReal().leer(cartel(0f, "Reunión mañana a las 8:30", "Traer piñata y café", "Total: $1,250.00"))
        assertEquals("Reunión mañana a las 8:30\nTraer piñata y café\nTotal: $1,250.00", t)
    }

    @Test fun `lee un papel inclinado`() {
        val t = lectorReal().leer(cartel(-12f, "Garantía de 24 meses", "Folio 00812"))
        assertEquals("Garantía de 24 meses\nFolio 00812", t)
    }

    @Test fun `una foto sin texto queda vacia`() {
        assertEquals("", lectorReal().leer(Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(90, 140, 200)) }))
    }

    @Test fun `nombra ciudades, regiones y mar abierto`() {
        assertEquals("León, Guanajuato", ciudades.cerca(21.125, -101.686))
        assertEquals("León, Guanajuato", ciudades.cerca(21.165, -101.70))
        assertEquals("La Crucecita, Oaxaca", ciudades.cerca(15.775, -96.135))
        assertEquals("Ciudad de México", ciudades.cerca(19.4326, -99.1332)!!.substringBefore(','))
        assertEquals("París, Francia", ciudades.cerca(48.8584, 2.2945))
        assertEquals("Argentina", ciudades.cerca(-49.33, -72.89))
        assertNull(ciudades.cerca(-40.0, -110.0))
    }

    @Test fun `recorte respeta limites y proporcion`() {
        assertEquals(Recorte(.125f, 0f, .875f, 1f), Recorte.centrado(1f, 4000, 3000))
        assertEquals(Recorte(.5f, .5f, 1f, 1f), Recorte(.2f, .2f, .7f, .7f).mover(5f, 5f).let { Recorte(it.izq, it.arr, it.der, it.aba) })
        val r = Recorte(.1f, .1f, .6f, .6f).esquina(derecha = true, abajo = true, dx = 3f, dy = 0f, proporcion = 2f)
        assertEquals(2f, r.ancho / r.alto, .001f)
        assertTrue(r.der <= 1.0001f && r.aba <= 1.0001f)
        val min = Recorte().esquina(derecha = false, abajo = false, dx = 5f, dy = 5f)
        assertEquals(Recorte.MIN, min.ancho, .001f)
    }

    /** Cuatro cuadros de color: arriba rojo y verde, abajo azul y blanco. */
    private fun cuadros() = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 20) for (x in 0 until 40) setPixel(x, y, if (y < 10) (if (x < 20) Color.RED else Color.GREEN) else if (x < 20) Color.BLUE else Color.WHITE)
    }

    @Test fun `girar, reflejar y recortar`() {
        val g = cuadros().editada(Edicion().girar())
        assertEquals(20 to 40, g.width to g.height)
        assertEquals(Color.BLUE, g.getPixel(4, 4))
        assertEquals(Color.RED, g.getPixel(15, 4))
        val r = cuadros().editada(Edicion().girar().reflejar())
        assertEquals("refleja lo que se ve, ya girado", Color.RED, r.getPixel(4, 4))
        assertEquals(Color.BLUE, r.getPixel(15, 4))
        // El recorte acompaña a la misma parte de la foto al girar y reflejar.
        val rojo = Edicion(recorte = Recorte(0f, 0f, .5f, .5f))
        for (e in listOf(rojo, rojo.girar(), rojo.girar().girar().reflejar(), rojo.reflejar().girar())) {
            val b = cuadros().editada(e)
            assertEquals(Color.RED, b.getPixel(b.width / 2, b.height / 2))
        }
        var vuelta = rojo
        repeat(4) { vuelta = vuelta.girar() }
        assertEquals(rojo, vuelta)
    }

    @Test fun `color neutro sin cambios y gris en blanco y negro`() {
        val b = cuadros()
        assertEquals(b.getPixel(3, 3), b.editada(Edicion(giro = 0, brillo = 0)).getPixel(3, 3))
        val p = b.editada(Edicion(filtro = Filtro.BYN)).getPixel(3, 3)
        assertEquals(Color.red(p), Color.green(p))
        assertEquals(Color.green(p), Color.blue(p))
    }
}
