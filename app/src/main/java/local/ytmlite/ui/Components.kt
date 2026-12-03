package local.ytmlite.ui

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.ytmlite.data.Downloads
import local.ytmlite.data.Moods
import local.ytmlite.data.PlaylistEdit
import local.ytmlite.net.Auth
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback

@Composable
fun Thumb(url: String?, size: Dp, round: Boolean = false, corner: Dp = 10.dp, modifier: Modifier = Modifier, px: Int = 0, kind: Kind = Kind.Song) {
    val shape = if (round) CircleShape else RoundedCornerShape(corner)
    Box(modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(GlassHi, Glass))), contentAlignment = Alignment.Center) {
        Icon(when (kind) { Kind.Artist -> Icons.Default.Person; Kind.Album -> Icons.Default.Album; Kind.Playlist -> Icons.AutoMirrored.Filled.PlaylistPlay; else -> Icons.Default.MusicNote },
            null, tint = Tx3, modifier = Modifier.size(size / 2.6f))
        if (url != null) AsyncImage(sized(url, if (px > 0) px else (size.value * 3).toInt()), null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
    }
}

@Composable
fun ExplicitBadge() {
    Box(Modifier.padding(start = 6.dp).size(15.dp).clip(RoundedCornerShape(3.dp)).background(Tx2), contentAlignment = Alignment.Center) {
        // bez tego mały tekst dziedziczy wysokość linii 24sp z motywu i litera ląduje na dole
        Text("E", color = Color.Black, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)))
    }
}

/** Wiersz utworu / elementu listy z menu (⋮) i buźką nastroju. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemRow(it: Item, page: PageState?, number: String? = null, showMood: Boolean = false, onClick: () -> Unit) {
    val playing = it.kind == Kind.Song && it.videoId != null && Playback.now?.videoId == it.videoId
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (playing) Brush.horizontalGradient(listOf(Accent.color.copy(alpha = 0.16f), Color.Transparent)) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                if (playing) EqBars(Accent.color, Playback.playing, size = 16.dp)
                else Text(number, color = Tx2, fontSize = 15.sp, fontFamily = Display)
            }
        } else Box {
            Thumb(it.thumb, 48.dp, it.round, kind = it.kind)
            if (playing) Box(Modifier.size(48.dp).clip(if (it.round) CircleShape else RoundedCornerShape(10.dp)).background(Color(0xA6000000)), contentAlignment = Alignment.Center) {
                EqBars(Accent.color, Playback.playing, size = 18.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it.title, color = if (it.grey) Tx3 else if (playing) Accent.color else Tx, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (it.explicit) ExplicitBadge()
                val mood = Moods.get(it.videoId)
                if (it.kind == Kind.Song && (mood >= 0 || showMood)) Face(mood, 16.dp, Modifier.padding(start = 6.dp), dim = mood < 0)
                if (it.kind == Kind.Song && Moods.isBest(it.videoId)) Face(Moods.BEST, 16.dp, Modifier.padding(start = 4.dp))
            }
            if (it.sub.isNotEmpty()) Text(it.sub, color = Tx2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (it.kind == Kind.Song) {
            if (Downloads.stateOf(it.videoId) == Downloads.DONE) Icon(Icons.Default.CheckCircle, null, tint = Accent.color, modifier = Modifier.padding(start = 6.dp).size(16.dp))
            it.dur?.let { d -> Text(d, color = Tx3, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp)) }
        }
        if (it.kind in listOf(Kind.Song, Kind.Album, Kind.Playlist, Kind.Artist)) Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.MoreVert, null, tint = Tx2) }
            ItemMenu(it, page, menu) { menu = false }
        }
    }
}

/** Karta (albumy, playlisty, wykonawcy w karuzelach). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemCard(it: Item, page: PageState?, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.width(156.dp).clip(RoundedCornerShape(18.dp)).combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(6.dp)) {
        Box {
            Thumb(it.art, 144.dp, it.round, 16.dp, px = 432, kind = it.kind)
            if (Playback.now?.videoId != null && Playback.now?.videoId == it.videoId)
                Box(Modifier.size(144.dp).clip(if (it.round) CircleShape else RoundedCornerShape(16.dp)).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    EqBars(Accent.color, Playback.playing, size = 34.dp)
                }
            ItemMenu(it, page, menu) { menu = false }
        }
        Spacer(Modifier.height(10.dp))
        Text(it.title, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (it.round) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
        Text(it.sub, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (it.round) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun CardRow(items: List<Item>, page: PageState?) {
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(items) { it -> ItemCard(it, page) { open(it, page) } }
    }
}

/** Domyślna akcja elementu: utwór gra, kontener się otwiera. */
fun open(it: Item, page: PageState?) {
    when (it.kind) {
        Kind.Song -> if (page != null) Playback.playItem(page, it) else Playback.startRadio(it)
        Kind.Header, Kind.More -> when {
            it.query != null -> Nav.go(Screen.Page(PageState.search(it.query!!, Yt.filters.indexOfFirst { f -> f.second == it.params }.coerceAtLeast(0))))
            it.browseId != null -> Nav.go(Screen.Page(PageState.browse(it.browseId!!, it.title, it.params)))
        }
        Kind.Info -> {}
        else -> it.browseId?.let { b -> Nav.go(Screen.Page(PageState.browse(b, it.title, it.params))) }
    }
}

private fun playContainer(it: Item, shuffle: Boolean, append: Boolean) {
    val b = it.browseId ?: return
    val p = PageState.browse(b, it.title, it.params)
    Nav.scope.launch {
        p.load(); p.loadAll()
        val s = p.songs()
        if (s.isEmpty()) return@launch
        if (append && Playback.queue.isNotEmpty()) { s.forEach { x -> Playback.addToQueue(x) }; Playback.say("Dodano ${s.size} utw. do kolejki") }
        else Playback.playAll(p, shuffle)
    }
}

@Composable
fun MenuEntry(text: String, icon: ImageVector? = null, mood: Int = -2, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, onClick = onClick, leadingIcon = {
        when {
            mood >= -1 -> Face(mood, 20.dp)
            icon != null -> Icon(icon, null, tint = Tx2)
        }
    })
}

@Composable
fun ItemMenu(it: Item, page: PageState?, expanded: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (it.kind == Kind.Song) {
            MenuEntry("Odtwórz następny", Icons.Default.SkipNext) { Playback.playNext(it); onDismiss() }
            MenuEntry("Dodaj do kolejki", Icons.AutoMirrored.Filled.PlaylistAdd) { Playback.addToQueue(it); onDismiss() }
            if (Auth.has) MenuEntry("Dodaj do playlisty", Icons.Default.LibraryAdd) { AddTo.open(listOf(it)); onDismiss() }
            MenuEntry("Radio utworu", Icons.Default.Radio) { Playback.startRadio(it); onDismiss() }
            if (Auth.has) {
                val liked = likeOf(it) == 1
                MenuEntry(if (liked) "Usuń z polubionych" else "Polub", if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder) {
                    toggleLike(it, scope); onDismiss()
                }
            }
            HorizontalDivider()
            val cm = Moods.get(it.videoId)
            for (k in Moods.indices) MenuEntry("Nastrój: " + Moods.name[k].lowercase() + if (cm == k) "  ✓" else "", mood = k) { Moods.set(it.videoId, k); onDismiss() }
            if (cm >= 0) MenuEntry("Usuń nastrój", Icons.Default.Close) { Moods.set(it.videoId, Moods.NONE); onDismiss() }
            // „Best" to dodatkowa kategoria — niezależnie od nastroju (np. wesoła i Best)
            val isBest = Moods.isBest(it.videoId)
            MenuEntry(if (isBest) "Best  ✓ (usuń)" else "Dodaj do Best", mood = Moods.BEST) { Moods.toggleBest(it.videoId); onDismiss() }
            HorizontalDivider()
            it.albumId?.let { a -> MenuEntry("Przejdź do albumu", Icons.Default.Album) { Nav.go(Screen.Page(PageState.browse(a, it.album ?: ""))); onDismiss() } }
            it.artistId?.let { a -> MenuEntry("Przejdź do wykonawcy", Icons.Default.Person) { Nav.go(Screen.Page(PageState.browse(a, it.sub))); onDismiss() } }
            if (Downloads.stateOf(it.videoId) == Downloads.DONE) MenuEntry("Usuń z pobranych", Icons.Default.Delete) { Downloads.remove(it.videoId!!); onDismiss() }
            else MenuEntry("Pobierz", Icons.Default.Download) { Downloads.download(it); Playback.say("Pobieranie: ${it.title}"); onDismiss() }
            // tylko we własnej playliście; usunięcie można cofnąć przez kilka sekund
            if (PlaylistEdit.canRemove(page, it)) MenuEntry("Usuń z playlisty", Icons.Default.RemoveCircleOutline) { PlaylistEdit.remove(page!!, it); onDismiss() }
        } else {
            if (it.kind != Kind.Artist) {
                MenuEntry("Odtwórz", Icons.Default.PlayArrow) { playContainer(it, false, false); onDismiss() }
                MenuEntry("Odtwórz losowo", Icons.Default.Shuffle) { playContainer(it, true, false); onDismiss() }
                MenuEntry("Dodaj do kolejki", Icons.AutoMirrored.Filled.PlaylistAdd) { playContainer(it, false, true); onDismiss() }
                if (Auth.has) MenuEntry("Dodaj do playlisty", Icons.Default.LibraryAdd) { AddTo.openContainer(it); onDismiss() }
            } else MenuEntry("Otwórz", Icons.Default.Person) { open(it, page); onDismiss() }
        }
        link(it)?.let { l ->
            MenuEntry("Udostępnij", Icons.Default.Share) {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, l), null)); onDismiss()
            }
        }
    }
}

fun link(it: Item): String? = when {
    it.videoId != null -> "${Yt.ORIGIN}/watch?v=${it.videoId}"
    it.browseId == null -> null
    it.browseId!!.startsWith("VL") -> "${Yt.ORIGIN}/playlist?list=${it.browseId!!.substring(2)}"
    it.browseId!!.startsWith("UC") -> "${Yt.ORIGIN}/channel/${it.browseId}"
    else -> "${Yt.ORIGIN}/browse/${it.browseId}"
}

fun toggleLike(it: Item, scope: kotlinx.coroutines.CoroutineScope) {
    val id = it.videoId ?: return
    if (!Auth.has) { Playback.say("Zaloguj się, aby polubić"); return }
    val like = likeOf(it) != 1
    Likes[id] = if (like) 1 else 2
    Playback.say(if (like) "Dodano do polubionych" else "Usunięto z polubionych")
    scope.launch { runCatching { Yt.rate(id, like) }.onFailure { _ -> Likes[id] = if (like) 2 else 1 } }
}

@Composable
fun SectionTitle(text: String, more: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 26.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.2).sp,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (more != null) TextLink("Więcej", onClick = more)
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableSafe(onClick: () -> Unit): Modifier = this.combinedClickable(onClick = onClick)

/**
 * Przyciski „Nocturne" — bez kapsuł i ramek.
 * Główna akcja: koło w kolorze akcentu z ikoną (jak przycisk odtwarzania w odtwarzaczu) i podpis obok.
 * Pozostałe: ikona w kolorze akcentu i sam tekst, bez tła.
 */
@Composable
fun Pill(text: String, icon: ImageVector?, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).combinedClickableSafe(onClick)
            .padding(start = if (primary) 2.dp else 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (primary) {
            PlayCircle(icon ?: Icons.Default.PlayArrow, 48.dp)
            Spacer(Modifier.width(12.dp))
            Text(text, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        } else {
            if (icon != null) { Icon(icon, null, tint = Accent.color, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

/** Koło w kolorze akcentu z ikoną i poświatą — jedyny „pełny" przycisk w aplikacji. */
@Composable
fun PlayCircle(icon: ImageVector, size: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier.size(size).shadow(size / 4, CircleShape, ambientColor = Accent.color, spotColor = Accent.color)
            .clip(CircleShape).background(Accent.color)
            .then(if (onClick != null) Modifier.combinedClickableSafe(onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Accent.on, modifier = Modifier.size(size * 0.54f))
    }
}

/** Zakładka-tekst (chipy, filtry): aktywna jasna i podkreślona akcentem, pozostałe przygaszone. */
@Composable
fun TextTab(text: String, selected: Boolean, onClick: () -> Unit) {
    val bar by animateFloatAsState(if (selected) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "tab")
    Column(Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(8.dp)).combinedClickableSafe(onClick).padding(horizontal = 2.dp, vertical = 6.dp)) {
        Text(text, color = if (selected) Tx else Tx3, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
        Spacer(Modifier.height(5.dp))
        Box(Modifier.fillMaxWidth(bar).height(3.dp).clip(CircleShape).background(Accent.color))
    }
}

/** Link tekstowy w kolorze akcentu ze strzałką („Więcej", „Pokaż wszystkie"). */
@Composable
fun TextLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(10.dp)).combinedClickableSafe(onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Accent.color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Accent.color, modifier = Modifier.size(18.dp))
    }
}

/**
 * Akcja obok dużego przycisku: ikona wyśrodkowana w pasie o wysokości [centerHeight] (np. średnicy
 * koła „Odtwórz"), podpis pod nim — środek ikony leży dokładnie na środku sąsiedniego koła.
 */
@Composable
fun SideAction(icon: ImageVector, label: String, centerHeight: Dp, tint: Color = Tx, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).combinedClickableSafe(onClick).semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(centerHeight).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        }
        Text(label, color = Tx2, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
    }
}

/**
 * „Szkło z okładki": rozmyta okładka grającego utworu pod przyciemnieniem w kolorze akcentu
 * i delikatnym połyskiem u góry. Zmienia się razem z utworem (płynne przejście).
 */
@Composable
fun ArtGlass(modifier: Modifier) {
    val art = Playback.now?.art
    Box(modifier) {
        androidx.compose.animation.Crossfade(art, animationSpec = androidx.compose.animation.core.tween(500), label = "artGlass") { u ->
            if (u != null) AsyncImage(sized(u, 160), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(26.dp), alpha = 0.95f)
        }
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Accent.color.copy(alpha = 0.34f), Color(0xA60D0F15), Color(0xBF0D0F15)))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f), 0.5f to Color.Transparent)))
    }
}

/** Akcja drugorzędna: sama ikona z podpisem pod spodem, bez tła i ramki. */
@Composable
fun RoundBtn(icon: ImageVector, tint: Color = Tx, label: String? = null, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).combinedClickableSafe(onClick).padding(horizontal = 10.dp, vertical = 6.dp)
        .semantics(mergeDescendants = true) { if (label != null) contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        if (label != null) {
            Spacer(Modifier.height(4.dp))
            Text(label, color = Tx2, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
