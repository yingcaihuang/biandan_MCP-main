package ai.racore.biandan.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Warm vertical gradient used behind every page. */
@Composable
fun WarmBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.background(Brush.verticalGradient(listOf(BackgroundTop, BackgroundBottom))),
        content = content,
    )
}

/**
 * Glass-like surface. Blur is applied to a separate background layer only (never to the
 * content) on Android 12+; below that a translucent surface (alpha 0.85) is used.
 */
@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val blurOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(modifier.clip(shape).border(1.dp, Color.White.copy(alpha = 0.6f), shape)) {
        Box(
            Modifier.matchParentSize()
                .then(if (blurOk) Modifier.blur(12.dp) else Modifier)
                .background(CardColor.copy(alpha = if (blurOk) 0.75f else 0.85f)),
        )
        content()
    }
}
