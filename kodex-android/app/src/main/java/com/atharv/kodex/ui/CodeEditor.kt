package com.atharv.kodex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.flow.distinctUntilChanged

/** Code editor: line numbers, monospace, horizontal scroll for long lines. */
@Composable
fun CodeEditor(
    file: File,
    initialText: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // New Compose 1.7+ API: TextFieldState instead of value/onValueChange
    val state = rememberTextFieldState(initialText)

    // When the user switches files, reset the editor content
    LaunchedEffect(file.path) {
        state.edit {
            replace(0, length, initialText)
        }
    }

    // Push text changes outward (debounced naturally by snapshotFlow)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .distinctUntilChanged()
            .collect { text -> onChange(text) }
    }

    val lineCount = state.text.count { it == '\n' } + 1
    val numbers = remember(lineCount) { (1..lineCount).joinToString("\n") }
    val mono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = KodexColors.text,
    )

    Row(
        modifier
            .fillMaxSize()
            .background(KodexColors.background)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = numbers,
            style = mono.copy(color = KodexColors.muted, textAlign = TextAlign.End),
            modifier = Modifier
                .widthIn(min = 36.dp)
                .background(KodexColors.panel)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )

        BasicTextField(
            state = state,
            textStyle = mono,
            cursorBrush = SolidColor(KodexColors.accent),
            // Single long lines; horizontal scroll handles overflow
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = Int.MAX_VALUE),
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
