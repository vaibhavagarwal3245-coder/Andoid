package com.atharv.kodex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.AnnotatedString
import java.io.File

private class HighlightTransformation(private val ext: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(Highlighter.highlight(text.text, ext), OffsetMapping.Identity)
}

/** Code editor: syntax highlighting, line numbers, monospace, horizontal scroll for long lines. */
@Composable
fun CodeEditor(file: File, initialText: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var value by remember(file.path) { mutableStateOf(TextFieldValue(initialText)) }
    val transformation = remember(file.extension) { HighlightTransformation(file.extension.lowercase()) }
    val lineCount = value.text.count { it == '\n' } + 1
    val numbers = remember(lineCount) { (1..lineCount).joinToString("\n") }
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)

    Row(modifier.fillMaxSize().background(KodexColors.background).verticalScroll(rememberScrollState())) {
        Text(
            numbers,
            style = mono.copy(color = KodexColors.muted, textAlign = TextAlign.End),
            modifier = Modifier.widthIn(min = 36.dp).background(KodexColors.panel).padding(horizontal = 8.dp, vertical = 8.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = {
                val changed = it.text != value.text
                value = it
                if (changed) onChange(it.text)
            },
            textStyle = mono.copy(color = KodexColors.text),
            cursorBrush = SolidColor(KodexColors.accent),
            visualTransformation = transformation,
            softWrap = false,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
