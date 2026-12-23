package com.atharv.kodex

import android.app.Application

/** Process-wide singletons (the Activity is not recreated on rotation: see configChanges in the manifest). */
object Kodex {
    lateinit var store: ProjectStore
    lateinit var console: ConsoleModel
    lateinit var toolchain: ClangToolchain
    lateinit var execution: ExecutionService
    lateinit var sql: SqlShell
    private var initialized = false

    fun init(app: Application) {
        if (initialized) return
        initialized = true
        store = ProjectStore(app)
        console = ConsoleModel()
        toolchain = ClangToolchain(app)
        execution = ExecutionService(app, toolchain)
        sql = SqlShell(app)
    }
}

class KodexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Kodex.init(this)
    }
}
