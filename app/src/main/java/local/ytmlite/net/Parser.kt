package local.ytmlite.net

import org.json.JSONArray
import org.json.JSONObject

// --- pomocnicze: bezpieczne zaglądanie w JSON (null zamiast wyjątków) ---
fun Any?.o(k: String): Any? = (this as? JSONObject)?.opt(k)
fun Any?.i(n: Int): Any? = (this as? JSONArray)?.let { if (n < it.length()) it.opt(n) else null }
fun Any?.s(): String? = this as? String
fun Any?.arr(): List<Any?> = (this as? JSONArray)?.let { a -> List(a.length()) { a.opt(it) } } ?: emptyList()

/** Tekst z obiektu { simpleText } albo { runs: [ {text} ] }. */
fun Any?.text(): String? {
    val t = this as? JSONObject ?: return null
    t.optString("simpleText", null as String?)?.let { return it }
    val runs = t.optJSONArray("runs") ?: return null
    val sb = StringBuilder()
    for (k in 0 until runs.length()) sb.append(runs.optJSONObject(k)?.optString("text") ?: "")
    return sb.toString()
}

/** Ogólny parser odpowiedzi YouTube Music (browse / search / next) – zbiera elementy w kolejności dokumentu. */
class Parser {
    val r = Result()
    private val typeWords = setOf("Utwór", "Film", "Song", "Video", "Odcinek", "Episode")

    fun run(root: JSONObject) {
        for (sp in root.o("responseContext").o("serviceTrackingParams").arr())
            for (kv in sp.o("params").arr())
                if (kv.o("key").s() == "logged_in") r.loggedIn = kv.o("value").s() == "1"
        walk(root)
    }

    private fun add(it: Item?) { if (it != null) r.items.add(it) }

    private fun walk(e: Any?) {
        when (e) {
            is JSONArray -> for (k in 0 until e.length()) walk(e.opt(k))
            is JSONObject -> {
                val keys = e.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val v = e.opt(name)
                    when (name) {
                        "musicResponsiveListItemRenderer" -> add(responsive(v as? JSONObject ?: continue))
                        "musicTwoRowItemRenderer" -> add(twoRow(v as? JSONObject ?: continue))
                        "playlistPanelVideoRenderer" -> add(panel(v as? JSONObject ?: continue))
                        "playlistPanelVideoWrapperRenderer" -> walk(v.o("primaryRenderer"))
                        "musicShelfRenderer" -> shelf(v)
                        "musicCarouselShelfRenderer" -> carousel(v)
                        "gridRenderer" -> { header(v.o("header").o("gridHeaderRenderer").o("title").text(), null, null); walk(v.o("items")); walk(v.o("continuations")) }
                        "musicCardShelfRenderer" -> card(v)
                        // własna playlista: YouTube owija nagłówek w wersję edytowalną (cudze playlisty i albumy jej nie mają)
                        "musicEditablePlaylistDetailHeaderRenderer" -> { r.editable = true; walk(v) }
                        "musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer" -> pageHeader(v, false)
                        "musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer" -> pageHeader(v, true)
                        "likeButtonRenderer" -> if (r.like == 0) r.like = if (v.o("likeStatus").s() == "LIKE") 1 else 2
                        "activeAccountHeaderRenderer" -> {
                            if (r.account == null) r.account = v.o("accountName").text()
                            if (r.accountPhoto == null) r.accountPhoto = thumbs(v.o("accountPhoto").o("thumbnails")).second
                        }
                        "continuationCommand" -> if (r.cont == null) { r.cont = v.o("token").s(); r.contOld = false }
                        "nextContinuationData", "nextRadioContinuationData" -> if (r.cont == null) { r.cont = v.o("continuation").s(); r.contOld = true }
                        "chipCloudRenderer" -> if (r.chips.isNullOrEmpty()) {
                            r.chips = v.o("chips").arr().mapNotNull { c ->
                                val cr = c.o("chipCloudChipRenderer")
                                val be = cr.o("navigationEndpoint").o("browseEndpoint")
                                val t = cr.o("text").text()
                                val bid = be.o("browseId").s()
                                if (t != null && bid != null) Chip(t, bid, be.o("params").s()) else null
                            }
                        }
                        "responseContext", "frameworkUpdates", "trackingParams", "menu",
                        "automixPreviewVideoRenderer", "thumbnail", "thumbnailRenderer", "musicTastebuilderShelfRenderer" -> {}
                        else -> if (v is JSONObject || v is JSONArray) walk(v)
                    }
                }
            }
        }
    }

    private fun header(title: String?, browseId: String?, prms: String?, query: String? = null) {
        if (title.isNullOrBlank()) return
        r.items.add(Item(Kind.Header, title).also { it.browseId = browseId; it.params = prms; it.query = query })
    }

    private fun shelf(v: Any?) {
        val tr = v.o("title")
        val be = tr.o("runs").i(0).o("navigationEndpoint").o("browseEndpoint")
        header(tr.text(), be.o("browseId").s(), be.o("params").s())
        walk(v.o("contents"))
        val se = v.o("bottomEndpoint").o("searchEndpoint")
        if (se is JSONObject) r.items.add(Item(Kind.More, "Pokaż wszystkie").also { it.query = se.o("query").s(); it.params = se.o("params").s() })
        walk(v.o("continuations"))
    }

    private fun carousel(v: Any?) {
        val hd = v.o("header").o("musicCarouselShelfBasicHeaderRenderer")
        var be = hd.o("moreContentButton").o("buttonRenderer").o("navigationEndpoint").o("browseEndpoint")
        if (be !is JSONObject) be = hd.o("title").o("runs").i(0).o("navigationEndpoint").o("browseEndpoint")
        header(hd.o("title").text(), be.o("browseId").s(), be.o("params").s())
        walk(v.o("contents"))
    }

    private fun card(v: Any?) {
        header(v.o("header").o("musicCardShelfHeaderBasicRenderer").o("title").text() ?: "Najlepszy wynik", null, null)
        val it = fromNav(v.o("title").o("runs").i(0).o("navigationEndpoint"))
        if (it != null) {
            it.title = v.o("title").text() ?: ""
            it.sub = v.o("subtitle").text() ?: ""
            runs(v.o("subtitle"), it)
            val (sm, bg) = thumbs(v.o("thumbnail").o("musicThumbnailRenderer").o("thumbnail").o("thumbnails"))
            it.thumb = sm; it.thumbBig = bg
            if (it.kind == Kind.Song) it.sub = stripType(it.sub, it)
            add(it)
        }
        val from = r.items.size
        walk(v.o("contents"))
        if (it != null) {
            val who = if (it.kind == Kind.Artist) it.title else it.sub.split(" • ").first()
            for (k in from until r.items.size) {
                val s = r.items[k]
                if (s.kind == Kind.Song && s.sub.isEmpty()) { s.sub = who; if (it.kind == Kind.Artist && s.artistId == null) s.artistId = it.browseId }
            }
        }
    }

    private fun watch(nav: Any?): String? {
        val we = nav.o("watchEndpoint")
        val pl = we.o("playlistId").s() ?: nav.o("watchPlaylistEndpoint").o("playlistId").s() ?: return null
        return (we.o("videoId").s() ?: "") + "|" + pl
    }

    private fun pageHeader(v: Any?, immersive: Boolean) {
        if (r.title == null) r.title = v.o("title").text()
        if (r.radioId == null) r.radioId = watch(v.o("startRadioButton").o("buttonRenderer").o("navigationEndpoint"))
        if (r.shuffleId == null) r.shuffleId = watch(v.o("playButton").o("buttonRenderer").o("navigationEndpoint"))
        if (immersive) {
            if (r.type == null) r.type = "Wykonawca"
            val stats = listOfNotNull(v.o("monthlyListenerCount").text()?.takeIf { it.isNotBlank() },
                v.o("subscriptionButton").o("subscribeButtonRenderer").o("subscriberCountText").text()?.takeIf { it.isNotBlank() }?.let { "$it subskrybentów" })
            if (stats.isNotEmpty() && r.sub == null) r.sub = stats.joinToString(" • ")
        } else {
            val first = v.o("subtitle").o("runs").i(0).o("text").s()
            if (!first.isNullOrBlank() && first.length < 20 && r.type == null) r.type = first
        }
        val parts = ArrayList<String>()
        v.o("straplineTextOne").text()?.takeIf { it.isNotBlank() }?.let { parts.add(it); if (r.artist == null) r.artist = it }
        for (k in listOf("subtitle", "secondSubtitle")) v.o(k).text()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (parts.isNotEmpty() && r.sub == null) r.sub = parts.joinToString(" • ")
        var th = v.o("thumbnail").o("musicThumbnailRenderer").o("thumbnail").o("thumbnails")
        if (th !is JSONArray) th = v.o("thumbnail").o("croppedSquareThumbnailRenderer").o("thumbnail").o("thumbnails")
        if (th is JSONArray && r.thumb == null) {
            r.thumb = thumbs(th).second
            if (immersive) r.banner = r.thumb
        }
    }

    private fun pageType(be: Any?) = be.o("browseEndpointContextSupportedConfigs").o("browseEndpointContextMusicConfig").o("pageType").s()

    private fun kindOf(pt: String?, id: String): Kind = when (pt) {
        "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> Kind.Album
        "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL", "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" -> Kind.Artist
        "MUSIC_PAGE_TYPE_PLAYLIST" -> Kind.Playlist
        else -> if (id.startsWith("MPRE")) Kind.Album else if (id.startsWith("UC") || id.startsWith("MPLA")) Kind.Artist else Kind.Playlist
    }

    private fun fromNav(nav: Any?): Item? {
        val we = nav.o("watchEndpoint")
        we.o("videoId").s()?.let { vid -> return Item(Kind.Song).also { it.videoId = vid; it.playlistId = we.o("playlistId").s() } }
        val be = nav.o("browseEndpoint")
        be.o("browseId").s()?.let { id ->
            val k = kindOf(pageType(be), id)
            return Item(k).also { it.browseId = id; it.params = be.o("params").s(); it.round = k == Kind.Artist }
        }
        nav.o("watchPlaylistEndpoint").o("playlistId").s()?.let { pl -> return Item(Kind.Playlist).also { it.playlistId = pl; it.browseId = "VL$pl" } }
        return null
    }

    private fun runs(text: Any?, it: Item) {
        for (run in text.o("runs").arr()) {
            val be = run.o("navigationEndpoint").o("browseEndpoint")
            if (be !is JSONObject) continue
            val pt = pageType(be)
            val id = be.o("browseId").s()
            if (pt == "MUSIC_PAGE_TYPE_ALBUM") { if (it.albumId == null) it.albumId = id; if (it.album == null) it.album = run.o("text").s() }
            else if (pt == "MUSIC_PAGE_TYPE_ARTIST" || pt == "MUSIC_PAGE_TYPE_USER_CHANNEL") { if (it.artistId == null) it.artistId = id }
        }
    }

    private fun isDur(s: String) = s.length in 4..8 && s.contains(':') && s.all { it.isDigit() || it == ':' }

    private fun stripType(sub: String, it: Item): String {
        val segs = sub.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        if (segs.size > 1 && segs[0] in typeWords) segs.removeAt(0)
        for (k in segs.indices.reversed()) {
            if (isDur(segs[k])) { if (it.dur == null) it.dur = segs[k]; segs.removeAt(k) }
            else if (it.album != null && segs[k] == it.album && segs.size > 1) segs.removeAt(k)
        }
        return segs.joinToString(" • ")
    }

    private fun thumbs(arr: Any?): Pair<String?, String?> {
        var small: String? = null; var big: String? = null
        var sw = Int.MAX_VALUE; var bw = 0
        for (t in arr.arr()) {
            var u = t.o("url").s() ?: continue
            if (u.startsWith("//")) u = "https:$u"
            val w = (t as? JSONObject)?.optInt("width", 0) ?: 0
            if (w >= 56 && w < sw) { sw = w; small = u }
            if (w >= bw) { bw = w; big = u }
        }
        return (small ?: big) to (big ?: small)
    }

    private fun explicit(badges: Any?) = badges.arr().any { it.o("musicInlineBadgeRenderer").o("icon").o("iconType").s() == "MUSIC_EXPLICIT_BADGE" }

    private fun responsive(rr: JSONObject): Item? {
        val cols = rr.optJSONArray("flexColumns") ?: return null
        if (cols.length() == 0) return null
        fun col(k: Int) = cols.opt(k).o("musicResponsiveListItemFlexColumnRenderer").o("text")
        val it = Item()
        val c0 = col(0)
        it.title = c0.text() ?: ""
        it.videoId = rr.o("playlistItemData").o("videoId").s()
            ?: c0.o("runs").i(0).o("navigationEndpoint").o("watchEndpoint").o("videoId").s()
            ?: rr.o("overlay").o("musicItemThumbnailOverlayRenderer").o("content").o("musicPlayButtonRenderer").o("playNavigationEndpoint").o("watchEndpoint").o("videoId").s()
        it.setVideoId = rr.o("playlistItemData").o("playlistSetVideoId").s()
        val segs = ArrayList<String>()
        for (k in 1 until cols.length()) {
            val c = col(k)
            runs(c, it)
            val t = c.text()
            if (t.isNullOrBlank()) continue
            for (raw in t.split(" • ")) {
                val s = raw.trim()
                if (s.isEmpty()) continue
                if (it.album != null && s == it.album && it.videoId != null) continue
                if (isDur(s)) { if (it.dur == null) it.dur = s; continue }
                if (k >= 2 && it.videoId != null) continue
                segs.add(s)
            }
        }
        val fx =rr.o("fixedColumns").i(0).o("musicResponsiveListItemFixedColumnRenderer").o("text").text()
        if (fx != null && isDur(fx) && it.dur == null) it.dur = fx
        val nav = fromNav(rr.o("navigationEndpoint"))
        if (nav != null && nav.kind != Kind.Song) {
            it.kind = nav.kind; it.browseId = nav.browseId; it.params = nav.params; it.round = nav.round
            it.videoId = null; it.dur = null; it.album = null; it.albumId = null
            segs.clear()
            col(1).text()?.takeIf { it.isNotBlank() }?.let { segs.add(it.trim()) }
        } else if (it.videoId != null) {
            it.kind = Kind.Song
            if (segs.isNotEmpty() && segs[0] in typeWords) segs.removeAt(0)
        } else return null
        it.sub = segs.joinToString(" • ")
        val (sm, bg) = thumbs(rr.o("thumbnail").o("musicThumbnailRenderer").o("thumbnail").o("thumbnails"))
        it.thumb = sm; it.thumbBig = bg
        it.grey = rr.o("musicItemRendererDisplayPolicy").s() == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"
        it.explicit = explicit(rr.o("badges"))
        rr.o("index").text()?.takeIf { it.isNotBlank() }?.let { idx -> it.index = idx.trim() }
        return it
    }

    private fun twoRow(rr: JSONObject): Item? {
        val it = fromNav(rr.o("navigationEndpoint")) ?: return null
        it.title = rr.o("title").text() ?: ""
        val sub = rr.o("subtitle")
        it.sub = sub.text() ?: ""
        runs(sub, it)
        if (it.kind == Kind.Song) it.sub = stripType(it.sub, it)
        val (sm, bg) = thumbs(rr.o("thumbnailRenderer").o("musicThumbnailRenderer").o("thumbnail").o("thumbnails"))
        it.thumb = sm; it.thumbBig = bg
        it.card = true
        it.explicit = explicit(rr.o("subtitleBadges"))
        return it
    }

    private fun panel(rr: JSONObject): Item? {
        val vid = rr.o("videoId").s() ?: return null
        val it = Item(Kind.Song, rr.o("title").text() ?: "")
        it.videoId = vid
        it.dur = rr.o("lengthText").text()
        val lb = rr.o("longBylineText")
        runs(lb, it)
        it.sub = rr.o("shortBylineText").text() ?: (lb.text() ?: "").split(" • ").first()
        val (sm, bg) = thumbs(rr.o("thumbnail").o("thumbnails"))
        it.thumb = sm; it.thumbBig = bg
        it.setVideoId = rr.o("playlistSetVideoId").s()
        return it
    }
}
