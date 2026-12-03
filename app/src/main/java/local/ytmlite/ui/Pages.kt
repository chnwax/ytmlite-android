package local.ytmlite.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.net.Chip
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.net.Result
import local.ytmlite.net.Yt
import org.json.JSONObject

/** Strona (Główna, playlista, album, wykonawca, wyniki wyszukiwania, radio) ze stanem do Compose. */
class PageState(val endpoint: String, val body: JSONObject, title: String = "") {
    var title by mutableStateOf(title)
    var sub by mutableStateOf("")
    var thumb by mutableStateOf<String?>(null)
    var banner by mutableStateOf<String?>(null)
    var type by mutableStateOf<String?>(null)
    var artist: String? = null
    var radioId: String? = null
    var shuffleId: String? = null
    val items = mutableStateListOf<Item>()
    var cont: String? = null
    var contOld = false
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var chips by mutableStateOf<List<Chip>>(emptyList())
    var chipSel by mutableIntStateOf(-1)
    var browseId: String? = null
    var query: String? = null
    var filter by mutableIntStateOf(0)
    var fixedTitle = false
    var moodMask by mutableIntStateOf(0)
    /** Własna playlista — w menu utworu jest „Usuń z playlisty". */
    var editable by mutableStateOf(false)

    val collection get() = browseId?.let { it.startsWith("VL") || it.startsWith("MPRE") || it == "FEmusic_history" } == true
    val isAlbum get() = browseId?.startsWith("MPRE") == true
    val isArtist get() = banner != null
    val moodsOn get() = browseId?.startsWith("VL") == true
    val bigHeader get() = query == null && (banner != null || browseId?.let { it.startsWith("VL") || it.startsWith("MPRE") } == true)

    fun songs(): List<Item> = items.filter { it.kind == Kind.Song && !it.grey && it.videoId != null }

    /**
     * Utwory należące do playlisty — bez sekcji „Sugerowane" pod nią. Wpisy playlisty mają
     * setVideoId, sugestie nie; album (bez setVideoId w ogóle) zwraca wszystkie utwory.
     */
    fun ownSongs(): List<Item> {
        val all = songs()
        return if (all.any { it.setVideoId != null }) all.filter { it.setVideoId != null } else all
    }

    fun playSongs(): List<Item> = if (moodsOn && moodMask != 0) ownSongs().filter { Moods.match(it.videoId, moodMask) } else songs()

    suspend fun load(more: Boolean = false): Result? {
        if (loading) return null
        if (more && cont == null) return null
        loading = true
        if (!more) error = null
        return try {
            val r = if (more) Yt.more(endpoint, body, cont!!, contOld) else Yt.fetch(endpoint, JSONObject(body.toString()))
            if (!more) {
                items.clear()
                if (!fixedTitle && !r.title.isNullOrEmpty()) title = r.title!!
                r.sub?.let { sub = it }
                thumb = r.thumb ?: thumb
                artist = r.artist ?: artist
                type = r.type ?: type
                banner = r.banner ?: banner
                radioId = r.radioId ?: radioId
                shuffleId = r.shuffleId ?: shuffleId
                if (!r.chips.isNullOrEmpty()) chips = r.chips!!
                editable = r.editable
            }
            for (it in r.items) {
                if (it.kind == Kind.Song) {
                    if (it.thumb == null) { it.thumb = thumb; it.thumbBig = thumb }
                    if (isAlbum) {
                        if (it.album == null) it.album = title
                        if (it.albumId == null) it.albumId = browseId
                        if (it.sub.isEmpty()) it.sub = artist ?: ""
                    }
                    if (browseId == "VLLM") it.like = 1
                }
            }
            items.addAll(r.items)
            cont = r.cont; contOld = r.contOld
            hasMore = cont != null
            loaded = true
            r
        } catch (e: Exception) {
            if (!more) error = e.message ?: "Błąd połączenia"
            else { cont = null; hasMore = false }
            loaded = true
            null
        } finally { loading = false }
    }

    /** Cała lista (YouTube oddaje ~100 elementów na stronę) – potrzebne do sprawiedliwego losowania i filtrów. */
    suspend fun loadAll() {
        var guard = 0
        while (cont != null && guard++ < 300) {
            if (loading) { delay(120); continue }
            load(true)
        }
    }

    companion object {
        fun browse(id: String, title: String = "", prms: String? = null) =
            PageState("browse", Yt.browseBody(id, prms), title).also { it.browseId = id; it.moodMask = Moods.sel(id) }

        fun search(q: String, filter: Int) =
            PageState("search", Yt.searchBody(q, Yt.filters[filter].second), q).also { it.query = q; it.filter = filter; it.fixedTitle = true }

        fun radio(videoId: String?, playlistId: String? = null) = PageState("next", Yt.radioBody(videoId, playlistId), "Radio")

        fun needsLogin(p: PageState) = !Auth.has && p.browseId?.startsWith("FEmusic_l") == true
    }
}
