package local.ytmlite.update

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Stan okna aktualizacji. Pobieranie żyje tu, nie w composable, więc przetrwa obrót / rekompozycję. */
object UpdateUi {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var checkedThisRun = false

    var available by mutableStateOf<AppUpdater.Update?>(null)
        private set
    var showDialog by mutableStateOf(false)
    /** null = nie pobiera; 0..1 postęp; -1 nieznany rozmiar. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var apk by mutableStateOf<File?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Raz na uruchomienie procesu, po cichu (bez sieci = nic nie pokazujemy). */
    fun checkOnStart(ctx: Context) {
        if (checkedThisRun) return
        checkedThisRun = true
        val app = ctx.applicationContext
        scope.launch {
            val u = AppUpdater.fetch(app).getOrNull()
            if (u != null) offer(u) else AppUpdater.cleanup(app)
        }
    }

    /** Ręczne sprawdzenie; say dostaje komunikat, gdy nie ma czego pokazać. */
    fun checkNow(ctx: Context, say: (String) -> Unit) {
        val app = ctx.applicationContext
        scope.launch {
            AppUpdater.fetch(app).fold(
                onSuccess = { u ->
                    if (u != null) offer(u)
                    else say("Masz najnowszą wersję (${AppUpdater.installedVersionName(app)})")
                },
                onFailure = { say("Nie udało się sprawdzić aktualizacji") },
            )
        }
    }

    private fun offer(u: AppUpdater.Update) {
        if (available?.versionCode != u.versionCode) { apk = null; error = null }
        available = u
        showDialog = true
    }

    fun download(ctx: Context) {
        val u = available ?: return
        if (progress != null) return
        val app = ctx.applicationContext
        scope.launch {
            progress = 0f
            error = null
            try {
                val f = AppUpdater.download(app, u) { progress = it }
                apk = f
                if (AppUpdater.canInstall(app)) AppUpdater.install(app, f)
            } catch (e: Exception) {
                error = "Nie udało się pobrać: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                progress = null
            }
        }
    }
}
