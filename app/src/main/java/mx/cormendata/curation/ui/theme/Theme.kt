package mx.cormendata.curation.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import mx.cormendata.curation.data.Tema

// Botón principal: turquesa con texto azul marino (blanco sobre turquesa no llega a 4.5:1).
private val Claro = lightColorScheme(
    primary = CormenTeal,
    onPrimary = CormenNavyDeep,
    primaryContainer = Color(0xFFD5F7F2),
    onPrimaryContainer = CormenNavyDeep,
    secondary = CormenTealOnLight,
    onSecondary = CormenNavyDeep,
    secondaryContainer = Color(0xFFD5F7F2),
    onSecondaryContainer = CormenNavyDeep,
    tertiary = CormenCoral,
    onTertiary = CormenNavyDeep,
    background = CormenSurface,
    onBackground = CormenNavyDeep,
    surface = Color.White,
    onSurface = CormenNavyDeep,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = CormenSurface,
    surfaceVariant = CormenBorder,
    onSurfaceVariant = CormenTextSecondary,
    outline = CormenBorderStrong,
    outlineVariant = CormenBorder,
    inverseSurface = CormenNavy,
    inverseOnSurface = Color.White,
    inversePrimary = CormenTealBright,
)

private val Oscuro = darkColorScheme(
    primary = CormenTeal,
    onPrimary = CormenNavyDeep,
    primaryContainer = Color(0xFF12464F),
    onPrimaryContainer = Color.White,
    secondary = CormenTeal,
    onSecondary = CormenNavyDeep,
    secondaryContainer = Color(0xFF12464F),
    onSecondaryContainer = Color.White,
    tertiary = CormenCoral,
    onTertiary = CormenNavyDeep,
    background = CormenNavyDeep,
    onBackground = Color.White,
    surface = CormenChip,
    onSurface = Color.White,
    surfaceContainer = CormenChip,
    surfaceContainerLow = CormenChip,
    surfaceContainerHigh = CormenChip,
    surfaceContainerHighest = CormenNavy,
    surfaceVariant = CormenNavy,
    onSurfaceVariant = Color(0xFFB9C0DC),
    outline = Color(0xFF34427F),
    outlineVariant = CormenNavy,
    inverseSurface = Color.White,
    inverseOnSurface = CormenNavyDeep,
    inversePrimary = CormenNavy,
)

private val Formas = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp))

/** Fondo oscuro estándar de la marca. */
val DegradadoMarca = Brush.linearGradient(listOf(CormenNavy, CormenNavyDeep))

@Composable
fun CurationTheme(tema: Tema = Tema.CLARO, contenido: @Composable () -> Unit) {
    val oscuro = tema == Tema.OSCURO || (tema == Tema.SISTEMA && isSystemInDarkTheme())
    val esquema = when {
        tema == Tema.SISTEMA && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            LocalContext.current.let { if (oscuro) dynamicDarkColorScheme(it) else dynamicLightColorScheme(it) }
        oscuro -> Oscuro
        else -> Claro
    }
    MaterialTheme(colorScheme = esquema, typography = AppTypography, shapes = Formas, content = contenido)
}
