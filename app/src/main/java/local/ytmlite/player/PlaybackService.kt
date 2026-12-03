package local.ytmlite.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import local.ytmlite.MainActivity
import local.ytmlite.data.AudioCache

/** Odtwarzanie w tle: ExoPlayer + MediaSession (powiadomienie, ekran blokady, słuchawki BT). */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    // ResolvingDataSource i DefaultMediaSourceFactory są w Media3 oznaczone jako @UnstableApi
    // (API może się zmienić między wersjami). Używamy ich świadomie — adnotacja to potwierdza
    // i przywraca działanie lintu, który wcześniej kończył się błędem.
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // ytm://a/<videoId> -> plik z cache/pobranych (pobierany w wątku ładowania ExoPlayera)
        val ds = ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
            if (spec.uri.scheme == "ytm") spec.withUri(Uri.fromFile(AudioCache.getBlocking(spec.uri.lastPathSegment!!))) else spec
        }
        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, p).setSessionActivity(open).build()
        Playback.attach(p)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        Playback.detach()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
