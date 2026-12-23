package com.atharv.kodex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atharv.kodex.ConsoleKind
import com.atharv.kodex.ConsoleModel
import com.atharv.kodex.ExecutionService
import com.atharv.kodex.SqlShell
import kotlinx.coroutines.delay

/** Terminal: colored output, status badges, and an input bar that grabs keyboard focus whenever input is needed. */
@Composable
fun TerminalPanel(
    console: ConsoleModel, execution: ExecutionService, sql: SqlShell,
    onToggleSql: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier,
) {
    val sqlTargeted = sql.isActive && !execution.isRunning
    val showInput = execution.isRunning || sql.isActive
    var line by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = rememberScrollState()
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)

    // Keyboard-only workflow: focus when the bar appears, whenever the program probably wants input
    // (Python input(), or a native program that went quiet), and again after every Send.
    LaunchedEffect(console.inputRequests, showInput) {
        if (showInput) {
            delay(80)
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (_: Exception) {
                // the field is not composed yet: the next request will succeed
            }
        }
    }
    LaunchedEffect(console.revision) {
        delay(30)
        scroll.scrollTo(scroll.maxValue)
    }

    fun send() {
        val text = line
        line = ""
        if (sqlTargeted) sql.submit(text) else execution.sendInput(text)
        try { focusRequester.requestFocus() } catch (_: Exception) {}
    }

    Column(modifier.background(KodexColors.panel)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("TERMINAL / OUTPUT", color = KodexColors.muted, fontSize = 12.sp)
            if (execution.isRunning) Badge("RUNNING", KodexColors.green)
            else if (sql.isActive) Badge("SQL", KodexColors.accent)
            Box(Modifier.weight(1f))
            TextButton(onClick = onToggleSql) { Text(if (sql.isActive) "Close SQL" else "SQL", fontSize = 12.sp) }
            TextButton(onClick = onClear) { Text("Clear", fontSize = 12.sp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(KodexColors.background).verticalScroll(scroll).padding(10.dp)) {
            SelectionContainer { Text(console.annotated, style = mono) }
        }
        if (showInput) {
            Row(
                Modifier.fillMaxWidth().background(KodexColors.panelAlt).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (sqlTargeted) sql.prompt.trim() else ">", style = mono.copy(color = ConsoleKind.INPUT.color))
                Box(Modifier.weight(1f).height(38.dp).border(1.dp, KodexColors.border, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (line.isEmpty()) {
                        Text(if (sqlTargeted) "SQL statement \u2014 end with ;" else "Program input \u2014 press Enter to send",
                            style = mono.copy(color = KodexColors.muted))
                    }
                    BasicTextField(
                        value = line, onValueChange = { line = it },
                        textStyle = mono.copy(color = ConsoleKind.INPUT.color), singleLine = true,
                        cursorBrush = SolidColor(KodexColors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                TextButton(onClick = { send() }) { Text("Send") }
                if (sqlTargeted) TextButton(onClick = { sql.end() }) { Text("Exit") }
                else TextButton(onClick = { execution.sendEof() }) { Text("EOF") }
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text, color = color, fontSize = 10.sp,
        modifier = Modifier.padding(start = 8.dp).background(color.copy(alpha = 0.18f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
