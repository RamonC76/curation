package mx.cormendata.curation.domain

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object Textos {
    val ES: Locale = Locale.forLanguageTag("es-MX")

    fun peso(bytes: Long): String {
        val mb = bytes / 1_000_000.0
        return when {
            mb >= 1000 -> String.format(ES, "%.2f GB", mb / 1000)
            mb >= 10 -> String.format(ES, "%.0f MB", mb)
            else -> String.format(ES, "%.1f MB", mb)
        }
    }

    fun cuenta(n: Int, uno: String, varios: String = uno + "s") = "$n ${if (n == 1) uno else varios}"

    fun fecha(ms: Long, zona: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()

    fun mes(ms: Long, zona: ZoneId = ZoneId.systemDefault()): YearMonth = YearMonth.from(fecha(ms, zona))

    fun tituloDia(d: LocalDate, hoy: LocalDate): String = when (ChronoUnit.DAYS.between(d, hoy)) {
        0L -> "Hoy"
        1L -> "Ayer"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == hoy.year) "EEEE, d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", ES)).mayuscula()
    }

    fun tituloMes(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM yyyy", ES)).mayuscula()

    fun hora(ms: Long, zona: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(ms).atZone(zona).format(DateTimeFormatter.ofPattern("HH:mm", ES))

    /** 1:05 o 1:02:09, a partir de milisegundos. */
    fun duracion(ms: Int): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(ES, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(ES, s / 60, s % 60)
    }

    fun plano(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(ES)

    /** Todas las palabras deben aparecer en lo que se sabe de la foto: fecha, carpeta, álbumes, etiquetas, lugar o texto. */
    fun buscar(fotos: List<FotoInfo>, albumes: Map<Long, String>, consulta: String, zona: ZoneId = ZoneId.systemDefault()): List<FotoInfo> {
        val palabras = plano(consulta).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (palabras.isEmpty()) return emptyList()
        val f = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", ES)
        return fotos.filter { x ->
            val texto = plano(
                buildString {
                    append(x.foto.nombre).append(' ').append(x.foto.carpeta).append(' ').append(fecha(x.foto.fecha, zona).format(f))
                    x.albumes.forEach { append(' ').append(albumes[it].orEmpty()) }
                    if (x.favorita) append(" favorita")
                    if (x.foto.esVideo) append(" video")
                    if (x.foto.esCaptura) append(" captura")
                    if (x.esDocumento) append(" documento")
                    x.etiquetas.forEach { append(' ').append(it) }
                    x.lugar?.let { append(' ').append(it) }
                    x.texto?.let { append(' ').append(it) }
                },
            )
            palabras.all { it in texto }
        }
    }

    private fun String.mayuscula() = replaceFirstChar { it.titlecase(ES) }
}
