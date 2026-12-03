package local.ytmlite

import local.ytmlite.net.Yt
import local.ytmlite.player.isNetworkFailure
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class PlaybackLogicTest {
    private fun format(url: String, mime: String, bitrate: Long, drc: Boolean = false, defaultTrack: Boolean? = null) =
        JSONObject().put("url", url).put("mimeType", mime).put("bitrate", bitrate).also {
            if (drc) it.put("isDrc", true)
            if (defaultTrack != null) it.put("audioTrack", JSONObject().put("audioIsDefault", defaultTrack))
        }

    private val aac = "audio/mp4; codecs=\"mp4a.40.2\""

    @Test
    fun `wybiera AAC o najwyzszym bitrate`() {
        val formats = JSONArray()
            .put(format("he", "audio/mp4; codecs=\"mp4a.40.5\"", 48_000))
            .put(format("aac128", aac, 130_000))
            .put(format("opus", "audio/webm; codecs=\"opus\"", 160_000))
        assertEquals("aac128", Yt.pickAudioUrl(formats))
    }

    @Test
    fun `pomija wersje DRC gdy jest zwykla`() {
        val formats = JSONArray()
            .put(format("drc", aac, 131_000, drc = true))
            .put(format("plain", aac, 130_000))
        assertEquals("plain", Yt.pickAudioUrl(formats))
        // Gdy jest tylko DRC — lepsze to niż brak dźwięku.
        assertEquals("drc", Yt.pickAudioUrl(JSONArray().put(format("drc", aac, 131_000, drc = true))))
    }

    @Test
    fun `nie wybiera dubbingu ani kodekow Dolby`() {
        val formats = JSONArray()
            .put(format("dub", aac, 140_000, defaultTrack = false))
            .put(format("orig", aac, 130_000, defaultTrack = true))
            .put(format("ec3", "audio/mp4; codecs=\"ec-3\"", 384_000))
        assertEquals("orig", Yt.pickAudioUrl(formats))
        assertNull(Yt.pickAudioUrl(JSONArray().put(format("ec3", "audio/mp4; codecs=\"ec-3\"", 384_000))))
    }

    @Test
    fun `brak sieci rozpoznawany takze gleboko w przyczynach`() {
        assertTrue(isNetworkFailure(IOException("wrapper", UnknownHostException("rr1---sn.googlevideo.com"))))
        assertTrue(isNetworkFailure(RuntimeException(IOException(SocketTimeoutException("timeout")))))
        assertFalse(isNetworkFailure(IOException("Serwer odrzucił strumień (403)")))
        assertFalse(isNetworkFailure(null))
    }
}
