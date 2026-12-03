package local.ytmlite.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import local.ytmlite.data.Moods
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback

/**
 * „Dodaj do playlisty”: arkusz z własnymi playlistami konta (lista z YouTube, ✓ = utwór już tam jest)
 * i tworzeniem nowej playlisty. Działa dla jednego utworu, albumu/playlisty i całej kolejki.
 * Playlisty nastrojów są ukryte – nimi zarządza oznaczanie nastrojów.
 */
object AddTo {
    var songs by mutableStateOf<List<Item>?>(null)
        private set
    var label by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    val options = mutableStateListOf<Yt.PlOption>()

    fun open(items: List<Item>, what: String? = null) {
        val s = items.filter { it.kind == Kind.Song && it.videoId != null }.distinctBy { it.videoId }
        if (s.isEmpty()) { Playback.say("Brak utworów do dodania"); return }
        label = what ?: if (s.size == 1) s[0].title else "${s.size} utw."
        songs = s
        load()
    }

    /** Album / playlista z karty: najpierw wczytuje wszystkie utwory. */
    fun openContainer(it: Item) {
        val b = it.browseId ?: return
        val p = PageState.browse(b, it.title, it.params)
        Nav.scope.launch {
            Playback.say("Wczytywanie: ${it.title}")
            p.load(); p.loadAll()
            open(p.songs(), it.title)
        }
    }

    private fun load() {
        options.clear(); error = null; loading = true
        val first = songs?.singleOrNull()?.videoId
        Nav.scope.launch {
            runCatching { Yt.addToPlaylistOptions(first ?: songs?.firstOrNull()?.videoId) }
                .onSuccess { l ->
                    // przy wielu utworach "✓" nic nie znaczy (sprawdzany jest tylko pierwszy)
                    options.addAll(l.filter { Moods.categoryOf(it.title) == Moods.NONE }
                        .map { if (first == null && it.contains) Yt.PlOption(it.id, it.title, false, it.thumb, it.count) else it })
                }
                .onFailure { e -> error = e.message ?: "Błąd połączenia" }
            loading = false
        }
    }

    fun close() { songs = null }

    fun addTo(o: Yt.PlOption) {
        val ids = songs?.mapNotNull { it.videoId } ?: return
        if (o.contains) { Playback.say("Już jest w: ${o.title}"); return }
        close()
        Nav.scope.launch {
            // "Polubione" (LM) to nie zwykła playlista – dodanie = polubienie
            runCatching { if (o.id == "LM") { ids.forEach { Yt.rate(it, true) }; ids.size } else Yt.playlistAddMany(o.id, ids) }
                .onSuccess { n ->
                    Playback.say(when {
                        n == 0 && ids.size == 1 -> "Już jest w: ${o.title}"
                        n == 0 -> "Wszystkie już są w: ${o.title}"
                        ids.size == 1 -> "Dodano do: ${o.title}"
                        n < ids.size -> "Dodano $n utw. do: ${o.title} (reszta już tam była)"
                        else -> "Dodano $n utw. do: ${o.title}"
                    })
                    Library.load()
                }
                .onFailure { e -> Playback.say("Nie udało się dodać: " + (e.message ?: "błąd połączenia")) }
        }
    }

    fun create(title: String, privacy: String) {
        val ids = songs?.mapNotNull { it.videoId } ?: return
        if (title.isBlank()) return
        close()
        Nav.scope.launch {
            runCatching { Yt.createPlaylistWith(title.trim(), privacy, ids) }
                .onSuccess { id ->
                    if (id == null) Playback.say("Nie udało się utworzyć playlisty")
                    else { Playback.say("Utworzono: ${title.trim()}"); Library.load() }
                }
                .onFailure { e -> Playback.say("Nie udało się utworzyć: " + (e.message ?: "błąd połączenia")) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet() {
    if (AddTo.songs == null) return
    val st = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { AddTo.close() }, sheetState = st, containerColor = Bg,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.75f).navigationBarsPadding()) {
            Text("Dodaj do playlisty", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp))
            Text(AddTo.label, color = Tx2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 2.dp, bottom = 12.dp))
            if (creating) NewPlaylistForm { creating = false }
            else OptionRow(Icons.Default.Add, "Nowa playlista", accent = true) { creating = true }
            when {
                AddTo.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent.color, modifier = Modifier.size(32.dp))
                }
                AddTo.error != null -> Text("Nie udało się pobrać playlist: ${AddTo.error}", color = Tx2, modifier = Modifier.padding(22.dp))
                AddTo.options.isEmpty() -> Text("Nie masz jeszcze własnych playlist – utwórz nową.", color = Tx2, modifier = Modifier.padding(22.dp))
                else -> LazyColumn(Modifier.fillMaxWidth()) {
                    items(AddTo.options, key = { it.id }) { o ->
                        OptionRow(Icons.AutoMirrored.Filled.PlaylistPlay, o.title, check = o.contains, thumb = o.thumb ?: "", sub = o.count) { AddTo.addTo(o) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, accent: Boolean = false, check: Boolean = false,
                      thumb: String? = null, sub: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickableSafe(onClick).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // thumb != null -> okładka playlisty (jak w Bibliotece); "" = jeszcze brak, placeholder z ikoną
        if (thumb != null) Thumb(thumb.ifEmpty { null }, 52.dp, kind = Kind.Playlist)
        else Box(Modifier.size(52.dp).glass(RoundedCornerShape(10.dp), if (accent) Accent.color.copy(alpha = 0.18f) else Glass), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (accent) Accent.color else Tx2, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (accent) Accent.color else Tx, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Tx2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (check) Icon(Icons.Default.CheckCircle, "Już jest w tej playliście", tint = Accent.color, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun NewPlaylistForm(onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("PRIVATE") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        TextField(
            value = name, onValueChange = { name = it.take(150) },
            placeholder = { Text("Nazwa playlisty", color = Tx3) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { AddTo.create(name, privacy) }),
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(focusedContainerColor = GlassHi, unfocusedContainerColor = Glass,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent.color,
                focusedTextColor = Tx, unfocusedTextColor = Tx),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("PRIVATE" to "Prywatna", "UNLISTED" to "Niepubliczna", "PUBLIC" to "Publiczna").forEach { (v, t) ->
                val sel = privacy == v
                Text(t, color = if (sel) Color.Black else Tx, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50), if (sel) Accent.color else Glass)
                        .combinedClickableSafe { privacy = v }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextLink("Anuluj", onClick = onCancel)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.clip(CircleShape).glass(RoundedCornerShape(50), if (name.isBlank()) Glass else Accent.color)
                .combinedClickableSafe { AddTo.create(name, privacy) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("Utwórz i dodaj", color = if (name.isBlank()) Tx3 else Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
