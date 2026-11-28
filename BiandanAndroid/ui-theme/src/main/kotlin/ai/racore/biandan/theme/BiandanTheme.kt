package ai.racore.biandan.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BiandanAccent = Color(0xFFFF8A1F)

@Composable
fun BiandanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = BiandanAccent),
        content = content,
    )
}
