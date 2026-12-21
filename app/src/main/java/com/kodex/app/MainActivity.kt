package com.kodex.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.kodex.app.data.ConsoleModel
import com.kodex.app.data.ProjectStore
import com.kodex.app.data.SQLiteService
import com.kodex.app.data.TerminalKind
import com.kodex.app.runtime.PythonRunner
import com.kodex.app.ui.KodexAppRoot
import com.kodex.app.ui.theme.KodexTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = ProjectStore(applicationContext)
        val console = ConsoleModel()
        val python = PythonRunner()
        val sql = SQLiteService(File(filesDir, "databases"))

        console.append("Kodex 1.6 for Android\n", TerminalKind.SYSTEM)
        console.append("Python • SQL • HTML  (C/C++ not included in this build)\n", TerminalKind.SYSTEM)

        setContent {
            KodexTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    KodexAppRoot(
                        store = store,
                        console = console,
                        python = python,
                        sql = sql
                    )
                }
            }
        }
    }
}
