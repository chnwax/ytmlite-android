package local.ytmlite.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.ytmlite.net.Item
import local.ytmlite.net.Yt
import local.ytmlite.player.Playback
import local.ytmlite.ui.PageState

/**
 * Usuwanie utworów z własnej playlisty. Utwór znika z listy od razu, a na konto trafia dopiero po [UNDO_MS] —
 * do tego czasu można cofnąć. Zamknięcie aplikacji w tym czasie = utwór zostaje w playliście (bezpieczna strona).
 * Playlisty nastrojów idą przez [Moods], żeby lokalny stan nastrojów od razu się zgadzał.
 */
object PlaylistEdit {
    const val UNDO_MS = 5000L

    class Pending(val page: PageState, val item: Item, val index: Int, val job: Job)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var pending by mutableStateOf<Pending?>(null)
        private set

    /** Czy utwór można usunąć z tej strony: własna playlista (nagłówek edytowalny) i wpis playlisty (setVideoId). */
    fun canRemove(page: PageState?, it: Item): Boolean =
        page != null && page.editable && it.videoId != null && it.setVideoId != null && page.browseId?.startsWith("VL") == true

    fun remove(page: PageState, it: Item) {
        if (!canRemove(page, it)) return
        commitNow() // poprzednie usunięcie wysyłamy od razu, cofać można tylko ostatnie
        val idx = page.items.indexOf(it)
        if (idx < 0) return
        page.items.removeAt(idx)
        pending = Pending(page, it, idx, scope.launch { delay(UNDO_MS); commitNow() })
    }

    fun undo() {
        val p = pending ?: return
        p.job.cancel()
        pending = null
        p.page.items.add(p.index.coerceAtMost(p.page.items.size), p.item)
    }

    fun commitNow() {
        val p = pending ?: return
        p.job.cancel()
        pending = null
        scope.launch { send(p) }
    }

    private suspend fun send(p: Pending) {
        val id = p.item.videoId ?: return
        try {
            when (val cat = Moods.categoryOf(p.page.title)) {
                Moods.BEST -> if (Moods.isBest(id)) { Moods.setBest(id, false); return }
                in Moods.indices -> if (Moods.get(id) == cat) { Moods.set(id, Moods.NONE); return }
            }
            Yt.playlistRemove(p.page.browseId!!.removePrefix("VL"), id, p.item.setVideoId!!)
        } catch (e: Exception) {
            // nie udało się — utwór wraca na listę, żeby nie udawać usunięcia
            if (!p.page.items.contains(p.item)) p.page.items.add(p.index.coerceAtMost(p.page.items.size), p.item)
            Playback.say("Nie udało się usunąć: " + (e.message ?: "błąd połączenia"))
        }
    }
}
