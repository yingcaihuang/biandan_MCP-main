package ai.racore.biandan.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Values from docs/android/ui-reference/INDEX.md and BiandanMac/iOS/Sources/IOSTheme.swift
val BiandanAccent = Color(0xFFFF8A1F)
val BackgroundTop = Color(0xFFFFF6E3)
val BackgroundBottom = Color(0xFFF7EEDD)
val CardColor = Color(0xFFFFFDF8)
val OutlineColor = Color(0xFFE6DFCF)
val InkColor = Color(0xFF2B2620)
val InkSecondary = Color(0xFF8C8374)
val DangerRed = Color(0xFFD93025)

// Quadrant tints (重要紧急 / 重要不紧急 / 紧急不重要 / 不重要不紧急)
val QuadrantUrgentImportant = Color(0xFFE5483F)
val QuadrantImportant = Color(0xFFFF8A1F)
val QuadrantUrgent = Color(0xFF3B82F6)
val QuadrantNeither = Color(0xFF6BB35F)

private val BiandanShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val BiandanTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = InkColor),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkColor),
    bodyLarge = TextStyle(fontSize = 16.sp, color = InkColor),
    bodyMedium = TextStyle(fontSize = 14.sp, color = InkSecondary),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun BiandanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = BiandanAccent,
            onPrimary = Color.White,
            background = BackgroundTop,
            onBackground = InkColor,
            surface = CardColor,
            onSurface = InkColor,
            onSurfaceVariant = InkSecondary,
            outline = OutlineColor,
            outlineVariant = OutlineColor,
            error = DangerRed,
        ),
        shapes = BiandanShapes,
        typography = BiandanTypography,
        content = content,
    )
}
