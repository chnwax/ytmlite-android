package local.ytmlite.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.player.Playback
import org.json.JSONObject
import java.io.File

/** Pobrane utwory (offline) – pliki w pamięci aplikacji, indeks po videoId. */
object Downloads {
    const val NONE = 0; const val QUEUED = 1; const val RUNNING = 2; const val DONE = 3; const val FAILED = 4

    private lateinit var dir: File
    private lateinit var prefs: android.content.SharedPreferences
    private val index = LinkedHashMap<String, JSONObject>()
    val state = mutableStateMapOf<String, Int>()
    var version by mutableIntStateOf(0)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sem = Semaphore(2)

    fun init(ctx: Context) {
        dir = (ctx.getExternalFilesDir("Muzyka") ?: File(ctx.filesDir, "Muzyka")).apply { mkdirs() }
        prefs = ctx.getSharedPreferences("downloads", Context.MODE_PRIVATE)
        runCatching {
            val j = JSONObject(prefs.getString("index", "{}")!!)
            for (k in j.keys()) {
                val e = j.getJSONObject(k)
                if (File(e.getString("path")).exists()) { index[k] = e; state[k] = DONE }
            }
        }
    }

    private fun save() {
        val j = JSONObject()
        synchronized(index) { index.forEach { (k, v) -> j.put(k, v) } }
        prefs.edit().putString("index", j.toString()).apply()
        version++
    }

    fun file(id: String): File? = synchronized(index) { index[id] }?.let { File(it.getString("path")) }?.takeIf { it.exists() }

    fun stateOf(id: String?): Int = if (id == null) NONE else state[id] ?: NONE

    val count: Int get() = synchronized(index) { index.size }

    fun items(): List<Item> = synchronized(index) {
        index.entries.reversed().map { (k, e) ->
            Item(Kind.Song, e.optString("title"), e.optString("artist")).also {
                it.videoId = k; it.album = e.optString("album").ifEmpty { null }; it.thumb = e.optString("thumb").ifEmpty { null }
                it.thumbBig = it.thumb; it.dur = e.optString("dur").ifEmpty { null }
            }
        }
    }

    fun download(it: Item) {
        val id = it.videoId ?: return
        if (stateOf(id) in listOf(QUEUED, RUNNING, DONE)) return
        state[id] = QUEUED
        scope.launch {
            sem.withPermit {
                state[id] = RUNNING
                try {
                    val src = AudioCache.get(id)
                    val safe = (if (it.sub.isNotEmpty()) it.sub + " - " else "") + it.title
                    val name = safe.map { c -> if (c < ' ' || "<>:\"/\\|?*".indexOf(c) >= 0) '_' else c }.joinToString("").take(120).trim()
                    var dst = File(dir, "$name.m4a")
                    if (dst.exists()) dst = File(dir, "$name [$id].m4a")
                    src.copyTo(dst, true)
                    if (src.parentFile == AudioCache.dir) src.delete()
                    synchronized(index) {
                        index[id] = JSONObject().put("path", dst.absolutePath).put("title", it.title).put("artist", it.sub)
                            .put("album", it.album ?: "").put("thumb", it.art ?: "").put("dur", it.dur ?: "")
                    }
                    state[id] = DONE
                    save()
                } catch (e: Exception) {
                    state[id] = FAILED
                    // Wcześniej porażka była cicha — ikona po prostu wracała do „pobierz".
                    withContext(Dispatchers.Main) { Playback.say("Nie udało się pobrać: ${it.title}") }
                }
            }
        }
    }

    fun remove(id: String) {
        val e = synchronized(index) { index.remove(id) } ?: return
        File(e.getString("path")).delete()
        state.remove(id)
        save()
    }
}
