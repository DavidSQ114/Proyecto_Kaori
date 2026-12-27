package kaori.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kaori.ui.comun.LocalAlfaPanel

/** Kaori's own dark base (the panels, the side bar, the labels): Apariencia › Color de los paneles changes it. */
const val BASE_KAORI = 0xFF17151CL

/**
 * The current Kaori's look (SkyBlue Sakura, dark): soft accent on near-black; the accent is the user's, and so is
 * the base the panels are made of — everything else (background, labels) is drawn from it. A light base gets dark
 * text, so it stays readable.
 */
fun colores(acento: Long, base: Long = BASE_KAORI): androidx.compose.material3.ColorScheme {
    val superficie = Color(base)
    val clara = superficie.luminance() > 0.45f
    val texto = if (clara) Color(0xFF16141B) else Color(0xFFEDE9F5)
    // Secondary text sits on translucent panels over the user's background picture: kept close to the main text
    // so it still reads over a bright image (it was 0xFFB9B3C6 / 0xFF4A4552)
    val textoTenue = if (clara) Color(0xFF3B3642) else Color(0xFFD2CCDD)
    return darkColorScheme(
        // On a light base the accent goes a little darker (and its text white), so it still reads as text
        primary = if (clara) lerp(Color(acento), Color.Black, 0.35f) else Color(acento),
        onPrimary = if (clara) Color.White else Color(0xFF1B1430),
        secondary = Color(0xFF8FD0FF),
        background = lerp(superficie, Color.Black, if (clara) 0.06f else 0.22f),
        surface = superficie,
        surfaceVariant = lerp(superficie, if (clara) Color.Black else Color.White, 0.07f),
        onBackground = texto,
        onSurface = texto,
        onSurfaceVariant = textoTenue,
    )
}

@Composable
fun TemaKaori(acento: Long = 0xFFB79CFF, base: Long = BASE_KAORI, opacidadPaneles: Float = 0.62f, contenido: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colores(acento, base)) {
        // Text outside a Surface would be black on Kaori's dark background
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalAlfaPanel provides opacidadPaneles,
            content = contenido,
        )
    }
