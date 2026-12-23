package com.atharv.kodex

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** Runs a compiled WASI program with WAMR (interpreter) and streams its output to the console. */
class WasmProgramRunner {
    /** Returns the exit code (130 stopped, 134 trap, -1 could not start). */
    suspend fun run(wasm: ByteArray, projectDir: File, console: ConsoleModel, input: InputPipe): Int {
        val out = ParcelFileDescriptor.createPipe()
        val err = ParcelFileDescriptor.createPipe()
        val result = CompletableDeferred<Int>()

        val readers = listOf(out[0] to ConsoleKind.OUTPUT, err[0] to ConsoleKind.ERROR).map { (pfd, kind) ->
            Thread({ drain(pfd, console, kind) }, "Kodex-wasm-output").also { it.start() }
        }

        Thread(null, {
            val errorOut = arrayOfNulls<String>(1)
            val exitOut = intArrayOf(-1)
            val status = NativeWasm.nativeRun(wasm, projectDir.absolutePath, input.readFd, out[1].fd, err[1].fd,
                2 * 1024 * 1024, errorOut, exitOut)
            try { out[1].close() } catch (_: IOException) {}
            try { err[1].close() } catch (_: IOException) {}
            readers.forEach { it.join() }       // all program output is delivered before we report
            val message = errorOut[0].orEmpty()
            var code = exitOut[0]
            when (status) {
                NativeWasm.OK -> Unit
                NativeWasm.TRAP -> { console.append("\n$message\n", ConsoleKind.ERROR); code = 134 }
                NativeWasm.STOPPED -> { console.append("\n[Program stopped]\n", ConsoleKind.SYSTEM); code = 130 }
                else -> { console.append("\n$message\n", ConsoleKind.ERROR); code = -1 }
            }
            result.complete(code)
        }, "Kodex-wasm-runner", 16L * 1024 * 1024).start()

        return result.await()
    }

    fun stop(input: InputPipe?) {
        NativeWasm.nativeStop()
        input?.closeInput()      // unblocks a program that is waiting for stdin
    }

    private fun drain(pfd: ParcelFileDescriptor, console: ConsoleModel, kind: ConsoleKind) {
        val decoder = Utf8StreamDecoder()
        val buffer = ByteArray(65536)
        try {
            FileInputStream(pfd.fileDescriptor).use { stream ->
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (n > 0) console.append(decoder.decode(buffer, n), kind)
                }
            }
        } catch (_: IOException) {
        } finally {
            console.append(decoder.flush(), kind)
            try { pfd.close() } catch (_: IOException) {}
        }
    }
}
