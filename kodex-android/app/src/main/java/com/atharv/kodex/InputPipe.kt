package com.atharv.kodex

import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * A pipe that carries console input to a running program (Python or WebAssembly).
 * Writes go through a private single thread so a full pipe can never block the UI.
 */
class InputPipe {
    private val pipe = ParcelFileDescriptor.createPipe()   // [0] = read end, [1] = write end
    private val writer = FileOutputStream(pipe[1].fileDescriptor)
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "Kodex-stdin") }
    private var writeClosed = false

    /** Read end, as a stream (Python) and as a raw descriptor (WebAssembly runner). */
    val stream = FileInputStream(pipe[0].fileDescriptor)
    val readFd: Int get() = pipe[0].fd

    fun send(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        executor.execute {
            if (writeClosed) return@execute
            try {
                writer.write(bytes)
                writer.flush()
            } catch (_: Exception) {
                // the program already exited: ignore
            }
        }
    }

    /** Signals end-of-file to the program (like Ctrl-D). */
    fun closeInput() {
        executor.execute {
            if (!writeClosed) {
                writeClosed = true
                try { pipe[1].close() } catch (_: Exception) {}
            }
        }
    }

    /** Releases both ends. Call after the program has finished. */
    fun closeAll() {
        executor.execute {
            if (!writeClosed) {
                writeClosed = true
                try { pipe[1].close() } catch (_: Exception) {}
            }
            try { pipe[0].close() } catch (_: Exception) {}
        }
        executor.shutdown()
    }
}
