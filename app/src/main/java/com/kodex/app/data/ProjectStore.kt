package com.kodex.app.data

import android.content.Context
import java.io.File

data class ProjectNode(
    val file: File,
    val isDirectory: Boolean,
    val children: List<ProjectNode> = emptyList()
)

class ProjectStore(context: Context) {
    private val rootDir: File = File(context.filesDir, "project").also { it.mkdirs() }
    var selectedFile: File? = null
        private set
    var status: String = "Ready"
        private set

    init {
        ensureSampleFiles()
    }

    fun root(): File = rootDir

    fun tree(): List<ProjectNode> = buildTree(rootDir)

    private fun buildTree(dir: File): List<ProjectNode> {
        val kids = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            ?: return emptyList()
        return kids.map { f ->
            if (f.isDirectory) ProjectNode(f, true, buildTree(f))
            else ProjectNode(f, false)
        }
    }

    fun select(file: File?) {
        selectedFile = file
        status = file?.name ?: "No file open"
    }

    fun content(forFile: File): String {
        return try {
            if (forFile.isFile) forFile.readText() else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun save(file: File, content: String) {
        file.parentFile?.mkdirs()
        file.writeText(content)
        status = "Saved ${file.name}"
    }

    fun createFile(named: String) {
        val name = named.trim().ifEmpty { return }
        val f = File(rootDir, name)
        if (!f.exists()) {
            f.parentFile?.mkdirs()
            f.writeText("")
        }
        select(f)
        status = "Created $name"
    }

    fun createFolder(named: String) {
        val name = named.trim().ifEmpty { return }
        File(rootDir, name).mkdirs()
        status = "Created folder $name"
    }

    fun delete(file: File) {
        if (file.absolutePath.startsWith(rootDir.absolutePath) && file != rootDir) {
            file.deleteRecursively()
            if (selectedFile?.absolutePath?.startsWith(file.absolutePath) == true) {
                selectedFile = null
            }
            status = "Deleted ${file.name}"
        }
    }

    private fun ensureSampleFiles() {
        val samples = mapOf(
            "hello.py" to """
                print("Hello from Kodex on Android")
                name = input("Your name: ")
                print(f"Hi, {name}!")
            """.trimIndent() + "\n",
            "demo.sql" to """
                CREATE TABLE IF NOT EXISTS notes (
                  id INTEGER PRIMARY KEY,
                  title TEXT,
                  body TEXT
                );
                INSERT INTO notes (title, body) VALUES ('Welcome', 'SQL works offline on Android');
                SELECT * FROM notes;
            """.trimIndent() + "\n",
            "index.html" to """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1"/>
                  <title>Kodex Preview</title>
                  <style>
                    body { font-family: system-ui, sans-serif; background:#1a1816; color:#f5f5f0; padding:24px; }
                    h1 { color:#ff7a0d; }
                    .card { background:#24211f; border-radius:12px; padding:16px; margin-top:12px; }
                  </style>
                </head>
                <body>
                  <h1>Kodex</h1>
                  <div class="card">Offline HTML preview on Android.</div>
                </body>
                </html>
            """.trimIndent() + "\n"
        )
        samples.forEach { (name, body) ->
            val f = File(rootDir, name)
            if (!f.exists()) f.writeText(body)
        }
        if (selectedFile == null) {
            selectedFile = File(rootDir, "hello.py")
            status = "hello.py"
        }
    }
}
