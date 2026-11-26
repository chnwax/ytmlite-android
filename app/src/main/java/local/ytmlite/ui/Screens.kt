package local.ytmlite.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
    while (i < items.size) {
        val it = items[i]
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
                Text("Pokaż wszystkie  ›", color = Tx2, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(16.dp, 8.dp)
                    .clip(RoundedCornerShape(50)).background(Glass).combinedClickableSafe { open(b.it, p) }.padding(14.dp, 8.dp))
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
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val g = if (h in 5..17) "Dzień dobry" else "Dobry wieczór"
            Text(if (Library.account != null) "$g, ${Library.account}" else g, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp,
                modifier = Modifier.statusBarsPadding().padding(start = 16.dp, top = 18.dp, end = 16.dp))
        }
        if (p.chips.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                p.chips.forEachIndexed { k, c ->
                    val sel = p.chipSel == k
                    Text(c.text, color = if (sel) Color.Black else Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Glass)
                            .combinedClickableSafe {
                                val np = if (sel) PageState.browse("FEmusic_home", "Główna") else PageState.browse(c.browseId, "Główna", c.params)
                                np.fixedTitle = true; np.chips = p.chips; np.chipSel = if (sel) -1 else k
                                Nav.home = np
                                Nav.scope.launch { np.load() }
                            }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        item { Status(p) }
        pageBlocks(p, bl)
    }
}

// ---------------- Szukaj ----------------

object SearchState {
    var q by mutableStateOf("")
    var page by mutableStateOf<PageState?>(null)
    val sugg = mutableStateListOf<String>()
}

@Composable
fun SearchScreen() {
    val kb = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(SearchState.page == null) }
    fun submit(q: String) {
        if (q.isBlank()) return
        SearchState.q = q; typing = false; kb?.hide()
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
        TextField(
            value = SearchState.q, onValueChange = { SearchState.q = it; typing = true },
            placeholder = { Text("Szukaj utworów, albumów, wykonawców", color = Tx3) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Tx2) },
            trailingIcon = { if (SearchState.q.isNotEmpty()) IconButton(onClick = { SearchState.q = ""; typing = true; focus.requestFocus() }) { Icon(Icons.Default.Close, null, tint = Tx2) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(SearchState.q) }),
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(focusedContainerColor = Color(0x26FFFFFF), unfocusedContainerColor = Color(0x1AFFFFFF),
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent.color),
            modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(12.dp).focusRequester(focus),
        )
        val p = SearchState.page
        if (typing && SearchState.sugg.isNotEmpty()) {
            LazyColumn {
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
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Yt.filters.forEachIndexed { k, f ->
            val sel = p.filter == k
            Text(f.first, color = if (sel) Color.Black else Tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Glass)
                    .combinedClickableSafe {
                        if (!sel) { val np = PageState.search(p.query!!, k); if (SearchState.page === p) SearchState.page = np else Nav.replace(Screen.Page(np)); Nav.scope.launch { np.load() } }
                    }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun ResultsList(p: PageState) {
    val state = rememberLazyListState()
    LoadMore(p, state)
    val bl = blocks(p)
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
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
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            item {
                when {
                    p.banner != null -> ArtistHeader(p)
                    p.bigHeader -> CollectionHeader(p, songs)
                    else -> Text(p.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp,
                        modifier = Modifier.statusBarsPadding().padding(start = 64.dp, top = 14.dp, end = 16.dp, bottom = 8.dp))
                }
            }
            if (p.moodsOn && songs) item { MoodRow(p) }
            item { Status(p) }
            pageBlocks(p, bl)
            if (p.loading && p.items.isNotEmpty()) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = Accent.color) } }
        }
        IconButton(onClick = { Nav.back() }, modifier = Modifier.statusBarsPadding().padding(8.dp).clip(CircleShape).background(Color(0x55000000))) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
        }
    }
}

@Composable
private fun TopBar(title: String) {
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Tx) }
        Text(title, color = Tx, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CollectionHeader(p: PageState, songs: Boolean) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Thumb(p.thumb, 220.dp, false, 14.dp, px = 660, kind = if (p.isAlbum) Kind.Album else Kind.Playlist)
        Spacer(Modifier.height(16.dp))
        Text(p.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        Text(p.sub, color = Tx2, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.browseId?.let { it.startsWith("VL") || it.startsWith("MPRE") } == true) {
                val all = songs && p.songs().all { Downloads.stateOf(it.videoId) == Downloads.DONE } && !p.hasMore
                RoundBtn(if (all) Icons.Default.DownloadDone else Icons.Default.Download, tint = if (all) Accent.color else Tx) {
                    Nav.scope.launch { if (p.hasMore) p.loadAll(); p.songs().forEach { Downloads.download(it) }; Playback.say("Pobieranie: ${p.title}") }
                }
            }
            if (songs) Pill("Odtwórz", Icons.Default.PlayArrow, true) { Playback.playAll(p, false) }
            if (songs) RoundBtn(Icons.Default.Shuffle) { Playback.playAll(p, true) }
            p.browseId?.let { b ->
                RoundBtn(Icons.Default.Share) {
                    link(Item(Kind.Playlist).also { it.browseId = b })?.let { l ->
                        ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, l), null))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistHeader(p: PageState) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f)) {
        AsyncImage(sized(p.banner, 1080), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33000000), Bg.copy(alpha = 0.92f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text("WYKONAWCA", color = Tx2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(p.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 34.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.sub.isNotEmpty()) Text(p.sub, color = Tx2, fontSize = 13.sp)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Losowo", Icons.Default.Shuffle, true) { p.shuffleId?.let { Playback.startWatch(it, "Losowo: ${p.title}") } ?: Playback.playAll(p, true) }
                p.radioId?.let { r -> Pill("Radio", Icons.Default.Radio) { Playback.startWatch(r, "Radio: ${p.title}") } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodRow(p: PageState) {
    val songs = p.songs()
    val cnt = IntArray(4)
    for (s in songs) { val m = Moods.get(s.videoId); cnt[if (m < 0) 3 else m]++ }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in 0..3) {
                val on = p.moodMask and (1 shl k) != 0
                val col = if (k < 3) Moods.color[k] else Tx2
                Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) col.copy(alpha = 0.28f) else Glass)
                    .border(if (on) 1.5.dp else 0.dp, if (on) col else Color.Transparent, RoundedCornerShape(50))
                    .combinedClickableSafe {
                        p.moodMask = p.moodMask xor (1 shl k)
                        Moods.setSel(p.browseId, p.moodMask)
                        if (p.moodMask != 0 && p.hasMore) Nav.scope.launch { p.loadAll() }
                    }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (k < 3) { Face(k, 18.dp); Spacer(Modifier.width(6.dp)) }
                    Text((if (k < 3) Moods.plural[k] else "Bez nastroju") + "  " + cnt[k] + if (p.hasMore) "+" else "", color = Tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(Modifier.clip(RoundedCornerShape(50)).background(Glass).combinedClickableSafe { Playback.startTagging(p) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.Label, null, tint = Tx, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (Playback.tagMode) "Oznaczanie…" else "Oznaczaj szybko", color = Tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (p.moodMask != 0) Text("Odtwarzane są tylko zaznaczone nastroje: ${songs.count { Moods.match(it.videoId, p.moodMask) }} utw.",
            color = Tx2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        if (Moods.syncing) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Sync, null, tint = Tx3, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
            Text("Synchronizacja nastrojów z kontem…", color = Tx3, fontSize = 12.sp)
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Biblioteka", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp, modifier = Modifier.weight(1f))
                if (Auth.has) Thumb(Library.photo, 36.dp, true)
            }
        }
        if (!Auth.has) item {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Glass).padding(20.dp)) {
                Text("Zaloguj się do YouTube Music", color = Tx, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Polubione, playlisty, historia, nastroje wspólne z komputerem.", color = Tx2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
                Pill("Zaloguj się", null, true) { Nav.go(Screen.Login) }
            }
        }
        item {
            val tiles = listOf(
                Triple("Polubione", Icons.Default.Favorite) { Nav.go(Screen.Page(PageState.browse("VLLM", "Polubione"))) },
                Triple("Albumy", Icons.Default.Album) { Nav.go(Screen.Page(PageState.browse("FEmusic_liked_albums", "Albumy").also { it.fixedTitle = true })) },
                Triple("Wykonawcy", Icons.Default.People) { Nav.go(Screen.Page(PageState.browse("FEmusic_library_corpus_track_artists", "Wykonawcy").also { it.fixedTitle = true })) },
                Triple("Historia", Icons.Default.History) { Nav.go(Screen.Page(PageState.browse("FEmusic_history", "Historia").also { it.fixedTitle = true })) },
                Triple("Pobrane", Icons.Default.DownloadDone) { Nav.go(Screen.Downloads) },
                Triple("Kolejka", Icons.AutoMirrored.Filled.QueueMusic) { if (Playback.now != null) { Nav.playerTab = 0; Nav.playerOpen = true; Nav.sheet = true } },
            )
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (t, ic, act) -> Tile(t, ic, Modifier.weight(1f), act) }
                    }
                }
            }
        }
        if (Library.playlists.isNotEmpty()) {
            item { SectionTitle("Playlisty") }
            items(Library.playlists) { pl -> Box(Modifier.padding(horizontal = 8.dp)) { ItemRow(pl, null) { open(pl, null) } } }
        }
        if (Auth.has) item {
            Row(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(12.dp)).background(Glass)
                .combinedClickableSafe { Auth.clear(); Library.account = null; Library.playlists.clear(); Moods.map.clear(); Nav.home = PageState.browse("FEmusic_home", "Główna").also { it.fixedTitle = true } }
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Tx2)
                Spacer(Modifier.width(12.dp))
                Text("Wyloguj (${Library.account ?: "konto Google"})", color = Tx2)
            }
        }
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(Glass).combinedClickableSafe(onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent.color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

// ---------------- Pobrane ----------------

@Composable
fun DownloadsScreen() {
    val items = remember(Downloads.version) { Downloads.items() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Pobrane")
        if (items.isEmpty()) Text("Nic jeszcze nie pobrano – użyj „Pobierz” w menu utworu albo na stronie playlisty.", color = Tx2, modifier = Modifier.padding(24.dp))
        else {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Odtwórz", Icons.Default.PlayArrow, true) { Playback.setQueue(items, 0, null) }
                Pill("Losowo", Icons.Default.Shuffle) { Playback.shuffle = true; Playback.setQueue(items, items.indices.random(), null) }
            }
            LazyColumn(contentPadding = PaddingValues(8.dp)) {
                items(items.size) { k -> ItemRow(items[k], null) { Playback.setQueue(items, k, null) } }
            }
        }
    }
}
