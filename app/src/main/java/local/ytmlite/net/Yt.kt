package local.ytmlite.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Klient InnerTube (WEB_REMIX) – ten sam co w aplikacji na PC. */
object Yt {
    const val ORIGIN = "https://music.youtube.com"
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36"
    val VER: String = "1." + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(System.currentTimeMillis() - 3L * 86400000)) + ".01.00"
    private val JSON = "application/json".toMediaType()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(6, 30, TimeUnit.SECONDS))
        .build()

    val filters = listOf(
        "Wszystko" to null,
        "Utwory" to "EgWKAQIIAWoMEA4QChADEAQQCRAF",
        "Filmy" to "EgWKAQIQAWoMEA4QChADEAQQCRAF",
        "Albumy" to "EgWKAQIYAWoMEA4QChADEAQQCRAF",
        "Wykonawcy" to "EgWKAQIgAWoMEA4QChADEAQQCRAF",
        "Playlisty" to "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo%3D",
    )

    private fun context() = JSONObject().put("client", JSONObject()
        .put("clientName", "WEB_REMIX").put("clientVersion", VER).put("hl", "pl").put("gl", "PL"))
        .put("user", JSONObject())

    /** POST /youtubei/v1/{ep}; chwilowe 5xx i zerwane połączenia ponawiane do 2 razy. */
    suspend fun call(ep: String, body: JSONObject = JSONObject(), qs: String = ""): JSONObject = withContext(Dispatchers.IO) {
        body.put("context", context())
        val payload = body.toString().toRequestBody(JSON)
        var attempt = 0
        while (true) {
            val b = Request.Builder().url("$ORIGIN/youtubei/v1/$ep?prettyPrint=false$qs").post(payload)
                .header("User-Agent", UA).header("Origin", ORIGIN).header("X-Origin", ORIGIN).header("Referer", "$ORIGIN/")
                .header("Accept-Language", "pl-PL,pl;q=0.9,en;q=0.8")
                .header("X-Youtube-Client-Name", "67").header("X-Youtube-Client-Version", VER)
            Auth.apply(b)
            try {
                http.newCall(b.build()).execute().use { r ->
                    Auth.absorb(r)
                    if (r.code >= 500 && attempt < 2) { attempt++; delay(700L * attempt); return@use null }
                    if (!r.isSuccessful) throw IOException("YouTube Music odpowiedział HTTP ${r.code}")
                    JSONObject(r.body!!.string())
                }?.let { return@withContext it }
            } catch (e: IOException) {
                if (attempt >= 2 || e.message?.startsWith("YouTube") == true) throw e
                attempt++; delay(600L * attempt)
            }
        }
        @Suppress("UNREACHABLE_CODE") JSONObject()
    }

    suspend fun fetch(ep: String, body: JSONObject, qs: String = ""): Result {
        val j = call(ep, body, qs)
        return withContext(Dispatchers.Default) { Parser().also { it.run(j) }.r }
    }

    fun browseBody(id: String, prms: String? = null) = JSONObject().put("browseId", id).also { if (prms != null) it.put("params", prms) }
    fun searchBody(q: String, prms: String?) = JSONObject().put("query", q).also { if (prms != null) it.put("params", prms) }
    fun radioBody(videoId: String?, playlistId: String?) = JSONObject().also {
        if (videoId != null) it.put("videoId", videoId)
        it.put("playlistId", playlistId ?: "RDAMVM$videoId")
        it.put("isAudioOnly", true).put("enablePersistentPlaylistPanel", true).put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
    }

    /** Kolejna strona listy (stary styl: ctoken w URL, nowy: continuation w treści). */
    suspend fun more(ep: String, body: JSONObject, cont: String, old: Boolean): Result =
        if (old) {
            val e = java.net.URLEncoder.encode(cont, "UTF-8")
            fetch(ep, JSONObject(body.toString()), "&ctoken=$e&continuation=$e&type=next")
        } else {
            val b = if (ep == "next") JSONObject(body.toString()) else JSONObject()
            fetch(ep, b.put("continuation", cont))
        }

    suspend fun likeStatus(videoId: String): Int = fetch("next", JSONObject().put("videoId", videoId).put("isAudioOnly", true)).like

    suspend fun rate(videoId: String, like: Boolean) {
        call(if (like) "like/like" else "like/removelike", JSONObject().put("target", JSONObject().put("videoId", videoId)))
    }

    suspend fun account(): Result = fetch("account/account_menu", JSONObject())

    suspend fun suggest(input: String): List<String> {
        val j = call("music/get_search_suggestions", JSONObject().put("input", input))
        val res = ArrayList<String>()
        fun walk(e: Any?) {
            if (res.size >= 8) return
            when (e) {
                is JSONArray -> for (k in 0 until e.length()) walk(e.opt(k))
                is JSONObject -> for (key in e.keys()) {
                    val v = e.opt(key)
                    if (key == "searchSuggestionRenderer") {
                        val q = v.o("navigationEndpoint").o("searchEndpoint").o("query").s() ?: v.o("suggestion").text()
                        if (!q.isNullOrBlank() && q !in res) res.add(q)
                    } else if (v is JSONObject || v is JSONArray) walk(v)
                }
            }
        }
        walk(j)
        return res
    }

    private fun findString(e: Any?, key: String, ok: (String) -> Boolean): String? {
        when (e) {
            is JSONArray -> for (k in 0 until e.length()) findString(e.opt(k), key, ok)?.let { return it }
            is JSONObject -> for (name in e.keys()) {
                val v = e.opt(name)
                if (name == key && v is String && ok(v)) return v
                if (v is JSONObject || v is JSONArray) findString(v, key, ok)?.let { return it }
            }
        }
        return null
    }

    private fun findObject(e: Any?, key: String): JSONObject? {
        when (e) {
            is JSONArray -> for (k in 0 until e.length()) findObject(e.opt(k), key)?.let { return it }
            is JSONObject -> for (name in e.keys()) {
                val v = e.opt(name)
                if (name == key && v is JSONObject) return v
                if (v is JSONObject || v is JSONArray) findObject(v, key)?.let { return it }
            }
        }
        return null
    }

    /** Tekst utworu: /next → zakładka "Tekst" (MPLYt…) → browse. */
    suspend fun lyrics(videoId: String): Pair<String?, String?> {
        val n = call("next", JSONObject().put("videoId", videoId).put("isAudioOnly", true))
        val id = findString(n, "browseId") { it.startsWith("MPLYt") } ?: return null to null
        val b = call("browse", browseBody(id))
        val shelf = findObject(b, "musicDescriptionShelfRenderer") ?: return null to null
        return shelf.o("description").text() to shelf.o("footer").text()
    }

    // ---------- śledzenie odsłuchań (historia + statystyki konta) ----------
    suspend fun tracking(videoId: String): Triple<String?, String?, Double> {
        val j = call("player", JSONObject().put("videoId", videoId)
            .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("html5Preference", "HTML5_PREF_WANTS")))
            .put("racyCheckOk", true).put("contentCheckOk", true))
        val t = j.o("playbackTracking")
        fun host(u: String?) = u?.replace("https://s.youtube.com/", "$ORIGIN/")
        val len = j.o("videoDetails").o("lengthSeconds").s()?.toDoubleOrNull() ?: 0.0
        return Triple(host(t.o("videostatsPlaybackUrl").o("baseUrl").s()), host(t.o("videostatsWatchtimeUrl").o("baseUrl").s()), len)
    }

    suspend fun ping(url: String): Int = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Origin", ORIGIN).header("Referer", "$ORIGIN/")
        Auth.apply(b)
        http.newCall(b.build()).execute().use { Auth.absorb(it); it.code }
    }

    // ---------- bezpośredni adres audio (klient visionOS: gotowe URL-e bez łamigłówek JS) ----------
    const val VIS_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    @Volatile private var visitor: String? = null

    private suspend fun visitor(): String? {
        visitor?.let { return it }
        return call("visitor_id").o("responseContext").o("visitorData").s().also { visitor = it }
    }

    suspend fun audioUrl(videoId: String): String = withContext(Dispatchers.IO) {
        val vd = visitor()
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "VISIONOS").put("clientVersion", "1.02").put("deviceMake", "Apple")
                .put("deviceModel", "RealityDevice17,1").put("userAgent", VIS_UA).put("osName", "visionOS")
                .put("osVersion", "26.5.23O471").put("hl", "pl").put("gl", "PL").also { if (vd != null) it.put("visitorData", vd) }))
            .put("videoId", videoId)
            .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("html5Preference", "HTML5_PREF_WANTS")))
            .put("contentCheckOk", true).put("racyCheckOk", true)
        val b = Request.Builder().url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("User-Agent", VIS_UA).header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Name", "101").header("X-YouTube-Client-Version", "1.02")
        if (vd != null) b.header("X-Goog-Visitor-Id", vd)
        val j = http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) { visitor = null; throw IOException("player HTTP ${r.code}") }
            JSONObject(r.body!!.string())
        }
        val st = j.o("playabilityStatus").o("status").s()
        if (st != "OK") { visitor = null; throw IOException(j.o("playabilityStatus").o("reason").s() ?: st ?: "Utwór niedostępny") }
        pickAudioUrl(j.o("streamingData").o("adaptiveFormats") as? JSONArray ?: JSONArray())
            ?: throw IOException("Brak strumienia audio")
    }

    /**
     * Najlepszy strumień AAC (plik .m4a działa wszędzie, także w Pobranych). Kolejność ważności:
     * 1) nie-DRC — wariant „isDrc" ma ściśniętą dynamikę (głośniej, ale płasko), więc bierzemy go
     *    tylko, gdy nie ma innego; 2) domyślna ścieżka audio (nie dubbing); 3) najwyższy bitrate.
     * Kodek ograniczony do mp4a: EC-3/AC-3 w kontenerze mp4 nie zdekoduje się na wielu telefonach
     * (stąd dawne sztywne preferowanie itag 140). Bez konta 140 (AAC ~128 kb/s) zwykle wygrywa jak dotąd.
     */
    internal fun pickAudioUrl(formats: JSONArray): String? {
        var best: String? = null
        var bestKey = Long.MIN_VALUE
        for (k in 0 until formats.length()) {
            val f = formats.optJSONObject(k) ?: continue
            val url = f.optString("url").takeIf { it.isNotEmpty() } ?: continue
            val mime = f.optString("mimeType")
            if (!mime.startsWith("audio/mp4") || "mp4a" !in mime) continue
            val drc = f.optBoolean("isDrc", false)
            val track = f.optJSONObject("audioTrack")
            val defaultTrack = track == null || track.optBoolean("audioIsDefault", true)
            val key = (if (drc) 0L else 1L shl 42) + (if (defaultTrack) 1L shl 41 else 0L) + f.optLong("bitrate").coerceIn(0, (1L shl 40) - 1)
            if (key > bestKey) { bestKey = key; best = url }
        }
        return best
    }

    // ---------- playlisty (synchronizacja nastrojów) ----------
    suspend fun createPlaylist(title: String, description: String): String? =
        call("playlist/create", JSONObject().put("title", title).put("description", description).put("privacyStatus", "PRIVATE")
            .put("videoIds", JSONArray())).o("playlistId").s()

    suspend fun playlistAdd(playlistId: String, videoId: String) {
        call("browse/edit_playlist", JSONObject().put("playlistId", playlistId)
            .put("actions", JSONArray().put(JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", videoId).put("dedupeOption", "DEDUPE_OPTION_SKIP"))))
    }

    suspend fun playlistRemove(playlistId: String, videoId: String, setVideoId: String) {
        call("browse/edit_playlist", JSONObject().put("playlistId", playlistId)
            .put("actions", JSONArray().put(JSONObject().put("action", "ACTION_REMOVE_VIDEO").put("removedVideoId", videoId).put("setVideoId", setVideoId))))
    }

    // ---------- dodawanie do playlist ----------
    /** Playlista, do której konto może dopisywać. [contains] tylko gdy YouTube to poda (WEB_REMIX zwykle nie podaje). */
    class PlOption(val id: String, val title: String, val contains: Boolean, val thumb: String? = null, val count: String? = null)

    /** Lista własnych (edytowalnych) playlist – jak okno „Zapisz w playliście” w YT Music (z okładkami). */
    suspend fun addToPlaylistOptions(videoId: String?): List<PlOption> {
        val body = JSONObject()
        if (videoId != null) body.put("videoIds", JSONArray().put(videoId)) else body.put("excludeWatchLater", true)
        val j = call("playlist/get_add_to_playlist", body)
        val out = ArrayList<PlOption>()
        fun walk(e: Any?) {
            when (e) {
                is JSONObject -> {
                    val r = e.optJSONObject("playlistAddToOptionRenderer")
                    if (r != null) {
                        val id = r.o("playlistId").s()
                        val t = r.o("title").text()
                        // największa miniatura (Thumb() i tak przeskaluje adres do potrzebnego rozmiaru)
                        val th = r.o("thumbnailRenderer").o("musicThumbnailRenderer").o("thumbnail").o("thumbnails").arr()
                            .lastOrNull()?.o("url").s()?.let { if (it.startsWith("//")) "https:$it" else it }
                        if (id != null && t != null) out.add(PlOption(id, t, r.o("containsSelectedVideos").s() == "ALL", th, r.o("shortBylineText").text()))
                    } else for (k in e.keys()) walk(e.opt(k))
                }
                is JSONArray -> for (i in 0 until e.length()) walk(e.opt(i))
            }
        }
        walk(j)
        return out
    }

    /**
     * Dopisuje utwory paczkami po 100, pomijając te, które już są w playliście
     * (WEB_REMIX ignoruje DEDUPE_OPTION_SKIP i dodaje duplikat, więc sprawdzamy sami). Zwraca liczbę dodanych.
     */
    suspend fun playlistAddMany(playlistId: String, videoIds: List<String>): Int {
        val have = playlistAll("VL$playlistId").filter { it.setVideoId != null }.mapNotNullTo(HashSet()) { it.videoId }
        val todo = videoIds.distinct().filter { it !in have }
        var added = 0
        for (chunk in todo.chunked(100)) {
            val a = JSONArray()
            for (v in chunk) a.put(JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", v).put("dedupeOption", "DEDUPE_OPTION_SKIP"))
            val j = call("browse/edit_playlist", JSONObject().put("playlistId", playlistId).put("actions", a))
            added += j.o("playlistEditResults").arr().count { it.o("playlistEditVideoAddedResultData") != null }
        }
        return added
    }

    /** Nowa playlista od razu z utworami. privacy: PRIVATE / UNLISTED / PUBLIC. */
    suspend fun createPlaylistWith(title: String, privacy: String, videoIds: List<String>): String? {
        val first = videoIds.take(100)
        val id = call("playlist/create", JSONObject().put("title", title).put("privacyStatus", privacy)
            .put("videoIds", JSONArray(first))).o("playlistId").s() ?: return null
        if (videoIds.size > 100) playlistAddMany(id, videoIds.drop(100))
        return id
    }

    /** Wszystkie elementy playlisty (z kontynuacjami). */
    suspend fun playlistAll(browseId: String): List<Item> {
        val body = browseBody(browseId)
        var r = fetch("browse", body)
        val all = ArrayList(r.items)
        var guard = 0
        while (r.cont != null && guard++ < 100) {
            r = more("browse", body, r.cont!!, r.contOld)
            all.addAll(r.items)
        }
        return all.filter { it.kind == Kind.Song && it.videoId != null }
    }
}
