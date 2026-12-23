package com.atharv.kodex

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.atharv.kodex.ui.ActivityActions
import com.atharv.kodex.ui.KodexTheme
import com.atharv.kodex.ui.MainScreen
import com.atharv.kodex.ui.UiBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var exportSource: File? = null

    private val importFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        for (uri in uris) Kodex.store.importFrom(uri, displayName(uri))
    }

    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val source = exportSource
        if (uri != null && source != null) Kodex.store.exportTo(source, uri)
        exportSource = null
    }

    private val importWheels = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        CoroutineScope(Dispatchers.Main).launch {
            for (uri in uris) {
                val temp = File(cacheDir, "import-${System.nanoTime()}-${displayName(uri)}")
                try {
                    contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    UiBus.packageMessage = PythonRuntime.installWheel(applicationContext, temp).second
                } catch (e: Exception) {
                    UiBus.packageMessage = "Could not read ${displayName(uri)}: ${e.message}"
                } finally {
                    temp.delete()
                }
            }
            UiBus.packagesVersion += 1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = ActivityActions(
            importFiles = { importFiles.launch(arrayOf("*/*")) },
            exportFile = { file ->
                exportSource = file
                exportFile.launch(file.name)
            },
            importWheels = { importWheels.launch(arrayOf("*/*")) },
        )
        setContent {
            KodexTheme { MainScreen(actions) }
        }
        if (intent.getBooleanExtra("kodex_selftest", false)) {
            CoroutineScope(Dispatchers.Main).launch { SelfTest.runAll(applicationContext, Kodex.execution, Kodex.sql) }
        }
    }

    override fun onStop() {
        super.onStop()
        Kodex.store.flushAllPendingSaves()     // debounced edits must not be lost when the app is backgrounded
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.let { return it }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }
}
