package com.danielealbano.androidremotecontrolmcp.services.device

/** Keeps the newest lines of a log within a line and byte budget. */
internal object LogTails {
    /** A longer line is cut to this many characters, so one line never fills the whole budget. */
    const val MAX_LINE_CHARS = 4_096

    /**
     * The newest non-empty [lines] that fit [maxLines] and [maxBytes] (UTF-8, one newline per line counted), each cut
     * to [MAX_LINE_CHARS]; [alreadyDropped] older lines are added to the dropped count.
     */
    fun of(
        lines: Sequence<String>,
        maxLines: Int,
        maxBytes: Int,
        alreadyDropped: Int = 0,
    ): LogTail {
        val kept = ArrayDeque<String>()
        var bytes = 0
        var dropped = alreadyDropped
        for (raw in lines) {
            if (raw.isEmpty()) continue
            val line = raw.take(MAX_LINE_CHARS)
            kept.addLast(line)
            bytes += sizeOf(line)
            while (kept.size > maxLines || bytes > maxBytes) {
                bytes -= sizeOf(kept.removeFirst())
                dropped++
            }
        }
        return LogTail(kept.toList(), dropped)
    }

    /**
     * The tail of [text], the output of a command piped through `tail -c <maxBytes + 1>`: when it is longer than
     * [maxBytes] its first line was cut by `tail` and is dropped.
     */
    fun ofTailOutput(
        text: String,
        maxLines: Int,
        maxBytes: Int,
    ): LogTail {
        val cut = text.toByteArray(Charsets.UTF_8).size > maxBytes
        val lines = text.lineSequence()
        return if (cut) of(lines.drop(1), maxLines, maxBytes, alreadyDropped = 1) else of(lines, maxLines, maxBytes)
    }

    private fun sizeOf(line: String): Int = line.toByteArray(Charsets.UTF_8).size + 1
}
