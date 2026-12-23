"""Kodex SQL shell: a mysql-client-style interactive shell on Python's sqlite3 module.

Statements run one at a time with a persistent connection (so transactions work). Results are
printed as MySQL-style tables. The dialect is SQLite's. Output goes to bridge.writeKind(kind, text).
"""
import sqlite3

OUTPUT, ERROR, WARNING, COMPILER, INPUT, SYSTEM = range(6)
MAX_ROWS = 5000
MAX_CELL = 120

HELP = """Kodex SQL shell - commands
  statement;            run SQL (SQLite dialect); statements may span several lines
  show tables;          list tables and views
  describe <table>;     show a table's columns (also: desc)
  show create table <t>;  show the CREATE statement
  show databases;       list databases (SQLite has a single one: main)
  \\c                    cancel the statement you are typing
  help                  this text
  exit | quit | \\q      leave the shell
Tip: running a .sql file executes it statement by statement here, stopping at the first error.

"""


def _words(text):
    return text.split()


def strip_terminator(text):
    value = text.strip()
    while value.endswith(";"):
        value = value[:-1]
    return value.strip()


def split_statements(text):
    """Splits text into complete statements using SQLite's own completeness check
    (handles quoted semicolons, comments and CREATE TRIGGER ... END;)."""
    statements, start = [], 0
    for index, char in enumerate(text):
        if char == ";":
            candidate = text[start:index + 1]
            if sqlite3.complete_statement(candidate):
                statements.append(candidate)
                start = index + 1
    rest = text[start:].strip()
    if rest and not rest.startswith("--"):
        statements.append(rest)
    return statements


def rewrite_mysql_command(trimmed):
    words = _words(trimmed)
    if not words:
        return None
    first = words[0].lower()
    second = words[1].lower() if len(words) > 1 else ""

    def identifier(index):
        if len(words) <= index:
            return None
        return words[index].strip("`\"'[]").replace("'", "''")

    if first == "show" and len(words) == 2 and second == "tables":
        return ("SELECT name AS \"Tables_in_project\" FROM sqlite_master WHERE type IN ('table','view') "
                "AND name NOT LIKE 'sqlite_%' ORDER BY name")
    if first == "show" and len(words) == 2 and second in ("databases", "schemas"):
        return "SELECT 'main' AS \"Database\""
    if first in ("describe", "desc") and len(words) == 2 and identifier(1):
        return ("SELECT name AS Field, type AS Type, CASE \"notnull\" WHEN 1 THEN 'NO' ELSE 'YES' END AS \"Null\", "
                "CASE pk WHEN 0 THEN '' ELSE 'PRI' END AS \"Key\", dflt_value AS \"Default\" "
                "FROM pragma_table_info('%s')" % identifier(1))
    if first == "show" and len(words) == 4 and second == "create" and words[2].lower() == "table" and identifier(3):
        return ("SELECT name AS \"Table\", sql AS \"Create Table\" FROM sqlite_master WHERE name = '%s'"
                % identifier(3))
    return None


def render_table(columns, rows, numeric):
    def clip(value):
        return value if len(value) <= MAX_CELL else value[:MAX_CELL - 3] + "..."

    cells = [[clip(v) for v in row] for row in rows]
    widths = [len(c) for c in columns]
    for row in cells:
        for index, value in enumerate(row):
            widths[index] = max(widths[index], len(value))
    border = "+" + "+".join("-" * (w + 2) for w in widths) + "+\n"

    def pad(value, width, right):
        gap = " " * max(0, width - len(value))
        return gap + value if right else value + gap

    text = border + "| " + " | ".join(pad(c, widths[i], False) for i, c in enumerate(columns)) + " |\n" + border
    for row in cells:
        text += "| " + " | ".join(pad(v, widths[i], numeric[i]) for i, v in enumerate(row)) + " |\n"
    if cells:
        text += border
    return text


class SqlShell:
    def __init__(self, emit):
        self.emit = emit          # emit(text, kind)
        self.db = None
        self.path = ""
        self.buffer = ""

    # ----------------------------------------------------------- public
    @property
    def active(self):
        return self.db is not None

    @property
    def prompt(self):
        return "sql> " if not self.buffer else "   -> "

    def start(self, db_path, script=None, script_name=None):
        if self.db is not None and self.path != db_path:
            self._close()
        if self.db is None:
            try:
                self.db = sqlite3.connect(db_path, isolation_level=None, check_same_thread=False)
            except sqlite3.Error as exc:
                self.emit("ERROR: %s\n" % exc, ERROR)
                return
            self.path = db_path
            self.emit("Kodex SQL shell \u2022 SQLite %s\nDatabase: %s (in the project folder)\n"
                      "End statements with ;   \u2022   'help' for commands   \u2022   'exit' to leave.\n\n"
                      % (sqlite3.sqlite_version, db_path.rsplit("/", 1)[-1]), SYSTEM)
        if script and script.strip():
            if script_name:
                self.emit("-- source %s\n" % script_name, SYSTEM)
            self._run_script(script)

    def submit(self, line):
        if self.db is None:
            self.emit("The SQL shell is closed. Press the SQL button or run a .sql file.\n", ERROR)
            return
        self._process(line, True)

    def end(self):
        if self.db is not None:
            self.emit("Bye\n", SYSTEM)
        self.buffer = ""
        self._close()

    # ----------------------------------------------------------- internals
    def _close(self):
        if self.db is not None:
            try:
                self.db.close()
            except sqlite3.Error:
                pass
        self.db = None
        self.path = ""

    def _run_script(self, script):
        for line in script.replace("\r\n", "\n").split("\n"):
            result = self._process(line, True)
            if result == "error":
                self.buffer = ""
                self.emit("\nScript stopped at the first error. Fix it and run again, or type statements below.\n", WARNING)
                return
            if result == "exit":
                return
        if self.buffer:
            self.emit("\n(incomplete statement: missing ;  \u2014 type the rest below, or \\c to cancel it)\n", WARNING)

    def _process(self, line, echo):
        fresh = not self.buffer
        if echo:
            self.emit(("sql> " if fresh else "   -> ") + line + "\n", INPUT)
        trimmed = line.strip()
        if fresh:
            if not trimmed or trimmed.startswith("--") or trimmed.startswith("#"):
                return "ok"
            lowered = trimmed.lower()
            if lowered in ("exit", "exit;", "quit", "quit;", "\\q"):
                self.emit("Bye\n", SYSTEM)
                self.buffer = ""
                self._close()
                return "exit"
            if lowered in ("help", "help;", "\\h", "?"):
                self.emit(HELP, SYSTEM)
                return "ok"
        elif trimmed == "\\c":
            self.buffer = ""
            self.emit("(statement cleared)\n", SYSTEM)
            return "ok"
        self.buffer += line + "\n"
        if not sqlite3.complete_statement(self.buffer):
            return "ok"
        statement, self.buffer = self.buffer, ""
        return "ok" if self._run_chunk(statement) else "error"

    def _run_chunk(self, text):
        import time
        trimmed = strip_terminator(text)
        words = _words(trimmed)
        if words and words[0].lower() == "use":
            self.emit("Database changed\n\n", COMPILER)
            return True
        rewritten = rewrite_mysql_command(trimmed)
        statements = [rewritten] if rewritten else split_statements(text)
        for statement in statements:
            began = time.time()
            try:
                cursor = self.db.execute(statement)
                rows = cursor.fetchmany(MAX_ROWS) if cursor.description else []
                total = len(rows)
                if cursor.description and total == MAX_ROWS:
                    total += len(cursor.fetchall())
            except sqlite3.Error as exc:
                code = getattr(exc, "sqlite_errorcode", 1) & 0xFF
                self.emit("ERROR %d (HY000): %s\n\n" % (code, exc), ERROR)
                return False
            seconds = "%.2f" % (time.time() - began)
            if cursor.description:
                columns = [d[0] for d in cursor.description]
                numeric = []
                for index in range(len(columns)):
                    values = [r[index] for r in rows if r[index] is not None]
                    numeric.append(bool(values) and all(isinstance(v, (int, float)) for v in values))
                text_rows = []
                for row in rows:
                    cells = []
                    for value in row:
                        if value is None:
                            cells.append("NULL")
                        elif isinstance(value, bytes):
                            cells.append("<blob %d bytes>" % len(value))
                        else:
                            cells.append(str(value).replace("\n", "\\n"))
                    text_rows.append(cells)
                self.emit(render_table(columns, text_rows, numeric), OUTPUT)
                if total == 0:
                    footer = "Empty set (%s sec)" % seconds
                else:
                    footer = "%d %s in set (%s sec)" % (total, "row" if total == 1 else "rows", seconds)
                    if total > len(rows):
                        footer += "  \u2014 showing the first %d" % len(rows)
                self.emit(footer + "\n\n", COMPILER)
            else:
                first = statement.strip().split(None, 1)[0].lower() if statement.strip() else ""
                affected = cursor.rowcount if first in ("insert", "update", "delete", "replace") and cursor.rowcount > 0 else 0
                self.emit("Query OK, %d %s affected (%s sec)\n\n" % (affected, "row" if affected == 1 else "rows", seconds), COMPILER)
        return True


# ---- module-level singleton used by Kotlin -------------------------------------------------
_shell = None


def _bridge_emit(bridge):
    return lambda text, kind: bridge.writeKind(int(kind), text)


def start(bridge, db_path, script, script_name):
    global _shell
    if _shell is None:
        _shell = SqlShell(_bridge_emit(bridge))
    else:
        _shell.emit = _bridge_emit(bridge)
    _shell.start(db_path, script or None, script_name or None)


def submit(line):
    if _shell is not None:
        _shell.submit(line)


def end():
    if _shell is not None:
        _shell.end()


def is_active():
    return bool(_shell and _shell.active)


def prompt():
    return _shell.prompt if _shell else "sql> "
