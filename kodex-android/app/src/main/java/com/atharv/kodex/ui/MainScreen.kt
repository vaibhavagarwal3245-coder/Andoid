package com.atharv.kodex.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atharv.kodex.ConsoleKind
import com.atharv.kodex.Kodex
import com.atharv.kodex.ProjectEntry
import com.atharv.kodex.PythonRuntime
import com.atharv.kodex.R
import com.atharv.kodex.Settings
import kotlinx.coroutines.launch
import java.io.File

/** Callbacks into the Activity (file pickers live there). */
class ActivityActions(
    val importFiles: () -> Unit,
    val exportFile: (File) -> Unit,
    val importWheels: () -> Unit,
)

private sealed class Dialog {
    object None : Dialog()
    object NewFile : Dialog()
    object NewFolder : Dialog()
    class Rename(val entry: ProjectEntry) : Dialog()
    class Delete(val entry: ProjectEntry) : Dialog()
    object Settings : Dialog()
    object About : Dialog()
}

@Composable
fun MainScreen(actions: ActivityActions) {
    val store = Kodex.store
    val console = Kodex.console
    val execution = Kodex.execution
    val sql = Kodex.sql
    val context = LocalContext.current
    val wide = LocalConfiguration.current.screenWidthDp >= 840

    var showSidebar by remember { mutableStateOf(wide) }
    var showTerminal by remember { mutableStateOf(true) }
    var showPreview by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf("index.html") }
    var dialog by remember { mutableStateOf<Dialog>(Dialog.None) }
    var newMenu by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }

    fun runSelected() {
        val file = store.selectedFile ?: return
        store.saveAll()
        showPreview = false
        showTerminal = true
        when (file.extension.lowercase()) {
            "sql", "db" -> sql.start(store.projectDir, console, store.content(file), file.name)   // statement by statement
            "html", "htm" -> {
                previewFile = file.relativeTo(store.projectDir).path
                showPreview = true
                console.append("Opened local HTML preview for ${file.name}.\n", ConsoleKind.SYSTEM)
            }
            "java" -> console.append("RUN FAILED: Java compiler and JVM are not bundled in this build.\nYour source file is saved; no code was executed.\n", ConsoleKind.ERROR)
            else -> execution.run(file, store.projectDir, console)
        }
    }

    Box(Modifier.fillMaxSize().background(KodexColors.background).systemBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            // ---------------------------------------------------------------- top bar
            Row(Modifier.fillMaxWidth().background(KodexColors.panel).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showSidebar = !showSidebar }) { Text("\u2630", fontSize = 18.sp) }
                Image(painterResource(R.drawable.kodex_mark), contentDescription = "Kodex", contentScale = ContentScale.Fit, modifier = Modifier.size(28.dp))
                Text("  Kodex", fontSize = 18.sp, color = KodexColors.text)
                Box(Modifier.weight(1f))
                Box {
                    TextButton(onClick = { newMenu = true }) { Text("New \u25BE") }
                    DropdownMenu(expanded = newMenu, onDismissRequest = { newMenu = false }) {
                        for (language in listOf("Python", "C", "C++", "Java")) {
                            DropdownMenuItem(text = { Text(language) }, onClick = { newMenu = false; store.openOrCreateLanguageFile(language) })
                        }
                    }
                }
                if (execution.isRunning) {
                    Button(onClick = { execution.stop() }, colors = ButtonDefaults.buttonColors(containerColor = KodexColors.red, contentColor = Color.White)) { Text("\u25A0 Stop") }
                } else {
                    Button(onClick = { runSelected() }, enabled = store.selectedFile != null,
                        colors = ButtonDefaults.buttonColors(containerColor = KodexColors.green, contentColor = Color.Black)) { Text("\u25B6 Run") }
                }
                TextButton(onClick = { showTerminal = !showTerminal }) { Text(if (showTerminal) "Hide terminal" else "Terminal", fontSize = 12.sp) }
                Box {
                    TextButton(onClick = { overflow = true }) { Text("\u22EE", fontSize = 18.sp) }
                    DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                        DropdownMenuItem(text = { Text("Save all") }, onClick = { overflow = false; store.saveAll() })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = { overflow = false; dialog = Dialog.Settings })
                        DropdownMenuItem(text = { Text("About Kodex") }, onClick = { overflow = false; dialog = Dialog.About })
                    }
                }
            }

            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (wide && showSidebar) {
                    SidebarPanel(store, { dialog = Dialog.NewFile }, { dialog = Dialog.NewFolder }, actions, { dialog = Dialog.Rename(it) }, { dialog = Dialog.Delete(it) },
                        Modifier.width(260.dp).fillMaxHeight())
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    // ------------------------------------------------------------ tabs
                    LazyRow(Modifier.fillMaxWidth().background(KodexColors.panel)) {
                        items(store.openFiles.toList(), key = { it.path }) { file ->
                            val selected = store.selectedFile?.path == file.path
                            Row(
                                Modifier.background(if (selected) KodexColors.background else KodexColors.panel)
                                    .clickable { store.select(file) }.padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(file.name, color = if (selected) KodexColors.accent else KodexColors.muted, fontSize = 13.sp)
                                TextButton(onClick = { store.closeTab(file) }) { Text("\u2715", fontSize = 12.sp) }
                            }
                        }
                    }
                    // ------------------------------------------------------------ editor / preview
                    Box(Modifier.weight(if (showTerminal) 0.58f else 1f).fillMaxWidth()) {
                        val file = store.selectedFile
                        if (showPreview) {
                            HtmlPreview(store.projectDir, previewFile, { showPreview = false })
                        } else if (file != null) {
                            CodeEditor(file, store.content(file), { store.update(it, file) })
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Open a file from the explorer", color = KodexColors.muted) }
                        }
                    }
                    if (showTerminal) {
                        TerminalPanel(console, execution, sql, onToggleSql = {
                            if (sql.isActive) sql.end() else sql.start(store.projectDir, console, null)
                        }, onClear = { console.clear("Kodex \u2022 Terminal cleared\n") }, modifier = Modifier.weight(0.42f).fillMaxWidth())
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(KodexColors.panel).padding(horizontal = 12.dp, vertical = 3.dp)) {
                Text(store.status, color = KodexColors.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(store.selectedFile?.name ?: "No file", color = KodexColors.muted, fontSize = 11.sp)
            }
        }

        // Narrow screens: the explorer slides over the editor.
        if (!wide && showSidebar) {
            Row(Modifier.fillMaxSize()) {
                SidebarPanel(store, { dialog = Dialog.NewFile }, { dialog = Dialog.NewFolder }, actions, { dialog = Dialog.Rename(it) }, { dialog = Dialog.Delete(it) },
                    Modifier.width(280.dp).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(0x99000000)).clickable { showSidebar = false })
            }
        }
    }

    // ------------------------------------------------------------------------------ dialogs
    when (val d = dialog) {
        Dialog.None -> Unit
        Dialog.NewFile -> NameDialog("New file", "", "e.g. main.py or util.c", { store.createFile(it); showSidebar = wide && showSidebar; dialog = Dialog.None }, { dialog = Dialog.None })
        Dialog.NewFolder -> NameDialog("New folder", "", "folder name", { store.createFolder(it); dialog = Dialog.None }, { dialog = Dialog.None })
        is Dialog.Rename -> NameDialog("Rename", d.entry.name, "new name", { store.rename(d.entry.file, it); dialog = Dialog.None }, { dialog = Dialog.None })
        is Dialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = Dialog.None },
            title = { Text("Delete ${d.entry.name}?") },
            text = { Text(if (d.entry.isDirectory) "The folder and everything inside it will be deleted." else "This cannot be undone.") },
            confirmButton = { TextButton(onClick = { store.delete(d.entry.file); dialog = Dialog.None }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { dialog = Dialog.None }) { Text("Cancel") } },
        )
        Dialog.Settings -> SettingsDialog(actions) { dialog = Dialog.None }
        Dialog.About -> AlertDialog(
            onDismissRequest = { dialog = Dialog.None },
            confirmButton = { TextButton(onClick = { dialog = Dialog.None }) { Text("Close") } },
            title = { Text("About Kodex") },
            text = {
                Column {
                    Image(painterResource(R.drawable.kodex_mark), contentDescription = null, modifier = Modifier.size(96.dp))
                    Text("Kodex", fontSize = 24.sp)
                    Text("Version 1.0 \u2022 Offline Python, C and C++ \u2022 SQL shell \u2022 HTML preview")
                    Text("MADE BY ATHARV", color = KodexColors.accent, modifier = Modifier.padding(top = 8.dp))
                }
            },
        )
    }
}

@Composable
private fun SidebarPanel(
    store: com.atharv.kodex.ProjectStore, onNewFile: () -> Unit, onNewFolder: () -> Unit, actions: ActivityActions,
    onRename: (ProjectEntry) -> Unit, onDelete: (ProjectEntry) -> Unit, modifier: Modifier,
) {
    Sidebar(store, onNewFile, onNewFolder, actions.importFiles, onRename, onDelete, { actions.exportFile(it.file) }, modifier)
}

@Composable
private fun NameDialog(title: String, initial: String, hint: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, placeholder = { Text(hint) }) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsDialog(actions: ActivityActions, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var optimization by remember { mutableStateOf(Settings.optimization(context)) }
    var packages by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    LaunchedEffect(UiBus.packagesVersion) { packages = PythonRuntime.installedPackages(context) }

    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } },
        title = { Text("Settings") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("OFFLINE ENGINES", color = KodexColors.muted, fontSize = 11.sp)
                Text("Python 3.12 (embedded CPython) \u2014 .py\nC (Clang \u2192 WebAssembly \u2192 WAMR) \u2014 .c\nC++ (Clang + libc++) \u2014 .cpp\nSQL shell (SQLite) \u2014 .sql\nHTML live preview \u2014 .html", fontSize = 12.sp)
                Text("No network, server or JIT entitlement is used. Java has an editor only.", color = KodexColors.muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp))
                Text("C / C++ OPTIMIZATION", color = KodexColors.muted, fontSize = 11.sp)
                for ((value, label) in listOf("-O0" to "-O0 (fastest compile)", "-O1" to "-O1 (default)", "-O2" to "-O2 (fastest programs)")) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { optimization = value; Settings.setOptimization(context, value) }) {
                        RadioButton(selected = optimization == value, onClick = { optimization = value; Settings.setOptimization(context, value) })
                        Text(label, fontSize = 13.sp)
                    }
                }
                Text("Programs run on an interpreter: slower than native. C++ exceptions and threads are not supported.", color = KodexColors.muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp))
                Text("PYTHON PACKAGES (OFFLINE)", color = KodexColors.muted, fontSize = 11.sp)
                if (packages.isEmpty()) Text("No extra packages installed.", color = KodexColors.muted, fontSize = 12.sp)
                for ((name, version) in packages) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$name $version", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { UiBus.packageMessage = PythonRuntime.removePackage(context, name).second; UiBus.packagesVersion += 1 } }) { Text("Remove") }
                    }
                }
                TextButton(onClick = actions.importWheels) { Text("Import wheel (.whl)\u2026") }
                if (UiBus.packageMessage.isNotEmpty()) Text(UiBus.packageMessage, fontSize = 12.sp)
                Text("Only pure-Python wheels can be imported. Dependencies must be imported one by one.", color = KodexColors.muted, fontSize = 11.sp)
            }
        },
    )
}
