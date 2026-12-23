package com.atharv.kodex.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atharv.kodex.ProjectEntry
import com.atharv.kodex.ProjectStore

/** File explorer: tap to open, long-press for rename / delete / export. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Sidebar(
    store: ProjectStore, onNewFile: () -> Unit, onNewFolder: () -> Unit, onImport: () -> Unit,
    onRename: (ProjectEntry) -> Unit, onDelete: (ProjectEntry) -> Unit, onExport: (ProjectEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.background(KodexColors.panel)) {
        Text("EXPLORER \u2022 ${store.projectDir.name}", color = KodexColors.muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        Row(Modifier.padding(horizontal = 4.dp)) {
            TextButton(onClick = onNewFile) { Text("+ File", fontSize = 12.sp) }
            TextButton(onClick = onNewFolder) { Text("+ Folder", fontSize = 12.sp) }
            TextButton(onClick = onImport) { Text("Import", fontSize = 12.sp) }
        }
        Text("LANGUAGES", color = KodexColors.muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        Row(Modifier.padding(horizontal = 4.dp)) {
            for (language in listOf("Python", "C", "C++", "Java")) {
                TextButton(onClick = { store.openOrCreateLanguageFile(language) }) { Text(language, fontSize = 12.sp) }
            }
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(store.entries.toList(), key = { it.file.path }) { entry ->
                var menu by remember { mutableStateOf(false) }
                val selected = store.selectedFile?.path == entry.file.path
                Box {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (selected) KodexColors.panelAlt else KodexColors.panel)
                            .combinedClickable(onClick = { store.open(entry.file) }, onLongClick = { menu = true })
                            .padding(start = (12 + entry.depth * 16).dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val icon = if (entry.isDirectory) (if (entry.file.path in store.expandedFolders) "\u25BE " else "\u25B8 ") else "\u2022 "
                        Text(icon + entry.name, color = if (selected) KodexColors.accent else KodexColors.text, fontSize = 14.sp)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename(entry) })
                        if (!entry.isDirectory) DropdownMenuItem(text = { Text("Export\u2026") }, onClick = { menu = false; onExport(entry) })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete(entry) })
                    }
                }
            }
        }
    }
}
