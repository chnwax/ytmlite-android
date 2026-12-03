package local.ytmlite

import android.app.Application
import local.ytmlite.data.AudioCache
import local.ytmlite.data.Downloads
import local.ytmlite.data.Moods
import local.ytmlite.net.Auth
import local.ytmlite.player.Playback
import local.ytmlite.ui.SearchState

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Auth.init(this)
        AudioCache.init(this)
        Downloads.init(this)
        Moods.init(this)
        Playback.init(this)
        SearchState.init(this)
        if (Auth.has) Moods.sync()
    }
}
