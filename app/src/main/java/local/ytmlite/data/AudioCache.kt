package local.ytmlite.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import local.ytmlite.net.Yt
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Plik audio utworu: najpierw pobrane offline, potem cache; inaczej adres z InnerTube (visionOS)
 * i szybkie pobranie kawałkami po 1 MB (4 równolegle – pełne GET YouTube dławi do prędkości odtwarzania).
 */
object AudioCache {
    lateinit var dir: File
    private const val CAP = 400L shl 20
    private val jobs = HashMap<String, Deferred<File>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(ctx: Context) {
        dir = File(ctx.cacheDir, "audio").apply { mkdirs() }
        scope.launch { trim() }
    }

    fun find(id: String): File? =
        Downloads.file(id) ?: File(dir, "$id.m4a").takeIf { it.exists() && it.length() > 0 }

    suspend fun get(id: String): File {
        find(id)?.let { it.setLastModified(System.currentTimeMillis()); return it }
        val d = synchronized(jobs) {
            jobs.getOrPut(id) { scope.async { fetch(id) }.also { j -> j.invokeOnCompletion { synchronized(jobs) { jobs.remove(id) } } } }
        }
        return d.await()
    }

    /** Dla ExoPlayera (wątek ładowania) – blokujące. */
    fun getBlocking(id: String): File = runBlocking { get(id) }

    fun prefetch(id: String?) {
        if (id == null || find(id) != null) return
        scope.launch { runCatching { get(id) } }
    }

    private suspend fun fetch(id: String): File {
        val url = Yt.audioUrl(id)
        val part = File(dir, "$id.part")
        download(url, part)
        val f = File(dir, "$id.m4a")
        if (!part.renameTo(f)) { part.copyTo(f, true); part.delete() }
        trim()
        return f
    }

    private suspend fun download(url: String, out: File) = coroutineScope {
        val ch = 1 shl 20
        val (first, total) = range(url, 0, ch - 1L)
        RandomAccessFile(out, "rw").use { raf ->
            raf.setLength(total)
            raf.seek(0); raf.write(first)
            if (total > first.size) {
                val sem = Semaphore(4)
                val offs = generateSequence(first.size.toLong()) { it + ch }.takeWhile { it < total }.toList()
                offs.map { o ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val (b, _) = range(url, o, minOf(o + ch, total) - 1)
                            synchronized(raf) { raf.seek(o); raf.write(b) }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    private suspend fun range(url: String, a: Long, b: Long): Pair<ByteArray, Long> {
        var attempt = 0
        while (true) {
            try {
                val req = Request.Builder().url(url).header("User-Agent", Yt.VIS_UA).header("Range", "bytes=$a-$b").build()
                Yt.http.newCall(req).execute().use { r ->
                    if (r.code == 403) throw IOException("Serwer odrzucił strumień (403)")
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    // Dalszy kawałek musi przyjść jako 206; pełna odpowiedź 200 zapisana pod przesunięciem
                    // nadpisałaby plik od środka i zostawiła uszkodzony utwór w pamięci podręcznej.
                    if (a > 0 && r.code != 206) throw IOException("Serwer zignorował zakres bajtów (HTTP ${r.code})")
                    val data = r.body!!.bytes()
                    val total = if (r.code == 206) r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: data.size.toLong() else data.size.toLong()
                    return data to total
                }
            } catch (e: IOException) {
                if (attempt++ >= 2) throw e
                delay(500L * attempt)
            }
        }
    }

    private fun trim() {
        val files = dir.listFiles() ?: return
        files.filter { it.name.endsWith(".part") && it.lastModified() < System.currentTimeMillis() - 600_000 }.forEach { it.delete() }
        var sum = files.sumOf { it.length() }
        if (sum <= CAP) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (sum <= CAP * 8 / 10) break
            sum -= f.length()
            f.delete()
        }
    }
}
