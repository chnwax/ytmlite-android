package local.ytmlite

import local.ytmlite.data.localOnlyChanges
import local.ytmlite.data.matchMask
import org.junit.Assert.assertFalse
import local.ytmlite.data.mergedMoods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scalanie nastrojów: brak lokalnej kopii nie może kasować nastrojów z konta. */
class MoodSyncTest {
    private val account = mapOf("a" to 0, "b" to 1, "c" to 2)

    @Test
    fun lostLocalCopyRestoresFromAccountInsteadOfDeleting() {
        // Stan zapisany przez starą wersję po starcie bez sieci: mapa pusta, baseline pełny, kolejka pusta.
        // Stara logika zamieniała to na 3 usunięcia z konta.
        val changes = localOnlyChanges(local = emptyMap(), baseline = account, pending = emptyMap())
        assertTrue("brak lokalnie nie może dać usunięć", changes.isEmpty())
        assertEquals(account, mergedMoods(account, changes))
    }

    @Test
    fun partiallyLostLocalCopyKeepsAccount() {
        val changes = localOnlyChanges(local = mapOf("a" to 0), baseline = account, pending = emptyMap())
        assertTrue(changes.isEmpty())
        assertEquals(account, mergedMoods(account, changes))
    }

    @Test
    fun explicitRemovalFromQueueStillWorks() {
        val pending = mapOf("b" to -1)
        assertEquals(mapOf("a" to 0, "c" to 2), mergedMoods(account, pending))
    }

    @Test
    fun unqueuedLocalAdditionsAndChangesAreSent() {
        val local = mapOf("a" to 0, "b" to 2, "d" to 1)
        val changes = localOnlyChanges(local, baseline = account, pending = emptyMap())
        assertEquals(mapOf("b" to 2, "d" to 1), changes)
        assertEquals(mapOf("a" to 0, "b" to 2, "c" to 2, "d" to 1), mergedMoods(account, changes))
    }

    @Test
    fun alreadyQueuedChangesAreNotDuplicated() {
        val changes = localOnlyChanges(local = mapOf("a" to 2), baseline = account, pending = mapOf("a" to 2))
        assertTrue(changes.isEmpty())
    }

    @Test
    fun removalMadeOnOtherDeviceWins() {
        // Na PC usunięto nastrój "a": konto go nie ma, telefon ma stan z baseline → znika też lokalnie.
        val accountNow = mapOf("b" to 1, "c" to 2)
        val changes = localOnlyChanges(local = account, baseline = account, pending = emptyMap())
        assertTrue(changes.isEmpty())
        assertEquals(accountNow, mergedMoods(accountNow, changes))
    }

    @Test
    fun bestIsIndependentOfMood() {
        // utwór wesoły i Best: pasuje do filtra Wesołe, do filtra Best i do obu naraz
        val happy = 2
        assertTrue(matchMask(happy, best = true, mask = 1 shl happy))
        assertTrue(matchMask(happy, best = true, mask = 8))
        assertTrue(matchMask(happy, best = true, mask = (1 shl happy) or 8))
        // wesoły bez Best nie pasuje do samego filtra Best; Best bez nastroju pasuje do Best
        assertFalse(matchMask(happy, best = false, mask = 8))
        assertTrue(matchMask(-1, best = true, mask = 8))
        assertFalse(matchMask(0, best = false, mask = 1 shl happy))
        assertTrue(matchMask(0, best = false, mask = 0))
    }
}
