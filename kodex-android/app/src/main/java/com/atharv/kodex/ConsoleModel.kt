package com.atharv.kodex

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

/** What a piece of console text is, so the terminal can color it. Ordinals match kodex_sql.py. */
enum class ConsoleKind(val color: Color) {
    OUTPUT(Color(0xFF8CF29E)),      // program output (stdout)
    ERROR(Color(0xFFFF6166)),       // stderr, tracebacks, failures
    WARNING(Color(0xFFFFC74D)),     // compiler warnings
    COMPILER(Color(0xFF80B8FF)),    // compiler progress/notes, SQL status lines
    INPUT(Color(0xFF73EBFF)),       // what the user typed
    SYSTEM(Color(0xFF9EA3B8));      // Kodex status lines

    companion object {
        fun fromInt(value: Int): ConsoleKind = entries.getOrElse(value) { OUTPUT }
    }
}

/**
 * Terminal model. [append] is thread-safe; UI updates are coalesced (about 25 per second) so heavy
 * output cannot freeze Compose.
 */
class ConsoleModel(initial: String = "Kodex \u2022 Workspace ready\n") {
    private class Segment(val text: StringBuilder, val kind: ConsoleKind)

    private val lock = Any()
    private val pending = ArrayList<Segment>()
    private var flushScheduled = false
    private val capture = StringBuilder()
    @Volatile private var lastActivityNanos = System.nanoTime()
    private val main = Handler(Looper.getMainLooper())
    private val segments = ArrayList<Segment>()   // main thread only: what is displayed
    private var displayedCount = 0
    private val maxCharacters = 200_000
    private val maxCapture = 2_000_000

    /** Colored text shown in the terminal. */
    var annotated by mutableStateOf(AnnotatedString(""))
        private set
    var revision by mutableIntStateOf(0)
        private set
    /** Incremented when the running program probably wants input (drives auto-focus). */
    var inputRequests by mutableIntStateOf(0)
        private set

    init {
        if (initial.isNotEmpty()) {
            segments.add(Segment(StringBuilder(initial), ConsoleKind.SYSTEM))
            displayedCount = initial.length
        }
        annotated = render()
    }

    val secondsSinceActivity: Double
        get() = (System.nanoTime() - lastActivityNanos) / 1_000_000_000.0

    /** Thread-safe. */
    fun append(text: String, kind: ConsoleKind = ConsoleKind.OUTPUT) {
        if (text.isEmpty()) return
        val schedule: Boolean
        synchronized(lock) {
            val last = pending.lastOrNull()
            if (last != null && last.kind == kind) last.text.append(text) else pending.add(Segment(StringBuilder(text), kind))
            if (capture.length < maxCapture) capture.append(text)
            lastActivityNanos = System.nanoTime()
            schedule = !flushScheduled
            flushScheduled = true
        }
        if (schedule) main.postDelayed({ flush() }, 40)
    }

    /** Thread-safe. Asks the UI to focus the input field. */
    fun requestInput() {
        main.post { inputRequests += 1 }
    }

    /** Main thread. */
    fun flush() {
        val chunk: List<Segment>
        synchronized(lock) {
            chunk = ArrayList(pending)
            pending.clear()
            flushScheduled = false
        }
        if (chunk.isEmpty()) return
        for (piece in chunk) {
            val last = segments.lastOrNull()
            if (last != null && last.kind == piece.kind) last.text.append(piece.text) else segments.add(piece)
            displayedCount += piece.text.length
        }
        if (displayedCount > maxCharacters) trim()
        annotated = render()
        revision += 1
    }

    private fun trim() {
        var excess = displayedCount - (maxCharacters * 0.8).toInt()
        while (excess > 0 && segments.isNotEmpty()) {
            val first = segments[0]
            if (first.text.length <= excess) {
                excess -= first.text.length
                displayedCount -= first.text.length
                segments.removeAt(0)
            } else {
                first.text.delete(0, excess)
                displayedCount -= excess
                excess = 0
            }
        }
        segments.add(0, Segment(StringBuilder("\u2026 (earlier output trimmed)\n"), ConsoleKind.SYSTEM))
    }

    /** Main thread. */
    fun clear(message: String) {
        synchronized(lock) {
            pending.clear()
            flushScheduled = false
        }
        segments.clear()
        segments.add(Segment(StringBuilder(message), ConsoleKind.SYSTEM))
        displayedCount = message.length
        annotated = render()
        revision += 1
    }

    fun captureSnapshot(): String = synchronized(lock) { capture.toString() }

    fun takeCapture(): String = synchronized(lock) {
        val value = capture.toString()
        capture.setLength(0)
        value
    }

    private fun render(): AnnotatedString = buildAnnotatedString {
        for (segment in segments) {
            withStyle(SpanStyle(color = segment.kind.color)) { append(segment.text.toString()) }
        }
    }
}

/** Decodes a byte stream to text without splitting multi-byte UTF-8 characters. */
class Utf8StreamDecoder {
    private var carry = ByteArray(0)

    fun decode(bytes: ByteArray, count: Int): String {
        val all = carry + bytes.copyOf(count)
        var cut = all.size
        var index = all.size - 1
        var steps = 0
        while (index >= 0 && steps < 4) {
            val b = all[index].toInt() and 0xFF
            if (b and 0xC0 == 0x80) {            // continuation byte: keep walking back
                index -= 1
                steps += 1
                continue
            }
            val needed = when {
                b >= 0xF0 -> 4
                b >= 0xE0 -> 3
                b >= 0xC0 -> 2
                else -> 1
            }
            if (needed > all.size - index) cut = index
            break
        }
        carry = all.copyOfRange(cut, all.size)
        return String(all, 0, cut, Charsets.UTF_8)
    }

    fun flush(): String {
        val value = String(carry, Charsets.UTF_8)
        carry = ByteArray(0)
        return value
    }
}
