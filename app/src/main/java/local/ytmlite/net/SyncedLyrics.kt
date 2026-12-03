package local.ytmlite.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONArray
import kotlin.math.abs

/**
 * Tekst zsynchronizowany z muzyką (linia po linii) z LRCLIB — otwartej, publicznej bazy tekstów
 * w formacie LRC (https://lrclib.net, bez klucza API). YouTube Music udostępnia w API dla tej
 * aplikacji tylko tekst bez czasów, więc gdy LRCLIB nie zna utworu, zostaje zwykły tekst z YouTube.
 * Do LRCLIB trafiają wyłącznie tytuł, wykonawca i długość utworu.
 */
object SyncedLyrics {
    data class Line(val timeMs: Long, val text: String)
    class Found(val lines: List<Line>, val source: String)

    private val cache = HashMap<String, Found?>()

    suspend fun find(title: String, artistLine: String, durationSec: Int?): Found? {
        val key = "$title|$artistLine|$durationSec"
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }
        val artist = mainArtist(artistLine)
        // Najpierw dokładny tytuł (wersje typu „(Hardstyle)" bywają osobnymi wpisami), potem oczyszczony.
        val titles = listOf(title.trim(), cleanTitle(title)).distinct().filter { it.isNotBlank() }
        var found: Found? = null
        for (t in titles) {
            val candidates = runCatching { search(t, artist) }.getOrDefault(emptyList())
            val best = pickSynced(candidates, durationSec) ?: continue
            val lines = parseLrc(best.synced!!)
            if (lines.size >= 3) { found = Found(lines, "Tekst zsynchronizowany: LRCLIB"); break }
        }
        synchronized(cache) { cache[key] = found }
        return found
    }

    private suspend fun search(track: String, artist: String): List<Candidate> = withContext(Dispatchers.IO) {
        val url = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegments("api/search")
            .addQueryParameter("track_name", track)
            .apply { if (artist.isNotBlank()) addQueryParameter("artist_name", artist) }
            .build()
        val req = Request.Builder().url(url).header("User-Agent", "YTMLite-Android/1.0").build()
        Yt.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@withContext emptyList()
            parseCandidates(r.body?.string().orEmpty())
        }
    }
}

/** Wpis z wyników LRCLIB (tylko pola potrzebne do wyboru). */
internal data class Candidate(val durationSec: Double?, val synced: String?)

internal fun parseCandidates(json: String): List<Candidate> {
    val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    return (0 until a.length()).mapNotNull { k ->
        val o = a.optJSONObject(k) ?: return@mapNotNull null
        Candidate(
            durationSec = if (o.has("duration") && !o.isNull("duration")) o.optDouble("duration") else null,
            synced = if (o.isNull("syncedLyrics")) null else o.optString("syncedLyrics").takeIf { it.isNotBlank() },
        )
    }
}

/**
 * Najlepszy wpis z czasami: najbliższa długość utworu. Przy znanej długości odrzucamy wersje
 * różniące się o więcej niż 4 s — inny miks miałby rozjechane czasy linii.
 */
internal fun pickSynced(candidates: List<Candidate>, durationSec: Int?): Candidate? {
    val withSync = candidates.filter { it.synced != null }
    if (durationSec == null || durationSec <= 0) return withSync.firstOrNull()
    return withSync
        .filter { it.durationSec != null && abs(it.durationSec - durationSec) <= 4.0 }
        .minByOrNull { abs(it.durationSec!! - durationSec) }
}

private val timeTag = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
private val wordTag = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")

/** Format LRC: „[mm:ss.xx] tekst", także kilka znaczników w jednej linii; znaczniki słów są usuwane. */
internal fun parseLrc(lrc: String): List<SyncedLyrics.Line> {
    val out = ArrayList<SyncedLyrics.Line>()
    for (raw in lrc.lineSequence()) {
        val tags = timeTag.findAll(raw).toList()
        if (tags.isEmpty()) continue
        val text = raw.substring(tags.last().range.last + 1).replace(wordTag, "").trim()
        for (t in tags) {
            val min = t.groupValues[1].toLong()
            val sec = t.groupValues[2].toLong()
            val frac = t.groupValues[3]
            val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
            out.add(SyncedLyrics.Line(min * 60_000 + sec * 1000 + ms, text))
        }
    }
    return out.sortedBy { it.timeMs }
}

/** Indeks linii śpiewanej w danej chwili (ostatnia, która już się zaczęła), -1 przed pierwszą. */
internal fun activeLine(lines: List<SyncedLyrics.Line>, positionMs: Long): Int {
    var lo = 0; var hi = lines.size - 1; var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

private val noise = Regex("""\s*[(\[](?:[^)\]]*\b(?:official|video|audio|lyrics?|tekst|teledysk|visuali[sz]er|remaster(?:ed)?|hd|4k|prod\.?|feat\.?|ft\.?)\b[^)\]]*)[)\]]""", RegexOption.IGNORE_CASE)

/** Tytuł bez dopisków typu „(Official Video)", „[prod. X]", „(feat. Y)". */
internal fun cleanTitle(title: String): String =
    title.replace(noise, "").replace(Regex("""\s+(?:feat\.?|ft\.?)\s.*$""", RegexOption.IGNORE_CASE), "").trim()

/** Pierwszy wykonawca z linii „A, B oraz C • Album • 2020". */
internal fun mainArtist(sub: String): String =
    sub.split(" • ").first().split(Regex(""",\s*|\s+oraz\s+|\s+&\s+|\s+x\s+|\s+feat\.?\s+""", RegexOption.IGNORE_CASE)).first().trim()
