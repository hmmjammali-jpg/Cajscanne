package app.cajscanne.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Bleu pétrole des fichiers de contrôle CAJ (en-têtes 1F4E5F). */
val CajBlue = Color(0xFF1F4E5F)
val StatusOk = Color(0xFF2E7D32)
val StatusCheck = Color(0xFFB7791F)
val StatusError = Color(0xFFC62828)

private val Light = lightColorScheme(
    primary = CajBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC4E7F3),
    onPrimaryContainer = Color(0xFF001F28),
    secondary = Color(0xFF4C6269),
    secondaryContainer = Color(0xFFCFE6EE),
    tertiary = Color(0xFF5A5C7E),
    background = Color(0xFFF6FAFC),
    surface = Color(0xFFF6FAFC),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8DCFE6),
    onPrimary = Color(0xFF003544),
    primaryContainer = Color(0xFF1F4E5F),
    onPrimaryContainer = Color(0xFFC4E7F3),
    secondary = Color(0xFFB3CAD2),
    secondaryContainer = Color(0xFF344A51),
    tertiary = Color(0xFFC3C3EB),
)

@Composable
fun CajTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
