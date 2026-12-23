package com.atharv.kodex

/** JNI entry points (kodex_jni.c) around the WAMR interpreter shared with the iOS app. */
object NativeWasm {
    const val OK = 0
    const val TRAP = 1
    const val STOPPED = 2
    const val LOAD_ERROR = 3

    init {
        System.loadLibrary("kodex_native")
    }

    @JvmStatic
    external fun nativeRun(
        wasm: ByteArray, hostDir: String, stdinFd: Int, stdoutFd: Int, stderrFd: Int, stackBytes: Int,
        errorOut: Array<String?>, exitOut: IntArray,
    ): Int

    @JvmStatic
    external fun nativeStop()
}
