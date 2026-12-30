package mx.cormendata.curation

import android.net.Uri
import mx.cormendata.curation.domain.Analisis
import mx.cormendata.curation.domain.Foto
import mx.cormendata.curation.domain.FotoInfo
import mx.cormendata.curation.domain.Gris
import mx.cormendata.curation.domain.Grupo
import mx.cormendata.curation.domain.Limpieza
import mx.cormendata.curation.domain.Textos
import mx.cormendata.curation.domain.AlbumInfo
import mx.cormendata.curation.domain.OrdenAlbum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.sin
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DominioTest {
    private val zona = ZoneId.of("America/Mexico_City")
    private fun ms(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zona).toInstant().toEpochMilli()
    private val ahora = ms(2026, 12, 28)

    private fun foto(id: Long, fecha: Long = ahora, hash: Long? = null, nitidez: Int? = 500, bytes: Long = 3_000_000, carpeta: String = "Camera", fav: Boolean = false) =
        FotoInfo(Foto(id, Uri.EMPTY, "IMG_$id.jpg", fecha, bytes, 4000, 3000, carpeta), favorita = fav, hash = hash, nitidez = nitidez)

    /** Escena con formas grandes y textura fina, desplazable para simular dos tomas seguidas. */
    private fun escena(dx: Int = 0, brillo: Float = 0f): Gris {
        val w = 320
        val h = 240
        return Gris(w, h, FloatArray(w * h) { i ->
            val x = i % w + dx
            val y = i / w
            (120 + 70 * sin(x / 37f) * sin(y / 29f + x / 90f) + (if ((x / 3 + y / 3) % 2 == 0) 25 else 0) + brillo).coerceIn(0f, 255f)
        })
    }

    private fun desenfocar(g: Gris, r: Int): Gris = Gris(g.ancho, g.alto, FloatArray(g.px.size) { i ->
        val x = i % g.ancho
        val y = i / g.ancho
        var s = 0f
        var n = 0
        for (j in maxOf(0, y - r)..minOf(g.alto - 1, y + r)) for (k in maxOf(0, x - r)..minOf(g.ancho - 1, x + r)) { s += g.px[j * g.ancho + k]; n++ }
        s / n
    })

    @Test fun `dos tomas casi iguales tienen huellas cercanas y dos fotos distintas no`() {
        val a = Analisis.huella(escena())
        assertTrue(Analisis.distancia(a, Analisis.huella(escena(dx = 4, brillo = 8f))) <= 11)
        val azar = Random(7)
        val otra = Gris(320, 240, escena().px.reversedArray().mapIndexed { i, v -> if ((i / 6400) % 2 == 0) 255 - v else v * azar.nextFloat() }.toFloatArray())
        assertTrue(Analisis.distancia(a, Analisis.huella(otra)) > 11)
    }

    @Test fun `la nitidez distingue una foto desenfocada`() {
        assertTrue(Analisis.nitidez(escena()) > Analisis.UMBRAL_BORROSA * 5)
        assertTrue(Analisis.nitidez(desenfocar(escena(), 5)) < Analisis.UMBRAL_BORROSA)
    }

    @Test fun `una imagen diminuta no se marca como borrosa`() {
        assertEquals(Int.MAX_VALUE, Analisis.nitidez(Gris(5, 5, FloatArray(25))))
    }

    @Test fun `agrupa tomas cercanas en el tiempo y deja primero la mejor`() {
        val g = Limpieza.repetidas(listOf(foto(1, hash = 0b1111, nitidez = 90), foto(2, ahora - 60_000, 0b1110, 900), foto(3, ahora - 9 * 3_600_000, 0b1100)))
        assertEquals(listOf(listOf(2L, 1L)), g.map { x -> x.map { it.id } })
    }

    @Test fun `las copias identicas se agrupan sin importar la fecha`() {
        val g = Limpieza.repetidas(listOf(foto(1, hash = 77), foto(2, ahora - 90L * 86_400_000, 77)))
        assertEquals(1, g.size)
    }

    @Test fun `las imagenes lisas no se agrupan entre si`() {
        assertTrue(Limpieza.repetidas(listOf(foto(1, hash = 0), foto(2, hash = 0))).isEmpty())
    }

    @Test fun `nunca propone borrar una favorita`() {
        val f = listOf(foto(1, hash = 77, nitidez = 5, fav = true), foto(2, hash = 77, nitidez = 900), foto(3, ahora - 60L * 86_400_000, carpeta = "Screenshots", fav = true))
        assertEquals(listOf(2L), Limpieza.candidatas(Grupo.REPETIDAS, f, ahora).map { it.id })
        assertTrue(Limpieza.candidatas(Grupo.BORROSAS, f, ahora).isEmpty())
        assertTrue(Limpieza.candidatas(Grupo.CAPTURAS, f, ahora).isEmpty())
    }

    @Test fun `solo las capturas de mas de 30 dias son viejas`() {
        val f = listOf(foto(1, ahora - 5L * 86_400_000, carpeta = "Screenshots"), foto(2, ahora - 31L * 86_400_000, carpeta = "Screenshots"))
        assertEquals(listOf(2L), Limpieza.candidatas(Grupo.CAPTURAS, f, ahora).map { it.id })
    }

    @Test fun `una galeria de 30 mil fotos se agrupa rapido`() {
        val azar = Random(1)
        val f = List(30_000) { foto(it.toLong(), ahora - it * 300_000L, azar.nextLong()) }
        val t = System.nanoTime()
        Limpieza.repetidas(f)
        assertTrue("tardó demasiado", (System.nanoTime() - t) / 1e9 < 3)
    }

    @Test fun `textos en espanol`() {
        assertEquals("1 foto", Textos.cuenta(1, "foto"))
        assertEquals("2 álbumes", Textos.cuenta(2, "álbum", "álbumes"))
        assertEquals("3.2 MB", Textos.peso(3_200_000))
        assertEquals("1:05", Textos.duracion(65_900))
        assertEquals("1:02:09", Textos.duracion(3_729_000))
        assertEquals("1.50 GB", Textos.peso(1_500_000_000))
        val hoy = LocalDate.of(2026, 12, 28)
        assertEquals("Hoy", Textos.tituloDia(hoy, hoy))
        assertEquals("Ayer", Textos.tituloDia(hoy.minusDays(1), hoy))
        assertEquals("Sábado, 5 de diciembre", Textos.tituloDia(LocalDate.of(2026, 12, 5), hoy))
    }

    @Test fun `busca sin acentos por mes, carpeta y album`() {
        val f = listOf(foto(1, ms(2026, 8, 3), carpeta = "Screenshots"), foto(2, ms(2026, 8, 9)).copy(album = 4), foto(3))
        fun b(q: String) = Textos.buscar(f, mapOf(4L to "Cumpleaños de Tere"), q, zona).map { it.id }
        assertEquals(listOf(1L, 2L), b("agosto"))
        assertEquals(listOf(1L), b("captura AGOSTO"))
        assertEquals(listOf(2L), b("cumpleanos"))
        assertTrue(b("   ").isEmpty())
    }

    @Test fun `la carpeta de un album tiene un nombre valido`() {
        fun n(s: String) = AlbumInfo(7, s).ruta
        assertEquals("Pictures/Cumpleaños de Tere/", n("Cumpleaños de Tere"))
        assertEquals("Pictures/Playa 24 12 ¿cuál/", n("Playa 24/12: ¿cuál?"))
        assertEquals("no queda oculta ni sale de Pictures", "Pictures/DCIM/", n("../.. DCIM."))
        assertEquals("Pictures/Álbum 7/", n("..."))
        assertEquals("Pictures/${"a".repeat(60)}/", n("a".repeat(300)))
        assertTrue(AlbumInfo(7, "Playa").contiene(foto(1).foto.copy(ruta = "Pictures/playa/")))
        assertTrue(foto(1).foto.copy(ruta = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/").esDeOtraApp)
        assertFalse(foto(1).foto.copy(ruta = "DCIM/Camera/").esDeOtraApp)
    }

    @Test fun `orden de los albumes en ambos sentidos`() {
        fun f(cambio: Long, fecha: Long, bytes: Long) = foto(1).let { it.copy(foto = it.foto.copy(cambio = cambio, fecha = fecha, bytes = bytes)) }
        val a = mapOf("Zoo" to listOf(f(9, 1, 5)), "Álamo" to listOf(f(2, 8, 1), f(3, 2, 1)), "boda" to listOf(f(4, 5, 50)), "Vacío" to emptyList())
        fun o(x: OrdenAlbum, inverso: Boolean = false) = x.ordenar(a.keys.toList(), inverso, { it }) { a.getValue(it) }.joinToString()
        assertEquals("Vacío, Zoo, boda, Álamo", o(OrdenAlbum.MODIFICACION))
        assertEquals("sin importar acentos ni mayúsculas", "Álamo, boda, Vacío, Zoo", o(OrdenAlbum.NOMBRE))
        assertEquals("Zoo, Vacío, boda, Álamo", o(OrdenAlbum.NOMBRE, true))
        assertEquals("Álamo, boda, Zoo, Vacío", o(OrdenAlbum.RECIENTE))
        assertEquals("Álamo, boda, Zoo, Vacío", o(OrdenAlbum.CANTIDAD))
        assertEquals("Vacío, boda, Zoo, Álamo", o(OrdenAlbum.CANTIDAD, true))
        assertEquals("boda, Zoo, Álamo, Vacío", o(OrdenAlbum.PESO))
    }

    @Test fun `la portada usa lo elegido que siga en el album`() {
        val f = (1L..5L).map { foto(it) }
        fun p(vararg ids: Long) = AlbumInfo(7, "Playa", ids.toList()).fotosDePortada(f).map { it.id }
        assertEquals("automática", listOf(1L, 2L, 3L), p())
        assertEquals("en el orden elegido", listOf(4L, 2L), p(4, 2))
        assertEquals("sin las que salieron", listOf(5L), p(99, 5))
        assertEquals("si salieron todas, automática", listOf(1L, 2L, 3L), p(99))
        assertTrue(AlbumInfo(7, "Playa", listOf(1)).fotosDePortada(emptyList()).isEmpty())
    }
}
