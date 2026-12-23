package com.atharv.kodex

import java.io.IOException

/**
 * Passed to Python (via Chaquopy) as the console. Python calls these methods:
 * write/writeKind to print, read to wait for a line of input. The methods must stay public.
 */
class ConsoleBridge(private val console: ConsoleModel, private val input: InputPipe?) {
    private val decoder = Utf8StreamDecoder()

    fun write(stream: Int, text: String) {
        console.append(text, if (stream == 2) ConsoleKind.ERROR else ConsoleKind.OUTPUT)
    }

    fun writeKind(kind: Int, text: String) {
        console.append(text, ConsoleKind.fromInt(kind))
    }

    /** Blocks until input is available. Returns "" at end of input. Python releases the GIL meanwhile. */
    fun read(count: Int): String {
        console.requestInput()                   // the script is about to wait: focus the input field
        val stream = input?.stream ?: return ""
        val buffer = ByteArray(maxOf(1, minOf(count, 65536)))
        while (true) {
            val n = try { stream.read(buffer) } catch (_: IOException) { -1 }
            if (n < 0) return decoder.flush()
            if (n == 0) continue
            val text = decoder.decode(buffer, n)
            if (text.isNotEmpty()) return text   // otherwise only half of a character arrived: read more
        }
    }
}
