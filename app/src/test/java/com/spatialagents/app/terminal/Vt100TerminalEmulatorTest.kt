package com.spatialagents.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Vt100TerminalEmulatorTest {

    @Test
    fun parsesAnsi16AndTrueColorAndBoldSpans() {
        val emu = Vt100TerminalEmulator(initialCols = 80, initialRows = 10)
        emu.feedText("\u001B[1;32mOK\u001B[0m \u001B[38;2;255;128;0morange\u001B[0m")

        val snap = emu.snapshot()
        assertEquals(1, snap.lines.size)
        val spans = snap.lines[0].spans
        assertEquals("OK", spans[0].text)
        assertTrue(spans[0].bold)
        assertEquals(0xFF22C55EL, spans[0].fgArgb)

        val orangeSpan = spans.first { it.text == "orange" }
        assertEquals(0xFFFF8000L, orangeSpan.fgArgb)
    }

    @Test
    fun preservesScrollbackHistoryForEarlierMessages() {
        val emu = Vt100TerminalEmulator(initialCols = 60, initialRows = 5, maxScrollback = 100)
        for (i in 1..12) {
            emu.feedText("message #$i\r\n")
        }

        val text = emu.plainText()
        assertTrue(text.contains("message #1"))
        assertTrue(text.contains("message #12"))
        assertTrue(emu.snapshot().lines.size >= 12)
    }

    @Test
    fun stripsOscSequencesAndHandlesSplitEscapeChunks() {
        val emu = Vt100TerminalEmulator(initialCols = 80, initialRows = 10)
        // OSC 7501 status sequence should be silently consumed
        emu.feed("\u001B]7501;state=working;msg=testing\u0007".toByteArray())
        // Split CSI color across two chunks
        emu.feed("\u001B[38;5;".toByteArray())
        emu.feed("196mhello\u001B[0m".toByteArray())

        val snap = emu.snapshot()
        assertEquals("hello", emu.plainText())
        assertEquals(Vt100TerminalEmulator.ansi256ToArgb(196), snap.lines[0].spans[0].fgArgb)
    }

    @Test
    fun supportsAltScreenEnterAndRestore() {
        val emu = Vt100TerminalEmulator(initialCols = 40, initialRows = 6)
        emu.feedText("main screen prompt\r\n")
        assertFalse(emu.snapshot().inAltScreen)

        emu.feedText("\u001B[?1049hTUI fullscreen")
        assertTrue(emu.snapshot().inAltScreen)
        assertTrue(emu.plainText().contains("TUI fullscreen"))

        emu.feedText("\u001B[?1049l")
        assertFalse(emu.snapshot().inAltScreen)
        assertTrue(emu.plainText().contains("main screen prompt"))
    }

    @Test
    fun answersHerdrCoreAttachProbesAndIgnoresExtendedCsiPrefixes() {
        val replies = mutableListOf<String>()
        val emu = Vt100TerminalEmulator(
            initialCols = 76,
            initialRows = 28,
            isDarkTheme = { false },
            onReply = { replies.add(it) },
        )

        // Exact handshake emitted by `herdr-core attach`
        emu.feedText(
            "\u001B]10;?\u001B\\" +
                "\u001B]11;?\u001B\\" +
                "\u001B[16t" +
                "\u001B[c" +
                "\u001B[!p\u001B[=0;1u\u001B[>4;2m\u001B[2 q" +
                "\u001B[1;32mhermes\u001B[0m ready"
        )

        assertEquals("hermes ready", emu.plainText())
        assertTrue(replies.any { it.startsWith("\u001B]10;rgb:") })
        assertTrue(replies.any { it.startsWith("\u001B]11;rgb:") })
        assertTrue(replies.contains("\u001B[6;16;8t"))
        assertTrue(replies.contains("\u001B[?62;22c"))
    }
}
