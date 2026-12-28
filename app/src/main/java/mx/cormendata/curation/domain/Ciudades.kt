package mx.cormendata.curation.domain

import java.io.DataInputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow

/** Catálogo de ciudades dentro de la app: convierte coordenadas en nombres sin consultar internet. */
class Ciudades(datos: InputStream) {
    private val lat: IntArray
    private val lon: IntArray
    private val peso: FloatArray
    private val pais: Array<String>
    private val nombre: Array<String>
    private val estado: Array<String>

    init {
        DataInputStream(datos.buffered(1 shl 16)).use { d ->
            val n = d.readInt()
            lat = IntArray(n)
            lon = IntArray(n)
            peso = FloatArray(n)
            pais = Array(n) { "" }
            nombre = Array(n) { "" }
            estado = Array(n) { "" }
            fun texto(largo: Int) = String(ByteArray(largo).also(d::readFully)).intern()
            for (i in 0 until n) {
                lat[i] = d.readInt()
                lon[i] = d.readInt()
                peso[i] = d.readInt().toFloat().pow(.35f)
                pais[i] = texto(2)
                nombre[i] = texto(d.readUnsignedShort())
                estado[i] = texto(d.readUnsignedByte())
            }
        }
    }

    /**
     * «León, Guanajuato» o «Lisboa, Portugal». Lejos de toda ciudad devuelve solo el estado o el país.
     * Las ciudades grandes pesan más, para que sus colonias no cuenten como pueblos aparte.
     */
    fun cerca(la: Double, lo: Double): String? {
        val cosLat = cos(Math.toRadians(la)).coerceAtLeast(.05)
        var mejor = -1
        var puntos = Double.MAX_VALUE
        var kmMejor = 0.0
        var cercana = -1
        var kmCercana = 300.0
        for (i in lat.indices) {
            val dLat = abs(lat[i] / 1e4 - la)
            if (dLat > 2.7) continue
            val dLon = abs(lon[i] / 1e4 - lo).let { if (it > 180) 360 - it else it }
            val km = hypot(dLat, dLon * cosLat) * 111.2
            if (km < kmCercana) {
                kmCercana = km
                cercana = i
            }
            val p = (km + 1.5) / peso[i]
            if (km <= 60 && p < puntos) {
                puntos = p
                mejor = i
                kmMejor = km
            }
        }
        if (mejor >= 0 && kmMejor <= 60) return "${nombre[mejor]}, ${region(mejor)}"
        return if (cercana >= 0) region(cercana) else null
    }

    private fun region(i: Int) = estado[i].ifEmpty { Locale.Builder().setRegion(pais[i]).build().getDisplayCountry(Textos.ES) }
}
