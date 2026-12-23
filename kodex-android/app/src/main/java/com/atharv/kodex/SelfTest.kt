package com.atharv.kodex

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * Runs real programs through the same engines as the Run button and records pass/fail. Triggered by the
 * intent extra `kodex_selftest` (used by CI on an Android emulator). Report: files/selftest.json.
 * Nothing here fakes output: each test compiles/runs source code and checks what it actually printed.
 */
object SelfTest {
    class Case(
        val name: String, val file: String, val source: String,
        val extraFiles: Map<String, String> = emptyMap(), val stdin: List<String> = emptyList(),
        val mustContain: List<String> = emptyList(), val mustNotContain: List<String> = emptyList(),
        val expectExit: Int? = 0, val stopAfterMs: Long? = null, val stopMarker: String = "$ Run",
    )

    suspend fun runAll(context: Context, execution: ExecutionService, sql: SqlShell) {
        delay(2000)                                   // let the UI come up first
        val started = System.currentTimeMillis()
        val console = ConsoleModel("")
        val root = File(context.cacheDir, "selftest-${System.nanoTime()}").also { it.mkdirs() }
        val results = JSONArray()
        for (case in cases()) {
            progress(context, "RUN ${case.name}")
            val began = System.currentTimeMillis()
            val outcome = runCase(case, execution, console, root)
            results.put(JSONObject().put("name", case.name).put("passed", outcome.first).put("detail", outcome.second)
                .put("seconds", (System.currentTimeMillis() - began) / 1000.0))
            progress(context, (if (outcome.first) "PASS " else "FAIL ") + case.name)
        }
        progress(context, "RUN sql-shell")
        val sqlBegan = System.currentTimeMillis()
        val sqlOutcome = runSqlShell(sql, root)
        results.put(JSONObject().put("name", "sql-shell").put("passed", sqlOutcome.first).put("detail", sqlOutcome.second)
            .put("seconds", (System.currentTimeMillis() - sqlBegan) / 1000.0))

        var failed = 0
        for (i in 0 until results.length()) if (!results.getJSONObject(i).getBoolean("passed")) failed++
        val report = JSONObject()
            .put("finished", true).put("passed", results.length() - failed).put("failed", failed)
            .put("seconds", (System.currentTimeMillis() - started) / 1000.0)
            .put("device", Build.MODEL).put("systemVersion", Build.VERSION.RELEASE).put("abi", Build.SUPPORTED_ABIS.joinToString())
            .put("pythonVersion", PythonRuntime.versionString).put("toolchainBundled", Kodex.toolchain.isBundled)
            .put("results", results)
        File(context.filesDir, "selftest.json").writeText(report.toString(2))
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun launchMain(block: suspend CoroutineScope.() -> Unit): Job = CoroutineScope(Dispatchers.Main).launch(block = block)

    private fun progress(context: Context, line: String) {
        File(context.filesDir, "selftest-progress.txt").appendText(line + "\n")
    }

    private suspend fun runCase(case: Case, execution: ExecutionService, console: ConsoleModel, root: File): Pair<Boolean, String> {
        val project = File(root, case.name).also { it.mkdirs() }
        val all = case.extraFiles + (case.file to case.source)
        for ((path, text) in all) File(project, path).also { it.parentFile?.mkdirs() }.writeText(text)
        console.takeCapture()
        val file = File(project, case.file)

        val stopJob = case.stopAfterMs?.let { delayMs ->
            launchMain {
                var waited = 0
                while (!console.captureSnapshot().contains(case.stopMarker) && waited < 200_000) { delay(200); waited += 200 }
                delay(delayMs)
                execution.stop()
            }
        }
        val watchdog = launchMain { delay(240_000); execution.stop() }
        val code = execution.execute(file, project, console, case.stdin)
        watchdog.cancel()
        stopJob?.cancel()
        val output = console.takeCapture()

        val problems = mutableListOf<String>()
        if (case.expectExit != null && case.expectExit != code) problems += "exit code $code, expected ${case.expectExit}"
        case.mustContain.filter { !output.contains(it) }.forEach { problems += "missing \u00ab$it\u00bb" }
        case.mustNotContain.filter { output.contains(it) }.forEach { problems += "unexpected \u00ab$it\u00bb" }
        return if (problems.isEmpty()) true to "ok" else false to (problems.joinToString("; ") + "\n--- output ---\n" + output.takeLast(1500))
    }

    private suspend fun <T> await(block: ((T) -> Unit) -> Unit): T = suspendCancellableCoroutine { cont -> block { cont.resume(it) } }

    private suspend fun runSqlShell(sql: SqlShell, root: File): Pair<Boolean, String> {
        val project = File(root, "sql-shell").also { it.mkdirs() }
        val console = ConsoleModel("")
        val script = """-- comment line
CREATE TABLE people (id INTEGER PRIMARY KEY, name TEXT NOT NULL, age INTEGER);
INSERT INTO people (name, age) VALUES ('Ada', 36), ('Linus', 54);
SELECT * FROM people
  WHERE age > 40;
SHOW TABLES;
DESCRIBE people;
SELECT * FROM missing_table;
SELECT 'must not run' AS skipped;"""
        await<Unit> { resume -> sql.start(project, console, script, "demo.sql") { resume(Unit) } }
        for (line in listOf("BEGIN;", "UPDATE people SET age = age + 1;", "ROLLBACK;", "SELECT age FROM people WHERE name = 'Ada';", "exit")) {
            await<Unit> { resume -> sql.submit(line) { resume(Unit) } }
        }
        await<Unit> { resume -> sql.end { resume(Unit) } }
        val output = console.takeCapture()
        val required = listOf("sql> CREATE TABLE", "Query OK, 0 rows affected", "Query OK, 2 rows affected", "   -> ", "WHERE age > 40;",
            "| Linus |", "1 row in set", "Tables_in_project", "| people", "Field", "PRI", "ERROR 1 (HY000)", "no such table",
            "Script stopped at the first error", "36 |", "Bye")
        val problems = required.filter { !output.contains(it) }.map { "missing \u00ab$it\u00bb" }.toMutableList()
        if (output.contains("| must not run")) problems += "statement after the error was executed"
        return if (problems.isEmpty()) true to "ok" else false to (problems.joinToString("; ") + "\n--- output ---\n" + output.takeLast(2500))
    }

    // ------------------------------------------------------------------------------------ test programs
    private fun cases(): List<Case> = buildList {
        // ---------------- Python ----------------
        add(Case("py-hello", "main.py", "print('hello from python', 1 + 2)\n", mustContain = listOf("hello from python 3")))
        add(Case("py-input", "main.py", "name = input('Name? ')\nprint('Hi,', name)\nn = int(input())\nprint(n * 2)\n",
            stdin = listOf("Ada", "21"), mustContain = listOf("Name? ", "Hi, Ada", "42")))
        add(Case("py-stdlib", "main.py",
            "import json, math, re, datetime, collections, itertools, random, decimal, fractions, hashlib, sqlite3, statistics, csv, zipfile, base64, uuid, pathlib, dataclasses, enum, heapq, bisect, textwrap\n" +
                "db = sqlite3.connect(':memory:'); db.execute('create table t(x)'); db.execute('insert into t values (41)')\n" +
                "print('sqlite', db.execute('select x+1 from t').fetchone()[0])\nprint('sha', hashlib.sha256(b'abc').hexdigest()[:8])\nprint('stdlib-ok')\n",
            mustContain = listOf("sqlite 42", "sha ba7816bf", "stdlib-ok")))
        add(Case("py-syntax-error", "main.py", "print('x'\n", mustContain = listOf("SyntaxError"), expectExit = 1))
        add(Case("py-runtime-error", "main.py", "def f():\n    return 1 / 0\nf()\n",
            mustContain = listOf("Traceback", "ZeroDivisionError"), mustNotContain = listOf("atharv_runner"), expectExit = 1))
        add(Case("py-exit-code", "main.py", "import sys\nsys.exit(3)\n", expectExit = 3))
        add(Case("py-file-io", "main.py", "open('note.txt', 'w').write('persisted')\nprint(open('note.txt').read())\n", mustContain = listOf("persisted")))
        add(Case("py-stop", "main.py", "while True:\n    pass\n", mustContain = listOf("KeyboardInterrupt"), expectExit = 130, stopAfterMs = 1500))

        // ---------------- C ----------------
        add(Case("c-hello", "main.c", "#include <stdio.h>\nint main(void){ printf(\"hello from c %d\\n\", 6*7); return 0; }\n", mustContain = listOf("hello from c 42")))
        add(Case("c-stdin", "main.c",
            "#include <stdio.h>\nint main(void){ int a,b; printf(\"Enter two numbers: \"); if (scanf(\"%d %d\",&a,&b)!=2) return 2; printf(\"sum=%d\\n\",a+b); return 0; }\n",
            stdin = listOf("20 22"), mustContain = listOf("Enter two numbers: ", "sum=42")))
        add(Case("c-stdlib-math", "main.c",
            "#include <stdio.h>\n#include <stdlib.h>\n#include <string.h>\n#include <math.h>\n#include <time.h>\n" +
                "static int cmp(const void*a,const void*b){return *(const int*)a-*(const int*)b;}\n" +
                "int main(void){ int v[]={5,3,9,1}; qsort(v,4,sizeof(int),cmp); char*s=malloc(16); strcpy(s,\"abc\"); strcat(s,\"def\");\n" +
                "printf(\"%d %d %s %.3f %.1f %d\\n\",v[0],v[3],s,sqrt(2.0),pow(2,10),(int)(time(NULL)>0)); free(s); return 0; }\n",
            mustContain = listOf("1 9 abcdef 1.414 1024.0 1")))
        add(Case("c-exit-code", "main.c", "int main(void){ return 7; }\n", expectExit = 7))
        add(Case("c-compile-error", "main.c", "#include <stdio.h>\nint main(void){ printf(\"x\\n\") return 0; }\n",
            mustContain = listOf("error:", "Compilation failed"), expectExit = 1))
        add(Case("c-trap", "main.c", "#include <stdlib.h>\nint main(void){ abort(); }\n", expectExit = 134))
        add(Case("c-file-io", "main.c",
            "#include <stdio.h>\nint main(void){ FILE*f=fopen(\"out.txt\",\"w\"); if(!f){puts(\"open failed\");return 1;} fputs(\"data\",f); fclose(f);\n" +
                "f=fopen(\"out.txt\",\"r\"); char b[16]={0}; fgets(b,16,f); fclose(f); printf(\"read:%s\\n\",b); return 0; }\n",
            mustContain = listOf("read:data")))
        add(Case("c-multifile", "main.c", "#include <stdio.h>\n#include \"util.h\"\nint main(void){ printf(\"twice=%d\\n\", twice(21)); return 0; }\n",
            extraFiles = mapOf("util.h" to "int twice(int x);\n", "util.c" to "#include \"util.h\"\nint twice(int x){ return x*2; }\n"),
            mustContain = listOf("twice=42")))
        add(Case("c-stop", "main.c", "int main(void){ volatile unsigned long i=0; for(;;) i++; }\n", expectExit = 130, stopAfterMs = 1500, stopMarker = "Running\u2026"))

        // ---------------- C++ ----------------
        add(Case("cpp-hello", "main.cpp", "#include <iostream>\nint main(){ std::cout << \"hello from c++ \" << 6*7 << std::endl; }\n", mustContain = listOf("hello from c++ 42")))
        add(Case("cpp-stl", "main.cpp",
            "#include <algorithm>\n#include <iostream>\n#include <map>\n#include <memory>\n#include <string>\n#include <vector>\n" +
                "template <typename T> T twice(T v){ return v + v; }\n" +
                "struct Shape { virtual ~Shape()=default; virtual int sides() const=0; };\nstruct Tri : Shape { int sides() const override { return 3; } };\n" +
                "int main(){ std::vector<int> v{5,2,8,1}; std::sort(v.begin(), v.end()); std::map<std::string,int> m{{\"a\",1},{\"b\",2}};\n" +
                "auto p = std::make_unique<Tri>(); std::string s = \"abc\"; auto f=[](int x){return x*x;};\n" +
                "std::cout << v.front() << v.back() << ' ' << m[\"b\"] << ' ' << twice(21) << ' ' << p->sides() << ' ' << s.size() << ' ' << f(7) << std::endl; }\n",
            mustContain = listOf("18 2 42 3 3 49")))
        add(Case("cpp-cin", "main.cpp",
            "#include <iostream>\n#include <string>\nint main(){ int a; std::string name; std::cout << \"Age? \"; std::cin >> a; std::cin >> name; std::cout << name << \" is \" << a << std::endl; }\n",
            stdin = listOf("30 Ada"), mustContain = listOf("Age? ", "Ada is 30")))
        add(Case("cpp-compile-error", "main.cpp", "#include <iostream>\nint main(){ std::cout << undefined_name; }\n",
            mustContain = listOf("error:", "Compilation failed"), expectExit = 1))
        add(Case("cpp-exit-code", "main.cpp", "#include <cstdlib>\nint main(){ std::exit(9); }\n", expectExit = 9))
    }
}
