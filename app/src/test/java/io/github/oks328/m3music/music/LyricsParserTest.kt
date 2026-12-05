package io.github.oks328.m3music.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsParserTest {
    @Test fun sortsCuesAndKeepsRepeatedLinesAndInstrumentalBreaks() {
        val lyrics = parseLyrics("""
            [offset:+500]
            [00:20.125]Last line
            [00:02.50][00:10.0]Chorus
            [00:12]
        """.trimIndent(), "")
        assertEquals(listOf(2000L, 9500L, 11500L, 19625L), lyrics.lines.map { it.timeMs })
        assertEquals(listOf("Chorus", "Chorus", "", "Last line"), lyrics.lines.map { it.text })
        assertEquals(-1, lyrics.activeLine(1999))
        assertEquals(0, lyrics.activeLine(2000))
        assertEquals(2, lyrics.activeLine(19000))
        assertEquals(3, lyrics.activeLine(20000))
    }

    @Test fun preservesPlainTextWhenThereAreNoTimedCues() {
        val lyrics = parseLyrics("[ar:Artist]", " First line\nSecond line ")
        assertEquals(emptyList<LyricLine>(), lyrics.lines)
        assertEquals("First line\nSecond line", lyrics.plain)
    }
}
