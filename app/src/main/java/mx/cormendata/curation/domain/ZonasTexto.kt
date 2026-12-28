package mx.cormendata.curation.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Renglón encontrado en la imagen: rectángulo que puede estar inclinado. */
data class Zona(val cx: Float, val cy: Float, val ancho: Float, val alto: Float, val angulo: Float)

/** Convierte la salida de los modelos de lectura en renglones y texto. */
object ZonasTexto {
    /** [mapa] da, para cada píxel, la probabilidad de que sea texto. */
    fun buscar(mapa: FloatArray, w: Int, h: Int, umbral: Float = .3f, minimo: Float = .5f, margen: Float = 1.6f): List<Zona> {
        // Se engorda un píxel para que las letras de un renglón queden unidas.
        val marca = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) if (mapa[y * w + x] > umbral) {
            marca[y * w + x] = true
            if (x + 1 < w) marca[y * w + x + 1] = true
            if (y + 1 < h) marca[(y + 1) * w + x] = true
        }
        val pila = IntArray(w * h)
        val salida = ArrayList<Zona>()
        for (inicio in marca.indices) {
            if (!marca[inicio]) continue
            var n = 0
            pila[n++] = inicio
            marca[inicio] = false
            var suma = 0f
            var cuenta = 0
            val extremos = HashMap<Int, IntArray>()
            while (n > 0) {
                val p = pila[--n]
                val x = p % w
                val y = p / w
                suma += mapa[p]
                cuenta++
                extremos.getOrPut(y) { intArrayOf(x, x) }.let { e ->
                    e[0] = min(e[0], x)
                    e[1] = max(e[1], x)
                }
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h && marca[ny * w + nx]) {
                        marca[ny * w + nx] = false
                        pila[n++] = ny * w + nx
                    }
                }
            }
            if (cuenta < 12 || suma / cuenta < minimo) continue
            val r = rectangulo(extremos)
            if (min(r.ancho, r.alto) < 3) continue
            // El modelo marca solo el centro del renglón: se devuelve el margen que le quitó.
            val d = r.ancho * r.alto * margen / (2 * (r.ancho + r.alto))
            salida += r.copy(ancho = r.ancho + 2 * d, alto = r.alto + 2 * d)
        }
        return salida
    }

    /** Rectángulo más pequeño que encierra la mancha, a partir de los extremos de cada fila. */
    private fun rectangulo(extremos: Map<Int, IntArray>): Zona {
        val puntos = extremos.entries.sortedBy { it.key }.flatMap { (y, e) -> listOf(e[0] to y, e[1] + 1 to y, e[0] to y + 1, e[1] + 1 to y + 1) }
            .distinct().sortedWith(compareBy({ it.first }, { it.second }))
        fun cruz(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>) =
            (a.first - o.first).toLong() * (b.second - o.second) - (a.second - o.second).toLong() * (b.first - o.first)
        fun mitad(ps: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
            val s = ArrayList<Pair<Int, Int>>()
            for (p in ps) {
                while (s.size >= 2 && cruz(s[s.size - 2], s.last(), p) <= 0) s.removeAt(s.size - 1)
                s += p
            }
            return s.dropLast(1)
        }
        val casco = mitad(puntos) + mitad(puntos.reversed())
        var mejor = Zona(0f, 0f, 0f, 0f, 0f)
        var area = Float.MAX_VALUE
        for (i in casco.indices) {
            val a = casco[i]
            val b = casco[(i + 1) % casco.size]
            val t = atan2((b.second - a.second).toFloat(), (b.first - a.first).toFloat())
            val c = cos(t)
            val s = sin(t)
            var x0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE
            var y0 = Float.MAX_VALUE
            var y1 = -Float.MAX_VALUE
            for ((px, py) in casco) {
                val u = px * c + py * s
                val v = -px * s + py * c
                x0 = min(x0, u)
                x1 = max(x1, u)
                y0 = min(y0, v)
                y1 = max(y1, v)
            }
            if ((x1 - x0) * (y1 - y0) < area) {
                area = (x1 - x0) * (y1 - y0)
                val u = (x0 + x1) / 2
                val v = (y0 + y1) / 2
                mejor = Zona(u * c - v * s, u * s + v * c, x1 - x0, y1 - y0, t)
            }
        }
        return enderezar(mejor)
    }

    /** Deja el ancho a lo largo del renglón: horizontal, o vertical solo si es claramente más alto. */
    private fun enderezar(z: Zona): Zona {
        val cuarto = (PI / 2).toFloat()
        var r = z
        while (r.angulo > cuarto / 2 + 1e-4) r = Zona(r.cx, r.cy, r.alto, r.ancho, r.angulo - cuarto)
        while (r.angulo <= -cuarto / 2) r = Zona(r.cx, r.cy, r.alto, r.ancho, r.angulo + cuarto)
        return if (r.alto > r.ancho * 1.5f) Zona(r.cx, r.cy, r.alto, r.ancho, r.angulo - cuarto) else r
    }

    /** De arriba abajo y, en el mismo renglón, de izquierda a derecha. */
    fun <T> enRenglones(piezas: List<T>, zona: (T) -> Zona): List<List<T>> {
        val filas = ArrayList<MutableList<T>>()
        for (p in piezas.sortedBy { zona(it).cy }) {
            val z = zona(p)
            val fila = filas.lastOrNull()?.takeIf { f -> zona(f.last()).let { abs(it.cy - z.cy) < min(it.alto, z.alto) * .5f } }
            if (fila != null) fila += p else filas += mutableListOf(p)
        }
        return filas.map { f -> f.sortedBy { zona(it).cx } }
    }

    /** Lee la salida del modelo: en cada paso, el carácter más probable; se omiten vacíos y repetidos. */
    fun letras(salida: FloatArray, pasos: Int, clases: Int, alfabeto: List<String>): Pair<String, Float> {
        val s = StringBuilder()
        var suma = 0f
        var n = 0
        var previa = 0
        for (t in 0 until pasos) {
            var k = 0
            for (c in 1 until clases) if (salida[t * clases + c] > salida[t * clases + k]) k = c
            if (k != 0 && k != previa) {
                s.append(alfabeto.getOrElse(k - 1) { " " })
                suma += salida[t * clases + k]
                n++
            }
            previa = k
        }
        return s.toString().trim() to if (n == 0) 0f else suma / n
    }
}
