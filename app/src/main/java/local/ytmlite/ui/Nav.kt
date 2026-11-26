package local.ytmlite.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

sealed class Screen {
    data object Home : Screen()
    data object Search : Screen()
    data object Library : Screen()
    class Page(val p: PageState) : Screen()
    data object Downloads : Screen()
    data object Login : Screen()
}

/** Nawigacja: trzy zakładki, każda z własnym stosem ekranów (jak w YT Music). */
object Nav {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val roots = listOf(Screen.Home, Screen.Search, Screen.Library)
    private val stacks = List(3) { mutableStateListOf<Screen>() }

    var tab by mutableIntStateOf(0)
    val stack get() = stacks[tab]
    val top: Screen get() = stack.lastOrNull() ?: roots[tab]

    var home by mutableStateOf(PageState.browse("FEmusic_home", "Główna").also { it.fixedTitle = true })

    // pełny odtwarzacz i jego arkusz (0 = Następne, 1 = Tekst)
    var playerOpen by mutableStateOf(false)
    var sheet by mutableStateOf(false)
    var playerTab by mutableIntStateOf(0)

    fun go(s: Screen) { playerOpen = false; stack.add(s) }
    fun replace(s: Screen) { if (stack.isEmpty()) stack.add(s) else stack[stack.size - 1] = s }

    fun select(t: Int) {
        playerOpen = false
        if (t == tab) stack.clear() else tab = t
    }

    val canBack get() = playerOpen || stack.isNotEmpty() || tab != 0

    fun back(): Boolean {
        when {
            sheet -> sheet = false
            playerOpen -> playerOpen = false
            stack.isNotEmpty() -> stack.removeAt(stack.size - 1)
            tab != 0 -> tab = 0
            else -> return false
        }
        return true
    }
}
