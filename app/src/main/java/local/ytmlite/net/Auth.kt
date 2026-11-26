package local.ytmlite.net

import android.content.Context
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import okhttp3.Request
import okhttp3.Response
import java.security.MessageDigest

/** Sesja YouTube = ciasteczka .youtube.com (z logowania w WebView), trzymane w prywatnych danych aplikacji. */
object Auth {
    private lateinit var prefs: android.content.SharedPreferences
    private val jar = LinkedHashMap<String, String>()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("auth", Context.MODE_PRIVATE)
        synchronized(jar) {
            jar.clear()
            prefs.getString("cookies", null)?.let { parse(it, jar) }
        }
        refresh()
    }

    /** Obserwowalne w Compose (odświeża ekrany po zalogowaniu / wylogowaniu). */
    var signedIn by mutableStateOf(false)
        private set
    val has: Boolean get() = signedIn
    private fun refresh() { signedIn = synchronized(jar) { jar.containsKey("SAPISID") || jar.containsKey("__Secure-3PAPISID") } }

    private fun parse(s: String, into: MutableMap<String, String>) {
        for (part in s.split(';')) {
            val p = part.trim()
            val eq = p.indexOf('=')
            if (eq > 0) into[p.substring(0, eq)] = p.substring(eq + 1)
        }
    }

    private fun save() {
        val s = synchronized(jar) { jar.entries.joinToString("; ") { it.key + "=" + it.value } }
        prefs.edit().putString("cookies", s).apply()
    }

    /** Po zalogowaniu w WebView: ciasteczka music.youtube.com z CookieManagera. */
    fun importFromWebView(): Boolean {
        val raw = CookieManager.getInstance().getCookie("https://music.youtube.com") ?: return false
        val m = LinkedHashMap<String, String>()
        parse(raw, m)
        if (!m.containsKey("SAPISID") && !m.containsKey("__Secure-3PAPISID")) return false
        synchronized(jar) { jar.clear(); jar.putAll(m) }
        save()
        refresh()
        return true
    }

    fun clear() {
        synchronized(jar) { jar.clear() }
        refresh()
        prefs.edit().remove("cookies").apply()
        CookieManager.getInstance().removeAllCookies(null)
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun apply(b: Request.Builder) {
        val cookie: String
        val sap: String?
        val p1: String?
        val p3: String?
        synchronized(jar) {
            if (jar.isEmpty()) return
            cookie = jar.entries.joinToString("; ") { it.key + "=" + it.value }
            sap = jar["SAPISID"] ?: jar["__Secure-3PAPISID"]
            p1 = jar["__Secure-1PAPISID"]
            p3 = jar["__Secure-3PAPISID"]
        }
        b.header("Cookie", cookie)
        if (sap == null) return
        val ts = System.currentTimeMillis() / 1000
        fun h(v: String) = ts.toString() + "_" + sha1("$ts $v ${Yt.ORIGIN}")
        var a = "SAPISIDHASH " + h(sap)
        if (p1 != null) a += " SAPISID1PHASH " + h(p1)
        if (p3 != null) a += " SAPISID3PHASH " + h(p3)
        b.header("Authorization", a)
        b.header("X-Goog-AuthUser", "0")
    }

    /** Google rotuje część ciasteczek (SIDTS/SIDCC) – zapamiętujemy nowe wartości. */
    fun absorb(r: Response) {
        val sc = r.headers("Set-Cookie")
        if (sc.isEmpty()) return
        var dirty = false
        synchronized(jar) {
            if (jar.isEmpty()) return
            for (c in sc) {
                val nv = c.substringBefore(';')
                val eq = nv.indexOf('=')
                if (eq <= 0) continue
                val name = nv.substring(0, eq).trim()
                val v = nv.substring(eq + 1).trim()
                if (v.isEmpty() || v == "EXPIRED" || c.contains("Max-Age=0", true)) continue
                if (jar[name] != v) { jar[name] = v; dirty = true }
            }
        }
        if (dirty) save()
    }
}
