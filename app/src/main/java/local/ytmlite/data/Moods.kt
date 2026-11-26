package local.ytmlite.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import local.ytmlite.net.Auth
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.net.Yt
import local.ytmlite.net.arr
import local.ytmlite.net.o
import local.ytmlite.net.s
import org.json.JSONArray
import org.json.JSONObject

/**
 * Nastroje utworów (neutralna / smutna / wesoła) wspólne dla PC i telefonu:
 * każdy nastrój = prywatna playlista "Nastrój: …" na koncie YouTube (źródło prawdy).
 * Lokalna kopia działa offline; zmiany czekają w kolejce (pending), a synchronizacja scala
 * 3-drogowo względem stanu konta z ostatniej udanej synchronizacji (baseline) – jak na PC.
 */
object Moods {
    const val NONE = -1; const val NEUTRAL = 0; const val SAD = 1; const val HAPPY = 2
    const val MASK_UNTAGGED = 8
    val name = listOf("Neutralna", "Smutna", "Wesoła")
    val plural = listOf("Neutralne", "Smutne", "Wesołe")
    val titles = listOf("Nastrój: Neutralne", "Nastrój: Smutne", "Nastrój: Wesołe")
    private const val DESC = "YTMLite – nastroje utworów (wspólne dla PC i telefonu). Nie usuwaj."
    val color = listOf(Color(0xFFBEC0CA), Color(0xFF70A2FF), Color(0xFFFFCC4D))

    val map = mutableStateMapOf<String, Int>()
    private val sel = HashMap<String, Int>()                  // browseId -> maska filtra (lokalnie)
    private val pending = LinkedHashMap<String, Int>()        // videoId -> nastrój do wysłania (-1 = usuń)
    private val baseline = HashMap<String, Int>()             // stan konta po ostatniej udanej synchronizacji
    private val onAccount = HashMap<String, Int>()            // stan konta w tej sesji
    private val setIds = HashMap<String, String>()            // videoId -> setVideoId w playliście nastroju
    private val plIds = arrayOfNulls<String>(3)                // id playlist (bez "VL")
    private var synced = false
    private var lastSync = 0L
    var syncing by mutableStateOf(false)
    var syncError by mutableStateOf<String?>(null)
    private lateinit var prefs: android.content.SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main) // stan na wątku UI, sieć w Yt na IO
    private val lock = Mutex()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("moods", Context.MODE_PRIVATE)
        runCatching {
            val j = JSONObject(prefs.getString("data", "{}")!!)
            fun read(key: String, into: MutableMap<String, Int>) = j.optJSONObject(key)?.let { m -> for (k in m.keys()) into[k] = m.getInt(k) }
            read("map", map); read("sel", sel); read("pend", pending); read("base", baseline)
            synced = j.optBoolean("synced", false)
        }
    }

    private fun save() {
        fun obj(m: Map<String, Int>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }
        val j = JSONObject().put("map", obj(map)).put("sel", obj(sel)).put("pend", obj(pending)).put("base", obj(baseline)).put("synced", synced)
        prefs.edit().putString("data", j.toString()).apply()
    }

    fun get(id: String?): Int = if (id == null) NONE else map[id] ?: NONE
    fun sel(browseId: String?): Int = if (browseId == null) 0 else sel[browseId] ?: 0
    fun setSel(browseId: String?, mask: Int) { if (browseId == null) return; if (mask == 0) sel.remove(browseId) else sel[browseId] = mask; save() }
    fun match(id: String?, mask: Int): Boolean { if (mask == 0) return true; val m = get(id); return mask and (if (m < 0) MASK_UNTAGGED else 1 shl m) != 0 }

    /** Ustawia nastrój: lokalnie od razu, na koncie w tle. */
    fun set(videoId: String?, mood: Int) {
        val id = videoId ?: return
        if (get(id) == mood) return
        if (mood < 0) map.remove(id) else map[id] = mood
        pending[id] = mood
        save()
        if (!Auth.has) return
        if (lastSync == 0L || !synced) sync() else scope.launch {
            lock.withLock {
                try { push(); baseline.clear(); baseline.putAll(onAccount); syncError = null }
                catch (e: Exception) { syncError = e.message }
                finally { save() }
            }
        }
    }

    fun syncIfStale() { if (Auth.has && !syncing && System.currentTimeMillis() - lastSync > 3 * 60_000) sync() }

    /** Czyta konto, wysyła zaległe/lokalne zmiany (scalanie 3-drogowe), ustawia stan = konto + niewysłane. */
    fun sync() {
        if (!Auth.has) return
        scope.launch {
            lock.withLock {
                syncing = true
                try {
                    lastSync = System.currentTimeMillis()
                    val lib = allItems("FEmusic_liked_playlists")
                    onAccount.clear(); setIds.clear()
                    for (k in 0..2) {
                        plIds[k] = lib.firstOrNull { it.kind == Kind.Playlist && it.title == titles[k] && it.browseId?.startsWith("VL") == true }?.browseId?.substring(2)
                        val pl = plIds[k] ?: continue
                        for (s in allItems("VL$pl")) {
                            val sv = s.setVideoId ?: continue // bez setVideoId = sekcja "Sugerowane"
                            if (s.kind != Kind.Song || s.videoId == null) continue
                            onAccount[s.videoId!!] = k; setIds[s.videoId!!] = sv
                        }
                    }
                    for (id in (map.keys + baseline.keys).toSet()) {
                        val local = map[id] ?: NONE; val b = baseline[id] ?: NONE
                        if (local != b && id !in pending) pending[id] = local
                    }
                    push()
                    baseline.clear(); baseline.putAll(onAccount)
                    synced = true
                    syncError = null
                } catch (e: Exception) {
                    syncError = e.message
                } finally {
                    if (synced) {
                        val want = HashMap(onAccount)
                        for ((id, m) in pending) if (m < 0) want.remove(id) else want[id] = m
                        map.keys.retainAll(want.keys)
                        map.putAll(want)
                    }
                    save()
                    syncing = false
                }
            }
        }
    }

    /** Kolejka pending na konto: usunięcia (po setVideoId), potem dodania paczkami po 100. */
    private suspend fun push() {
        if (pending.isEmpty()) return
        val ops = pending.toList()
        val removes = HashMap<Int, MutableList<Pair<String, String>>>()
        for ((id, m) in ops) {
            val was = onAccount[id] ?: continue
            val sv = setIds[id] ?: continue
            if (was != m && plIds[was] != null) removes.getOrPut(was) { ArrayList() }.add(id to sv)
        }
        for ((k, l) in removes) for (chunk in l.chunked(100)) {
            edit(plIds[k]!!, chunk.map { Triple("ACTION_REMOVE_VIDEO", it.first, it.second) })
            chunk.forEach { setIds.remove(it.first); onAccount.remove(it.first) }
        }
        for (k in 0..2) {
            val add = ops.filter { it.second == k && onAccount[it.first] != k }.map { it.first }
            if (add.isEmpty()) continue
            val pl = plIds[k]
            if (pl == null) {
                val j = Yt.call("playlist/create", JSONObject().put("title", titles[k]).put("description", DESC)
                    .put("privacyStatus", "PRIVATE").put("videoIds", JSONArray(add)))
                plIds[k] = j.o("playlistId").s() ?: throw Exception("Nie udało się utworzyć playlisty ${titles[k]}")
                for (s in allItems("VL${plIds[k]}")) { val sv = s.setVideoId ?: continue; s.videoId?.let { setIds[it] = sv } }
            } else for (chunk in add.chunked(100)) {
                val j = edit(pl, chunk.map { Triple("ACTION_ADD_VIDEO", it, null) })
                for (r in j.o("playlistEditResults").arr()) {
                    val ad = r.o("playlistEditVideoAddedResultData")
                    val v = ad.o("videoId").s(); val sv = ad.o("setVideoId").s()
                    if (v != null && sv != null) setIds[v] = sv
                }
            }
            add.forEach { onAccount[it] = k }
        }
        for ((id, m) in ops) {
            if (pending[id] == m) pending.remove(id) // zmieniony w międzyczasie zostaje w kolejce
            if (m < 0) onAccount.remove(id)
        }
    }

    private suspend fun edit(pl: String, acts: List<Triple<String, String, String?>>): JSONObject {
        val a = JSONArray()
        for ((action, vid, set) in acts) a.put(JSONObject().put("action", action).also {
            if (action == "ACTION_ADD_VIDEO") it.put("addedVideoId", vid).put("dedupeOption", "DEDUPE_OPTION_SKIP")
            else it.put("removedVideoId", vid).put("setVideoId", set)
        })
        return Yt.call("browse/edit_playlist", JSONObject().put("playlistId", pl).put("actions", a))
    }

    private suspend fun allItems(browseId: String): List<Item> {
        val body = Yt.browseBody(browseId)
        var r = Yt.fetch("browse", body)
        val all = ArrayList(r.items)
        var guard = 0
        while (r.cont != null && guard++ < 100) {
            r = Yt.more("browse", body, r.cont!!, r.contOld)
            all.addAll(r.items)
        }
        return all
    }
}
