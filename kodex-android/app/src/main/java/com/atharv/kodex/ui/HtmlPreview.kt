package com.atharv.kodex.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewAssetLoader
import java.io.File

/** Live preview of the project's HTML. Files are served from the project folder (relative CSS/JS/images work). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPreview(projectDir: File, startFile: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val loader = remember(projectDir) {
        WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/project/", WebViewAssetLoader.InternalStoragePathHandler(context, projectDir))
            .build()
    }
    Column(modifier.background(KodexColors.background)) {
        Row(Modifier.fillMaxWidth().background(KodexColors.panel).padding(horizontal = 12.dp)) {
            Text("PREVIEW \u2022 $startFile", color = KodexColors.muted, modifier = Modifier.padding(top = 12.dp).weight(1f))
            TextButton(onClick = { reload += 1 }) { Text("Reload") }
            TextButton(onClick = onClose) { Text("Close") }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                            loader.shouldInterceptRequest(request.url)
                    }
                }
            },
            update = { view -> view.loadUrl("https://appassets.androidplatform.net/project/$startFile?r=$reload") },
        )
    }
}
