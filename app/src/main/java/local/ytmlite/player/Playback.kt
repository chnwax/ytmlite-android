package local.ytmlite.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import local.ytmlite.data.AudioCache
import local.ytmlite.data.Moods
import local.ytmlite.data.Stats
import local.ytmlite.net.Item
import local.ytmlite.net.Kind
import local.ytmlite.ui.PageState
import local.ytmlite.ui.sized
import kotlin.random.Random

/**
 * Kolejka i sterowanie – ta sama logika co na PC: sprawiedliwe losowanie (cała playlista), nowe tasowanie
 * co okrążenie z oknem ochronnym, radio po końcu kolejki, szybkie oznaczanie nastrojów.
 */
object Playback {
    private lateinit var app: Context
    private lateinit var prefs: android.content.SharedPreferences
    var player: ExoPlayer? = null
        private set
    private var future: ListenableFuture<MediaController>? = null
    private val pending = ArrayList<(ExoPlayer) -> Unit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val queue = mutableStateListOf<Item>()
    var index by mutableIntStateOf(-1)
    val now: Item? get() = queue.getOrNull(index)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(0) // 0 wył., 1 wszystkie, 2 jeden
    var error by mutableStateOf<String?>(null)
    var toast by mutableStateOf<String?>(null)

    private var src: PageState? = null
    private var orig: List<Item>? = null
    private var radioing = false
    private var fails = 0
    private var ticker: Job? = null

    // szybkie oznaczanie
    var tagMode by mutableStateOf(false)
    var tagFromMid by mutableStateOf(true)
    var tagPage: PageState? = null
    private var tagSeek = false

    fun init(ctx: Context) {
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("player", Context.MODE_PRIVATE)
        shuffle = prefs.getBoolean("shuffle", false)
        repeat = prefs.getInt("repeat", 0)
    }

    private fun save() { prefs.edit().putBoolean("shuffle", shuffle).putInt("repeat", repeat).apply() }

    fun say(s: String) { toast = s }

    private fun ensure(action: (ExoPlayer) -> Unit) {
        player?.let { action(it); return }
        pending.add(action)
        if (future == null) future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
    }

    fun attach(p: ExoPlayer) {
        player = p
        p.addListener(listener)
        p.repeatMode = if (repeat == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        Stats.position = { (p.currentPosition / 1000.0) to p.isPlaying }
        pending.forEach { it(p) }
        pending.clear()
    }

    fun detach() {
        player = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
        playing = false
    }

    private fun mediaItem(it: Item): MediaItem = MediaItem.Builder()
        .setMediaId(it.videoId!!)
        .setUri("ytm://a/${it.videoId}")
        .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(it.sub).setAlbumTitle(it.album)
            .setArtworkUri(sized(it.art, 544)?.let(Uri::parse)).build())
        .build()

    // ---------------- kolejka ----------------

    fun setQueue(list: List<Item>, start: Int, source: PageState?) {
        if (list.isEmpty()) return
        val l = list.toMutableList()
        var s = start.coerceIn(0, l.size - 1)
        orig = null
        if (shuffle && l.size > 1) { orig = list.toList(); val c = l.removeAt(s); l.shuffle(); l.add(0, c); s = 0 }
        src = source
        fails = 0
        queue.clear(); queue.addAll(l); index = s
        ensure { p -> p.setMediaItems(l.map(::mediaItem), s, 0); p.prepare(); p.play() }
    }

    fun playItem(page: PageState, it: Item) {
        if (it.grey || it.videoId == null) return
        if (page.collection) {
            var songs = page.playSongs()
            var idx = songs.indexOf(it)
            if (idx < 0) { songs = page.songs(); idx = songs.indexOf(it) }
            setQueue(songs, idx, page)
            if (page.hasMore) completeQueue(page)
        } else {
            setQueue(listOf(it), 0, null)
            radio(it, false)
        }
    }

    fun playAll(page: PageState, shuf: Boolean) = scope.launch {
        if (page.hasMore && page.collection) { say("Wczytywanie całej playlisty…"); page.loadAll() }
        val songs = page.playSongs()
        if (songs.isEmpty()) { say("Brak utworów pasujących do wybranych nastrojów"); return@launch }
        shuffle = shuf; save()
        setQueue(songs, if (shuf) Random.nextInt(songs.size) else 0, page)
    }

    private fun completeQueue(page: PageState) = scope.launch {
        val q0 = queue.firstOrNull()
        page.loadAll()
        if (queue.firstOrNull() !== q0) return@launch
        val have = queue.mapNotNull { it.videoId }.toHashSet()
        val add = page.playSongs().filter { it.videoId !in have }
        if (add.isEmpty()) return@launch
        if (shuffle) replaceUpcoming((queue.drop(index + 1) + add).shuffled())
        else appendItems(add)
        orig = orig?.plus(add)
    }

    private fun appendItems(l: List<Item>) {
        if (l.isEmpty()) return
        queue.addAll(l)
        player?.addMediaItems(l.map(::mediaItem))
    }

    private fun replaceUpcoming(l: List<Item>) {
        val p = player ?: return
        while (queue.size > index + 1) queue.removeAt(queue.size - 1)
        queue.addAll(l)
        if (p.mediaItemCount > index + 1) p.removeMediaItems(index + 1, p.mediaItemCount)
        p.addMediaItems(l.map(::mediaItem))
        prefetchAhead()
    }

    fun playNext(it: Item) {
        if (queue.isEmpty()) { setQueue(listOf(it), 0, null); return }
        queue.add(index + 1, it)
        player?.addMediaItem(index + 1, mediaItem(it))
        say("Zagra jako następny")
    }

    fun addToQueue(it: Item) {
        if (queue.isEmpty()) { setQueue(listOf(it), 0, null); return }
        appendItems(listOf(it))
        say("Dodano do kolejki")
    }

    fun remove(i: Int) {
        if (i < 0 || i >= queue.size || i == index) return
        queue.removeAt(i)
        player?.removeMediaItem(i)
        if (i < index) index--
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in queue.indices || to !in queue.indices) return
        val it = queue.removeAt(from)
        queue.add(to, it)
        player?.moveMediaItem(from, to)
        index = player?.currentMediaItemIndex ?: index
    }

    fun jump(i: Int) { val p = player ?: return; if (i in queue.indices) { p.seekTo(i, 0); p.play() } }

    fun startRadio(it: Item) { setQueue(listOf(it), 0, null); radio(it, false); say("Radio: ${it.title}") }

    fun startWatch(watch: String, title: String) = scope.launch {
        val vid = watch.substringBefore('|').ifEmpty { null }
        val rp = PageState.radio(vid, watch.substringAfter('|'))
        rp.load()
        val s = rp.songs()
        if (s.isNotEmpty()) { setQueue(s, 0, rp); say(title) }
    }

    private fun radio(seed: Item, advance: Boolean) {
        if (radioing || seed.videoId == null) return
        radioing = true
        scope.launch {
            try {
                val rp = PageState.radio(seed.videoId)
                val r = rp.load() ?: return@launch
                if (seed.like == 0 && r.like != 0) seed.like = r.like
                val have = queue.mapNotNull { it.videoId }.toHashSet()
                val add = rp.songs().filter { it.videoId !in have }
                if (add.isEmpty() || now == null) return@launch
                appendItems(add)
                src = rp
                if (advance) { player?.seekToNextMediaItem(); player?.play() }
            } finally { radioing = false }
        }
    }

    // ---------------- sterowanie ----------------

    fun toggle() { val p = player ?: return; if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() } }
    fun seek(ms: Long) { player?.seekTo(ms); positionMs = ms }

    fun next() {
        val p = player ?: return
        if (tagMode) { tagNext(); return }
        if (p.hasNextMediaItem()) p.seekToNextMediaItem() else handleEnd()
    }

    fun prev() {
        val p = player ?: return
        if (p.currentPosition > 4000 || !p.hasPreviousMediaItem()) p.seekTo(0) else p.seekToPreviousMediaItem()
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        save()
        if (queue.size > 1 && index >= 0) {
            val upcoming = queue.drop(index + 1)
            if (shuffle) { orig = queue.toList(); replaceUpcoming(upcoming.shuffled()) }
            else orig?.let { o -> val pos = o.withIndex().associate { it.value to it.index }; replaceUpcoming(upcoming.sortedBy { pos[it] ?: Int.MAX_VALUE }) }
        }
        say(if (shuffle) "Losowo: włączone" else "Losowo: wyłączone")
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        player?.repeatMode = if (repeat == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        save()
        say(when (repeat) { 0 -> "Powtarzanie wyłączone"; 1 -> "Powtarzanie: wszystkie"; else -> "Powtarzanie: jeden utwór" })
    }

    /** Koniec kolejki: powtarzanie (nowe tasowanie), dociągnięcie kolekcji albo radio. */
    private fun handleEnd() {
        val p = player ?: return
        if (tagMode) { endTagging(true); return }
        if (repeat == 1 && queue.size > 1) {
            val l = queue.toMutableList()
            if (shuffle && l.size > 2) {
                val k = minOf(30, l.size / 4)
                val recent = l.takeLast(k).toHashSet()
                l.shuffle()
                for (i in 0 until k) if (l[i] in recent) for (t in 0 until 8) {
                    val j = k + Random.nextInt(l.size - k)
                    if (l[j] !in recent) { val x = l[i]; l[i] = l[j]; l[j] = x; break }
                }
            }
            queue.clear(); queue.addAll(l); index = 0
            p.setMediaItems(l.map(::mediaItem), 0, 0); p.prepare(); p.play()
            return
        }
        val s = src
        if (s != null && s.hasMore) {
            scope.launch {
                s.load(true)
                val have = queue.mapNotNull { it.videoId }.toHashSet()
                val add = s.playSongs().filter { it.videoId !in have }
                if (add.isNotEmpty()) { appendItems(if (shuffle) add.shuffled() else add); p.seekToNextMediaItem(); p.play() }
                else now?.let { radio(it, true) }
            }
            return
        }
        now?.let { radio(it, true) }
    }

    private fun prefetchAhead() {
        for (k in 1..2) AudioCache.prefetch(queue.getOrNull(index + k)?.videoId)
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player ?: return
            Stats.end(positionMs / 1000.0)
            index = p.currentMediaItemIndex
            positionMs = 0
            durationMs = 0
            error = null
            Stats.begin(now?.videoId)
            prefetchAhead()
            tagSeek = tagMode
            // dokładamy radio zawczasu, żeby "następny" działał też z powiadomienia
            if (!tagMode && repeat == 0 && index >= queue.size - 2 && (src == null || src?.hasMore == false) && !radioing) now?.let { radio(it, false) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playing = isPlaying
            if (isPlaying) { fails = 0; startTicker() }
            val p = player ?: return
            if (isPlaying && tagSeek && tagFromMid && p.duration > 20_000) { tagSeek = false; p.seekTo((p.duration * 0.3).toLong()) }
        }

        override fun onPlaybackStateChanged(state: Int) {
            buffering = state == Player.STATE_BUFFERING
            if (state == Player.STATE_ENDED) handleEnd()
            player?.let { if (it.duration > 0) durationMs = it.duration }
        }

        override fun onPlayerError(e: PlaybackException) {
            error = e.cause?.message ?: e.message ?: "Błąd odtwarzania"
            val p = player ?: return
            if (++fails < 5 && p.hasNextMediaItem()) scope.launch { delay(1200); p.seekToNextMediaItem(); p.prepare(); p.play() }
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val p = player ?: break
                positionMs = p.currentPosition
                if (p.duration > 0) durationMs = p.duration
                if (!p.isPlaying) break
                delay(500)
            }
        }
    }

    // ---------------- szybkie oznaczanie nastrojów ----------------

    fun startTagging(page: PageState) = scope.launch {
        if (tagMode) return@launch
        if (page.hasMore) { say("Wczytywanie całej playlisty…"); page.loadAll() }
        val untagged = page.songs().filter { Moods.get(it.videoId) < 0 }
        if (untagged.isEmpty()) { say("Wszystkie utwory mają już nastrój"); return@launch }
        tagMode = true
        tagPage = page
        val sh = shuffle
        shuffle = false // po kolei
        setQueue(untagged, 0, null)
        shuffle = sh
    }

    fun tagPick(mood: Int) {
        if (!tagMode) return
        Moods.set(now?.videoId, mood)
        tagNext()
    }

    fun tagNext() {
        val p = player ?: return
        if (p.hasNextMediaItem()) p.seekToNextMediaItem() else endTagging(true)
    }

    fun endTagging(done: Boolean) {
        if (!tagMode) return
        tagMode = false
        tagSeek = false
        if (done) say("Gotowe – wszystkie utwory mają nastrój")
    }

    @Suppress("unused") private fun kindCheck(it: Item) = it.kind == Kind.Song
}
