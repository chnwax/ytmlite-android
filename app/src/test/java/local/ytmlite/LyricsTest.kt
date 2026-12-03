package local.ytmlite

import local.ytmlite.net.Candidate
import local.ytmlite.net.activeLine
import local.ytmlite.net.cleanTitle
import local.ytmlite.net.mainArtist
import local.ytmlite.net.parseCandidates
import local.ytmlite.net.parseLrc
import local.ytmlite.net.pickSynced
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tekst zsynchronizowany: format LRC, wybór wersji z LRCLIB i podświetlana linia. */
class LyricsTest {
    @Test
    fun parsesLrcWithFractionsMultipleTagsAndWordTags() {
        val lines = parseLrc(
            """
            [ar:Ktoś]
            [00:12.34] Pierwsza linia
            [00:15.5]Druga
            [01:02.123][00:20.00] <00:20.10>Refren <00:21.00>znów
            [00:25.00]
            """.trimIndent(),
        )
        assertEquals(listOf(12_340L, 15_500L, 20_000L, 25_000L, 62_123L), lines.map { it.timeMs })
        assertEquals("Refren znów", lines[2].text)
        assertEquals("", lines[3].text) // przerwa instrumentalna
    }

    @Test
    fun activeLineIsLastStartedOne() {
        val lines = parseLrc("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")
        assertEquals(-1, activeLine(lines, 5_000))
        assertEquals(0, activeLine(lines, 10_000))
        assertEquals(1, activeLine(lines, 29_999))
        assertEquals(2, activeLine(lines, 600_000))
    }

    @Test
    fun picksClosestDurationAndRejectsOtherMixes() {
        val c = listOf(Candidate(200.0, "[00:01.00]x"), Candidate(181.0, "[00:01.00]y"), Candidate(180.0, null))
        assertEquals(181.0, pickSynced(c, 179)!!.durationSec)
        assertNull(pickSynced(listOf(Candidate(200.0, "[00:01.00]x")), 179))
        assertEquals(200.0, pickSynced(c, null)!!.durationSec)
    }

    @Test
    fun parsesLrclibSearchResponse() {
        val json = """[{"duration":90.5,"syncedLyrics":"[00:01.00]a","plainLyrics":"a"},{"duration":91,"syncedLyrics":null}]"""
        val c = parseCandidates(json)
        assertEquals(2, c.size)
        assertEquals("[00:01.00]a", c[0].synced)
        assertNull(c[1].synced)
        assertEquals(emptyList<Candidate>(), parseCandidates("nie json"))
    }

    @Test
    fun cleansTitleAndArtist() {
        assertEquals("Zapłakana", cleanTitle("Zapłakana (Official Video)"))
        assertEquals("Song", cleanTitle("Song [prod. Ktoś] feat. Inny"))
        assertEquals("SOMETIMES (Hardstyle)", cleanTitle("SOMETIMES (Hardstyle)"))
        assertEquals("HARDX", mainArtist("HARDX, NX!ZE oraz HRXSTAL"))
        assertEquals("Yung Adisz", mainArtist("Yung Adisz & Rusina • Album • 2024"))
    }
}
