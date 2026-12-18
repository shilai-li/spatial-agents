package com.spatialagents.app.terminal

import java.nio.charset.StandardCharsets

/**
 * Styled span inside a rendered terminal row.
 * `fgArgb` / `bgArgb` are `0xAARRGGBB` when set, or `null` for theme default color.
 */
data class TerminalSpan(
    val text: String,
    val fgArgb: Long? = null,
    val bgArgb: Long? = null,
    val bold: Boolean = false,
    val dim: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
)

data class TerminalLine(
    val index: Int,
    val spans: List<TerminalSpan>,
)

data class TerminalSnapshot(
    val lines: List<TerminalLine>,
    val cursorLineIndex: Int,
    val cursorCol: Int,
    val inAltScreen: Boolean,
)

enum class TerminalKey(val label: String, val sequence: String) {
    ENTER("Enter", "\r"),
    ESC("Esc", "\u001B"),
    UP("↑", "\u001B[A"),
    DOWN("↓", "\u001B[B"),
    TAB("Tab", "\t"),
    CTRL_C("Ctrl+C", "\u0003"),
    YES("y", "y\r"),
    NO("n", "n\r"),
}

/**
 * Pure-Kotlin VT100 / ANSI-256 / TrueColor terminal emulator with scrollback history,
 * alternate screen support, and chunk-safe UTF-8/escape parsing.
 *
 * Designed for native 90 FPS rendering inside PICO Spatial Compose (both Planar windows
 * and Volumetric `AttachmentPanel`s) without WebView overhead.
 */
class Vt100TerminalEmulator(
    initialCols: Int = 76,
    initialRows: Int = 28,
    private val maxScrollback: Int = 1000,
    private val isDarkTheme: () -> Boolean = { true },
    private val onReply: (String) -> Unit = {},
) {
    private data class CellStyle(
        val fgArgb: Long? = null,
        val bgArgb: Long? = null,
        val bold: Boolean = false,
        val dim: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val inverse: Boolean = false,
    )

    private class Cell(
        var ch: Char = ' ',
        var style: CellStyle = CellStyle(),
    )

    private enum class ParseState {
        NORMAL,
        ESC,
        CSI,
        OSC,
        OSC_ESC,
        CHARSET,
    }

    var cols: Int = initialCols.coerceIn(20, 300)
        private set
    var rows: Int = initialRows.coerceIn(5, 120)
        private set

    private var screen: Array<Array<Cell>> = createGrid(cols, rows)
    private var savedMainScreen: Array<Array<Cell>>? = null
    private var savedMainCursorRow: Int = 0
    private var savedMainCursorCol: Int = 0
    private var inAltScreen: Boolean = false

    private val scrollback = ArrayDeque<List<TerminalSpan>>(maxScrollback + 16)

    private var cursorRow: Int = 0
    private var cursorCol: Int = 0
    private var savedCursorRow: Int = 0
    private var savedCursorCol: Int = 0
    private var scrollTop: Int = 0
    private var scrollBottom: Int = rows - 1
    private var wrapPending: Boolean = false

    private var style: CellStyle = CellStyle()
    private var parseState: ParseState = ParseState.NORMAL
    private val csiBuf = StringBuilder()
    private val oscBuf = StringBuilder()

    @Synchronized
    fun reset() {
        screen = createGrid(cols, rows)
        savedMainScreen = null
        inAltScreen = false
        scrollback.clear()
        cursorRow = 0
        cursorCol = 0
        scrollTop = 0
        scrollBottom = rows - 1
        wrapPending = false
        style = CellStyle()
        parseState = ParseState.NORMAL
        csiBuf.clear()
        oscBuf.clear()
    }

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        val c = newCols.coerceIn(20, 300)
        val r = newRows.coerceIn(5, 120)
        if (c == cols && r == rows) return
        val next = createGrid(c, r)
        val copyRows = minOf(rows, r)
        val copyCols = minOf(cols, c)
        for (row in 0 until copyRows) {
            for (col in 0 until copyCols) {
                next[row][col].ch = screen[row][col].ch
                next[row][col].style = screen[row][col].style
            }
        }
        cols = c
        rows = r
        screen = next
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        wrapPending = false
    }

    @Synchronized
    fun feed(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        feedText(String(bytes, StandardCharsets.UTF_8))
    }

    @Synchronized
    fun feedText(text: String) {
        for (ch in text) {
            processChar(ch)
        }
    }

    @Synchronized
    fun snapshot(): TerminalSnapshot {
        val out = ArrayList<TerminalLine>(scrollback.size + rows)
        var idx = 0
        if (!inAltScreen) {
            for (lineSpans in scrollback) {
                out.add(TerminalLine(idx++, lineSpans))
            }
        }

        // Trim trailing completely blank rows below cursor so scrolling ends cleanly at content
        var lastVisibleRow = cursorRow
        for (r in rows - 1 downTo 0) {
            if (!isRowBlank(screen[r])) {
                lastVisibleRow = maxOf(lastVisibleRow, r)
                break
            }
        }

        val screenStartIndex = idx
        for (r in 0..lastVisibleRow) {
            out.add(TerminalLine(idx++, compressRow(screen[r])))
        }

        return TerminalSnapshot(
            lines = out,
            cursorLineIndex = screenStartIndex + cursorRow,
            cursorCol = cursorCol,
            inAltScreen = inAltScreen,
        )
    }

    @Synchronized
    fun plainText(): String = snapshot().lines.joinToString("\n") { line ->
        line.spans.joinToString("") { it.text }
    }

    private fun processChar(ch: Char) {
        when (parseState) {
            ParseState.NORMAL -> processNormal(ch)
            ParseState.ESC -> processEsc(ch)
            ParseState.CSI -> processCsi(ch)
            ParseState.OSC -> {
                if (ch == '\u0007') {
                    handleOsc(oscBuf.toString())
                    oscBuf.clear()
                    parseState = ParseState.NORMAL
                } else if (ch == '\u001B') {
                    parseState = ParseState.OSC_ESC
                } else if (oscBuf.length < 256) {
                    oscBuf.append(ch)
                }
            }
            ParseState.OSC_ESC -> {
                if (ch == '\\') {
                    handleOsc(oscBuf.toString())
                    oscBuf.clear()
                    parseState = ParseState.NORMAL
                } else {
                    parseState = ParseState.OSC
                }
            }
            ParseState.CHARSET -> {
                parseState = ParseState.NORMAL
            }
        }
    }

    private fun processNormal(ch: Char) {
        when (ch) {
            '\u001B' -> parseState = ParseState.ESC
            '\r' -> {
                cursorCol = 0
                wrapPending = false
            }
            '\n', '\u000B', '\u000C' -> {
                wrapPending = false
                lineFeed()
            }
            '\b' -> {
                wrapPending = false
                if (cursorCol > 0) cursorCol--
            }
            '\t' -> {
                wrapPending = false
                val nextTab = ((cursorCol / 8) + 1) * 8
                cursorCol = nextTab.coerceAtMost(cols - 1)
            }
            '\u0007', '\u0000', '\u0018', '\u001A' -> Unit
            else -> {
                if (ch.code >= 0x20) {
                    putChar(ch)
                }
            }
        }
    }

    private fun processEsc(ch: Char) {
        when (ch) {
            '[' -> {
                csiBuf.clear()
                parseState = ParseState.CSI
            }
            ']' -> {
                oscBuf.clear()
                parseState = ParseState.OSC
            }
            '(', ')', '*', '+' -> parseState = ParseState.CHARSET
            '7' -> {
                savedCursorRow = cursorRow
                savedCursorCol = cursorCol
                parseState = ParseState.NORMAL
            }
            '8' -> {
                cursorRow = savedCursorRow.coerceIn(0, rows - 1)
                cursorCol = savedCursorCol.coerceIn(0, cols - 1)
                wrapPending = false
                parseState = ParseState.NORMAL
            }
            'M' -> {
                // Reverse index
                if (cursorRow == scrollTop) {
                    scrollDown(scrollTop, scrollBottom, 1)
                } else if (cursorRow > 0) {
                    cursorRow--
                }
                parseState = ParseState.NORMAL
            }
            'D' -> {
                lineFeed()
                parseState = ParseState.NORMAL
            }
            'E' -> {
                cursorCol = 0
                lineFeed()
                parseState = ParseState.NORMAL
            }
            'c' -> {
                reset()
            }
            else -> parseState = ParseState.NORMAL
        }
    }

    private fun processCsi(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            executeCsi(csiBuf.toString(), ch)
            csiBuf.clear()
            parseState = ParseState.NORMAL
        } else {
            if (csiBuf.length < 64) {
                csiBuf.append(ch)
            }
        }
    }

    private fun handleOsc(payload: String) {
        // Answer OSC 10/11/12 color queries immediately so `herdr-core attach` does not wait
        // for probe timeouts and knows whether our UI is in Day or Night mode.
        val dark = isDarkTheme()
        when (payload) {
            "10;?" -> {
                val fg = if (dark) "f1f1/f5f5/f9f9" else "0f0f/1717/2a2a"
                onReply("\u001B]10;rgb:$fg\u001B\\")
            }
            "11;?" -> {
                val bg = if (dark) "0909/0e0e/1717" else "eeee/f3f3/fafa"
                onReply("\u001B]11;rgb:$bg\u001B\\")
            }
            "12;?" -> {
                val cur = if (dark) "3838/bdbd/f8f8" else "0202/8484/c7c7"
                onReply("\u001B]12;rgb:$cur\u001B\\")
            }
        }
    }

    private fun executeCsi(rawParams: String, cmd: Char) {
        // Handle DEC private modes (`?`)
        if (rawParams.startsWith("?")) {
            val clean = rawParams.substring(1)
            val params = if (clean.isEmpty()) emptyList() else clean.split(';').map { it.toIntOrNull() ?: 0 }
            if (cmd == 'h' || cmd == 'l') {
                val enable = cmd == 'h'
                for (mode in params) {
                    if (mode == 1049 || mode == 1047 || mode == 47) {
                        setAltScreen(enable)
                    }
                }
            }
            return
        }

        // Ignore CSI sequences with non-standard private/intermediate markers (`>`, `<`, `=`, `!`, space)
        // such as `\e[!p` (DECSTR), `\e[>4;2m` (modifyOtherKeys), `\e[=0;1u` (Kitty kbd), `\e[2 q` (DECSCUSR).
        if (rawParams.any { it == '>' || it == '<' || it == '=' || it == '!' || it == ' ' || it == '$' }) {
            return
        }

        val params = if (rawParams.isEmpty()) {
            emptyList()
        } else {
            rawParams.split(';').map { it.toIntOrNull() ?: 0 }
        }
        fun p(idx: Int, default: Int): Int = params.getOrNull(idx)?.takeIf { it > 0 } ?: default
        fun pZero(idx: Int): Int = params.getOrNull(idx) ?: 0

        when (cmd) {
            'c' -> {
                // Primary Device Attributes query (`\e[c` / `\e[0c`): respond VT220 + ANSI color
                if (pZero(0) == 0) {
                    onReply("\u001B[?62;22c")
                }
            }
            't' -> {
                // Cell pixel size query (`\e[16t`): report 16x8 px cell
                if (pZero(0) == 16) {
                    onReply("\u001B[6;16;8t")
                }
            }
            'm' -> applySgr(if (params.isEmpty()) listOf(0) else params)
            'A' -> {
                wrapPending = false
                cursorRow = (cursorRow - p(0, 1)).coerceAtLeast(0)
            }
            'B' -> {
                wrapPending = false
                cursorRow = (cursorRow + p(0, 1)).coerceAtMost(rows - 1)
            }
            'C' -> {
                wrapPending = false
                cursorCol = (cursorCol + p(0, 1)).coerceAtMost(cols - 1)
            }
            'D' -> {
                wrapPending = false
                cursorCol = (cursorCol - p(0, 1)).coerceAtLeast(0)
            }
            'E' -> {
                wrapPending = false
                cursorRow = (cursorRow + p(0, 1)).coerceAtMost(rows - 1)
                cursorCol = 0
            }
            'F' -> {
                wrapPending = false
                cursorRow = (cursorRow - p(0, 1)).coerceAtLeast(0)
                cursorCol = 0
            }
            'G', '`' -> {
                wrapPending = false
                cursorCol = (p(0, 1) - 1).coerceIn(0, cols - 1)
            }
            'd' -> {
                wrapPending = false
                cursorRow = (p(0, 1) - 1).coerceIn(0, rows - 1)
            }
            'H', 'f' -> {
                wrapPending = false
                cursorRow = (p(0, 1) - 1).coerceIn(0, rows - 1)
                cursorCol = (p(1, 1) - 1).coerceIn(0, cols - 1)
            }
            'J' -> eraseDisplay(pZero(0))
            'K' -> eraseLine(pZero(0))
            'L' -> scrollDown(cursorRow, scrollBottom, p(0, 1))
            'M' -> scrollUp(cursorRow, scrollBottom, p(0, 1), pushToScrollback = false)
            'S' -> scrollUp(scrollTop, scrollBottom, p(0, 1), pushToScrollback = !inAltScreen)
            'T' -> scrollDown(scrollTop, scrollBottom, p(0, 1))
            'r' -> {
                val top = (p(0, 1) - 1).coerceIn(0, rows - 1)
                val bottom = (p(1, rows) - 1).coerceIn(top, rows - 1)
                scrollTop = top
                scrollBottom = bottom
                cursorRow = 0
                cursorCol = 0
                wrapPending = false
            }
            's' -> {
                savedCursorRow = cursorRow
                savedCursorCol = cursorCol
            }
            'u' -> {
                cursorRow = savedCursorRow.coerceIn(0, rows - 1)
                cursorCol = savedCursorCol.coerceIn(0, cols - 1)
                wrapPending = false
            }
            'P' -> {
                // Delete characters
                val count = p(0, 1)
                val row = screen[cursorRow]
                for (c in cursorCol until cols) {
                    val src = c + count
                    if (src < cols) {
                        row[c].ch = row[src].ch
                        row[c].style = row[src].style
                    } else {
                        row[c].ch = ' '
                        row[c].style = CellStyle()
                    }
                }
            }
            '@' -> {
                // Insert blank characters
                val count = p(0, 1)
                val row = screen[cursorRow]
                for (c in cols - 1 downTo cursorCol) {
                    val src = c - count
                    if (src >= cursorCol) {
                        row[c].ch = row[src].ch
                        row[c].style = row[src].style
                    } else {
                        row[c].ch = ' '
                        row[c].style = CellStyle()
                    }
                }
            }
            'X' -> {
                // Erase characters
                val count = p(0, 1)
                val end = (cursorCol + count).coerceAtMost(cols)
                for (c in cursorCol until end) {
                    screen[cursorRow][c].ch = ' '
                    screen[cursorRow][c].style = style
                }
            }
        }
    }

    private fun setAltScreen(enable: Boolean) {
        if (enable && !inAltScreen) {
            savedMainScreen = screen
            savedMainCursorRow = cursorRow
            savedMainCursorCol = cursorCol
            screen = createGrid(cols, rows)
            cursorRow = 0
            cursorCol = 0
            scrollTop = 0
            scrollBottom = rows - 1
            wrapPending = false
            inAltScreen = true
        } else if (!enable && inAltScreen) {
            screen = savedMainScreen ?: createGrid(cols, rows)
            savedMainScreen = null
            cursorRow = savedMainCursorRow.coerceIn(0, rows - 1)
            cursorCol = savedMainCursorCol.coerceIn(0, cols - 1)
            scrollTop = 0
            scrollBottom = rows - 1
            wrapPending = false
            inAltScreen = false
        }
    }

    private fun putChar(ch: Char) {
        if (wrapPending) {
            cursorCol = 0
            lineFeed()
            wrapPending = false
        }
        val cell = screen[cursorRow][cursorCol]
        cell.ch = ch
        cell.style = style
        if (cursorCol >= cols - 1) {
            wrapPending = true
        } else {
            cursorCol++
        }
    }

    private fun lineFeed() {
        if (cursorRow == scrollBottom) {
            scrollUp(scrollTop, scrollBottom, 1, pushToScrollback = !inAltScreen && scrollTop == 0)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    private fun scrollUp(top: Int, bottom: Int, lines: Int, pushToScrollback: Boolean) {
        val count = lines.coerceIn(1, bottom - top + 1)
        if (pushToScrollback) {
            for (i in 0 until count) {
                pushScrollback(compressRow(screen[top + i]))
            }
        }
        for (r in top..bottom - count) {
            screen[r] = screen[r + count]
        }
        for (r in (bottom - count + 1)..bottom) {
            screen[r] = Array(cols) { Cell() }
        }
    }

    private fun scrollDown(top: Int, bottom: Int, lines: Int) {
        val count = lines.coerceIn(1, bottom - top + 1)
        for (r in bottom downTo top + count) {
            screen[r] = screen[r - count]
        }
        for (r in top until top + count) {
            screen[r] = Array(cols) { Cell() }
        }
    }

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            0 -> {
                eraseLine(0)
                for (r in (cursorRow + 1) until rows) clearRow(r)
            }
            1 -> {
                for (r in 0 until cursorRow) clearRow(r)
                eraseLine(1)
            }
            2, 3 -> {
                if (!inAltScreen && mode == 2) {
                    // Preserve visible main-screen lines in scrollback before clear so history isn't lost
                    var lastNonBlank = -1
                    for (r in rows - 1 downTo 0) {
                        if (!isRowBlank(screen[r])) {
                            lastNonBlank = r
                            break
                        }
                    }
                    for (r in 0..lastNonBlank) {
                        pushScrollback(compressRow(screen[r]))
                    }
                }
                for (r in 0 until rows) clearRow(r)
            }
        }
    }

    private fun eraseLine(mode: Int) {
        val row = screen[cursorRow]
        when (mode) {
            0 -> for (c in cursorCol until cols) { row[c].ch = ' '; row[c].style = CellStyle() }
            1 -> for (c in 0..cursorCol) { row[c].ch = ' '; row[c].style = CellStyle() }
            2 -> clearRow(cursorRow)
        }
    }

    private fun clearRow(r: Int) {
        val row = screen[r]
        for (c in 0 until cols) {
            row[c].ch = ' '
            row[c].style = CellStyle()
        }
    }

    private fun applySgr(params: List<Int>) {
        var i = 0
        while (i < params.size) {
            when (val code = params[i]) {
                0 -> style = CellStyle()
                1 -> style = style.copy(bold = true)
                2 -> style = style.copy(dim = true)
                3 -> style = style.copy(italic = true)
                4 -> style = style.copy(underline = true)
                7 -> style = style.copy(inverse = true)
                22 -> style = style.copy(bold = false, dim = false)
                23 -> style = style.copy(italic = false)
                24 -> style = style.copy(underline = false)
                27 -> style = style.copy(inverse = false)
                in 30..37 -> style = style.copy(fgArgb = ANSI_16[code - 30])
                39 -> style = style.copy(fgArgb = null)
                in 40..47 -> style = style.copy(bgArgb = ANSI_16[code - 40])
                49 -> style = style.copy(bgArgb = null)
                in 90..97 -> style = style.copy(fgArgb = ANSI_16[8 + (code - 90)])
                in 100..107 -> style = style.copy(bgArgb = ANSI_16[8 + (code - 100)])
                38, 48 -> {
                    val isFg = code == 38
                    val colorType = params.getOrNull(i + 1)
                    if (colorType == 5 && i + 2 < params.size) {
                        val rgb = ansi256ToArgb(params[i + 2])
                        style = if (isFg) style.copy(fgArgb = rgb) else style.copy(bgArgb = rgb)
                        i += 2
                    } else if (colorType == 2 && i + 4 < params.size) {
                        val r = params[i + 2].coerceIn(0, 255)
                        val g = params[i + 3].coerceIn(0, 255)
                        val b = params[i + 4].coerceIn(0, 255)
                        val rgb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
                        style = if (isFg) style.copy(fgArgb = rgb) else style.copy(bgArgb = rgb)
                        i += 4
                    }
                }
            }
            i++
        }
    }

    private fun pushScrollback(spans: List<TerminalSpan>) {
        if (scrollback.size >= maxScrollback) {
            scrollback.removeFirst()
        }
        scrollback.addLast(spans)
    }

    private fun isRowBlank(row: Array<Cell>): Boolean =
        row.all { it.ch == ' ' && it.style.bgArgb == null && !it.style.inverse }

    private fun compressRow(row: Array<Cell>): List<TerminalSpan> {
        // Trim trailing default-styled spaces for compact rendering
        var end = row.size - 1
        while (end >= 0 && row[end].ch == ' ' && row[end].style.bgArgb == null && !row[end].style.inverse) {
            end--
        }
        if (end < 0) return listOf(TerminalSpan(""))

        val spans = mutableListOf<TerminalSpan>()
        val buf = StringBuilder()
        var currentStyle = row[0].style

        fun flush() {
            if (buf.isEmpty()) return
            val fg = if (currentStyle.inverse) (currentStyle.bgArgb ?: 0xFF0F172AL) else currentStyle.fgArgb
            val bg = if (currentStyle.inverse) (currentStyle.fgArgb ?: 0xFFE2E8F0L) else currentStyle.bgArgb
            spans.add(
                TerminalSpan(
                    text = buf.toString(),
                    fgArgb = fg,
                    bgArgb = bg,
                    bold = currentStyle.bold,
                    dim = currentStyle.dim,
                    italic = currentStyle.italic,
                    underline = currentStyle.underline,
                )
            )
            buf.clear()
        }

        for (c in 0..end) {
            val cell = row[c]
            if (cell.style != currentStyle) {
                flush()
                currentStyle = cell.style
            }
            buf.append(cell.ch)
        }
        flush()
        return spans
    }

    private fun createGrid(c: Int, r: Int): Array<Array<Cell>> =
        Array(r) { Array(c) { Cell() } }

    companion object {
        // Vibrant modern ANSI 16 palette readable on both dark and light terminal surfaces
        private val ANSI_16 = longArrayOf(
            0xFF334155L, // 0 Black
            0xFFEF4444L, // 1 Red
            0xFF22C55EL, // 2 Green
            0xFFEAB308L, // 3 Yellow
            0xFF3B82F6L, // 4 Blue
            0xFFA855F7L, // 5 Magenta
            0xFF06B6D4L, // 6 Cyan
            0xFFCBD5E1L, // 7 White
            0xFF64748BL, // 8 Bright Black
            0xFFF87171L, // 9 Bright Red
            0xFF4ADE80L, // 10 Bright Green
            0xFFFACC15L, // 11 Bright Yellow
            0xFF60A5FAL, // 12 Bright Blue
            0xFFC084FCL, // 13 Bright Magenta
            0xFF22D3EEL, // 14 Bright Cyan
            0xFFF8FAFCL, // 15 Bright White
        )

        fun ansi256ToArgb(code: Int): Long {
            val n = code.coerceIn(0, 255)
            if (n < 16) return ANSI_16[n]
            if (n in 16..231) {
                val v = n - 16
                val r = (v / 36) * 51
                val g = ((v / 6) % 6) * 51
                val b = (v % 6) * 51
                return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
            }
            val gray = 8 + (n - 232) * 10
            return (0xFFL shl 24) or (gray.toLong() shl 16) or (gray.toLong() shl 8) or gray.toLong()
        }
    }
}
