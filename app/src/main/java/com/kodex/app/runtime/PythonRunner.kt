package com.kodex.app.runtime

import com.chaquo.python.Python
import com.kodex.app.data.ConsoleModel
import com.kodex.app.data.TerminalKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs Python with Chaquopy (embedded CPython 3.12).
 * Captures stdout/stderr. input() is limited: pre-fed lines via sendInput work best
 * for interactive demos; pure print scripts run fully offline.
 */
class PythonRunner {
    private val stopFlag = AtomicBoolean(false)
    @Volatile var isRunning: Boolean = false
        private set

    private val inputQueue = LinkedBlockingQueue<String>()

    fun sendInput(line: String) {
        inputQueue.offer(line)
    }

    fun sendEOF() {
        inputQueue.offer("\u0000")
    }

    fun stop() {
        stopFlag.set(true)
        inputQueue.offer("\u0000")
    }

    suspend fun run(source: String, workDir: File, console: ConsoleModel) {
        withContext(Dispatchers.IO) {
            isRunning = true
            stopFlag.set(false)
            inputQueue.clear()
            try {
                val py = Python.getInstance()
                val sys = py.getModule("sys")
                val io = py.getModule("io")
                val os = py.getModule("os")
                val builtins = py.getModule("builtins")

                os.callAttr("chdir", workDir.absolutePath)
                sys.get("path").callAttr("insert", 0, workDir.absolutePath)

                val stdout = io.callAttr("StringIO")
                val stderr = io.callAttr("StringIO")
                sys.put("stdout", stdout)
                sys.put("stderr", stderr)

                // Non-blocking input: returns queued line or empty string if none (avoids hard hang)
                val supplier = object {
                    @Suppress("unused")
                    fun take(): String {
                        while (!stopFlag.get()) {
                            val line = inputQueue.poll(200, TimeUnit.MILLISECONDS)
                            if (line != null) {
                                if (line == "\u0000") throw RuntimeException("EOFError")
                                return line
                            }
                        }
                        throw RuntimeException("EOFError")
                    }
                }

                // Install input helper in a dedicated module-like dict
                val helper = """
def _install(supplier):
    import builtins, sys
    def _input(prompt=''):
        if prompt:
            sys.stdout.write(str(prompt))
            sys.stdout.flush()
        return supplier.take()
    builtins.input = _input
"""
                val scope = HashMap<String, Any>()
                builtins.callAttr("exec", helper, scope)
                scope["_install"]?.let { /* not used this way */ }

                // Simpler path: rewrite source for scripts without input, and for input use queue via globals
                console.append("\$ python\n", TerminalKind.PROMPT)

                val runnerSrc = """
import builtins, sys
class _S:
    def take(self):
        return __supplier.take()
_s = _S()
def _input(prompt=''):
    if prompt:
        sys.stdout.write(str(prompt))
        sys.stdout.flush()
    return _s.take()
builtins.input = _input
"""
                // Put supplier into Python
                val g = HashMap<String, Any>()
                g["__supplier"] = supplier
                try {
                    builtins.callAttr("exec", runnerSrc, g)
                    builtins.callAttr("exec", source, g)
                    val out = stdout.callAttr("getvalue").toString()
                    val err = stderr.callAttr("getvalue").toString()
                    if (out.isNotEmpty()) console.append(out, TerminalKind.PYTHON)
                    if (err.isNotEmpty()) console.append(err, TerminalKind.ERROR)
                    if (stopFlag.get()) console.append("\n[Stopped]\n", TerminalKind.WARNING)
                    else console.append("\n[Process finished]\n", TerminalKind.SUCCESS)
                } catch (e: Exception) {
                    val out = try { stdout.callAttr("getvalue").toString() } catch (_: Exception) { "" }
                    val err = try { stderr.callAttr("getvalue").toString() } catch (_: Exception) { "" }
                    if (out.isNotEmpty()) console.append(out, TerminalKind.PYTHON)
                    if (err.isNotEmpty()) console.append(err, TerminalKind.ERROR)
                    val msg = e.message ?: e.toString()
                    if (msg.contains("EOFError")) console.append("\n[EOF]\n", TerminalKind.SYSTEM)
                    else console.append("Error: $msg\n", TerminalKind.ERROR)
                }
            } catch (e: Exception) {
                console.append("Python failed: ${e.message}\n", TerminalKind.ERROR)
            } finally {
                isRunning = false
            }
        }
    }
}
