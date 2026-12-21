package com.kodex.app.data

import android.database.sqlite.SQLiteDatabase
import java.io.File

data class SQLExecutionResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val message: String,
    val isError: Boolean = false,
    val rowsAffected: Int = 0
)

class SQLiteService(private val databasesDir: File) {
    init {
        databasesDir.mkdirs()
    }

    fun listDatabases(): List<String> {
        return databasesDir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".sqlite") || it.name.endsWith(".db")) }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
    }

    fun ensureDb(name: String): File {
        val safe = name.trim().ifEmpty { "main.sqlite" }
        val fileName = if (safe.endsWith(".sqlite") || safe.endsWith(".db")) safe else "$safe.sqlite"
        val f = File(databasesDir, fileName)
        if (!f.exists()) {
            SQLiteDatabase.openOrCreateDatabase(f, null).close()
        }
        return f
    }

    fun listTables(dbFile: File): List<String> {
        val db = open(dbFile) ?: return emptyList()
        return try {
            val out = mutableListOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null
            ).use { c ->
                while (c.moveToNext()) out.add(c.getString(0))
            }
            out
        } finally {
            db.close()
        }
    }

    fun listColumns(dbFile: File, table: String): List<String> {
        val db = open(dbFile) ?: return emptyList()
        return try {
            val out = mutableListOf<String>()
            db.rawQuery("PRAGMA table_info(${quoteIdent(table)})", null).use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) out.add(c.getString(nameIdx))
            }
            out
        } finally {
            db.close()
        }
    }

    fun execute(dbFile: File, sql: String): List<SQLExecutionResult> {
        val db = open(dbFile) ?: return listOf(
            SQLExecutionResult(emptyList(), emptyList(), "Could not open database", isError = true)
        )
        val results = mutableListOf<SQLExecutionResult>()
        try {
            val statements = splitStatements(sql)
            for (stmt in statements) {
                val trimmed = stmt.trim()
                if (trimmed.isEmpty()) continue
                results.add(runOne(db, trimmed))
            }
            if (results.isEmpty()) {
                results.add(SQLExecutionResult(emptyList(), emptyList(), "No statements to run"))
            }
        } catch (e: Exception) {
            results.add(SQLExecutionResult(emptyList(), emptyList(), e.message ?: "SQL error", isError = true))
        } finally {
            db.close()
        }
        return results
    }

    private fun runOne(db: SQLiteDatabase, sql: String): SQLExecutionResult {
        val upper = sql.trimStart().take(12).uppercase()
        return try {
            if (upper.startsWith("SELECT") || upper.startsWith("PRAGMA") || upper.startsWith("WITH") ||
                upper.startsWith("EXPLAIN")
            ) {
                db.rawQuery(sql, null).use { c ->
                    val cols = (0 until c.columnCount).map { c.getColumnName(it) }
                    val rows = mutableListOf<List<String>>()
                    var n = 0
                    while (c.moveToNext() && n < 500) {
                        rows.add((0 until c.columnCount).map { i ->
                            if (c.isNull(i)) "NULL" else c.getString(i) ?: ""
                        })
                        n++
                    }
                    SQLExecutionResult(cols, rows, "${rows.size} row(s)")
                }
            } else {
                db.execSQL(sql)
                SQLExecutionResult(emptyList(), emptyList(), "OK", rowsAffected = 0)
            }
        } catch (e: Exception) {
            SQLExecutionResult(emptyList(), emptyList(), e.message ?: "Error", isError = true)
        }
    }

    private fun open(dbFile: File): SQLiteDatabase? {
        return try {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun quoteIdent(name: String): String =
        "\"" + name.replace("\"", "\"\"") + "\""

    private fun splitStatements(sql: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < sql.length) {
            val ch = sql[i]
            when {
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    sb.append(ch)
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    sb.append(ch)
                }
                ch == ';' && !inSingle && !inDouble -> {
                    out.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        if (sb.isNotBlank()) out.add(sb.toString())
        return out
    }
}
