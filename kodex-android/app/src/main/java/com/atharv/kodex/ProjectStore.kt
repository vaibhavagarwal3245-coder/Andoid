package com.atharv.kodex

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** One row of the explorer: a file or folder with its depth in the tree. */
class ProjectEntry(val file: File, val depth: Int) {
    val name: String get() = file.name
    val isDirectory: Boolean get() = file.isDirectory
    val extension: String get() = file.extension.lowercase()
}

/** The workspace: one project folder with files, folders, tabs and debounced autosave (mirrors the iOS app). */
class ProjectStore(private val context: Context) {
    val projectDir: File
    val entries = mutableStateListOf<ProjectEntry>()
    val openFiles = mutableStateListOf<File>()
    var selectedFile by mutableStateOf<File?>(null)
        private set
    private val contents = mutableStateMapOf<String, String>()
    var status by mutableStateOf("Ready")
    val expandedFolders = mutableStateListOf<String>()

    private val main = Handler(Looper.getMainLooper())
    private val pendingSaves = HashMap<String, Runnable>()

    init {
        projectDir = File(context.filesDir, "KodexProjects/MyFirstProject")
        projectDir.mkdirs()
        createStarterFilesIfNeeded()
        refreshFiles()
        entries.firstOrNull { !it.isDirectory }?.let { open(it.file) }
    }

    // ------------------------------------------------------------------ listing
    fun refreshFiles() {
        entries.clear()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles()?.filter { !it.name.startsWith(".") && it.name != "ATHARV.sqlite" && !it.name.endsWith("-journal") }
                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: return
            for (child in children) {
                entries.add(ProjectEntry(child, depth))
                if (child.isDirectory && child.path in expandedFolders) walk(child, depth + 1)
            }
        }
        walk(projectDir, 0)
    }

    fun toggleFolder(folder: File) {
        if (!expandedFolders.remove(folder.path)) expandedFolders.add(folder.path)
        refreshFiles()
    }

    // ------------------------------------------------------------------ open / edit / save
    fun open(file: File) {
        if (file.isDirectory) {
            toggleFolder(file)
            return
        }
        if (file.path !in contents) contents[file.path] = try { file.readText() } catch (_: Exception) { "" }
        if (openFiles.none { it.path == file.path }) openFiles.add(file)
        selectedFile = file
    }

    fun content(file: File): String = contents[file.path] ?: ""

    fun update(text: String, file: File) {
        contents[file.path] = text
        pendingSaves[file.path]?.let { main.removeCallbacks(it) }
        val task = Runnable {
            pendingSaves.remove(file.path)
            writeFile(file, text, announce = false)
        }
        pendingSaves[file.path] = task
        main.postDelayed(task, 800)
    }

    fun save(file: File) {
        pendingSaves.remove(file.path)?.let { main.removeCallbacks(it) }
        writeFile(file, content(file), announce = true)
    }

    fun saveAll() {
        openFiles.forEach { save(it) }
        status = "All open files saved"
    }

    /** Writes debounced edits immediately and silently (called when the app leaves the foreground). */
    fun flushAllPendingSaves() {
        for (file in openFiles) {
            val task = pendingSaves.remove(file.path) ?: continue
            main.removeCallbacks(task)
            writeFile(file, content(file), announce = false)
        }
    }

    private fun writeFile(file: File, text: String, announce: Boolean) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(text)
            if (announce) status = "Saved ${file.name}"
        } catch (e: Exception) {
            status = "Could not save ${file.name}: ${e.message}"
        }
    }

    // ------------------------------------------------------------------ create / rename / delete
    private fun isSafeName(name: String) = name.isNotEmpty() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')

    fun createFile(name: String, parent: File = projectDir) {
        val clean = name.trim()
        if (!isSafeName(clean)) { status = "Invalid file name"; return }
        val file = File(parent, clean)
        if (file.exists()) { status = "$clean already exists"; return }
        try {
            file.writeText("")
            expand(parent)
            refreshFiles()
            open(file)
            status = "Created $clean"
        } catch (e: Exception) {
            status = "Could not create $clean: ${e.message}"
        }
    }

    fun createFolder(name: String, parent: File = projectDir) {
        val clean = name.trim()
        if (!isSafeName(clean)) { status = "Invalid folder name"; return }
        val folder = File(parent, clean)
        if (folder.exists()) { status = "$clean already exists"; return }
        if (folder.mkdirs()) {
            expand(parent)
            refreshFiles()
            status = "Created folder $clean"
        } else {
            status = "Could not create folder $clean"
        }
    }

    fun rename(file: File, newName: String) {
        val clean = newName.trim()
        if (!isSafeName(clean)) { status = "Invalid name"; return }
        val target = File(file.parentFile, clean)
        if (target.exists()) { status = "$clean already exists"; return }
        flushAllPendingSaves()
        if (file.renameTo(target)) {
            val text = contents.remove(file.path)
            if (text != null) contents[target.path] = text
            val index = openFiles.indexOfFirst { it.path == file.path }
            if (index >= 0) openFiles[index] = target
            if (selectedFile?.path == file.path) selectedFile = target
            refreshFiles()
            status = "Renamed to $clean"
        } else {
            status = "Could not rename ${file.name}"
        }
    }

    fun delete(file: File) {
        pendingSaves.remove(file.path)?.let { main.removeCallbacks(it) }
        if (file.deleteRecursively()) {
            openFiles.removeAll { it.path == file.path || it.path.startsWith(file.path + File.separator) }
            contents.keys.removeAll { it == file.path || it.startsWith(file.path + File.separator) }
            if (selectedFile != null && openFiles.none { it.path == selectedFile?.path }) selectedFile = openFiles.lastOrNull()
            refreshFiles()
            status = "Deleted ${file.name}"
        } else {
            status = "Could not delete ${file.name}"
        }
    }

    fun closeTab(file: File) {
        save(file)
        val index = openFiles.indexOfFirst { it.path == file.path }
        if (index < 0) return
        openFiles.removeAt(index)
        if (selectedFile?.path == file.path) selectedFile = openFiles.getOrNull(minOf(index, openFiles.size - 1))
    }

    fun select(file: File) {
        selectedFile = file
    }

    private fun expand(folder: File) {
        if (folder != projectDir && folder.path !in expandedFolders) expandedFolders.add(folder.path)
    }

    // ------------------------------------------------------------------ import / export (Storage Access Framework)
    fun importFrom(uri: Uri, displayName: String) {
        val clean = displayName.substringAfterLast('/').ifBlank { "imported.txt" }
        try {
            val target = uniqueFile(clean)
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            refreshFiles()
            open(target)
            status = "Imported ${target.name}"
        } catch (e: Exception) {
            status = "Could not import $clean: ${e.message}"
        }
    }

    fun exportTo(file: File, uri: Uri) {
        flushAllPendingSaves()
        try {
            context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            status = "Exported ${file.name}"
        } catch (e: Exception) {
            status = "Could not export ${file.name}: ${e.message}"
        }
    }

    private fun uniqueFile(name: String): File {
        var candidate = File(projectDir, name)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(projectDir, "${name.substringBeforeLast('.', name)}-$counter" + (if (name.contains('.')) "." + name.substringAfterLast('.') else ""))
            counter += 1
        }
        return candidate
    }

    // ------------------------------------------------------------------ languages
    fun openOrCreateLanguageFile(language: String) {
        val (fileName, starter) = when (language.lowercase()) {
            "python" -> "main.py" to PYTHON_STARTER
            "c" -> "main.c" to C_STARTER
            "c++" -> "main.cpp" to CPP_STARTER
            "java" -> "Main.java" to JAVA_STARTER
            else -> { status = "Unknown language"; return }
        }
        val file = File(projectDir, fileName)
        if (file.exists()) {
            open(file)
            status = "Opened $fileName"
            return
        }
        try {
            file.writeText(starter)
            refreshFiles()
            open(file)
            status = "Created $fileName \u2014 press Run to execute it"
        } catch (e: Exception) {
            status = "Could not create $fileName: ${e.message}"
        }
    }

    private fun createStarterFilesIfNeeded() {
        val starters = listOf(
            "index.html" to INDEX_HTML, "styles.css" to STYLES_CSS, "main.py" to PYTHON_STARTER, "main.c" to C_STARTER,
            "main.cpp" to CPP_STARTER, "Main.java" to JAVA_STARTER, "sample.sql" to SAMPLE_SQL, "README.md" to README,
        )
        for ((name, text) in starters) {
            val file = File(projectDir, name)
            if (!file.exists()) try { file.writeText(text) } catch (e: Exception) { status = "Could not create $name: ${e.message}" }
        }
    }

    companion object {
        const val PYTHON_STARTER = "# Python source file\nprint(\"Hello from Kodex!\")\n"
        const val C_STARTER = "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello from C!\\n\");\n    return 0;\n}\n"
        const val CPP_STARTER = "#include <iostream>\n#include <string>\n\nint main() {\n    std::string name = \"Kodex\";\n    std::cout << \"Hello from \" << name << \"!\\n\";\n    return 0;\n}\n"
        const val JAVA_STARTER = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello from Kodex!\");\n    }\n}\n"
        const val INDEX_HTML = "<!doctype html>\n<html>\n<head>\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n  <link rel=\"stylesheet\" href=\"styles.css\">\n  <title>My first page</title>\n</head>\n<body>\n  <main>\n    <h1>Hello, Kodex!</h1>\n    <p>Edit index.html and styles.css, then open Preview.</p>\n  </main>\n</body>\n</html>\n"
        const val STYLES_CSS = "body { font-family: sans-serif; background: #111827; color: white; }\nmain { max-width: 680px; margin: 15vh auto; padding: 2rem; }\nh1 { color: #60a5fa; }\n"
        const val SAMPLE_SQL = "-- Runs offline in the SQL shell, one statement at a time.\nCREATE TABLE IF NOT EXISTS tasks (\n    id INTEGER PRIMARY KEY,\n    title TEXT NOT NULL,\n    completed INTEGER NOT NULL DEFAULT 0\n);\n\nDELETE FROM tasks;\n\nINSERT INTO tasks (title, completed)\nVALUES ('Explore Kodex', 1), ('Build my first app', 0);\n\nSELECT id, title, completed FROM tasks ORDER BY id;\n"
        const val README = "# My First Project\n\nCreated with Kodex.\n\nRun sample.sql to try the offline SQL shell, or main.py / main.c / main.cpp to run code.\n"
    }
}
