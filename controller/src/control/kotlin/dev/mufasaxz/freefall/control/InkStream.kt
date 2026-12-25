package dev.mufasaxz.freefall.control

// Only complete rows may reach Pip's paper. The final action still needs a full parse.
internal class InkStream(private val emit: (List<InkStroke>) -> Unit) {
    private val drawing = InkDrawing.Builder()
    private val pending = StringBuilder()
    private var prefix = FIRST
    private var remaining = AGENT_REPLY_LIMIT

    fun feed(delta: String) {
        var rows: MutableList<InkStroke>? = null
        for (c in delta) {
            if (remaining == 0) break
            remaining--
            if (c != ']') {
                pending.append(c)
                continue
            }
            val stroke = readStroke()
            pending.setLength(0)
            // An outer closing bracket or a malformed row ends the preview stream.
            if (stroke == null) {
                remaining = 0
                break
            }
            prefix = NEXT
            if (rows == null) rows = mutableListOf()
            rows.add(stroke)
        }
        // One UI update even when a provider sends the whole page at once.
        rows?.let(emit)
    }

    private fun readStroke(): InkStroke? {
        val start = prefix.find(pending)?.range?.last ?: return null
        val values = pending.substring(start + 1).split(',', limit = InkDrawing.MAX_ROW + 1)
        if (values.size > InkDrawing.MAX_ROW) return null
        return drawing.add(values.map {
            val token = it.trim(' ', '\t', '\r', '\n')
            if (!INTEGER.matches(token)) return null
            token.toInt()
        })
    }

    private companion object {
        const val WS = """[ \t\r\n]*"""
        val FIRST = Regex("""^$WS\{$WS"draw"$WS:$WS\[$WS\[""")
        val NEXT = Regex("""^$WS,$WS\[""")
        val INTEGER = Regex("""0|[1-9][0-9]{0,2}""")
    }
}

/**
 * Reads pen strokes from whatever a model wraps around them: a code fence, a sentence, decimals or
 * a page that stops half way. Only numbers become ink, within the same row and page limits.
 */
internal class LooseInk(private val emit: (List<InkStroke>) -> Unit) {
    private val drawing = InkDrawing.Builder()
    private val row = StringBuilder()
    private var open = false
    private var remaining = 2 * AGENT_REPLY_LIMIT

    fun feed(delta: String) {
        val rows = mutableListOf<InkStroke>()
        for (c in delta) {
            if (remaining-- <= 0) break
            when (c) {
                '[' -> { row.setLength(0); open = true }
                ']' -> { if (open) stroke()?.let(rows::add); open = false }
                else -> if (open && row.length < 1200) row.append(c)
            }
        }
        if (rows.isNotEmpty()) emit(rows)
    }

    private fun stroke(): InkStroke? {
        val values = row.split(',').map { it.trim().toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
        val even = values.take(minOf(values.size - values.size % 2, InkDrawing.MAX_ROW))
        if (even.size < 6 || even.drop(2).any { it < -10 || it > 110 }) return null
        return drawing.add(even.mapIndexed { i, v ->
            Math.round(v).coerceIn(if (i == 1) 1 else 0, when (i) { 0 -> 7; 1 -> 8; else -> 100 })
        })
    }
}
