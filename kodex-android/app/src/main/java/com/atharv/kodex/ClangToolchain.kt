package com.atharv.kodex

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class NativeLanguage(
    val label: String, val driver: String, val standardFlag: String,
    val sourceExtensions: Set<String>, val runtimeShimName: String,
) {
    C("C", "clang", "-std=gnu17", setOf("c"), "__atharv_rt.c"),
    CPP("C++", "clang++", "-std=gnu++20", setOf("cc", "cpp", "cxx"), "__atharv_rt.cpp"),
}

class CompileRequest(
    val language: NativeLanguage,
    /** Relative path (inside the virtual work directory) -> file contents. */
    val files: Map<String, String>,
    /** Translation units to compile and link. */
    val sources: List<String>,
    val optimization: String,
)

class CompileResult(val ok: Boolean, val diagnostics: String, val wasm: ByteArray?)

/** Serves the APK's assets/toolchain folder with correct MIME types (notably application/wasm). */
class ToolchainPathHandler(private val context: Context) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        if (path.contains("..")) return null
        return try {
            val stream = context.assets.open("toolchain/$path")
            WebResourceResponse(mimeType(path), null, 200, "OK", mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store"), stream)
        } catch (_: IOException) {
            null
        }
    }

    private fun mimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "js", "mjs" -> "text/javascript"
        "wasm" -> "application/wasm"
        "html", "htm" -> "text/html"
        "json" -> "application/json"
        "css" -> "text/css"
        "txt" -> "text/plain"
        else -> "application/octet-stream"
    }
}

/**
 * Offline Clang/LLD (WebAssembly, YoWASP) running in a hidden WebView. The WebView's renderer provides the JIT
 * for the compiler itself; compiled programs are run by WAMR (interpreter) afterwards.
 */
class ClangToolchain(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private var idleTeardown: Runnable? = null

    /** Optional progress lines from the toolchain host. */
    @Volatile var onLog: ((String) -> Unit)? = null

    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain("appassets.androidplatform.net")
        .addPathHandler("/toolchain/", ToolchainPathHandler(appContext))
        .build()

    val isBundled: Boolean
        get() = try {
            appContext.assets.open("toolchain/clang/gen/bundle.js").close(); true
        } catch (_: IOException) {
            false
        }

    inner class HostBridge {
        @JavascriptInterface
        fun onResult(id: String, json: String) {
            pending.remove(id)?.complete(json)
        }

        @JavascriptInterface
        fun log(line: String) {
            onLog?.invoke(line)
        }
    }

    suspend fun compile(request: CompileRequest): CompileResult {
        withContext(Dispatchers.Main) { idleTeardown?.let { main.removeCallbacks(it) } }
        try {
            val files = request.files.toMutableMap()
            files[request.language.runtimeShimName] = RUNTIME_SHIM

            // Same flags as the iOS app (verified there): explicit wasip1 target; YoWASP ships the
            // no-exceptions libc++, so C++ must be built with -fno-exceptions -fno-rtti and the C++ runtime libs last.
            val args = mutableListOf(request.language.driver, "--target=wasm32-wasip1", request.language.standardFlag,
                request.optimization, "-Iwork", "-o", "work/out.wasm")
            if (request.language == NativeLanguage.CPP) args += listOf("-fno-exceptions", "-fno-rtti")
            args += request.sources.map { "work/$it" }
            args += "work/" + request.language.runtimeShimName
            args += listOf("-Wl,-z,stack-size=8388608", "-Wl,--max-memory=536870912", "-Wl,--initial-memory=33554432")
            if (request.language == NativeLanguage.CPP) args += listOf("-lc++", "-lc++abi")

            val filesJson = JSONObject()
            for ((path, contents) in files) filesJson.put("work/$path", contents)
            val id = UUID.randomUUID().toString()
            val payload = JSONObject().put("id", id).put("args", JSONArray(args)).put("files", filesJson).put("output", "work/out.wasm")

            val view = ensureWebView()
            val deferred = CompletableDeferred<String>()
            pending[id] = deferred
            withContext(Dispatchers.Main) {
                view.evaluateJavascript("window.atharvCompileAsync(${JSONObject.quote(payload.toString())});", null)
            }
            val json = withTimeoutOrNull(300_000) { deferred.await() }
            if (json == null) {
                pending.remove(id)
                teardown()
                return CompileResult(false, "The C/C++ compiler timed out. Try a smaller program.", null)
            }
            val result = JSONObject(json)
            val diagnostics = result.optString("diagnostics", "")
            val wasmBase64 = result.optString("wasm", "")
            if (result.optBoolean("ok") && wasmBase64.isNotEmpty()) {
                return CompileResult(true, diagnostics, Base64.decode(wasmBase64, Base64.DEFAULT))
            }
            return CompileResult(false, diagnostics.ifEmpty { "Compilation failed." }, null)
        } catch (t: Throwable) {
            teardown()
            return CompileResult(false, "The C/C++ toolchain stopped unexpectedly (${t.message}). It may have run out of memory; try again.", null)
        } finally {
            withContext(Dispatchers.Main) { scheduleIdleTeardown() }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWebView(): WebView = withContext(Dispatchers.Main) {
        webView?.let { return@withContext it }
        val loaded = CompletableDeferred<Unit>()
        val view = WebView(appContext)
        view.settings.javaScriptEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.addJavascriptInterface(HostBridge(), "KodexHost")
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String) {
                loaded.complete(Unit)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                teardownNow()
                return true
            }
        }
        webView = view
        view.loadUrl("https://appassets.androidplatform.net/toolchain/host.html")
        loaded.await()
        view
    }

    suspend fun teardown() = withContext(Dispatchers.Main) { teardownNow() }

    private fun teardownNow() {
        idleTeardown?.let { main.removeCallbacks(it) }
        webView?.let {
            it.stopLoading()
            it.destroy()
        }
        webView = null
        val failure = """{"ok":false,"stage":"host","diagnostics":"The compiler process ended unexpectedly (out of memory?).","wasm":""}"""
        pending.values.forEach { it.complete(failure) }
        pending.clear()
    }

    /** Frees the compiler's memory (hundreds of MB) when it has been idle for a while. */
    private fun scheduleIdleTeardown() {
        idleTeardown?.let { main.removeCallbacks(it) }
        val work = Runnable { teardownNow() }
        idleTeardown = work
        main.postDelayed(work, 120_000)
    }

    companion object {
        /** Compiled into every program so prompts appear before blocking reads (stdout unbuffered). */
        const val RUNTIME_SHIM = """#include <stdio.h>
#ifdef __cplusplus
extern "C" {
#endif
__attribute__((constructor)) static void atharv_console_init(void) {
    setvbuf(stdout, NULL, _IONBF, 0);
}
#ifdef __cplusplus
}
#endif
"""
    }
}
