package com.atharv.kodex

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaquo.python.Python
import java.io.File
import java.util.concurrent.Executors

/**
 * mysql-client-style SQL shell. The logic lives in kodex_sql.py (Python's sqlite3, same SQLite engine as the
 * rest of Android); this class runs it on a private thread and exposes the state to Compose.
 */
class SqlShell(private val context: Context) {
    var isActive by mutableStateOf(false)
        private set
    var prompt by mutableStateOf("sql> ")
        private set

    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(null, r, "Kodex-SQL", 8L * 1024 * 1024) }

    fun dbFile(projectDir: File) = File(projectDir, "ATHARV.sqlite")

    /** Opens (or reuses) the project database and optionally runs [script] statement by statement. */
    fun start(projectDir: File, console: ConsoleModel, script: String?, scriptName: String? = null, done: (() -> Unit)? = null) {
        executor.execute {
            val error = PythonRuntime.ensureStarted(context)
            if (error != null) {
                console.append("$error\n", ConsoleKind.ERROR)
            } else {
                module().callAttr("start", ConsoleBridge(console, null), dbFile(projectDir).absolutePath, script ?: "", scriptName ?: "")
                publishState()
            }
            done?.invoke()
        }
    }

    /** One line typed by the user (like typing at the `sql>` prompt). */
    fun submit(line: String, done: (() -> Unit)? = null) {
        executor.execute {
            if (PythonRuntime.ensureStarted(context) == null) {
                module().callAttr("submit", line)
                publishState()
            }
            done?.invoke()
        }
    }

    fun end(done: (() -> Unit)? = null) {
        executor.execute {
            if (PythonRuntime.ensureStarted(context) == null) {
                module().callAttr("end")
                publishState()
            }
            done?.invoke()
        }
    }

    private fun module() = Python.getInstance().getModule("kodex_sql")

    private fun publishState() {
        val active = module().callAttr("is_active").toBoolean()
        val text = module().callAttr("prompt").toString()
        main.post {
            isActive = active
            prompt = text
        }
    }
}
