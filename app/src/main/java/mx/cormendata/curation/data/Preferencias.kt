package mx.cormendata.curation.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import mx.cormendata.curation.domain.OrdenAlbum

enum class Tema(val titulo: String) { CLARO("Curation"), OSCURO("Oscuro"), SISTEMA("Del teléfono") }

/** En qué fotos se busca texto. Leer gasta batería, por eso se puede limitar. */
enum class Lectura(val titulo: String) { TODAS("Todas las fotos"), CAPTURAS("Solo capturas"), NUNCA("Ninguna") }

data class Ajustes(
    val tema: Tema = Tema.CLARO,
    val columnas: Int = 3,
    val porMes: Boolean = false,
    val lectura: Lectura = Lectura.TODAS,
    val orden: OrdenAlbum = OrdenAlbum.MODIFICACION,
    val inverso: Boolean = false,
)

class Preferencias(contexto: Context) {
    private val p = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val estado = MutableStateFlow(
        Ajustes(
            tema = Tema.entries.firstOrNull { it.name == p.getString("tema", null) } ?: Tema.CLARO,
            columnas = p.getInt("columnas", 3).coerceIn(2, 5),
            porMes = p.getBoolean("porMes", false),
            lectura = Lectura.entries.firstOrNull { it.name == p.getString("lectura", null) } ?: Lectura.TODAS,
            orden = OrdenAlbum.entries.firstOrNull { it.name == p.getString("orden", null) } ?: OrdenAlbum.MODIFICACION,
            inverso = p.getBoolean("inverso", false),
        ),
    )
    val ajustes: StateFlow<Ajustes> = estado

    fun guardar(a: Ajustes) {
        estado.value = a
        p.edit {
            putString("tema", a.tema.name).putInt("columnas", a.columnas).putBoolean("porMes", a.porMes).putString("lectura", a.lectura.name)
            putString("orden", a.orden.name).putBoolean("inverso", a.inverso)
        }
    }
}
