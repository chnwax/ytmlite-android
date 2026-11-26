package local.ytmlite.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.player.Playback

@Composable
fun AppRoot() {
    val holder = rememberSaveableStateHolder()
    val ctx = LocalContext.current

    LaunchedEffect(Auth.signedIn) { if (Auth.signedIn) Library.load() }
    LaunchedEffect(Playback.tagMode) { if (Playback.tagMode) { Nav.playerOpen = true; Nav.sheet = false } }

    // akcent z okładki grającego utworu
    val art = Playback.now?.art
    LaunchedEffect(art) {
        if (art == null) return@LaunchedEffect
        val req = ImageRequest.Builder(ctx).data(sized(art, 96)).size(48).allowHardware(false).build()
        val bmp = (ctx.imageLoader.execute(req).drawable as? BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        Accent.color = withContext(Dispatchers.Default) { accentOf(bmp) }
    }

    BackHandler(Nav.canBack) { Nav.back() }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Backdrop()
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val top = Nav.top
                val key = when (top) { is Screen.Page -> "p" + System.identityHashCode(top.p); else -> top.toString() + Nav.tab }
                holder.SaveableStateProvider(key) {
                    when (top) {
                        Screen.Home -> HomeScreen()
                        Screen.Search -> SearchScreen()
                        Screen.Library -> LibraryScreen()
                        Screen.Downloads -> DownloadsScreen()
                        Screen.Login -> LoginScreen()
                        is Screen.Page -> PageScreen(top.p)
                    }
                }
            }
            if (Playback.now != null) MiniPlayer()
            BottomBar()
        }
        // przewijana treść nie wchodzi pod ikony paska stanu
        if (Nav.top != Screen.Login) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Brush.verticalGradient(listOf(Color(0xF00E0F11), Color(0xB30E0F11)))))
        ToastHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (Playback.now != null) 150.dp else 86.dp))
        AnimatedVisibility(Nav.playerOpen && Playback.now != null, enter = slideInVertically(tween(260)) { it }, exit = slideOutVertically(tween(220)) { it }) {
            PlayerScreen()
        }
    }
}

/** Tło: rozmyta okładka strony (album/playlista), baner wykonawcy albo okładka grającego utworu. */
@Composable
private fun Backdrop() {
    val top = Nav.top
    val url = (top as? Screen.Page)?.p?.let { it.banner ?: it.thumb } ?: Playback.now?.art
    Crossfade(url, animationSpec = tween(450), label = "bg") { u ->
        Box(Modifier.fillMaxSize()) {
            if (u != null) AsyncImage(sized(u, 160), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(70.dp).background(Bg))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x8C0E0F11), Color(0xC80E0F11), Color(0xF00E0F11)))))
        }
    }
}

@Composable
private fun BottomBar() {
    Row(Modifier.fillMaxWidth().background(Color(0xE60F1012)).navigationBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
        val tabs = listOf(
            Triple("Główna", Icons.Filled.Home, Icons.Outlined.Home),
            Triple("Szukaj", Icons.Filled.Search, Icons.Outlined.Search),
            Triple("Biblioteka", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
        )
        tabs.forEachIndexed { k, (t, on, off) ->
            val sel = Nav.tab == k && !Nav.playerOpen
            Column(Modifier.weight(1f).combinedClickableSafe { Nav.select(k) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color(0x26FFFFFF) else Color.Transparent).padding(horizontal = 18.dp, vertical = 4.dp)) {
                    Icon(if (sel) on else off, t, tint = if (sel) Tx else Tx2, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(2.dp))
                Text(t, color = if (sel) Tx else Tx2, fontSize = 12.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun ToastHost(modifier: Modifier) {
    val t = Playback.toast
    LaunchedEffect(t) { if (t != null) { delay(2500); Playback.toast = null } }
    AnimatedVisibility(t != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Text(t ?: "", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xF2F4F4F6)).padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

/** Dominujący nasycony kolor okładki, rozjaśniony do czytelnego akcentu. */
private fun accentOf(b: Bitmap): Color {
    val w = b.width; val h = b.height
    val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
    val score = FloatArray(36); val rs = FloatArray(36); val gs = FloatArray(36); val bs = FloatArray(36)
    val hsv = FloatArray(3)
    for (c in px) {
        android.graphics.Color.colorToHSV(c, hsv)
        if (hsv[2] < 0.22f || hsv[1] < 0.18f) continue
        val k = (hsv[0] / 10f).toInt().coerceIn(0, 35)
        val s = hsv[1] * hsv[2]
        score[k] += s; rs[k] += s * ((c shr 16) and 255); gs[k] += s * ((c shr 8) and 255); bs[k] += s * (c and 255)
    }
    val best = score.indices.maxBy { score[it] }
    if (score[best] < w * h * 0.02f) return Color(0xFFB4BED2)
    val r = rs[best] / score[best]; val g = gs[best] / score[best]; val bl = bs[best] / score[best]
    android.graphics.Color.RGBToHSV(r.toInt(), g.toInt(), bl.toInt(), hsv)
    hsv[1] = hsv[1].coerceIn(0.35f, 0.75f)
    hsv[2] = maxOf(hsv[2], 0.88f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

// ---------------- logowanie (WebView, użytkownik loguje się sam na stronie Google) ----------------

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen() {
    var done by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF15161A)).statusBarsPadding().padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Zaloguj się kontem Google", color = Tx, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text("Anuluj", color = Tx2, modifier = Modifier.combinedClickableSafe { Nav.back() }.padding(8.dp))
        }
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            WebView(c).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (done || !url.startsWith("https://music.youtube.com")) return
                        CookieManager.getInstance().flush()
                        if (Auth.importFromWebView()) {
                            done = true
                            Moods.sync()
                            Nav.home = PageState.browse("FEmusic_home", "Główna").also { it.fixedTitle = true }
                            Nav.scope.launch { Nav.home.load() }
                            Playback.say("Zalogowano")
                            Nav.back()
                        }
                    }
                }
                loadUrl("https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=" +
                    java.net.URLEncoder.encode("https://www.youtube.com/signin?action_handle_signin=true&next=https://music.youtube.com/", "UTF-8"))
            }
        })
    }
}
