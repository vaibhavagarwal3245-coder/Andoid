package com.atharv.kodex

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Embedded CPython 3.12 (Chaquopy). Scripts run on a dedicated thread with a large stack. */
object PythonRuntime {
    private val lock = Any()
    private var started = false
    private var startError: String? = null

    fun siteDir(context: Context): File = File(context.filesDir, "python-packages/site-packages")

    /** Returns null on success, otherwise a readable error. Call off the main thread. */
    fun ensureStarted(context: Context): String? = synchronized(lock) {
        if (started) return null
        startError?.let { return it }
        try {
            if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
            Python.getInstance().getModule("kodex_android").callAttr("configure", siteDir(context).absolutePath)
            started = true
            null
        } catch (t: Throwable) {
            startError = "Python failed to start: ${t.message}"
            startError
        }
    }

    val versionString: String
        get() = if (started) Python.getInstance().getModule("sys").get("version").toString() else ""

    /** Runs a script and returns its exit code (-1 if Python itself failed). */
    suspend fun run(context: Context, script: File, cwd: File, console: ConsoleModel, input: InputPipe): Int {
        val result = CompletableDeferred<Int>()
        val thread = Thread(null, {
            val error = ensureStarted(context)
            if (error != null) {
                console.append("$error\n", ConsoleKind.ERROR)
                result.complete(-1)
            } else {
                try {
                    val module = Python.getInstance().getModule("kodex_android")
                    module.callAttr("set_bridge", ConsoleBridge(console, input))
                    result.complete(module.callAttr("run", script.absolutePath, cwd.absolutePath).toInt())
                } catch (t: Throwable) {
                    console.append("Python runtime error: ${t.message}\n", ConsoleKind.ERROR)
                    result.complete(-1)
                }
            }
        }, "Kodex-Python", 16L * 1024 * 1024)   // deep recursion needs more than the default stack
        thread.start()
        return result.await()
    }

    /** Raises KeyboardInterrupt in the running script. */
    fun interrupt() {
        if (!started) return
        try {
            Python.getInstance().getModule("kodex_android").callAttr("interrupt")
        } catch (_: Throwable) {
        }
    }

    private suspend fun callRunner(context: Context, function: String, json: String): JSONObject =
        withContext(Dispatchers.IO) {
            val error = ensureStarted(context)
            if (error != null) return@withContext JSONObject().put("ok", false).put("message", error)
            try {
                val text = Python.getInstance().getModule("atharv_runner").callAttr(function, json).toString()
                JSONObject(text)
            } catch (t: Throwable) {
                JSONObject().put("ok", false).put("message", t.message ?: "error")
            }
        }

    suspend fun installWheel(context: Context, file: File): Pair<Boolean, String> {
        val r = callRunner(context, "install_wheel", JSONObject().put("path", file.absolutePath).toString())
        return r.optBoolean("ok") to r.optString("message", "Unknown result")
    }

    suspend fun removePackage(context: Context, name: String): Pair<Boolean, String> {
        val r = callRunner(context, "remove_package", JSONObject().put("name", name).toString())
        return r.optBoolean("ok") to r.optString("message", "Unknown result")
    }

    suspend fun installedPackages(context: Context): List<Pair<String, String>> {
        val r = callRunner(context, "list_packages", "")
        val array = r.optJSONArray("packages") ?: return emptyList()
        return (0 until array.length()).map { array.getJSONObject(it).let { p -> p.optString("name") to p.optString("version") } }
    }
}
