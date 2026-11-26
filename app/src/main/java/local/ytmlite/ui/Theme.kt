package local.ytmlite.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.ytmlite.data.Moods

val Bg = Color(0xFF111214)
val Tx = Color(0xFFF4F4F6)
val Tx2 = Color(0xFFB2B4BA)
val Tx3 = Color(0xFF7C7E85)
val Glass = Color(0x22FFFFFF)

/** Kolor akcentu z okładki grającego utworu (jak na PC: tło zmienia się wg strony, akcent wg utworu). */
object Accent { var color by mutableStateOf(Color(0xFF96ACFF)) }

/** Stan polubień nadpisujący Item.like (Item nie jest obserwowalny). */
val Likes = mutableStateMapOf<String, Int>()
fun likeOf(it: local.ytmlite.net.Item) = it.videoId?.let { id -> Likes[id] } ?: it.like

/** Miniatury lh3/ggpht w żądanym rozmiarze (serwer przycina). */
fun sized(url: String?, px: Int): String? {
    if (url == null) return null
    if ("googleusercontent.com" in url || "ggpht.com" in url) {
        val slash = url.lastIndexOf('/')
        val eq = url.indexOf('=', slash + 1)
        return (if (eq > 0) url.substring(0, eq) else url) + "=w$px-h$px-p-l90-rj"
    }
    return url
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent.color, onPrimary = Color.Black, background = Bg, surface = Color(0xFF1B1C20),
            onSurface = Tx, onBackground = Tx, surfaceVariant = Color(0xFF26272C), onSurfaceVariant = Tx2,
            secondaryContainer = Color(0x33FFFFFF), onSecondaryContainer = Tx,
        ),
        content = content,
    )
}

/** Buźka nastroju: kółko w kolorze nastroju, oczy i usta (uśmiech / smutek / prosto). */
@Composable
fun Face(mood: Int, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val c = if (mood >= 0) Moods.color[mood] else Tx3
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        val cx = this.size.width / 2; val cy = this.size.height / 2
        val w = maxOf(1.5f, r * 0.15f)
        val a = if (dim) 0.55f else 1f
        if (mood >= 0) drawCircle(c.copy(alpha = 0.18f), r, Offset(cx, cy))
        drawCircle(c.copy(alpha = a), r - w / 2, Offset(cx, cy), style = Stroke(w))
        if (mood < 0) return@Canvas
        drawCircle(c, r * 0.12f + 0.6f, Offset(cx - r * 0.34f, cy - r * 0.2f))
        drawCircle(c, r * 0.12f + 0.6f, Offset(cx + r * 0.34f, cy - r * 0.2f))
        val mr = r * 0.42f
        when (mood) {
            Moods.HAPPY -> drawArc(c, 30f, 120f, false, Offset(cx - mr, cy - r * 0.02f - mr), Size(2 * mr, 2 * mr), style = Stroke(w, cap = StrokeCap.Round))
            Moods.SAD -> drawArc(c, 210f, 120f, false, Offset(cx - mr, cy + r * 0.72f - mr), Size(2 * mr, 2 * mr), style = Stroke(w, cap = StrokeCap.Round))
            else -> drawLine(c, Offset(cx - r * 0.36f, cy + r * 0.36f), Offset(cx + r * 0.36f, cy + r * 0.36f), w, StrokeCap.Round)
        }
    }
}

val Rounded8 = 8.dp
