package com.kodex.app.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kodex.app.data.*
import com.kodex.app.runtime.PythonRunner
import com.kodex.app.ui.theme.KodexColors
import kotlinx.coroutines.launch
import java.io.File

private val Accent get() = KodexColors.accent
private val Pink get() = KodexColors.pink
private val Mint get() = KodexColors.mint
private val Bg get() = KodexColors.bgMain
private val Panel get() = KodexColors.bgPanel
private val Bar get() = KodexColors.bgBar

@Composable
fun KodexAppRoot(
    store: ProjectStore,
    console: ConsoleModel,
    python: PythonRunner,
    sql: SQLiteService
) {
    var editorText by remember { mutableStateOf(store.selectedFile?.let { store.content(it) } ?: "") }
    var showSql by remember { mutableStateOf(false) }
    var showHtml by remember { mutableStateOf(false) }
    var showSidebar by remember { mutableStateOf(true) }
    var treeTick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var isRunning by remember { mutableStateOf(false) }

    fun refreshEditor() {
        editorText = store.selectedFile?.let { store.content(it) } ?: ""
        showHtml = false
        showSql = false
    }

    fun runCurrent() {
        val file = store.selectedFile ?: return
        store.save(file, editorText)
        val ext = file.extension.lowercase()
        when (ext) {
            "py" -> {
                showSql = false
                showHtml = false
                scope.launch {
                    isRunning = true
                    python.run(editorText, store.root(), console)
                    isRunning = false
                }
            }
            "sql" -> {
                showSql = true
                showHtml = false
            }
            "html", "htm" -> {
                showHtml = true
                showSql = false
            }
            else -> console.append("No runner for .$ext — use Python, SQL, or HTML.\n", TerminalKind.WARNING)
        }
    }

    Row(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, KodexColors.bgDeep)))) {
        if (showSidebar) {
            Sidebar(
                store = store,
                treeTick = treeTick,
                onSelect = {
                    store.selectedFile?.let { store.save(it, editorText) }
                    store.select(it)
                    refreshEditor()
                },
                onNewFile = { name ->
                    store.createFile(name)
                    treeTick++
                    refreshEditor()
                },
                onNewFolder = { name ->
                    store.createFolder(name)
                    treeTick++
                },
                modifier = Modifier.width(220.dp).fillMaxHeight()
            )
        }

        Column(Modifier.weight(1f).fillMaxHeight()) {
            TopBar(
                fileName = store.selectedFile?.name ?: "No file",
                isRunning = isRunning || python.isRunning,
                showSidebar = showSidebar,
                showSql = showSql,
                onToggleSidebar = { showSidebar = !showSidebar },
                onRun = { runCurrent() },
                onStop = { python.stop() },
                onSave = {
                    store.selectedFile?.let {
                        store.save(it, editorText)
                        console.append("Saved ${it.name}\n", TerminalKind.SUCCESS)
                    }
                },
                onSql = { showSql = !showSql; showHtml = false },
                onHtml = {
                    val f = store.selectedFile
                    if (f != null && f.extension.lowercase() in listOf("html", "htm")) {
                        store.save(f, editorText)
                        showHtml = true
                        showSql = false
                    } else {
                        console.append("Open an .html file for preview.\n", TerminalKind.SYSTEM)
                    }
                }
            )

            when {
                showSql -> {
                    SQLWorkspacePanel(sql = sql, console = console, modifier = Modifier.weight(1f))
                }
                showHtml -> {
                    val html = editorText
                    HTMLPreviewPanel(html = html, modifier = Modifier.weight(1f))
                }
                else -> {
                    EditorPanel(
                        text = editorText,
                        onTextChange = { editorText = it },
                        modifier = Modifier.weight(0.62f)
                    )
                    TerminalPanel(
                        console = console,
                        isRunning = isRunning || python.isRunning,
                        onSend = { line ->
                            console.append("$line\n", TerminalKind.INPUT)
                            python.sendInput(line)
                        },
                        onEOF = { python.sendEOF() },
                        modifier = Modifier.weight(0.38f)
                    )
                }
            }

            StatusBar(text = store.status, fileName = store.selectedFile?.name ?: "")
        }
    }
}

@Composable
private fun TopBar(
    fileName: String,
    isRunning: Boolean,
    showSidebar: Boolean,
    showSql: Boolean,
    onToggleSidebar: () -> Unit,
    onRun: () -> Unit,
    onStop: () -> Unit,
    onSave: () -> Unit,
    onSql: () -> Unit,
    onHtml: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(Bar).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleSidebar) {
            Icon(if (showSidebar) Icons.Default.MenuOpen else Icons.Default.Menu, null, tint = Accent)
        }
        Text(fileName, color = KodexColors.onBg, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (isRunning) {
            Text("RUNNING", color = KodexColors.mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onStop) { Text("Stop") }
        } else {
            TextButton(onClick = onRun) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Run")
            }
        }
        IconButton(onClick = onSave) { Icon(Icons.Default.Save, null, tint = KodexColors.secondaryText) }
        IconButton(onClick = onSql) {
            Icon(Icons.Default.Storage, null, tint = if (showSql) Accent else KodexColors.secondaryText)
        }
        IconButton(onClick = onHtml) { Icon(Icons.Default.Language, null, tint = KodexColors.secondaryText) }
    }
}

@Composable
private fun Sidebar(
    store: ProjectStore,
    treeTick: Int,
    onSelect: (File) -> Unit,
    onNewFile: (String) -> Unit,
    onNewFolder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showNewFile by remember { mutableStateOf(false) }
    var showNewFolder by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    val nodes = remember(treeTick) { store.tree() }

    Column(modifier.background(Panel).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("FILES", color = KodexColors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showNewFile = true }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.NoteAdd, null, tint = Accent, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { showNewFolder = true }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.CreateNewFolder, null, tint = Accent, modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = Accent.copy(alpha = 0.35f))
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            items(flatten(nodes)) { (depth, node) ->
                val selected = store.selectedFile?.absolutePath == node.file.absolutePath
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) Accent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { if (!node.isDirectory) onSelect(node.file) }
                        .padding(start = (8 + depth * 12).dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (node.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                        null,
                        tint = if (node.isDirectory) Accent else KodexColors.secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(node.file.name, color = KodexColors.onBg, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }

    if (showNewFile) {
        NameDialog("New file", nameInput, { nameInput = it }, {
            onNewFile(nameInput); nameInput = ""; showNewFile = false
        }, { showNewFile = false; nameInput = "" })
    }
    if (showNewFolder) {
        NameDialog("New folder", nameInput, { nameInput = it }, {
            onNewFolder(nameInput); nameInput = ""; showNewFolder = false
        }, { showNewFolder = false; nameInput = "" })
    }
}

private fun flatten(nodes: List<ProjectNode>, depth: Int = 0): List<Pair<Int, ProjectNode>> {
    val out = mutableListOf<Pair<Int, ProjectNode>>()
    for (n in nodes) {
        out.add(depth to n)
        if (n.isDirectory) out.addAll(flatten(n.children, depth + 1))
    }
    return out
}

@Composable
private fun NameDialog(
    title: String,
    value: String,
    onValue: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = value, onValueChange = onValue, singleLine = true)
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditorPanel(text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.background(Bg).padding(8.dp)) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = TextStyle(
                color = KodexColors.onBg,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            cursorBrush = SolidColor(Accent),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
        )
    }
}

@Composable
private fun TerminalPanel(
    console: ConsoleModel,
    isRunning: Boolean,
    onSend: (String) -> Unit,
    onEOF: () -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val rev = console.revision.value

    LaunchedEffect(rev) {
        if (console.segments.isNotEmpty()) {
            listState.animateScrollToItem(console.segments.lastIndex.coerceAtLeast(0))
        }
    }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            kotlinx.coroutines.delay(80)
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    Column(modifier.background(TerminalPalette.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TERMINAL", color = KodexColors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            if (isRunning) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "RUNNING",
                    color = TerminalPalette.color(TerminalKind.SUCCESS),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { console.clear() }) {
                Icon(Icons.Default.Delete, null, tint = KodexColors.secondaryText, modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = Accent.copy(alpha = 0.45f), thickness = 1.dp)

        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).padding(12.dp)
            ) {
                items(console.segments.size) { i ->
                    val seg = console.segments[i]
                    Text(
                        seg.text,
                        color = TerminalPalette.color(seg.kind),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
            }
        }

        if (isRunning) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("› ", color = TerminalPalette.color(TerminalKind.PROMPT), fontFamily = FontFamily.Monospace)
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    textStyle = TextStyle(
                        color = TerminalPalette.color(TerminalKind.INPUT),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(Accent),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text(
                                "Type input — Return to send",
                                color = KodexColors.secondaryText.copy(alpha = 0.55f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp
                            )
                        }
                        inner()
                    }
                )
                TextButton(onClick = {
                    val line = input
                    input = ""
                    onSend(line)
                    // keep focus for next line
                }) { Text("Send") }
                TextButton(onClick = onEOF) { Text("EOF") }
            }
            LaunchedEffect(Unit) {
                try {
                    focusRequester.requestFocus()
                } catch (_: Exception) {
                }
            }
        }
    }
}

@Composable
private fun SQLWorkspacePanel(
    sql: SQLiteService,
    console: ConsoleModel,
    modifier: Modifier = Modifier
) {
    var dbName by remember { mutableStateOf("main.sqlite") }
    var query by remember { mutableStateOf("SELECT name FROM sqlite_master WHERE type='table';") }
    var tables by remember { mutableStateOf(listOf<String>()) }
    var results by remember { mutableStateOf<List<SQLExecutionResult>>(emptyList()) }
    val dbs = remember { mutableStateOf(sql.listDatabases()) }

    fun refreshMeta() {
        val f = sql.ensureDb(dbName)
        tables = sql.listTables(f)
        dbs.value = sql.listDatabases()
    }

    LaunchedEffect(Unit) { refreshMeta() }

    Column(modifier.background(Bg).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SQL WORKSPACE", color = Accent, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = dbName,
                onValueChange = { dbName = it },
                singleLine = true,
                label = { Text("Database") },
                modifier = Modifier.width(180.dp)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                refreshMeta()
                val f = sql.ensureDb(dbName)
                results = sql.execute(f, query)
                results.forEach { r ->
                    val kind = if (r.isError) TerminalKind.ERROR else TerminalKind.SQL
                    console.append(r.message + "\n", kind)
                }
            }) { Text("Run Query") }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.weight(1f)) {
            Column(Modifier.width(160.dp).fillMaxHeight().background(Panel).padding(8.dp)) {
                Text("Tables", color = KodexColors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                tables.forEach { t ->
                    Text(
                        t,
                        color = KodexColors.onBg,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { query = "SELECT * FROM \"$t\" LIMIT 100;" }
                            .padding(vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = KodexColors.onBg, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(Panel)
                        .padding(8.dp)
                )
                Spacer(Modifier.height(8.dp))
                ResultsTable(results, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ResultsTable(results: List<SQLExecutionResult>, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
        results.forEach { r ->
            if (r.isError) {
                Text(r.message, color = TerminalPalette.color(TerminalKind.ERROR), fontFamily = FontFamily.Monospace)
            } else if (r.columns.isNotEmpty()) {
                Text(r.message, color = KodexColors.secondaryText, fontSize = 12.sp)
                Row {
                    r.columns.forEach { c ->
                        Text(
                            c,
                            color = Accent,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.width(120.dp).padding(2.dp)
                        )
                    }
                }
                r.rows.forEach { row ->
                    Row {
                        row.forEach { cell ->
                            Text(
                                cell,
                                color = KodexColors.onBg,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                modifier = Modifier.width(120.dp).padding(2.dp),
                                maxLines = 2
                            )
                        }
                    }
                }
            } else {
                Text(r.message, color = TerminalPalette.color(TerminalKind.SUCCESS), fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HTMLPreviewPanel(html: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Bg)) {
        Text(
            "LIVE HTML PREVIEW",
            color = Accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(8.dp)
        )
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    webViewClient = WebViewClient()
                    setBackgroundColor(0xFF1A1816.toInt())
                }
            },
            update = { it.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun StatusBar(text: String, fileName: String) {
    Row(
        Modifier.fillMaxWidth().background(Bar).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).background(KodexColors.mint, RoundedCornerShape(50)))
        Spacer(Modifier.width(8.dp))
        Text(text, color = KodexColors.secondaryText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, modifier = Modifier.weight(1f))
        Text(fileName, color = KodexColors.secondaryText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Text("UTF-8", color = KodexColors.secondaryText, fontSize = 11.sp)
    }
}
