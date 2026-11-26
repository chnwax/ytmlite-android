package local.ytmlite.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.net.Item
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback

/** "Wykonawca • 49 mln odtworzeń" -> "Wykonawca" (liczniki / rok zbędne w odtwarzaczu). */
fun artistOnly(sub: String): String = sub.split(" • ").filterNot { p -> p.contains("odtworze") || p.contains("wyświetle") || p.matches(Regex("\\d{4}")) }.joinToString(" • ").ifEmpty { sub }

private fun fmt(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

// ---------------- mini odtwarzacz nad paskiem zakładek ----------------

@Composable
fun MiniPlayer() {
    val it = Playback.now ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).shadow(10.dp, RoundedCornerShape(14.dp))
        .clip(RoundedCornerShape(14.dp)).background(Color(0xF2202126))
        .combinedClickableSafe { Nav.playerOpen = true }
        .pointerInput(Unit) { var acc = 0f; detectVerticalDragGestures(onDragStart = { acc = 0f }) { _, dy -> acc += dy; if (acc < -60f) Nav.playerOpen = true } }) {
        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(it.art, 44.dp, false, 8.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(it.title, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artistOnly(it.sub), color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                if (Playback.buffering) CircularProgressIndicator(Modifier.size(40.dp), color = Accent.color, strokeWidth = 2.dp)
                IconButton(onClick = { Playback.toggle() }) { Icon(if (Playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Tx, modifier = Modifier.size(30.dp)) }
            }
            IconButton(onClick = { Playback.next() }) { Icon(Icons.Default.SkipNext, null, tint = Tx, modifier = Modifier.size(28.dp)) }
        }
        val f = if (Playback.durationMs > 0) (Playback.positionMs.toFloat() / Playback.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0x22FFFFFF))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Accent.color))
        }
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
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = drag.coerceAtLeast(0f) }.background(Bg)
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragEnd = { if (drag > 220f) Nav.playerOpen = false; drag = 0f }, onDragCancel = { drag = 0f }) { _, dy -> drag += dy }
        }) {
        AsyncImage(sized(it.art, 200), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(80.dp))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x660E0F11), Color(0xB30E0F11), Color(0xF20E0F11)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { Nav.playerOpen = false }) { Icon(Icons.Default.KeyboardArrowDown, null, tint = Tx, modifier = Modifier.size(30.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (Playback.tagMode) "SZYBKIE OZNACZANIE" else "TERAZ ODTWARZANE", color = Tx2, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    it.album?.let { a -> Text(a, color = Tx, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null, tint = Tx) }
                    ItemMenu(it, null, menu) { menu = false }
                }
            }
            Spacer(Modifier.weight(0.6f))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, 420.dp)
                AsyncImage(sized(it.art, 1080), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(side).aspectRatio(1f).shadow(24.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color(0x22FFFFFF)))
            }
            Spacer(Modifier.weight(0.6f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(it.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistOnly(it.sub), color = Tx2, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.combinedClickableSafe { it.artistId?.let { a -> Nav.go(Screen.Page(PageState.browse(a, it.sub))) } })
                }
                MoodButton(it)
                val liked = likeOf(it) == 1
                IconButton(onClick = { toggleLike(it, scope) }) {
                    Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (liked) Accent.color else Tx, modifier = Modifier.size(26.dp))
                }
            }
            Seek()
            if (Playback.tagMode) TagPanel() else Controls()
            Spacer(Modifier.weight(0.4f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Pill("Następne", Icons.AutoMirrored.Filled.QueueMusic) { Nav.playerTab = 0; Nav.sheet = true }
                Pill("Tekst", Icons.Default.Lyrics) { Nav.playerTab = 1; Nav.sheet = true }
            }
        }
        Playback.error?.let { e ->
            Text("Błąd: $e", color = Color(0xFFFF8A80), fontSize = 12.sp, maxLines = 2, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp, start = 24.dp, end = 24.dp))
        }
    }
    if (Nav.sheet) {
        val st = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(onDismissRequest = { Nav.sheet = false }, sheetState = st, containerColor = Color(0xFF1A1B1F)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Następne", "Tekst").forEachIndexed { k, t ->
                    val sel = Nav.playerTab == k
                    Text(t, color = if (sel) Color.Black else Tx, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Glass)
                            .combinedClickableSafe { Nav.playerTab = k }.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
            if (Nav.playerTab == 0) QueueList() else Lyrics(it)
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
            for (k in 0..2) MenuEntry(Moods.name[k] + if (m == k) "  ✓" else "", mood = k) { Moods.set(it.videoId, k); open = false }
            if (m >= 0) MenuEntry("Usuń nastrój", Icons.Default.Close) { Moods.set(it.videoId, Moods.NONE); open = false }
        }
    }
}

@Composable
private fun Seek() {
    var drag by remember { mutableStateOf<Float?>(null) }
    val dur = Playback.durationMs
    val f = drag ?: if (dur > 0) (Playback.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val acc = Accent.color
    Column(Modifier.padding(top = 14.dp)) {
        Canvas(Modifier.fillMaxWidth().height(28.dp)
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
            val h = (if (drag != null) 6.dp else 4.dp).toPx()
            drawRoundRect(Color(0x38FFFFFF), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(acc, Offset(0f, y - h / 2), Size(size.width * f, h), CornerRadius(h / 2))
            drawCircle(Color.White, (if (drag != null) 9.dp else 6.dp).toPx(), Offset(size.width * f, y))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(fmt((f * dur).toLong()), color = Tx2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(if (dur > 0) fmt(dur) else Playback.now?.dur ?: "", color = Tx2, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls() {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { Playback.toggleShuffle() }) { Icon(Icons.Default.Shuffle, "Losowo", tint = if (Playback.shuffle) Accent.color else Tx2, modifier = Modifier.size(26.dp)) }
        IconButton(onClick = { Playback.prev() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, null, tint = Tx, modifier = Modifier.size(40.dp)) }
        Box(Modifier.size(76.dp).clip(CircleShape).background(Color.White).combinedClickableSafe { Playback.toggle() }, contentAlignment = Alignment.Center) {
            if (Playback.buffering) CircularProgressIndicator(Modifier.size(70.dp), color = Accent.color, strokeWidth = 3.dp)
            Icon(if (Playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(42.dp))
        }
        IconButton(onClick = { Playback.next() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, null, tint = Tx, modifier = Modifier.size(40.dp)) }
        IconButton(onClick = { Playback.cycleRepeat() }) {
            Icon(if (Playback.repeat == 2) Icons.Default.RepeatOne else Icons.Default.Repeat, "Powtarzaj", tint = if (Playback.repeat > 0) Accent.color else Tx2, modifier = Modifier.size(26.dp))
        }
    }
}

/** Szybkie oznaczanie: utwory lecą po kolei, wybór nastroju od razu przechodzi do następnego. */
@Composable
private fun TagPanel() {
    val left = (Playback.queue.size - Playback.index - 1).coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x1FFFFFFF)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Jaki to nastrój?", color = Tx, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text("zostało $left", color = Tx2, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (k in 0..2) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Moods.color[k].copy(alpha = 0.16f))
                    .border(1.dp, Moods.color[k].copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .combinedClickableSafe { Playback.tagPick(k) }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Face(k, 34.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(Moods.name[k], color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = Playback.tagFromMid, onCheckedChange = { Playback.tagFromMid = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Accent.color, checkedThumbColor = Color.Black))
            Text("od 30% utworu", color = Tx2, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
            Text("Pomiń", color = Tx, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass)
                .combinedClickableSafe { Playback.tagNext() }.padding(horizontal = 14.dp, vertical = 8.dp))
            Spacer(Modifier.width(8.dp))
            Text("Zakończ", color = Tx, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass)
                .combinedClickableSafe { Playback.endTagging(false) }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { Playback.toggle() }) { Icon(if (Playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Tx, modifier = Modifier.size(32.dp)) }
        }
    }
}

/** Kolejka: bieżący utwór + następne; przeciąganie za uchwyt zmienia kolejność, ✕ usuwa. */
@Composable
private fun QueueList() {
    val q = Playback.queue
    val state = rememberLazyListState(initialFirstVisibleItemIndex = Playback.index.coerceAtLeast(0))
    val rowPx = with(LocalDensity.current) { 62.dp.toPx() }
    val seen = HashMap<Item, Int>()
    val keys = q.map { x -> val n = seen.merge(x, 1, Int::plus)!!; System.identityHashCode(x).toString() + "_" + n }
    LazyColumn(state = state, modifier = Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(top = 8.dp)) {
        itemsIndexed(q.toList(), key = { i, _ -> keys[i] }) { i, x ->
            val cur = i == Playback.index
            val idx by rememberUpdatedState(i)
            Row(Modifier.fillMaxWidth().height(62.dp).background(if (cur) Color(0x1FFFFFFF) else Color.Transparent)
                .combinedClickableSafe { Playback.jump(i) }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(x.art, 44.dp, false, 6.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(x.title, color = if (cur) Accent.color else if (i < Playback.index) Tx3 else Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val m = Moods.get(x.videoId)
                        if (m >= 0) Face(m, 14.dp, Modifier.padding(start = 6.dp))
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
                } else Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun Lyrics(it: Item) {
    var text by remember(it.videoId) { mutableStateOf<String?>(null) }
    var src by remember(it.videoId) { mutableStateOf<String?>(null) }
    var loading by remember(it.videoId) { mutableStateOf(true) }
    LaunchedEffect(it.videoId) {
        val id = it.videoId ?: return@LaunchedEffect
        runCatching { Yt.lyrics(id) }.onSuccess { (t, s) -> text = t; src = s }
        loading = false
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).verticalScroll(rememberScrollState()).padding(20.dp)) {
        when {
            loading -> CircularProgressIndicator(color = Accent.color, modifier = Modifier.align(Alignment.CenterHorizontally))
            text == null -> Text("Brak tekstu dla tego utworu.", color = Tx2)
            else -> {
                Text(text!!, color = Tx, fontSize = 18.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
                src?.let { s -> Text(s, color = Tx3, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp)) }
            }
        }
    }
}
