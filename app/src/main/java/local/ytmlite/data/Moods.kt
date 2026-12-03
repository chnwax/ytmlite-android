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
import local.ytmlite.player.isNetworkFailure
import org.json.JSONArray
import org.json.JSONObject

/**
 * Nastroje utworów (neutralna / smutna / wesoła) i dodatkowa kategoria „Best" — wspólne dla telefonu
 * i komputera. Źródło prawdy to prywatne playlisty na koncie YouTube, te same w obu wersjach:
 *  - "Nastrój: Neutralne" / "Nastrój: Smutne" / "Nastrój: Wesołe" — utwór ma najwyżej jeden nastrój,
 *  - "Nastrój: Best" — niezależnie od nastroju (utwór może być np. wesoły i jednocześnie Best).
 * Lokalna kopia działa offline; zmiany czekają w kolejce (pending), a synchronizacja scala 3-drogowo
 * względem stanu konta z ostatniej udanej synchronizacji (baseline) — osobno dla nastrojów i dla „Best".
 */
object Moods {
    const val NONE = -1; const val NEUTRAL = 0; const val SAD = 1; const val HAPPY = 2
    /** Indeks „Best" w listach nazw/kolorów — kategoria dodatkowa, nie nastrój. */
    const val BEST = 3
    /** Bity maski filtra: 1 neutralne, 2 smutne, 4 wesołe, 8 Best, 16 bez nastroju (ukryty). */
    const val MASK_BEST = 8
    const val MASK_UNTAGGED = 16
    val name = listOf("Neutralna", "Smutna", "Wesoła", "Best")
    val plural = listOf("Neutralne", "Smutne", "Wesołe", "Best")
    val color = listOf(Color(0xFFBEC0CA), Color(0xFF70A2FF), Color(0xFFFFCC4D), Color(0xFFFF7EB6))
    /** Nastroje (bez „Best"). */
    val indices = 0..2
    private val moodTitles = listOf("Nastrój: Neutralne", "Nastrój: Smutne", "Nastrój: Wesołe")
    private const val BEST_TITLE = "Nastrój: Best"
    private const val DESC = "YTMLite – nastroje utworów (wspólne dla PC i telefonu). Nie usuwaj."

    private val moods = CategorySync(moodTitles)
    private val best = CategorySync(listOf(BEST_TITLE))
    /** Nastroje do obserwowania przez UI (videoId -> 0..2). */
    val map get() = moods.map
    private val sel = HashMap<String, Int>()                  // browseId -> maska filtra (lokalnie)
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
            read("map", moods.map); read("pend", moods.pending); read("base", moods.baseline)
            read("bmap", best.map); read("bpend", best.pending); read("bbase", best.baseline)
            read("sel", sel)
            moods.synced = j.optBoolean("synced", false)
            best.synced = j.optBoolean("bsynced", false)
            // Jednorazowo: stary bit „bez nastroju" (8) to teraz „Best" — zapisane filtry tracą ten bit.
            if (!j.optBoolean("best", false)) {
                sel.replaceAll { _, v -> v and 7 }
                sel.values.removeAll { it == 0 }
            }
            // Jednorazowo: przez chwilę „Best" był czwartym nastrojem (wartość 3) — przenosimy do osobnej kategorii.
            if (!j.optBoolean("best2", false)) migrateBestFromMoods()
        }
    }

    private fun migrateBestFromMoods() {
        for ((id, v) in moods.map.toMap()) if (v == BEST) { moods.map.remove(id); best.map[id] = 0 }
        for ((id, v) in moods.pending.toMap()) if (v == BEST) { moods.pending.remove(id); best.pending[id] = 0 }
        for ((id, v) in moods.baseline.toMap()) if (v == BEST) { moods.baseline.remove(id); best.baseline[id] = 0 }
    }

    private fun save() {
        fun obj(m: Map<String, Int>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }
        val j = JSONObject()
            .put("map", obj(moods.map)).put("pend", obj(moods.pending)).put("base", obj(moods.baseline)).put("synced", moods.synced)
            .put("bmap", obj(best.map)).put("bpend", obj(best.pending)).put("bbase", obj(best.baseline)).put("bsynced", best.synced)
            .put("sel", obj(sel)).put("best", true).put("best2", true)
        prefs.edit().putString("data", j.toString()).apply()
    }

    fun get(id: String?): Int = moods.get(id)
    fun isBest(id: String?): Boolean = best.get(id) == 0

    /** Która kategoria odpowiada playliście o tym tytule: 0..2 nastrój, [BEST], [NONE] = zwykła playlista. */
    fun categoryOf(title: String?): Int = when (title) {
        BEST_TITLE -> BEST
        in moodTitles -> moodTitles.indexOf(title)
        else -> NONE
    }
    fun sel(browseId: String?): Int = if (browseId == null) 0 else sel[browseId] ?: 0
    fun setSel(browseId: String?, mask: Int) { if (browseId == null) return; if (mask == 0) sel.remove(browseId) else sel[browseId] = mask; save() }
    fun match(id: String?, mask: Int): Boolean = matchMask(get(id), isBest(id), mask)

    /** Ustawia nastrój (0..2 albo NONE): lokalnie od razu, na koncie w tle. „Best" zostaje bez zmian. */
    fun set(videoId: String?, mood: Int) {
        val id = videoId ?: return
        if (mood !in -1..2 || !moods.change(id, mood)) return
        save()
        afterChange(moods)
    }

    /** Włącza/wyłącza „Best" — niezależnie od nastroju. */
    fun setBest(videoId: String?, on: Boolean) {
        val id = videoId ?: return
        if (!best.change(id, if (on) 0 else NONE)) return
        save()
        afterChange(best)
    }

    fun toggleBest(videoId: String?) = setBest(videoId, !isBest(videoId))

    private fun afterChange(set: CategorySync) {
        if (!Auth.has) return
        // Bez odczytu konta w tej sesji samo push() utworzyłoby duplikaty playlist (plIds puste)
        // i pominęło usunięcia (setIds puste) — najpierw pełna synchronizacja.
        if (!set.accountKnown) sync() else scope.launch {
            lock.withLock {
                try { set.push(); set.baseline.clear(); set.baseline.putAll(set.onAccount); syncError = null }
                catch (e: Exception) { syncError = message(e) }
                finally { save() }
            }
        }
    }

    /**
     * Po wylogowaniu: wszystko, co dotyczyło poprzedniego konta, musi zniknąć także z dysku.
     * Pod blokadą, żeby trwająca synchronizacja nie zapisała starego stanu już po resecie.
     */
    fun reset() {
        scope.launch {
            lock.withLock {
                moods.reset(); best.reset(); sel.clear()
                lastSync = 0L
                syncError = null
                save()
            }
        }
    }

    fun syncIfStale() { if (Auth.has && !syncing && System.currentTimeMillis() - lastSync > 3 * 60_000) sync() }

    /**
     * Czyta konto, wysyła zaległe/lokalne zmiany (scalanie 3-drogowe) — najpierw nastroje, potem „Best".
     * Nieudany odczyt niczego nie zmienia lokalnie (błąd z 2026-11-26: start bez sieci kasował nastroje
     * z konta) — patrz [CategorySync.syncWith].
     */
    fun sync() {
        if (!Auth.has) return
        scope.launch {
            lock.withLock {
                syncing = true
                try {
                    lastSync = System.currentTimeMillis()
                    val lib = allItems("FEmusic_liked_playlists")
                    var err: String? = null
                    for (set in listOf(moods, best)) {
                        try { set.syncWith(lib) } catch (e: Exception) { err = err ?: message(e) }
                    }
                    syncError = err
                } catch (e: Exception) {
                    syncError = message(e)
                } finally {
                    save()
                    syncing = false
                }
            }
        }
    }

    private fun message(e: Exception) = if (isNetworkFailure(e)) "brak połączenia z siecią" else e.message

    /**
     * Jedna grupa kategorii zsynchronizowana z playlistami na koncie: nastroje (3 playlisty, utwór najwyżej
     * w jednej) albo „Best" (1 playlista). Wartość = indeks playlisty w [titles], NONE = brak.
     */
    private class CategorySync(val titles: List<String>) {
        val map = mutableStateMapOf<String, Int>()
        val pending = LinkedHashMap<String, Int>()        // videoId -> wartość do wysłania (-1 = usuń)
        val baseline = HashMap<String, Int>()             // stan konta po ostatniej udanej synchronizacji
        val onAccount = HashMap<String, Int>()            // stan konta w tej sesji
        val setIds = HashMap<String, String>()            // videoId -> setVideoId w playliście
        val plIds = arrayOfNulls<String>(titles.size)      // id playlist (bez "VL")
        // onAccount/setIds/plIds nie są zapisywane — po starcie puste, dopóki w tej sesji nie uda się PEŁNY odczyt konta.
        var accountKnown = false
        var synced = false

        fun get(id: String?): Int = if (id == null) NONE else map[id] ?: NONE

        fun change(id: String, v: Int): Boolean {
            if (get(id) == v) return false
            if (v < 0) map.remove(id) else map[id] = v
            pending[id] = v
            return true
        }

        fun reset() {
            map.clear(); pending.clear(); baseline.clear(); onAccount.clear(); setIds.clear()
            plIds.fill(null)
            accountKnown = false
            synced = false
        }

        /**
         * Odczyt konta do zmiennych tymczasowych, scalenie i wysłanie zmian. Stan lokalny zmienia się tylko po
         * pełnym odczycie; brak utworu lokalnie nigdy sam nie jest usunięciem ([localOnlyChanges]); brak wszystkich
         * playlist tej grupy przy niepustym baseline = podejrzany odczyt, przerwij.
         */
        suspend fun syncWith(lib: List<Item>) {
            var read = false
            try {
                val moods = HashMap<String, Int>(); val sets = HashMap<String, String>(); val ids = arrayOfNulls<String>(titles.size)
                for (k in titles.indices) {
                    ids[k] = lib.firstOrNull { it.kind == Kind.Playlist && it.title == titles[k] && it.browseId?.startsWith("VL") == true }?.browseId?.substring(2)
                    val pl = ids[k] ?: continue
                    for (s in allItems("VL$pl")) {
                        val sv = s.setVideoId ?: continue // bez setVideoId = sekcja "Sugerowane"
                        val vid = s.videoId
                        if (s.kind != Kind.Song || vid == null) continue
                        moods[vid] = k; sets[vid] = sv
                    }
                }
                if (ids.all { it == null } && baseline.isNotEmpty())
                    throw Exception("Nie widać playlist „${titles.joinToString(" / ")}” na koncie — zmiany zostają na telefonie, spróbuj później")
                onAccount.clear(); onAccount.putAll(moods)
                setIds.clear(); setIds.putAll(sets)
                ids.copyInto(plIds)
                accountKnown = true
                read = true
                pending.putAll(localOnlyChanges(map, baseline, pending))
                push()
            } finally {
                if (read) {
                    // onAccount jest aktualne także po częściowo udanym push() (aktualizowane po każdej operacji)
                    baseline.clear(); baseline.putAll(onAccount)
                    synced = true
                    val want = mergedMoods(onAccount, pending)
                    map.keys.retainAll(want.keys)
                    map.putAll(want)
                }
            }
        }

        /** Kolejka pending na konto: usunięcia (po setVideoId), potem dodania paczkami po 100. */
        suspend fun push() {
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
            for (k in titles.indices) {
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

/**
 * Filtr playlisty: utwór pasuje, gdy pasuje do któregokolwiek zaznaczonego wyboru — nastroju (bity 1/2/4),
 * „Best" (8) albo „bez nastroju" (16). Np. zaznaczone Wesołe + Best = wesołe ORAZ wszystkie najlepsze.
 */
internal fun matchMask(mood: Int, best: Boolean, mask: Int): Boolean {
    if (mask == 0) return true
    if (mood >= 0 && mask and (1 shl mood) != 0) return true
    if (best && mask and Moods.MASK_BEST != 0) return true
    return mood < 0 && mask and Moods.MASK_UNTAGGED != 0
}

/**
 * Zmiany lokalne, które nie trafiły do kolejki (np. stan zapisany przez starszą wersję aplikacji):
 * tylko dodania i zmiany. Brak utworu lokalnie NIE jest uznawany za usunięcie — każde usunięcie przez
 * użytkownika trafia od razu do kolejki ([Moods.set] / [Moods.setBest]), więc brak bez wpisu w kolejce
 * oznacza utratę lokalnej kopii. Wcześniej taki brak zamieniał się w masowe usuwanie z konta.
 */
internal fun localOnlyChanges(local: Map<String, Int>, baseline: Map<String, Int>, pending: Map<String, Int>): Map<String, Int> =
    local.filter { (id, mood) -> id !in pending && baseline[id] != mood }

/** Stan do pokazania: konto + niewysłane zmiany z kolejki (-1 = usuń). */
internal fun mergedMoods(account: Map<String, Int>, pending: Map<String, Int>): Map<String, Int> {
    val want = HashMap(account)
    for ((id, mood) in pending) if (mood < 0) want.remove(id) else want[id] = mood
    return want
}
