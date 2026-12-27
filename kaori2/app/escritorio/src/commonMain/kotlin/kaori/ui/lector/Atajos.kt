package kaori.ui.lector

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The reader's keys and mouse gestures, as the reader handles them (Lector's onPreviewKeyEvent and pointer events). */
private val ATAJOS = listOf(
    "Leer" to listOf(
        "↓ ↑ · rueda" to "Bajar y subir (en páginas: pasar página)",
        "Espacio · Av Pág" to "Una pantalla hacia abajo (Mayús + Espacio: hacia arriba)",
        "→ ←" to "Capítulo siguiente / anterior (en páginas: pasar página)",
        ". ," to "Capítulo siguiente / anterior",
        "A" to "Lectura automática (↑ ↓ cambian la velocidad)",
        "Clic central" to "Desplazamiento libre: aleja el ratón para moverte; cualquier clic lo para",
    ),
    "Ver" to listOf(
        "Ctrl + rueda · Ctrl + / −" to "Más ancho o más estrecho (en páginas: zoom)",
        "Ctrl + 0" to "Ancho de siempre",
        "F · doble clic" to "Tira a todo el ancho y vuelta",
        "F11" to "Pantalla completa",
        "Borde izquierdo" to "Lista de capítulos y página",
        "Arriba del todo" to "Barra del lector",
    ),
    "Otros" to listOf(
        "C" to "Guardar una viñeta en la Galería (arrastra para elegir; Intro guarda)",
        "Esc" to "Salir de lo que esté abierto, y del lector",
        "? · F1" to "Esta ayuda",
    ),
)

/** Over the reader: every shortcut, closed with a click, Esc or «?». */
@Composable
fun AyudaAtajos(alCerrar: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = alCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().background(Color(0xF2141218), RoundedCornerShape(16.dp)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Atajos del lector", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ATAJOS.forEach { (grupo, filas) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(grupo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    filas.forEach { (tecla, que) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tecla, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(210.dp)
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
                            Text(que, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            }
            Text("Pulsa en cualquier sitio, Esc o ? para cerrar.", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
