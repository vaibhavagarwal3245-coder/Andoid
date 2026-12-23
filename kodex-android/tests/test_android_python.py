"""Linux tests for the Android Python layer: kodex_android + atharv_runner + kodex_sql.
A fake Kotlin bridge (write/read/writeKind) stands in for the Chaquopy-passed ConsoleBridge."""
import json
import os
import queue
import sys
import tempfile
import textwrap
import threading
import unittest
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "app", "src", "main", "python"))

import kodex_android  # noqa: E402
import kodex_sql  # noqa: E402


class FakeBridge:
    """Mimics ConsoleBridge: write(stream,text), read(n) blocking, writeKind(kind,text)."""

    def __init__(self, stdin_lines=(), keep_open=False):
        self.out, self.err, self.kinds = [], [], []
        self._q = queue.Queue()
        for line in stdin_lines:
            self._q.put(line)
        if not keep_open:
            self._q.put(None)

    def write(self, stream, text):
        (self.err if stream == 2 else self.out).append(text)

    def writeKind(self, kind, text):
        self.kinds.append((kind, text))

    def read(self, count):
        item = self._q.get()
        return "" if item is None else item

    def close_input(self):
        self._q.put(None)


class Runner(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        kodex_android.configure(os.path.join(self.dir, "site"))

    def run_script(self, source, stdin=(), keep_open=False, interrupt_after=None):
        path = os.path.join(self.dir, "main.py")
        with open(path, "w") as f:
            f.write(textwrap.dedent(source))
        bridge = FakeBridge(stdin, keep_open)
        kodex_android.set_bridge(bridge)
        result = {}
        thread = threading.Thread(target=lambda: result.update(code=kodex_android.run(path, self.dir)))
        thread.start()
        if interrupt_after:
            thread.join(interrupt_after)
            self.assertTrue(kodex_android.interrupt())
            bridge.close_input()
        thread.join(20)
        self.assertFalse(thread.is_alive(), "script did not finish")
        return result["code"], "".join(bridge.out), "".join(bridge.err)

    def test_stdout_stderr_split_and_exit_code(self):
        code, out, err = self.run_script("import sys\nprint('a')\nprint('b', file=sys.stderr)\nsys.exit(3)\n")
        self.assertEqual((code, out, err), (3, "a\n", "b\n"))

    def test_input_prompt_and_multiple_inputs(self):
        code, out, _ = self.run_script("n=input('Name? ')\nprint('Hi,', n)\nprint(int(input())*2)\n", stdin=["Ada\n", "21\n"])
        self.assertEqual(code, 0)
        self.assertIn("Name? Hi, Ada", out)
        self.assertIn("42", out)

    def test_eof_raises_eoferror(self):
        code, _, err = self.run_script("input()\n")
        self.assertEqual(code, 1)
        self.assertIn("EOFError", err)

    def test_traceback_and_syntax_error(self):
        _, _, err = self.run_script("def f():\n    return 1/0\nf()\n")
        self.assertIn("ZeroDivisionError", err)
        self.assertNotIn("atharv_runner", err)
        code, _, err = self.run_script("print('x'\n")
        self.assertEqual(code, 1)
        self.assertIn("SyntaxError", err)

    def test_stdlib_including_sqlite(self):
        mods = "json math re datetime collections itertools random decimal fractions hashlib sqlite3 statistics csv zipfile base64 uuid pathlib dataclasses enum heapq bisect textwrap".split()
        _, out, err = self.run_script("import " + ",".join(mods) + "\nprint('stdlib-ok')\n")
        self.assertIn("stdlib-ok", out, err)

    def test_stop_busy_loop_and_blocked_input(self):
        code, _, err = self.run_script("while True:\n    pass\n", interrupt_after=0.5)
        self.assertEqual(code, 130)
        self.assertIn("KeyboardInterrupt", err)
        code, _, _ = self.run_script("input('wait> ')\n", keep_open=True, interrupt_after=0.5)
        self.assertIn(code, (130, 1))

    def test_interrupt_without_run_is_harmless(self):
        self.assertFalse(kodex_android.interrupt())

    def test_wheel_install_flow(self):
        import atharv_runner
        whl = os.path.join(self.dir, "demo_pkg-1.0-py3-none-any.whl")
        with zipfile.ZipFile(whl, "w") as z:
            z.writestr("demo_pkg/__init__.py", "def hello():\n    return 'from wheel'\n")
            z.writestr("demo_pkg-1.0.dist-info/METADATA", "Metadata-Version: 2.1\nName: demo_pkg\nVersion: 1.0\n\n")
            z.writestr("demo_pkg-1.0.dist-info/WHEEL", "Wheel-Version: 1.0\nRoot-Is-Purelib: true\nTag: py3-none-any\n")
            z.writestr("demo_pkg-1.0.dist-info/RECORD", "demo_pkg/__init__.py,,\n")
        result = json.loads(atharv_runner.install_wheel(json.dumps({"path": whl})))
        self.assertTrue(result["ok"], result)
        _, out, err = self.run_script("import demo_pkg\nprint(demo_pkg.hello())\n")
        self.assertIn("from wheel", out, err)
        self.assertTrue(json.loads(atharv_runner.remove_package(json.dumps({"name": "demo-pkg"})))["ok"])


class Sql(unittest.TestCase):
    def shell(self):
        self.dir = tempfile.mkdtemp()
        self.lines = []
        shell = kodex_sql.SqlShell(lambda text, kind: self.lines.append((kind, text)))
        shell.start(os.path.join(self.dir, "ATHARV.sqlite"))
        return shell

    def text(self):
        return "".join(t for _, t in self.lines)

    SCRIPT = """-- comment line
CREATE TABLE people (id INTEGER PRIMARY KEY, name TEXT NOT NULL, age INTEGER);
INSERT INTO people (name, age) VALUES ('Ada', 36), ('Linus', 54);
SELECT * FROM people
  WHERE age > 40;
SHOW TABLES;
DESCRIBE people;
SELECT * FROM missing_table;
SELECT 'must not run' AS skipped;"""

    def test_script_matches_ios_selftest_expectations(self):
        shell = self.shell()
        shell.start(shell.path, self.SCRIPT, "demo.sql")
        for line in ["BEGIN;", "UPDATE people SET age = age + 1;", "ROLLBACK;", "SELECT age FROM people WHERE name = 'Ada';", "exit"]:
            shell.submit(line)
        out = self.text()
        for needle in ["sql> CREATE TABLE", "Query OK, 0 rows affected", "Query OK, 2 rows affected", "   -> ",
                       "WHERE age > 40;", "| Linus |", "1 row in set", "Tables_in_project", "| people", "Field", "PRI",
                       "ERROR 1 (HY000)", "no such table", "Script stopped at the first error", "36 |", "Bye"]:
            self.assertIn(needle, out)
        self.assertNotIn("| must not run", out)
        self.assertFalse(shell.active)

    def test_kinds(self):
        shell = self.shell()
        shell.start(shell.path, "SELECT 1;\nSELECT * FROM nope;\n", None)
        kinds = {k for k, _ in self.lines}
        self.assertTrue({kodex_sql.INPUT, kodex_sql.OUTPUT, kodex_sql.COMPILER, kodex_sql.ERROR, kodex_sql.WARNING} <= kinds)

    def test_multi_statement_line_and_quoted_semicolon(self):
        shell = self.shell()
        shell.submit("CREATE TABLE t(a); INSERT INTO t VALUES ('x;y'); SELECT a FROM t;")
        out = self.text()
        self.assertIn("| x;y |", out)
        self.assertEqual(out.count("Query OK"), 2)

    def test_trigger_spanning_lines(self):
        shell = self.shell()
        for line in ["CREATE TABLE a(x); CREATE TABLE log(m);", "CREATE TRIGGER tr AFTER INSERT ON a BEGIN", "  INSERT INTO log VALUES ('hit');", "END;", "INSERT INTO a VALUES (1);", "SELECT m FROM log;"]:
            shell.submit(line)
        self.assertIn("| hit |", self.text())
        self.assertNotIn("ERROR", self.text())

    def test_numbers_right_aligned_and_null(self):
        shell = self.shell()
        shell.submit("SELECT 5 AS n, NULL AS z, 'ab' AS s;")
        self.assertIn("| n | z    | s  |", self.text())
        self.assertIn("| 5 | NULL | ab |", self.text())

    def test_show_create_and_empty_set_and_use(self):
        shell = self.shell()
        for line in ["CREATE TABLE t(a INTEGER);", "SHOW CREATE TABLE t;", "SELECT * FROM t;", "USE other;", "SHOW DATABASES;"]:
            shell.submit(line)
        out = self.text()
        self.assertIn("CREATE TABLE t(a INTEGER)", out)
        self.assertIn("Empty set", out)
        self.assertIn("Database changed", out)
        self.assertIn("| main", out)

    def test_cancel_and_incomplete_script_warning(self):
        shell = self.shell()
        shell.submit("SELECT 1")
        self.assertEqual(shell.prompt, "   -> ")
        shell.submit("\\c")
        self.assertEqual(shell.prompt, "sql> ")
        shell.start(shell.path, "SELECT 1", None)
        self.assertIn("incomplete statement", self.text())

    def test_persistent_state_between_starts(self):
        shell = self.shell()
        shell.submit("CREATE TABLE keep(a); INSERT INTO keep VALUES (7);")
        shell.start(shell.path, "SELECT a FROM keep;", None)
        self.assertIn("| 7 |", self.text())

    def test_closed_shell_message(self):
        shell = self.shell()
        shell.end()
        shell.submit("SELECT 1;")
        self.assertIn("shell is closed", self.text())

    def test_split_statements(self):
        self.assertEqual(len(kodex_sql.split_statements("select 1; select 'a;b'; -- tail")), 2)


if __name__ == "__main__":
    unittest.main(verbosity=2)
