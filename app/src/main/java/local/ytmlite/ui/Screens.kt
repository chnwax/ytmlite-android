package local.ytmlite.ui

import androidx.core.content.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.ytmlite.data.Downloads
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback
import local.ytmlite.update.UpdateUi
import java.util.Calendar

// ---------------- bloki listy (karuzele kart, wiersze, nagłówki) ----------------

private sealed class Block {
    class H(val it: Item) : Block()
    class Cards(val items: List<Item>) : Block()
    class R(val it: Item, val num: String?) : Block()
}

private fun blocks(p: PageState): List<Block> {
    val out = ArrayList<Block>()
    val items = p.items.toList()
    var n = 0
    var i = 0
    // Przy filtrze nastrojów sugestie spod playlisty (bez setVideoId) są ukryte — nie grają i nie liczą się.
    val hideSuggestions = p.moodsOn && p.moodMask != 0 && items.any { it.kind == Kind.Song && it.setVideoId != null }
    while (i < items.size) {
        val it = items[i]
        if (hideSuggestions && it.kind == Kind.Song && it.setVideoId == null) { i++; continue }
        when {
            it.kind == Kind.Header -> { out.add(Block.H(it)); i++ }
            it.kind == Kind.More -> { out.add(Block.H(it)); i++ }
            it.card -> {
                val run = ArrayList<Item>()
                while (i < items.size && items[i].card && items[i].kind !in listOf(Kind.Header, Kind.More)) run.add(items[i++])
                out.add(Block.Cards(run))
            }
            else -> {
                if (it.kind == Kind.Song && p.moodsOn && p.moodMask != 0 && !Moods.match(it.videoId, p.moodMask)) { i++; continue }
                n++
                out.add(Block.R(it, if (p.isAlbum && it.kind == Kind.Song) (it.index ?: n.toString()) else null))
                i++
            }
        }
    }
    return out
}

private fun LazyListScope.pageBlocks(p: PageState, bl: List<Block>) {
    items(bl.size) { k ->
        when (val b = bl[k]) {
            is Block.H -> if (b.it.kind == Kind.More) {
                TextLink("Pokaż wszystkie", Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { open(b.it, p) }
            } else SectionTitle(b.it.title, if (b.it.browseId != null || b.it.query != null) ({ open(b.it, p) }) else null)
            is Block.Cards -> CardRow(b.items, p)
            is Block.R -> Box(Modifier.padding(horizontal = 8.dp)) { ItemRow(b.it, p, b.num, p.moodsOn) { open(b.it, p) } }
        }
    }
}

@Composable
private fun LoadMore(p: PageState, state: androidx.compose.foundation.lazy.LazyListState) {
    LaunchedEffect(p, state) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (p.hasMore && !p.loading && last >= total - 6) p.load(true) }
    }
}

@Composable
private fun Status(p: PageState) {
    when {
        p.loading && p.items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent.color) }
        p.error != null && p.items.isEmpty() -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Błąd: ${p.error}", color = Tx2, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            val scope = rememberCoroutineScope()
            Pill("Spróbuj ponownie", null, true) { scope.launch { p.load() } }
        }
        p.loaded && p.items.isEmpty() -> Text(if (PageState.needsLogin(p)) "Zaloguj się w Bibliotece, aby zobaczyć tę stronę." else "Nic tu nie ma.",
            color = Tx2, modifier = Modifier.padding(24.dp))
    }
}

// ---------------- Główna ----------------

@Composable
fun HomeScreen() {
    val p = Nav.home
    LaunchedEffect(p) { if (!p.loaded && !p.loading) p.load() }
    val state = rememberLazyListState()
    LoadMore(p, state)
    val bl = blocks(p)
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = bottomPad()), modifier = Modifier.fillMaxSize()) {
        item {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val g = if (h in 5..17) "Dzień dobry" else "Dobry wieczór"
            Column(Modifier.statusBarsPadding().padding(start = 18.dp, top = 22.dp, end = 18.dp)) {
                Text(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.forLanguageTag("pl-PL")).format(java.util.Date()).uppercase(java.util.Locale.forLanguageTag("pl-PL")),
                    color = Accent.color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Spacer(Modifier.height(6.dp))
                Text(if (Library.account != null) "$g," else g, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp)
                Library.account?.let { a ->
                    Text(a, color = Accent.color, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp,
                        letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Na samej górze własne playlisty (z Biblioteki), dopiero niżej propozycje YouTube.
        if (Auth.has && Library.playlists.isNotEmpty()) item {
            SectionTitle("Twoje playlisty")
            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                item { LikedCard() }
                items(Library.playlists.toList()) { pl -> ItemCard(pl, null) { open(pl, null) } }
            }
        }
        if (p.chips.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                p.chips.forEachIndexed { k, c ->
                    val sel = p.chipSel == k
                    TextTab(c.text, sel) {
                        val np = if (sel) PageState.browse("FEmusic_home", "Główna") else PageState.browse(c.browseId, "Główna", c.params)
                        np.fixedTitle = true; np.chips = p.chips; np.chipSel = if (sel) -1 else k
                        Nav.home = np
                        Nav.scope.launch { np.load() }
                    }
                }
            }
        }
        item { Status(p) }
        pageBlocks(p, bl)
    }
}

/** Karta „Polubione" na początku listy playlist: gradient w kolorze akcentu z serduszkiem. */
@Composable
private fun LikedCard() {
    Column(Modifier.width(156.dp).clip(RoundedCornerShape(18.dp))
        .combinedClickableSafe { Nav.go(Screen.Page(PageState.browse("VLLM", "Polubione"))) }.padding(6.dp)) {
        Box(Modifier.size(144.dp).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Accent.color, Accent.color.copy(alpha = 0.45f), Color(0xFF15171D)))),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Favorite, null, tint = Accent.on, modifier = Modifier.size(52.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("Polubione", color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
        Text("Twoje polubione utwory", color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------- Szukaj ----------------

object SearchState {
    var q by mutableStateOf("")
    var page by mutableStateOf<PageState?>(null)
    val sugg = mutableStateListOf<String>()

    /** Ostatnie wyszukiwania — lokalnie, widoczne przy pustym polu (podpowiedzi YouTube wymagają tekstu). */
    val recent = mutableStateListOf<String>()
    private var prefs: android.content.SharedPreferences? = null

    fun init(ctx: android.content.Context) {
        prefs = ctx.getSharedPreferences("search", android.content.Context.MODE_PRIVATE)
        runCatching {
            val a = org.json.JSONArray(prefs?.getString("recent", "[]"))
            recent.clear(); for (k in 0 until a.length()) recent.add(a.getString(k))
        }
    }

    fun remember(query: String) {
        recent.removeAll { it.equals(query, ignoreCase = true) }
        recent.add(0, query)
        while (recent.size > 12) recent.removeAt(recent.size - 1)
        save()
    }

    fun forget(query: String) { recent.remove(query); save() }
    fun clearRecent() { recent.clear(); save() }
    private fun save() { prefs?.edit { putString("recent", org.json.JSONArray(recent.toList()).toString()) } }
}

@Composable
fun SearchScreen() {
    val kb = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(SearchState.page == null) }
    fun submit(q: String) {
        if (q.isBlank()) return
        SearchState.q = q; typing = false; kb?.hide()
        SearchState.remember(q.trim())
        val p = PageState.search(q.trim(), 0)
        SearchState.page = p
        Nav.scope.launch { p.load() }
    }
    LaunchedEffect(SearchState.q, typing) {
        if (!typing || SearchState.q.length < 2) { SearchState.sugg.clear(); return@LaunchedEffect }
        delay(220)
        runCatching { Yt.suggest(SearchState.q) }.onSuccess { SearchState.sugg.clear(); SearchState.sugg.addAll(it) }
    }
    LaunchedEffect(Unit) { if (SearchState.page == null) focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        Text("Szukaj", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.5).sp,
            modifier = Modifier.statusBarsPadding().padding(start = 18.dp, top = 22.dp, end = 18.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        ArtGlass(Modifier.matchParentSize().clip(RoundedCornerShape(50)))
        TextField(
            value = SearchState.q, onValueChange = { SearchState.q = it; typing = true },
            placeholder = { Text("Utwory, albumy, wykonawcy", color = Tx2, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Tx) },
            trailingIcon = { if (SearchState.q.isNotEmpty()) IconButton(onClick = { SearchState.q = ""; typing = true; focus.requestFocus() }) { Icon(Icons.Default.Close, null, tint = Tx2) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(SearchState.q) }),
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent.color,
                focusedPlaceholderColor = Tx2, unfocusedPlaceholderColor = Tx2),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        }
        val p = SearchState.page
        if (typing && SearchState.q.isBlank() && SearchState.recent.isNotEmpty()) {
            LazyColumn(contentPadding = PaddingValues(bottom = bottomPad())) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("OSTATNIE WYSZUKIWANIA", color = Tx2, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
                        Text("Wyczyść", color = Tx2, fontSize = 13.sp, modifier = Modifier.combinedClickableSafe { SearchState.clearRecent() }.padding(12.dp))
                    }
                }
                items(SearchState.recent.toList()) { s ->
                    Row(Modifier.fillMaxWidth().combinedClickableSafe { submit(s) }.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, null, tint = Tx3, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(16.dp))
                        Text(s, color = Tx, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { SearchState.forget(s) }) { Icon(Icons.Default.Close, "Usuń z historii", tint = Tx3, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        } else if (typing && SearchState.sugg.isNotEmpty()) {
            LazyColumn(contentPadding = PaddingValues(bottom = bottomPad())) {
                items(SearchState.sugg) { s ->
                    Row(Modifier.fillMaxWidth().combinedClickableSafe { submit(s) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, null, tint = Tx3, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(16.dp))
                        Text(s, color = Tx, fontSize = 16.sp)
                    }
                }
            }
        } else if (p != null) ResultsList(p)
    }
}

@Composable
private fun FilterChips(p: PageState) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Yt.filters.forEachIndexed { k, f ->
            val sel = p.filter == k
            TextTab(f.first, sel) {
                if (!sel) { val np = PageState.search(p.query!!, k); if (SearchState.page === p) SearchState.page = np else Nav.replace(Screen.Page(np)); Nav.scope.launch { np.load() } }
            }
        }
    }
}

@Composable
private fun ResultsList(p: PageState) {
    val state = rememberLazyListState()
    LoadMore(p, state)
    val bl = blocks(p)
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = bottomPad()), modifier = Modifier.fillMaxSize()) {
        item { FilterChips(p) }
        item { Status(p) }
        pageBlocks(p, bl)
    }
}

// ---------------- strona: playlista / album / wykonawca ----------------

@Composable
fun PageScreen(p: PageState) {
    LaunchedEffect(p.browseId) { if (p.moodsOn) Moods.syncIfStale() }
    LaunchedEffect(p) { if (!p.loaded && !p.loading) p.load() }
    if (p.query != null && SearchState.page !== p) {
        Column(Modifier.fillMaxSize()) {
            TopBar(p.title)
            ResultsList(p)
        }
        return
    }
    val state = rememberLazyListState()
    LoadMore(p, state)
    val bl = blocks(p)
    val songs = p.items.any { it.kind == Kind.Song }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = bottomPad()), modifier = Modifier.fillMaxSize()) {
            item {
                when {
                    p.banner != null -> ArtistHeader(p)
                    p.bigHeader -> CollectionHeader(p, songs)
                    else -> Text(p.title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.4).sp,
                        modifier = Modifier.statusBarsPadding().padding(start = 68.dp, top = 14.dp, end = 16.dp, bottom = 8.dp))
                }
            }
            if (p.moodsOn && songs) item { MoodRow(p) }
            item { Status(p) }
            pageBlocks(p, bl)
            if (p.loading && p.items.isNotEmpty()) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = Accent.color) } }
        }
        IconButton(onClick = { Nav.back() }, modifier = Modifier.statusBarsPadding().padding(6.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = Color.White)
        }
        // Udostępnianie w rogu, żeby rząd akcji pod tytułem był symetryczny wokół „Odtwórz".
        val shareCtx = LocalContext.current
        if (p.bigHeader && p.banner == null) p.browseId?.let { b ->
            IconButton(onClick = {
                link(Item(Kind.Playlist).also { it.browseId = b })?.let { l ->
                    shareCtx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, l), null))
                }
            }, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(6.dp)) {
                Icon(Icons.Default.Share, "Udostępnij", tint = Color.White)
            }
        }
    }
}

@Composable
private fun TopBar(title: String) {
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = Tx) }
        Spacer(Modifier.width(12.dp))
        Text(title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CollectionHeader(p: PageState, songs: Boolean) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Thumb(p.thumb, 236.dp, false, 22.dp, px = 708, kind = if (p.isAlbum) Kind.Album else Kind.Playlist,
            modifier = Modifier.shadow(36.dp, RoundedCornerShape(22.dp), ambientColor = Accent.color, spotColor = Accent.color))
        Spacer(Modifier.height(20.dp))
        Text(if (p.isAlbum) "ALBUM" else "PLAYLISTA", color = Accent.color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Spacer(Modifier.height(6.dp))
        Text(p.title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 31.sp, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        Text(p.sub, color = Tx2, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        // Symetrycznie: Pobierz · Odtwórz · Losowo; środki ikon na wysokości środka koła (podpisy pod spodem).
        if (songs) Row(Modifier.padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
                if (p.browseId?.let { it.startsWith("VL") || it.startsWith("MPRE") } == true) {
                    val all = p.ownSongs().all { Downloads.stateOf(it.videoId) == Downloads.DONE } && !p.hasMore
                    SideAction(if (all) Icons.Default.DownloadDone else Icons.Default.Download, if (all) "Pobrane" else "Pobierz", 66.dp, tint = if (all) Accent.color else Tx) {
                        Nav.scope.launch { if (p.hasMore) p.loadAll(); p.ownSongs().forEach { Downloads.download(it) }; Playback.say("Pobieranie: ${p.title}") }
                    }
                }
            }
            PlayCircle(Icons.Default.PlayArrow, 66.dp, Modifier.semantics { contentDescription = "Odtwórz" }) { Playback.playAll(p, false) }
            Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
                SideAction(Icons.Default.Shuffle, "Losowo", 66.dp) { Playback.playAll(p, true) }
            }
        } else Spacer(Modifier.height(12.dp))
        if (songs && Auth.has) TextLink("+ Dodaj wszystkie do playlisty", Modifier.padding(top = 4.dp)) {
            Nav.scope.launch { if (p.hasMore) p.loadAll(); AddTo.open(p.ownSongs(), p.title) }
        }
    }
}

@Composable
private fun ArtistHeader(p: PageState) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f)) {
        AsyncImage(sized(p.banner, 1080), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x8C000000), Color.Transparent, Color(0x33000000), Bg.copy(alpha = 0.92f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
            Text("WYKONAWCA", color = Accent.color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(4.dp))
            Text(p.title, color = Color.White, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp,
                letterSpacing = (-0.6).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.sub.isNotEmpty()) Text(p.sub, color = Tx2, fontSize = 13.sp)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Losowo", Icons.Default.Shuffle, true) { p.shuffleId?.let { Playback.startWatch(it, "Losowo: ${p.title}") } ?: Playback.playAll(p, true) }
                p.radioId?.let { r -> Pill("Radio", Icons.Default.Radio) { Playback.startWatch(r, "Radio: ${p.title}") } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodRow(p: PageState) {
    val songs = p.ownSongs() // liczniki nastrojów bez sekcji „Sugerowane"
    // nastroje 0..2 i „Best" (3) liczone niezależnie — utwór wesoły i Best liczy się w obu
    val cnt = IntArray(4)
    for (s in songs) { val m = Moods.get(s.videoId); if (m >= 0) cnt[m]++; if (Moods.isBest(s.videoId)) cnt[Moods.BEST]++ }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        // Filtr nastrojów: buźki z licznikiem; zaznaczona świeci kolorem nastroju i ma kreskę pod spodem.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            for (k in 0..Moods.BEST) {
                val on = p.moodMask and (1 shl k) != 0
                val col = Moods.color[k]
                Column(Modifier.clip(RoundedCornerShape(14.dp)).combinedClickableSafe {
                    p.moodMask = p.moodMask xor (1 shl k)
                    Moods.setSel(p.browseId, p.moodMask)
                    if (p.moodMask != 0 && p.hasMore) Nav.scope.launch { p.loadAll() }
                }.padding(horizontal = 6.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Face(k, 30.dp, dim = !on && p.moodMask != 0)
                    Spacer(Modifier.height(6.dp))
                    Text(Moods.plural[k] + " " + cnt[k] + if (p.hasMore) "+" else "",
                        color = if (on) Tx else Tx2, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.width(if (on) 18.dp else 0.dp).height(3.dp).clip(CircleShape).background(col))
                }
            }
            RoundBtn(Icons.AutoMirrored.Filled.Label, tint = Accent.color, label = if (Playback.tagMode) "Oznaczanie…" else "Oznaczaj") { Playback.startTagging(p) }
        }
        if (p.moodMask != 0) Text("Odtwarzane są tylko zaznaczone nastroje: ${songs.count { Moods.match(it.videoId, p.moodMask) }} utw.",
            color = Tx2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        if (Moods.syncing) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Sync, null, tint = Tx3, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
            Text("Synchronizacja nastrojów z kontem…", color = Tx3, fontSize = 12.sp)
        } else Moods.syncError?.let { err ->
            // Wcześniej błąd synchronizacji był zapisywany, ale nigdzie niepokazywany.
            Text("Nastroje niezsynchronizowane: $err", color = Tx3, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        }
    }
}

// ---------------- Biblioteka ----------------

object Library {
    var account by mutableStateOf<String?>(null)
    var photo by mutableStateOf<String?>(null)
    val playlists = mutableStateListOf<Item>()
    var loading by mutableStateOf(false)

    fun load() {
        if (!Auth.has) return
        Nav.scope.launch {
            loading = true
            runCatching {
                val r = Yt.fetch("browse", Yt.browseBody("FEmusic_liked_playlists"))
                playlists.clear()
                playlists.addAll(r.items.filter { it.kind == Kind.Playlist && it.browseId != null && it.browseId != "VLLM" })
            }
            runCatching { val a = Yt.account(); account = a.account; photo = a.accountPhoto }
            loading = false
        }
    }
}

@Composable
fun LibraryScreen() {
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPad()), modifier = Modifier.fillMaxSize()) {
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Biblioteka", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.5).sp, modifier = Modifier.weight(1f))
                if (Auth.has) Thumb(Library.photo, 40.dp, true, modifier = Modifier.border(2.dp, Accent.color, CircleShape))
            }
        }
        if (!Auth.has) item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .glass(RoundedCornerShape(24.dp), Accent.color.copy(alpha = 0.10f)).padding(22.dp)) {
                Text("Zaloguj się do YouTube Music", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("Polubione, playlisty, historia, nastroje wspólne z komputerem.", color = Tx2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
                Pill("Zaloguj się", null, true) { Nav.go(Screen.Login) }
            }
        }
        item {
            val ctx = LocalContext.current
            val tiles = listOf(
                Triple("Polubione", Icons.Default.Favorite) { Nav.go(Screen.Page(PageState.browse("VLLM", "Polubione"))) },
                Triple("Albumy", Icons.Default.Album) { Nav.go(Screen.Page(PageState.browse("FEmusic_liked_albums", "Albumy").also { it.fixedTitle = true })) },
                Triple("Wykonawcy", Icons.Default.People) { Nav.go(Screen.Page(PageState.browse("FEmusic_library_corpus_track_artists", "Wykonawcy").also { it.fixedTitle = true })) },
                Triple("Historia", Icons.Default.History) { Nav.go(Screen.Page(PageState.browse("FEmusic_history", "Historia").also { it.fixedTitle = true })) },
                Triple("Pobrane", Icons.Default.DownloadDone) { Nav.go(Screen.Downloads) },
                Triple("Kolejka", Icons.AutoMirrored.Filled.QueueMusic) { if (Playback.now != null) { Nav.playerTab = 0; Nav.playerOpen = true; Nav.sheet = true } },
                Triple("Aktualizacje", Icons.Default.SystemUpdate) { UpdateUi.checkNow(ctx) { Playback.say(it) } },
            )
            Column(Modifier.padding(horizontal = 8.dp)) {
                tiles.forEach { (t, ic, act) -> Tile(t, ic, Modifier.fillMaxWidth(), act) }
            }
        }
        if (Library.playlists.isNotEmpty()) {
            item { SectionTitle("Playlisty") }
            items(Library.playlists) { pl -> Box(Modifier.padding(horizontal = 8.dp)) { ItemRow(pl, null) { open(pl, null) } } }
        }
        if (Auth.has) item {
            var confirm by remember { mutableStateOf(false) }
            Row(Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp))
                .combinedClickableSafe { confirm = true }
                .padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Tx3)
                Spacer(Modifier.width(12.dp))
                Text("Wyloguj (${Library.account ?: "konto Google"})", color = Tx2)
            }
            // Wylogowanie kasuje sesję i lokalne nastroje — jedno przypadkowe dotknięcie nie powinno tego robić.
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                containerColor = Color(0xFF16181E),
                titleContentColor = Tx,
                textContentColor = Tx2,
                title = { Text("Wylogować się?") },
                text = { Text("Biblioteka i nastroje znikną z telefonu do ponownego zalogowania. Pobrane utwory zostają.") },
                confirmButton = { TextButton(onClick = { confirm = false; signOut() }) { Text("Wyloguj", color = Color(0xFFFF8A80)) } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Anuluj", color = Tx) } },
            )
        }
    }
}

private fun signOut() {
    Auth.clear()
    Moods.reset()
    Library.account = null
    Library.photo = null
    Library.playlists.clear()
    Nav.home = PageState.browse("FEmusic_home", "Główna").also { it.fixedTitle = true }
    Playback.say("Wylogowano")
}

@Composable
private fun Tile(title: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    // Wiersz biblioteki: ikona w kolorze akcentu, tytuł szeryfem, strzałka — bez kafla i ramki.
    Row(modifier.clip(RoundedCornerShape(16.dp)).combinedClickableSafe(onClick).padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent.color, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Text(title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Tx3, modifier = Modifier.size(22.dp))
    }
}

// ---------------- Pobrane ----------------

@Composable
fun DownloadsScreen() {
    val items = remember(Downloads.version) { Downloads.items() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Pobrane")
        if (items.isEmpty()) Column(Modifier.fillMaxWidth().padding(16.dp).glass(RoundedCornerShape(24.dp)).padding(22.dp)) {
            Icon(Icons.Default.Download, null, tint = Accent.color, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(12.dp))
            Text("Nic jeszcze nie pobrano", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Użyj „Pobierz” w menu utworu albo na stronie playlisty.", color = Tx2, modifier = Modifier.padding(top = 6.dp))
        }
        else {
            Text("${items.size} utw. offline", color = Tx2, fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, bottom = 10.dp))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Odtwórz", Icons.Default.PlayArrow, true) { Playback.setQueue(items, 0, null) }
                Pill("Losowo", Icons.Default.Shuffle) { Playback.setShuffleEnabled(true); Playback.setQueue(items, items.indices.random(), null) }
            }
            LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomPad())) {
                items(items.size) { k -> ItemRow(items[k], null) { Playback.setQueue(items, k, null) } }
            }
        }
    }
}
