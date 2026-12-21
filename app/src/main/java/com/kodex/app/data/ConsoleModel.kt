package com.kodex.app.data

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import com.kodex.app.ui.theme.KodexColors

/** Mirrors iOS ConsoleKind. */
enum class TerminalKind {
    OUTPUT, ERROR, WARNING, COMPILER, SYSTEM, SUCCESS, INPUT, PROMPT, SQL, PYTHON
}

data class TerminalSegment(val text: String, val kind: TerminalKind)

object TerminalPalette {
    val background = Color(0xFF0A0814)

    fun color(kind: TerminalKind): Color = when (kind) {
        TerminalKind.OUTPUT, TerminalKind.PYTHON -> KodexColors.output
        TerminalKind.ERROR -> KodexColors.error
        TerminalKind.WARNING -> KodexColors.warning
        TerminalKind.COMPILER -> KodexColors.compiler
        TerminalKind.SYSTEM, TerminalKind.PROMPT -> KodexColors.system
        TerminalKind.SUCCESS -> KodexColors.success
        TerminalKind.INPUT -> KodexColors.input
        TerminalKind.SQL -> KodexColors.mint
    }
}

class ConsoleModel {
    val segments = mutableStateListOf<TerminalSegment>()
    val revision = mutableStateOf(0)

    fun clear(message: String = "Kodex • Terminal cleared\n") {
        segments.clear()
        append(message, TerminalKind.SYSTEM)
    }

    fun append(text: String, kind: TerminalKind = TerminalKind.OUTPUT) {
        if (text.isEmpty()) return
        segments.add(TerminalSegment(text, kind))
        revision.value = revision.value + 1
    }

    fun text(): String = segments.joinToString("") { it.text }
}
