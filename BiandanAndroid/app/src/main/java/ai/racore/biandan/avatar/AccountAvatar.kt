package ai.racore.biandan.avatar
import ai.racore.biandan.theme.OutlineColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** First visible character of the nickname; "便" when there is no account information at all. */
fun avatarInitial(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() }?.let { String(Character.toChars(it.codePointAt(0))) } ?: "便"

/**
 * Round account avatar with a thin outline. Only https URLs are loaded; while loading, on failure or without a URL the
 * nickname's first character is shown on the orange gradient (Swift AccountAvatar).
 */
@Composable
fun AccountAvatar(
    name: String?, url: String?, cache: AvatarCache, modifier: Modifier = Modifier, size: Dp = 44.dp,
    fontSize: TextUnit = (size.value * 0.44f).sp, localRes: Int? = null,
) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url, px) {
        image = if (url == null) null else withContext(Dispatchers.IO) { cache.load(url, px)?.asImageBitmap() }
    }
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFF5B800), Color(0xFFF08A1C))))
            .border(1.dp, OutlineColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val shown = image
        when {
            localRes != null -> Image(painterResource(localRes), null, Modifier.size(size), contentScale = ContentScale.Crop)
            shown != null -> Image(shown, null, Modifier.size(size), contentScale = ContentScale.Crop)
            else -> Text(avatarInitial(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = fontSize)
        }
    }
}
