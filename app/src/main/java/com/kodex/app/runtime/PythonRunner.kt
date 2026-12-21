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
 * Runs Python with Chaquopy (embedded CPython).
 * Captures stdout/stderr into the terminal.
 */
class PythonRunner {
    private val stopFlag = AtomicBoolean(false)

    @Volatile
    var isRunning: Boolean = false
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
                if (!Python.isStarted()) {
                    console.append("Python runtime is not started.\n", TerminalKind.ERROR)
                    return@withContext
                }
                val py = Python.getInstance()
                val sys = py.getModule("sys")
                val io = py.getModule("io")
                val os = py.getModule("os")
                val builtins = py.getModule("builtins")

                os.callAttr("chdir", workDir.absolutePath)
                val path = sys.get("path")
                path?.callAttr("insert", 0, workDir.absolutePath)

                val stdout = io.callAttr("StringIO")
                val stderr = io.callAttr("StringIO")
                sys["stdout"] = stdout
                sys["stderr"] = stderr

                console.append("\$ python\n", TerminalKind.PROMPT)

                // Feed any pre-queued lines as a simple stdin substitute via a list
                val fed = ArrayList<String>()
                while (true) {
                    val line = inputQueue.poll() ?: break
                    if (line == "\u0000") break
                    fed.add(line)
                }
                val joined = fed.joinToString("\n")

                val wrapper = """
import sys
_code = r'''${source.replace("'''", "\\'\\'\\'")}'''
_stdin_data = r'''${joined.replace("'''", "\\'\\'\\'")}'''
class _In:
    def __init__(self, data):
        self._lines = data.splitlines(True)
        self._i = 0
    def readline(self, size=-1):
        if self._i >= len(self._lines):
            return ''
        line = self._lines[self._i]
        self._i += 1
        return line
    def read(self, size=-1):
        return ''.join(self._lines[self._i:])
sys.stdin = _In(_stdin_data)
def input(prompt=''):
    if prompt:
        sys.stdout.write(str(prompt))
        sys.stdout.flush()
    line = sys.stdin.readline()
    if line == '':
        raise EOFError
    if line.endswith('\n'):
        line = line[:-1]
    return line
__builtins__['input'] = input
exec(compile(_code, '<kodex>', 'exec'), {})
"""
                try {
                    builtins.callAttr("exec", wrapper)
                    val out = stdout.callAttr("getvalue").toString()
                    val err = stderr.callAttr("getvalue").toString()
                    if (out.isNotEmpty()) console.append(out, TerminalKind.PYTHON)
                    if (err.isNotEmpty()) console.append(err, TerminalKind.ERROR)
                    if (stopFlag.get()) {
                        console.append("\n[Stopped]\n", TerminalKind.WARNING)
                    } else {
                        console.append("\n[Process finished]\n", TerminalKind.SUCCESS)
                    }
                } catch (e: Exception) {
                    val out = try {
                        stdout.callAttr("getvalue").toString()
                    } catch (_: Exception) {
                        ""
                    }
                    val err = try {
                        stderr.callAttr("getvalue").toString()
                    } catch (_: Exception) {
                        ""
                    }
                    if (out.isNotEmpty()) console.append(out, TerminalKind.PYTHON)
                    if (err.isNotEmpty()) console.append(err, TerminalKind.ERROR)
                    val msg = e.message ?: e.toString()
                    if (msg.contains("EOFError")) {
                        console.append("\n[EOF]\n", TerminalKind.SYSTEM)
                    } else {
                        console.append("Error: $msg\n", TerminalKind.ERROR)
                    }
                }
            } catch (e: Exception) {
                console.append("Python failed: ${e.message}\n", TerminalKind.ERROR)
            } finally {
                isRunning = false
            }
        }
    }
}
