package local.ytmlite.net

enum class Kind { Song, Album, Playlist, Artist, Header, More, Info }

/** Element listy (utwór, album, playlista, wykonawca albo nagłówek sekcji) – odpowiednik Item z wersji PC. */
class Item(
    var kind: Kind = Kind.Song,
    var title: String = "",
    var sub: String = "",
) {
    var album: String? = null
    var dur: String? = null
    var videoId: String? = null
    var browseId: String? = null
    var params: String? = null
    var playlistId: String? = null
    var query: String? = null
    var thumb: String? = null
    var thumbBig: String? = null
    var artistId: String? = null
    var albumId: String? = null
    var setVideoId: String? = null
    var index: String? = null
    var grey = false
    var round = false
    var card = false
    var explicit = false
    var like = 0 // 0 nieznany, 1 polubiony, 2 obojętny

    val art: String? get() = thumbBig ?: thumb
}

/** Wynik jednego zapytania InnerTube. */
class Result {
    val items = ArrayList<Item>()
    var title: String? = null
    var sub: String? = null
    var thumb: String? = null
    var artist: String? = null
    var type: String? = null
    var banner: String? = null
    var cont: String? = null
    var contOld = false
    var account: String? = null
    var accountPhoto: String? = null
    var radioId: String? = null
    var shuffleId: String? = null
    var like = 0
    var loggedIn: Boolean? = null
    /** Własna playlista użytkownika (nagłówek musicEditablePlaylistDetailHeaderRenderer) — można z niej usuwać. */
    var editable = false
    var chips: List<Chip>? = null
}

data class Chip(val text: String, val browseId: String, val params: String?)
