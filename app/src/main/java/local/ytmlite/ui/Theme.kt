package local.ytmlite.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.ytmlite.data.Moods

/*
 * „Nocturne": nocne, granatowo-czarne tło, kolor akcentu brany z okładki grającego utworu
 * (płynnie przechodzi między utworami), nagłówki szeryfowe jak we wkładce płyty,
 * szkło (półprzezroczyste panele z włosową ramką) zamiast pełnych kart.
 */

val Bg = Color(0xFF08090D)
val BgRaised = Color(0xFF111319)
val Tx = Color(0xFFF6F3EE)
val Tx2 = Color(0xFFAAADB7)
val Tx3 = Color(0xFF6E717C)
val Glass = Color(0x14FFFFFF)
val GlassHi = Color(0x24FFFFFF)
val Hairline = Color(0x17FFFFFF)

/** Szeryfowy krój systemowy (Noto Serif) na tytuły — tożsamość „wkładki płyty". */
val Display = FontFamily.Serif

/**
 * Kolor akcentu z okładki grającego utworu. [target] ustawia analiza okładki, a [color] dochodzi
 * do niego animacją (AppRoot), więc cały interfejs płynnie zmienia barwę razem z muzyką.
 */
object Accent {
    var target by mutableStateOf(Color(0xFF9DB2FF))
    var color by mutableStateOf(Color(0xFF9DB2FF))
    /** Kolor treści na tle akcentu (akcent jest zawsze jasny, więc zwykle ciemny). */
    val on: Color get() = if (color.luminance() > 0.45f) Color(0xFF0B0C10) else Color.White
}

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

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent.color, onPrimary = Accent.on, background = Bg, surface = BgRaised,
            onSurface = Tx, onBackground = Tx, surfaceVariant = Color(0xFF1C1E25), onSurfaceVariant = Tx2,
            surfaceContainer = Color(0xFF16181E), surfaceContainerHigh = Color(0xFF1C1E25),
            secondaryContainer = GlassHi, onSecondaryContainer = Tx, outlineVariant = Hairline,
        ),
        typography = AppTypography,
        content = content,
    )
}

/** Ciemne, lekko przezroczyste tło przycisków i chipów (bez białych obramowań). */
val Chip = Color(0xB31B1D25)

/** Powierzchnia przycisku/panelu: ciemne wypełnienie, bez obramowania. */
fun Modifier.glass(shape: Shape, color: Color = Chip): Modifier = clip(shape).background(color)

/** Animowany korektor: trzy słupki skaczą, gdy muzyka gra; zatrzymane — niskie. */
@Composable
fun EqBars(color: Color, playing: Boolean, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    if (playing) {
        val t = rememberInfiniteTransition(label = "eq")
        val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "a")
        val b by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse), label = "b")
        val c by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse), label = "c")
        EqCanvas(color, floatArrayOf(a, b, c), modifier.size(size))
    } else {
        EqCanvas(color, floatArrayOf(0.35f, 0.6f, 0.45f), modifier.size(size))
    }
}

@Composable
private fun EqCanvas(color: Color, levels: FloatArray, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width / 5f
        levels.forEachIndexed { k, l ->
            val h = size.height * l
            drawRoundRect(color, Offset(w * (k * 2f), size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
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
        if (mood == Moods.BEST) {
            // „Best": gwiazdka zamiast buźki
            val path = androidx.compose.ui.graphics.Path()
            val outer = r * 0.66f; val inner = r * 0.28f
            for (k in 0 until 10) {
                val rad = if (k % 2 == 0) outer else inner
                val ang = Math.toRadians(-90.0 + k * 36.0)
                val x = cx + (rad * Math.cos(ang)).toFloat(); val y = cy + (rad * Math.sin(ang)).toFloat()
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, c.copy(alpha = a))
            return@Canvas
        }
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
