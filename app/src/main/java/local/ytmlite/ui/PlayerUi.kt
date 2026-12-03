package local.ytmlite.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.net.Item
import local.ytmlite.net.SyncedLyrics
import local.ytmlite.net.activeLine
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback

/** "Wykonawca • 49 mln odtworzeń" -> "Wykonawca" (liczniki / rok zbędne w odtwarzaczu). */
fun artistOnly(sub: String): String = sub.split(" • ").filterNot { p -> p.contains("odtworze") || p.contains("wyświetle") || p.matches(Regex("\\d{4}")) }.joinToString(" • ").ifEmpty { sub }

private fun fmt(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/**
 * Kąt obrotu „płyty": rośnie tylko, gdy muzyka gra, i zatrzymuje się w miejscu przy pauzie
 * (zwykła nieskończona animacja wracałaby do zera).
 */
@Composable
private fun rememberVinylAngle(playing: Boolean): Float {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                angle = (angle + (now - last) * 0.03f) % 360f // ~12 s na obrót
                last = now
            }
        }
    }
    return angle
}

// ---------------- mini odtwarzacz nad paskiem zakładek ----------------

/** Szklana kapsuła: wirująca okładka jak płyta winylowa, wokół niej pierścień postępu. */
@Composable
fun MiniPlayer() {
    val it = Playback.now ?: return
    val angle = rememberVinylAngle(Playback.playing)
    val f = if (Playback.durationMs > 0) (Playback.positionMs.toFloat() / Playback.durationMs).coerceIn(0f, 1f) else 0f
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp)
            // cień w kolorze okładki „podnosi" kapsułę nad listę
            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = lerp(Accent.color, Color.Black, 0.55f), spotColor = lerp(Accent.color, Color.Black, 0.55f))
            .clip(RoundedCornerShape(26.dp))
            .combinedClickableSafe { Nav.playerOpen = true }
            .pointerInput(Unit) { var acc = 0f; detectVerticalDragGestures(onDragStart = { acc = 0f }) { _, dy -> acc += dy; if (acc < -60f) Nav.playerOpen = true } },
    ) {
    // Nieprzezroczysta kapsuła z głębią: ciemna baza, delikatna faktura okładki, odcień akcentu,
    // światło z góry (jaśniej u góry, ciemniej u dołu) i cienka jasna krawędź u góry jak szlif szkła.
    Box(Modifier.matchParentSize().background(Color(0xFF14161C)))
    AsyncImage(sized(it.art, 160), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(28.dp), alpha = 0.32f)
    // Głębia w barwie okładki, bez białych warstw: jasny akcent przyciemniony do nasyconego odcienia
    // (biała poświata i biały refleks dawały przy jasnych okładkach szarobiały nalot).
    val deep = lerp(Accent.color, Color.Black, 0.55f)
    Box(Modifier.matchParentSize()
        .background(Brush.horizontalGradient(listOf(deep.copy(alpha = 0.85f), deep.copy(alpha = 0.38f))))
        .background(Brush.verticalGradient(listOf(Accent.color.copy(alpha = 0.09f), Color.Transparent, Color.Black.copy(alpha = 0.33f)))))
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 22.dp).height(1.dp)
        .background(Brush.horizontalGradient(listOf(Color.Transparent, Accent.color.copy(alpha = 0.28f), Color.Transparent))))
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            val acc = Accent.color
            Canvas(Modifier.fillMaxSize()) {
                val w = 2.5.dp.toPx()
                drawArc(Color(0x26FFFFFF), 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
                drawArc(acc, -90f, 360f * f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            }
            Box(Modifier.size(42.dp).shadow(6.dp, CircleShape).graphicsLayer { rotationZ = angle }.clip(CircleShape)) {
                Thumb(it.art, 42.dp, true)
                // otworek płyty
                Box(Modifier.size(9.dp).align(Alignment.Center).clip(CircleShape).background(Color(0xE60D0F15)))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(it.title, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artistOnly(it.sub), color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            if (Playback.buffering) CircularProgressIndicator(Modifier.size(44.dp), color = Accent.color, strokeWidth = 2.dp)
            // wypukły przycisk: cień w kolorze akcentu i jaśniejszy środek
            Box(Modifier.size(40.dp).shadow(10.dp, CircleShape, ambientColor = Accent.color, spotColor = Accent.color).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f).compositeOver(Accent.color), Accent.color), center = Offset(30f, 24f), radius = 90f))
                .combinedClickableSafe { Playback.toggle() }
                .semantics { contentDescription = if (Playback.playing) "Pauza" else "Odtwórz" }, contentAlignment = Alignment.Center) {
                PlayPauseIcon(Playback.playing, Accent.on, 24)
            }
        }
        IconButton(onClick = { Playback.next() }) { Icon(Icons.Default.SkipNext, "Następny utwór", tint = Tx, modifier = Modifier.size(26.dp)) }
    }
    }
}

/** Ikona odtwórz/pauza z płynnym przejściem. */
@Composable
private fun PlayPauseIcon(playing: Boolean, tint: Color, sizeDp: Int) {
    AnimatedContent(playing, transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) }, label = "pp") { p ->
        Icon(if (p) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = tint, modifier = Modifier.size(sizeDp.dp))
    }
}

// ---------------- pełny odtwarzacz ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen() {
    val it = Playback.now ?: return
    val scope = rememberCoroutineScope()
    LaunchedEffect(it.videoId) {
        val id = it.videoId ?: return@LaunchedEffect
        if (Auth.has && Likes[id] == null && it.like == 0) runCatching { Yt.likeStatus(id) }.onSuccess { l -> Likes[id] = l }
    }
    var drag by remember { mutableFloatStateOf(0f) }
    // Okładka „oddycha": przy pauzie lekko się cofa, przy graniu wraca do pełnej wielkości.
    val artScale by animateFloatAsState(if (Playback.playing) 1f else 0.86f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow), label = "art")
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = drag.coerceAtLeast(0f) }.background(Bg)
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragEnd = { if (drag > 220f) Nav.playerOpen = false; drag = 0f }, onDragCancel = { drag = 0f }) { _, dy -> drag += dy }
        }) {
        AsyncImage(sized(it.art, 200), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(90.dp), alpha = 0.7f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Accent.color.copy(alpha = 0.28f), Bg.copy(alpha = 0.55f), Bg.copy(alpha = 0.97f)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { Nav.playerOpen = false }) {
                    Icon(Icons.Default.KeyboardArrowDown, "Zwiń odtwarzacz", tint = Tx, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (Playback.tagMode) "SZYBKIE OZNACZANIE" else "TERAZ ODTWARZANE", color = Accent.color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                    it.album?.let { a -> Text(a, color = Tx, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Więcej", tint = Tx) }
                    ItemMenu(it, null, menu) { menu = false }
                }
            }
            Spacer(Modifier.weight(0.6f))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, 420.dp)
                AsyncImage(sized(it.art, 1080), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(side).aspectRatio(1f)
                        .graphicsLayer { scaleX = artScale; scaleY = artScale }
                        .shadow(40.dp, RoundedCornerShape(28.dp), ambientColor = Accent.color, spotColor = Accent.color)
                        .clip(RoundedCornerShape(28.dp)).background(Glass))
            }
            Spacer(Modifier.weight(0.6f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(it.title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp,
                        letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistOnly(it.sub), color = Tx2, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp).combinedClickableSafe { it.artistId?.let { a -> Nav.go(Screen.Page(PageState.browse(a, it.sub))) } })
                }
                MoodButton(it)
                val liked = likeOf(it) == 1
                IconButton(onClick = { toggleLike(it, scope) }) {
                    Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked) "Usuń z polubionych" else "Polub",
                        tint = if (liked) Accent.color else Tx, modifier = Modifier.size(26.dp))
                }
            }
            Seek()
            if (Playback.tagMode) TagPanel() else Controls()
            Spacer(Modifier.weight(0.4f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                RoundBtn(Icons.AutoMirrored.Filled.QueueMusic, tint = Tx2, label = "Następne") { Nav.playerTab = 0; Nav.sheet = true }
                RoundBtn(Icons.Default.Lyrics, tint = Tx2, label = "Tekst") { Nav.playerTab = 1; Nav.sheet = true }
            }
        }
        Playback.error?.let { e ->
            Text("Błąd: $e", color = Color(0xFFFF8A80), fontSize = 12.sp, maxLines = 2,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 24.dp, end = 24.dp)
                    .glass(RoundedCornerShape(12.dp), Color(0xCC1A0E0E)).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
    if (Nav.sheet) {
        val st = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { Nav.sheet = false }, sheetState = st, containerColor = Bg,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), dragHandle = null) {
            PlayerSheet(it)
        }
    }
}

/**
 * Panel „Następne / Tekst": rozmyta okładka w tle, na górze bieżący utwór, zakładki jako sam tekst
 * z podkreśleniem w kolorze akcentu.
 */
@Composable
private fun PlayerSheet(it: Item) {
    Box(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
        AsyncImage(sized(it.art, 200), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(80.dp), alpha = 0.45f)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Accent.color.copy(alpha = 0.18f), Bg.copy(alpha = 0.86f), Bg))))
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color(0x40FFFFFF)))
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(it.art, 52.dp, false, 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.title, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistOnly(it.sub), color = Tx2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(42.dp).clip(CircleShape).background(Accent.color).combinedClickableSafe { Playback.toggle() }
                    .semantics { contentDescription = if (Playback.playing) "Pauza" else "Odtwórz" }, contentAlignment = Alignment.Center) {
                    PlayPauseIcon(Playback.playing, Accent.on, 24)
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                listOf("Następne", "Tekst").forEachIndexed { k, t ->
                    val sel = Nav.playerTab == k
                    val bar by animateFloatAsState(if (sel) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "tabBar")
                    Column(Modifier.combinedClickableSafe { Nav.playerTab = k }.semantics { contentDescription = t + if (sel) ", wybrane" else "" }) {
                        Text(t, color = if (sel) Tx else Tx3, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.width((26 * bar).dp).height(3.dp).clip(CircleShape).background(Accent.color))
                    }
                }
                if (Nav.playerTab == 0 && Auth.has && Playback.queue.size > 1) {
                    Spacer(Modifier.weight(1f))
                    TextLink("Zapisz jako playlistę", Modifier.align(Alignment.CenterVertically)) { AddTo.open(Playback.queue.toList(), "Kolejka: ${Playback.queue.size} utw.") }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(Nav.playerTab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }, label = "sheetTab") { tab ->
                    if (tab == 0) QueueList() else Lyrics(it)
                }
            }
        }
    }
}

@Composable
private fun MoodButton(it: Item) {
    var open by remember { mutableStateOf(false) }
    val m = Moods.get(it.videoId)
    Box {
        IconButton(onClick = { open = true }) { Face(m, 26.dp, dim = m < 0) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (k in Moods.indices) MenuEntry(Moods.name[k] + if (m == k) "  ✓" else "", mood = k) { Moods.set(it.videoId, k); open = false }
            if (m >= 0) MenuEntry("Usuń nastrój", Icons.Default.Close) { Moods.set(it.videoId, Moods.NONE); open = false }
        }
    }
    // „Best" obok nastroju — jedno dotknięcie, niezależnie od nastroju
    val best = Moods.isBest(it.videoId)
    IconButton(onClick = { Moods.toggleBest(it.videoId) }, modifier = Modifier.semantics { contentDescription = if (best) "Usuń z Best" else "Dodaj do Best" }) {
        Face(Moods.BEST, 26.dp, dim = !best)
    }
}

@Composable
private fun Seek() {
    var drag by remember { mutableStateOf<Float?>(null) }
    val dur = Playback.durationMs
    val f = drag ?: if (dur > 0) (Playback.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val acc = Accent.color
    Column(Modifier.padding(top = 16.dp)) {
        Canvas(Modifier.fillMaxWidth().height(30.dp)
            .pointerInput(dur) { detectTapGestures { o -> if (dur > 0) Playback.seek((o.x / size.width * dur).toLong()) } }
            .pointerInput(dur) {
                if (dur <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { x -> Playback.seek((x * dur).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { ch, dx -> ch.consume(); drag = ((drag ?: 0f) + dx / size.width).coerceIn(0f, 1f) }
            }) {
            val y = size.height / 2
            val h = (if (drag != null) 8.dp else 5.dp).toPx()
            drawRoundRect(Color(0x2EFFFFFF), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(acc, Offset(0f, y - h / 2), Size(size.width * f, h), CornerRadius(h / 2))
            drawCircle(Color.White, (if (drag != null) 10.dp else 7.dp).toPx(), Offset(size.width * f, y))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(fmt((f * dur).toLong()), color = Tx2, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(if (dur > 0) fmt(dur) else Playback.now?.dur ?: "", color = Tx2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Przełącznik trybu (losowo/powtarzaj): świeci akcentem i ma kropkę pod ikoną, gdy włączony. */
@Composable
private fun ModeButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) { Icon(icon, label, tint = if (on) Accent.color else Tx2, modifier = Modifier.size(26.dp)) }
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (on) Accent.color else Color.Transparent))
    }
}

@Composable
private fun Controls() {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ModeButton(Icons.Default.Shuffle, "Losowo", Playback.shuffle) { Playback.toggleShuffle() }
        IconButton(onClick = { Playback.prev() }, modifier = Modifier.size(58.dp)) { Icon(Icons.Default.SkipPrevious, "Poprzedni utwór", tint = Tx, modifier = Modifier.size(40.dp)) }
        Box(Modifier.size(80.dp)
            .shadow(24.dp, CircleShape, ambientColor = Accent.color, spotColor = Accent.color)
            .clip(CircleShape).background(Accent.color).combinedClickableSafe { Playback.toggle() }
            .semantics { contentDescription = if (Playback.playing) "Pauza" else "Odtwórz" }, contentAlignment = Alignment.Center) {
            if (Playback.buffering) CircularProgressIndicator(Modifier.size(74.dp), color = Accent.on.copy(alpha = 0.6f), strokeWidth = 3.dp)
            PlayPauseIcon(Playback.playing, Accent.on, 42)
        }
        IconButton(onClick = { Playback.next() }, modifier = Modifier.size(58.dp)) { Icon(Icons.Default.SkipNext, "Następny utwór", tint = Tx, modifier = Modifier.size(40.dp)) }
        ModeButton(if (Playback.repeat == 2) Icons.Default.RepeatOne else Icons.Default.Repeat, "Powtarzaj", Playback.repeat > 0) { Playback.cycleRepeat() }
    }
}

/** Szybkie oznaczanie: utwory lecą po kolei, wybór nastroju od razu przechodzi do następnego. */
@Composable
private fun TagPanel() {
    val left = (Playback.queue.size - Playback.index - 1).coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).glass(RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Jaki to utwór?", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.weight(1f))
            Text("zostało $left", color = Tx2, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in Moods.indices) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Moods.color[k].copy(alpha = 0.16f))
                    .border(1.dp, Moods.color[k].copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    .combinedClickableSafe { Playback.tagPick(k) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Face(k, 32.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(Moods.name[k], color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                }
            }
            // „Best" dodatkowo, przed wyborem nastroju — zaznacza, ale nie przechodzi do następnego utworu
            val best = Moods.isBest(Playback.now?.videoId)
            val bc = Moods.color[Moods.BEST]
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(bc.copy(alpha = if (best) 0.30f else 0.10f))
                .border(if (best) 2.dp else 1.dp, bc.copy(alpha = if (best) 1f else 0.4f), RoundedCornerShape(18.dp))
                .combinedClickableSafe { Moods.toggleBest(Playback.now?.videoId) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Face(Moods.BEST, 32.dp, dim = !best)
                Spacer(Modifier.height(6.dp))
                Text(if (best) "Best ✓" else "+ Best", color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = Playback.tagFromMid, onCheckedChange = { Playback.tagFromMid = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Accent.color, checkedThumbColor = Accent.on))
            Text("od 30% utworu", color = Tx2, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
            Text("Pomiń", color = Accent.color, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(10.dp))
                .combinedClickableSafe { Playback.tagNext() }.padding(horizontal = 10.dp, vertical = 8.dp))
            Text("Zakończ", color = Tx2, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(10.dp))
                .combinedClickableSafe { Playback.endTagging(false) }.padding(horizontal = 10.dp, vertical = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Accent.color).combinedClickableSafe { Playback.toggle() }
                .semantics { contentDescription = if (Playback.playing) "Pauza" else "Odtwórz" }, contentAlignment = Alignment.Center) {
                PlayPauseIcon(Playback.playing, Accent.on, 30)
            }
        }
    }
}

/** Kolejka: bieżący utwór + następne; przeciąganie za uchwyt zmienia kolejność, ✕ usuwa. */
@Composable
private fun QueueList() {
    val q = Playback.queue
    val state = rememberLazyListState(initialFirstVisibleItemIndex = Playback.index.coerceAtLeast(0))
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    val seen = HashMap<Item, Int>()
    val keys = q.map { x -> val n = seen.merge(x, 1, Int::plus)!!; System.identityHashCode(x).toString() + "_" + n }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 6.dp, bottom = 24.dp)) {
        itemsIndexed(q.toList(), key = { i, _ -> keys[i] }) { i, x ->
            val cur = i == Playback.index
            val idx by rememberUpdatedState(i)
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp))
                .background(if (cur) Accent.color.copy(alpha = 0.14f) else Color.Transparent)
                .combinedClickableSafe { Playback.jump(i) }.padding(start = 8.dp, end = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    Thumb(x.art, 46.dp, false, 10.dp)
                    if (cur) Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        EqBars(Accent.color, Playback.playing, size = 18.dp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(x.title, color = if (cur) Accent.color else if (i < Playback.index) Tx3 else Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val m = Moods.get(x.videoId)
                        if (m >= 0) Face(m, 14.dp, Modifier.padding(start = 6.dp))
                        if (Moods.isBest(x.videoId)) Face(Moods.BEST, 14.dp, Modifier.padding(start = 4.dp))
                    }
                    Text(x.sub, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                x.dur?.let { d -> Text(d, color = Tx3, fontSize = 12.sp) }
                if (!cur) {
                    IconButton(onClick = { Playback.remove(idx) }) { Icon(Icons.Default.Close, "Usuń", tint = Tx3, modifier = Modifier.size(20.dp)) }
                    Icon(Icons.Default.DragHandle, "Przeciągnij", tint = Tx2, modifier = Modifier.size(44.dp).padding(10.dp).pointerInput(Unit) {
                        var acc = 0f
                        detectVerticalDragGestures(onDragStart = { acc = 0f }) { ch, dy ->
                            ch.consume()
                            acc += dy
                            while (acc > rowPx / 2 && idx < q.size - 1) { Playback.move(idx, idx + 1); acc -= rowPx }
                            while (acc < -rowPx / 2 && idx > Playback.index + 1) { Playback.move(idx, idx - 1); acc += rowPx }
                        }
                    })
                } else Spacer(Modifier.width(12.dp))
            }
        }
    }
}

private fun parseDur(d: String?): Int? {
    val p = d?.split(":")?.mapNotNull { it.toIntOrNull() } ?: return null
    return when (p.size) { 2 -> p[0] * 60 + p[1]; 3 -> p[0] * 3600 + p[1] * 60 + p[2]; else -> null }
}

/**
 * Tekst: najpierw wersja zsynchronizowana (LRCLIB) — podświetla się linia śpiewana w tej chwili;
 * gdy jej brak, zwykły tekst z YouTube Music jak wcześniej.
 */
@Composable
private fun Lyrics(it: Item) {
    var synced by remember(it.videoId) { mutableStateOf<SyncedLyrics.Found?>(null) }
    var text by remember(it.videoId) { mutableStateOf<String?>(null) }
    var src by remember(it.videoId) { mutableStateOf<String?>(null) }
    var loading by remember(it.videoId) { mutableStateOf(true) }
    LaunchedEffect(it.videoId) {
        val id = it.videoId ?: return@LaunchedEffect
        val dur = (Playback.durationMs / 1000).toInt().takeIf { d -> d > 0 } ?: parseDur(it.dur)
        synced = runCatching { SyncedLyrics.find(it.title, it.sub, dur) }.getOrNull()
        if (synced == null) runCatching { Yt.lyrics(id) }.onSuccess { (t, s) -> text = t; src = s }
        loading = false
    }
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent.color) }
        synced != null -> KaraokeLyrics(synced!!)
        text == null -> Text("Brak tekstu dla tego utworu.", color = Tx2, modifier = Modifier.padding(24.dp))
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text(text!!, color = Tx, fontSize = 20.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold)
            Text("Ten utwór nie ma wersji zsynchronizowanej z muzyką.", color = Tx3, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp))
            src?.let { s -> Text(s, color = Tx3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

/** Karaoke: śpiewana linia jasna i pełnej wielkości, lista sama ją przewija; dotknięcie linii przewija utwór. */
@Composable
private fun KaraokeLyrics(found: SyncedLyrics.Found) {
    val lines = found.lines
    // Pozycja z odtwarzacza przychodzi co 0,5 s — między odczytami liczymy ją z zegara klatek.
    var pos by remember { mutableLongStateOf(Playback.positionMs) }
    LaunchedEffect(Playback.positionMs, Playback.playing) {
        val base = Playback.positionMs
        pos = base
        if (!Playback.playing) return@LaunchedEffect
        val start = withFrameMillis { t -> t }
        while (true) withFrameMillis { now -> pos = base + (now - start) }
    }
    val active = activeLine(lines, pos + 150) // linia zapala się razem z głosem, nie chwilę po nim
    val state = rememberLazyListState()
    var auto by remember { mutableStateOf(false) }
    var userScrollAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling -> if (scrolling && !auto) userScrollAt = System.currentTimeMillis() }
    }
    LaunchedEffect(active) {
        // Po ręcznym przewinięciu dajemy 4 s spokoju, potem lista wraca do śpiewanej linii.
        if (active < 0 || System.currentTimeMillis() - userScrollAt < 4000) return@LaunchedEffect
        auto = true
        try { state.animateScrollToItem(active) } finally { auto = false }
    }
    LazyColumn(state = state,
        // linie łagodnie znikają przy górnej i dolnej krawędzi zamiast być ucięte
        modifier = Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.1f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 24.dp, end = 24.dp, top = 120.dp, bottom = 320.dp)) {
        itemsIndexed(lines) { i, line ->
            val isActive = i == active
            val color by animateColorAsState(
                when { isActive -> Tx; i < active -> Tx3.copy(alpha = 0.7f); else -> Tx2.copy(alpha = 0.55f) }, tween(300), label = "line")
            val scale by animateFloatAsState(if (isActive) 1f else 0.92f, spring(stiffness = Spring.StiffnessLow), label = "lineScale")
            Text(line.text.ifBlank { "♪" }, color = color, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth()
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickableSafe { Playback.seek(line.timeMs) }
                    .padding(vertical = 9.dp))
        }
        item { Text(found.source, color = Tx3, fontSize = 12.sp, modifier = Modifier.padding(top = 20.dp)) }
    }
}
