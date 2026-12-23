package com.atharv.kodex.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/** VS Code "Dark+"-style syntax coloring. Later passes override earlier ones (strings and comments win). */
object Highlighter {
    private val keywordColor = Color(0xFF569CD6)
    private val controlColor = Color(0xFFC586C0)
    private val typeColor = Color(0xFF4EC9B0)
    private val functionColor = Color(0xFFDCDCAA)
    private val numberColor = Color(0xFFB5CEA8)
    private val stringColor = Color(0xFFCE9178)
    private val commentColor = Color(0xFF6A9955)
    private val preprocessorColor = Color(0xFF9B9B9B)

    private class Rules(
        val keywords: Regex?, val control: Regex?, val types: Regex?, val functions: Regex?,
        val preprocessor: Regex?, val strings: Regex, val comments: Regex, val numbers: Boolean = true,
    )

    private fun words(vararg w: String) = Regex("\\b(" + w.joinToString("|") + ")\\b")
    private fun wordsCi(vararg w: String) = Regex("\\b(" + w.joinToString("|") + ")\\b", RegexOption.IGNORE_CASE)

    private val cLike = Regex("\"([^\"\\\\\\n]|\\\\.)*\"|'([^'\\\\\\n]|\\\\.)*'")
    private val cComments = Regex("//[^\\n]*|/\\*[\\s\\S]*?\\*/")
    private val hashPre = Regex("^[ \\t]*#\\s*(include|define|ifdef|ifndef|endif|else|elif|pragma|undef|if|error|warning)\\b.*$", RegexOption.MULTILINE)
    private val controlC = words("if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "goto", "return", "try", "catch", "throw")

    private val c = Rules(
        words("auto", "const", "enum", "extern", "inline", "register", "restrict", "sizeof", "static", "struct", "typedef", "union", "volatile", "_Bool", "_Complex"),
        controlC,
        words("int", "char", "float", "double", "void", "long", "short", "signed", "unsigned", "size_t", "ssize_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int8_t", "int16_t", "int32_t", "int64_t", "FILE", "bool"),
        words("printf", "scanf", "sprintf", "snprintf", "fprintf", "fscanf", "malloc", "calloc", "realloc", "free", "memcpy", "memmove", "memset", "strlen", "strcpy", "strncpy", "strcmp", "strncmp", "fopen", "fclose", "fread", "fwrite", "fgets", "fputs", "puts", "exit", "abort", "atoi", "atof", "main"),
        hashPre, cLike, cComments,
    )
    private val cpp = Rules(
        words("alignas", "alignof", "and", "asm", "auto", "class", "concept", "const", "consteval", "constexpr", "constinit", "decltype", "delete", "explicit", "export", "extern", "final", "friend", "inline", "mutable", "namespace", "new", "noexcept", "not", "nullptr", "operator", "or", "override", "private", "protected", "public", "static", "static_assert", "struct", "template", "this", "typedef", "typename", "union", "using", "virtual", "volatile", "true", "false", "enum", "requires"),
        controlC,
        words("int", "char", "float", "double", "void", "long", "short", "signed", "unsigned", "bool", "size_t", "string", "vector", "map", "set", "unordered_map", "unordered_set", "pair", "tuple", "optional", "variant", "array", "deque", "list", "queue", "stack", "shared_ptr", "unique_ptr", "weak_ptr", "wstring", "ifstream", "ofstream", "istream", "ostream"),
        words("main", "printf", "scanf", "cout", "cin", "cerr", "endl", "swap", "move", "forward", "make_shared", "make_unique", "begin", "end", "size", "empty", "push_back", "pop_back", "emplace_back", "insert", "erase", "find", "sort", "count", "getline"),
        hashPre, cLike, cComments,
    )
    private val python = Rules(
        words("False", "None", "True", "and", "as", "assert", "async", "await", "class", "def", "del", "from", "global", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass"),
        words("if", "elif", "else", "for", "while", "break", "continue", "return", "try", "except", "finally", "raise", "with", "yield"),
        words("int", "float", "str", "bool", "list", "dict", "set", "tuple", "bytes", "bytearray", "object", "type", "Exception", "BaseException"),
        words("print", "len", "range", "enumerate", "zip", "map", "filter", "sorted", "reversed", "open", "input", "isinstance", "issubclass", "hasattr", "getattr", "setattr", "super", "min", "max", "sum", "abs", "round", "any", "all"),
        null,
        Regex("'''[\\s\\S]*?'''|\"\"\"[\\s\\S]*?\"\"\"|\"([^\"\\\\\\n]|\\\\.)*\"|'([^'\\\\\\n]|\\\\.)*'"),
        Regex("#[^\\n]*"),
    )
    private val java = Rules(
        words("abstract", "assert", "boolean", "byte", "char", "class", "const", "double", "enum", "extends", "final", "float", "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private", "protected", "public", "short", "static", "super", "synchronized", "this", "throws", "transient", "void", "volatile", "null", "true", "false"),
        controlC, words("String", "Object", "Integer", "Double", "Float", "Boolean", "List", "ArrayList", "Map", "HashMap", "Set", "HashSet", "Optional"),
        words("main", "println", "print", "printf", "length", "size", "equals", "hashCode", "toString", "valueOf", "parseInt", "parseDouble"),
        null, cLike, cComments,
    )
    private val js = Rules(
        words("async", "await", "class", "const", "debugger", "delete", "enum", "export", "extends", "false", "function", "import", "in", "instanceof", "let", "new", "null", "static", "super", "this", "true", "typeof", "undefined", "var", "void", "of"),
        controlC, words("string", "number", "boolean", "object", "symbol", "any", "never", "Array", "Promise", "Map", "Set", "Object", "Function"),
        words("console", "log", "error", "warn", "parseInt", "parseFloat", "isNaN", "setTimeout", "setInterval", "JSON", "stringify", "parse", "Math"),
        null, Regex("\"([^\"\\\\\\n]|\\\\.)*\"|'([^'\\\\\\n]|\\\\.)*'|`[^`]*`"), cComments,
    )
    private val sql = Rules(
        wordsCi("SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "DROP", "ALTER", "INDEX", "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "ON", "AS", "AND", "OR", "NOT", "NULL", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "ORDER", "BY", "GROUP", "HAVING", "LIMIT", "OFFSET", "DISTINCT", "UNION", "ALL", "EXISTS", "BETWEEN", "LIKE", "IN", "IS", "DEFAULT", "TRIGGER", "VIEW", "BEGIN", "COMMIT", "ROLLBACK", "IF", "SHOW", "DESCRIBE", "TABLES", "USE", "AUTOINCREMENT", "UNIQUE", "CHECK", "PRAGMA"),
        wordsCi("CASE", "WHEN", "THEN", "ELSE", "END"),
        wordsCi("INTEGER", "INT", "TEXT", "REAL", "BLOB", "NUMERIC", "VARCHAR", "CHAR", "BOOLEAN", "DATE", "DATETIME", "FLOAT", "DOUBLE"),
        wordsCi("COUNT", "SUM", "AVG", "MIN", "MAX", "LENGTH", "UPPER", "LOWER", "SUBSTR", "TRIM", "COALESCE", "IFNULL", "ABS", "ROUND"),
        null, Regex("'([^']|'')*'|\"([^\"\\\\]|\\\\.)*\""), Regex("--[^\\n]*|/\\*[\\s\\S]*?\\*/"),
    )
    private val html = Rules(
        words("html", "head", "body", "div", "span", "p", "a", "img", "ul", "ol", "li", "table", "tr", "td", "th", "form", "input", "button", "script", "style", "link", "meta", "title", "h1", "h2", "h3", "h4", "h5", "h6", "header", "footer", "nav", "section", "article", "main", "aside"),
        null, null, null, null, Regex("\"[^\"]*\"|'[^']*'"), Regex("<!--[\\s\\S]*?-->"), numbers = false,
    )
    private val css = Rules(
        words("color", "background", "margin", "padding", "border", "width", "height", "display", "flex", "grid", "position", "top", "left", "right", "bottom", "font", "size", "weight", "family", "align", "justify", "overflow", "opacity", "transition", "transform", "animation", "z-index", "content"),
        Regex("@[a-zA-Z-]+\\b"), words("px", "em", "rem", "vh", "vw", "rgb", "rgba", "hsl", "hsla", "var"),
        words("url", "calc", "var", "rgb", "rgba", "hsl", "hsla", "linear-gradient", "rotate", "scale", "translate"),
        null, Regex("\"[^\"]*\"|'[^']*'"), Regex("/\\*[\\s\\S]*?\\*/"),
    )
    private val plain = Rules(null, null, null, null, null, Regex("(?!)"), Regex("(?!)"), numbers = false)

    private val numberRegex = Regex("\\b(0[xX][0-9a-fA-F]+|\\d+(\\.\\d+)?([eE][+-]?\\d+)?)\\b")

    private fun rulesFor(ext: String): Rules = when (ext) {
        "c", "h" -> c
        "cpp", "cc", "cxx", "hpp", "hh", "hxx" -> cpp
        "py" -> python
        "java" -> java
        "js", "mjs", "ts", "jsx", "tsx" -> js
        "sql" -> sql
        "html", "htm", "xml" -> html
        "css" -> css
        else -> plain
    }

    /** Files larger than this are shown without coloring to keep typing responsive. */
    private const val MAX_HIGHLIGHT = 150_000

    fun highlight(text: String, ext: String): AnnotatedString {
        val rules = rulesFor(ext)
        if (text.length > MAX_HIGHLIGHT || rules === plain) return AnnotatedString(text)
        return buildAnnotatedString {
            append(text)
            fun paint(regex: Regex?, color: Color) {
                if (regex == null) return
                for (m in regex.findAll(text)) addStyle(SpanStyle(color = color), m.range.first, m.range.last + 1)
            }
            if (rules.numbers) paint(numberRegex, numberColor)
            paint(rules.keywords, keywordColor)
            paint(rules.types, typeColor)
            paint(rules.functions, functionColor)
            paint(rules.control, controlColor)
            paint(rules.preprocessor, preprocessorColor)
            paint(rules.strings, stringColor)
            paint(rules.comments, commentColor)
        }
    }
}
