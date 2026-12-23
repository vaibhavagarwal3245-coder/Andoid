package com.atharv.kodex

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** Dispatches "Run": embedded CPython for .py, Clang -> WebAssembly -> WAMR for C/C++. */
class ExecutionService(private val context: Context, private val toolchain: ClangToolchain) {
    enum class Kind { PYTHON, C, CPP }

    var isRunning by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var input: InputPipe? = null
    private var activeConsole: ConsoleModel? = null
    private var activeKind: Kind? = null
    private var stopRequested = false
    private var wasmRunner: WasmProgramRunner? = null
    private var runId: UUID? = null

    fun kindFor(file: File): Kind? = when (file.extension.lowercase()) {
        "py" -> Kind.PYTHON
        "c" -> Kind.C
        "cc", "cpp", "cxx" -> Kind.CPP
        else -> null
    }

    fun isHeader(file: File) = file.extension.lowercase() in setOf("h", "hh", "hpp", "hxx")

    /** Fire-and-forget entry point used by the Run button. */
    fun run(file: File, projectDir: File, console: ConsoleModel) {
        scope.launch { execute(file, projectDir, console) }
    }

    fun sendInput(line: String) {
        val pipe = input ?: return
        if (!isRunning) return
        activeConsole?.append(line + "\n", ConsoleKind.INPUT)    // echo, like a terminal
        pipe.send(line + "\n")
    }

    fun sendEof() {
        if (!isRunning) return
        activeConsole?.append("^D\n", ConsoleKind.INPUT)
        input?.closeInput()
    }

    fun stop() {
        if (!isRunning) return
        stopRequested = true
        when (activeKind) {
            Kind.PYTHON -> {
                Thread { PythonRuntime.interrupt() }.start()   // may wait for the GIL: never on the UI thread
                input?.closeInput()
            }
            Kind.C, Kind.CPP -> {
                wasmRunner?.stop(input)
                input?.closeInput()
            }
            null -> Unit
        }
        val console = activeConsole
        val expected = runId
        scope.launch {
            delay(6000)
            if (isRunning && stopRequested && runId == expected) {
                console?.append("\n[Still stopping\u2026 the program is not responding to Stop. A tight loop inside a native library cannot be interrupted; restart the app if it never finishes.]\n", ConsoleKind.WARNING)
            }
        }
    }

    /** Runs [file] and returns its exit code (-1 when it could not be started). */
    suspend fun execute(file: File, projectDir: File, console: ConsoleModel, inputLines: List<String>? = null): Int {
        if (isRunning) {
            console.append("A program is already running. Press Stop first.\n", ConsoleKind.ERROR)
            return -1
        }
        if (isHeader(file)) {
            console.append("$ ${file.name}\n", ConsoleKind.SYSTEM)
            console.append("Header files cannot be run. Select a .c, .cpp or .py file.\n", ConsoleKind.ERROR)
            return -1
        }
        val kind = kindFor(file)
        if (kind == null) {
            console.append("RUN FAILED: no execution engine for .${file.extension} files.\n", ConsoleKind.ERROR)
            return -1
        }
        val pipe = InputPipe()
        val thisRun = UUID.randomUUID()
        runId = thisRun
        isRunning = true
        stopRequested = false
        input = pipe
        activeConsole = console
        activeKind = kind
        val started = System.nanoTime()
        console.append("$ Run ${file.name}\n", ConsoleKind.SYSTEM)
        console.requestInput()

        if (inputLines != null) {
            for (line in inputLines) pipe.send(line + "\n")
            pipe.closeInput()
        }

        val code = when (kind) {
            Kind.PYTHON -> PythonRuntime.run(context, file, projectDir, console, pipe)
            Kind.C -> runNative(NativeLanguage.C, file, projectDir, console, pipe, thisRun)
            Kind.CPP -> runNative(NativeLanguage.CPP, file, projectDir, console, pipe, thisRun)
        }

        pipe.closeAll()
        input = null
        wasmRunner = null
        activeKind = null
        activeConsole = null
        isRunning = false
        val elapsed = "%.2f".format((System.nanoTime() - started) / 1e9)
        console.append("\n[Process finished with exit code $code \u2022 ${elapsed}s]\n", if (code == 0) ConsoleKind.SYSTEM else ConsoleKind.ERROR)
        return code
    }

    private suspend fun runNative(language: NativeLanguage, file: File, projectDir: File, console: ConsoleModel,
                                  pipe: InputPipe, expectedId: UUID): Int {
        if (!toolchain.isBundled) {
            console.append("RUN FAILED: the C/C++ compiler toolchain is not bundled in this build.\n", ConsoleKind.ERROR)
            return 127
        }
        val gathered = gatherSources(projectDir, file, language)
        gathered.problem?.let {
            console.append("RUN FAILED: $it\n", ConsoleKind.ERROR)
            return -1
        }
        val optimization = Settings.optimization(context)
        console.append("Compiling ${gathered.sources.joinToString(", ")} as ${language.label} (offline Clang)\u2026\n", ConsoleKind.COMPILER)
        val result = toolchain.compile(CompileRequest(language, gathered.files, gathered.sources, optimization))
        if (stopRequested && runId == expectedId) {
            console.append("[Cancelled]\n", ConsoleKind.SYSTEM)
            return 130
        }
        val cleaned = result.diagnostics.replace("work/", "")
        val wasm = result.wasm
        if (!result.ok || wasm == null) {
            appendDiagnostics(cleaned, console)
            console.append("Compilation failed.\n", ConsoleKind.ERROR)
            return 1
        }
        appendDiagnostics(cleaned, console)
        console.append("Running\u2026\n", ConsoleKind.SYSTEM)
        // Native programs read stdin inside the interpreter, which we cannot observe: while the program is
        // quiet, keep asking the UI to focus the input field.
        val watcher: Job = scope.launch {
            while (isActive) {
                delay(500)
                if (!isRunning || runId != expectedId) break
                if (console.secondsSinceActivity > 0.5) console.requestInput()
            }
        }
        val runner = WasmProgramRunner()
        wasmRunner = runner
        try {
            return runner.run(wasm, projectDir, console, pipe)
        } finally {
            watcher.cancel()
        }
    }

    // ----------------------------------------------------------------------------------------------

    /** Compiler output with per-line colors: errors red, warnings amber, notes and the rest blue. */
    fun appendDiagnostics(text: String, console: ConsoleModel) {
        val body = text.removeSuffix("\n")
        if (body.isBlank()) return
        var kind = ConsoleKind.COMPILER
        for (line in body.split("\n")) {
            if (line.contains("error:")) kind = ConsoleKind.ERROR
            else if (line.contains("warning:")) kind = ConsoleKind.WARNING
            else if (line.contains("note:")) kind = ConsoleKind.COMPILER
            console.append(line + "\n", kind)
        }
    }

    class Gathered(val files: Map<String, String>, val sources: List<String>, val problem: String?)

    /**
     * The selected file is the entry point. Other sources of the same language in the same folder that do not
     * define main() are compiled and linked too; every header in the project is available.
     */
    fun gatherSources(projectDir: File, selected: File, language: NativeLanguage): Gathered {
        val textExtensions = setOf("c", "cc", "cpp", "cxx", "h", "hh", "hpp", "hxx", "inc", "inl", "tpp", "ipp")
        val root = projectDir.canonicalFile
        val files = LinkedHashMap<String, String>()
        var total = 0L
        root.walkTopDown().filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in textExtensions }.forEach { f ->
            if (f.length() > 2_000_000 || total + f.length() > 16_000_000) return@forEach
            val text = try { f.readText() } catch (_: Exception) { return@forEach }
            files[f.relativeTo(root).path.replace(File.separatorChar, '/')] = text
            total += f.length()
        }
        val selectedCanonical = selected.canonicalFile
        if (!selectedCanonical.path.startsWith(root.path + File.separator)) {
            return Gathered(emptyMap(), emptyList(), "the file is outside the project folder.")
        }
        val selectedRelative = selectedCanonical.relativeTo(root).path.replace(File.separatorChar, '/')
        if (!files.containsKey(selectedRelative)) {
            files[selectedRelative] = try { selected.readText() } catch (_: Exception) {
                return Gathered(emptyMap(), emptyList(), "could not read ${selected.name} as text.")
            }
        }
        val sources = mutableListOf(selectedRelative)
        val directory = selectedRelative.substringBeforeLast('/', "")
        val mainPattern = Regex("\\bmain\\s*\\(")
        for ((path, text) in files.toSortedMap()) {
            if (path == selectedRelative) continue
            if (path.substringAfterLast('.', "").lowercase() !in language.sourceExtensions) continue
            if (path.substringBeforeLast('/', "") != directory) continue
            if (mainPattern.containsMatchIn(text)) continue
            sources += path
        }
        return Gathered(files, sources, null)
    }
}
