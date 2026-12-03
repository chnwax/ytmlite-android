package local.ytmlite

import local.ytmlite.net.Parser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rozpoznanie własnej playlisty (można z niej usuwać). Struktura jak w odpowiedziach YouTube Music z 2026-11-28:
 * własna playlista ma nagłówek owinięty w musicEditablePlaylistDetailHeaderRenderer, cudza i album — sam nagłówek.
 */
class ParserTest {
    private fun page(header: String) = JSONObject("""
        {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[$header]}}}}]}}}
    """)

    private val responsive = """{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Aha p"}]}}}"""

    @Test
    fun ownPlaylistIsEditable() {
        val r = Parser().also { it.run(page("""{"musicEditablePlaylistDetailHeaderRenderer":{"header":$responsive,"editHeader":{},"playlistId":"PLx"}}""")) }.r
        assertTrue(r.editable)
        assertEquals("Aha p", r.title) // nagłówek w środku dalej jest czytany
    }

    @Test
    fun foreignPlaylistIsNotEditable() {
        val r = Parser().also { it.run(page(responsive)) }.r
        assertFalse(r.editable)
        assertEquals("Aha p", r.title)
    }
}
