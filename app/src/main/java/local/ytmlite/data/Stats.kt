package local.ytmlite.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.ytmlite.net.Auth
import local.ytmlite.net.Yt
import java.util.Locale

/**
 * Zgłaszanie odsłuchań do YouTube jak oficjalny odtwarzacz: ping "playback" (historia) + "watchtime"
 * z przesłuchanymi odcinkami (statystyki, rekomendacje). Tylko po zalogowaniu.
 */
object Stats {
    private class S(val cpn: String) { var pb: String? = null; var wt: String? = null; var len = 0.0; var last = 0.0; val t0 = System.currentTimeMillis() }
    private var cur: S? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private const val CPN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** Pozycja i stan odtwarzania (sekundy, gra?) – podawane przez Playback. */
    var position: () -> Pair<Double, Boolean> = { 0.0 to false }

    private fun f(v: Double) = String.format(Locale.US, "%.3f", v)
    private fun url(s: S, base: String, extra: String) = base + (if ('?' in base) "&" else "?") + "ver=2&c=WEB_REMIX&cver=${Yt.VER}&cpn=${s.cpn}" + extra

    private fun watch(s: S, from: Double, to: Double, state: String) {
        val wt = s.wt ?: return
        if (to - from < 0.5) return
        val rt = (System.currentTimeMillis() - s.t0) / 1000.0
        val u = url(s, wt, "&st=${f(from)}&et=${f(to)}&cmt=${f(to)}&len=${f(s.len)}&rt=${f(rt)}&state=$state&volume=100&muted=0&fs=0")
        scope.launch(Dispatchers.IO) { runCatching { Yt.ping(u) } }
    }

    fun end(pos: Double) {
        val s = cur ?: return
        cur = null
        job?.cancel()
        if (pos > s.last && pos - s.last < 60) watch(s, s.last, pos, "paused")
    }

    fun begin(videoId: String?) {
        if (!Auth.has || videoId == null) return
        val s = S((1..16).map { CPN.random() }.joinToString(""))
        cur = s
        job?.cancel()
        job = scope.launch {
            try {
                val (pb, wt, len) = Yt.tracking(videoId)
                if (cur !== s) return@launch
                s.pb = pb; s.wt = wt; s.len = len
                if (pb != null) launch(Dispatchers.IO) { runCatching { Yt.ping(url(s, pb, "&fs=0&rt=0.5&len=${f(len)}")) } }
                var n = 0
                while (cur === s) {
                    delay(if (n < 3) 10_000 else 40_000); n++
                    if (cur !== s) break
                    val (pos, playing) = position()
                    if (pos < s.last || pos - s.last > (if (n <= 3) 15 else 45)) { s.last = pos; continue }
                    watch(s, s.last, pos, if (playing) "playing" else "paused")
                    s.last = pos
                }
            } catch (_: Exception) {}
        }
    }
}
