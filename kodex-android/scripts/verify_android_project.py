#!/usr/bin/env python3
"""Static integrity check for the Kodex Android project (runs anywhere, no Android SDK needed).

It cannot replace a Kotlin compiler. It catches the mistakes that most often break hand-written projects:
missing imports for well-known Compose/Android symbols, imports from libraries that are not declared in
build.gradle.kts, JNI name mismatches, missing resources/assets/python modules, bad manifests, console-kind drift.
Usage: scripts/verify_android_project.py [--strict]   (--strict also requires fetched build dependencies)
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(ROOT, "app", "src", "main")
KT = os.path.join(APP, "java", "com", "atharv", "kodex")
STRICT = "--strict" in sys.argv
errors, notes = [], []


def err(msg): errors.append(msg)


def strip_kotlin(src):
    src = re.sub(r'"""(?:.|\n)*?"""', '""', src)
    src = re.sub(r'"(?:\\.|[^"\\\n])*"', '""', src)
    src = re.sub(r"'(?:\\.|[^'\\\n])'", "''", src)
    src = re.sub(r"/\*(?:.|\n)*?\*/", "", src)
    return re.sub(r"//[^\n]*", "", src)


# symbol -> required import (only for names that are unambiguous in this code base)
KNOWN = {
    "Modifier": "androidx.compose.ui.Modifier", "Alignment": "androidx.compose.ui.Alignment",
    "Column": "androidx.compose.foundation.layout.Column", "Row": "androidx.compose.foundation.layout.Row",
    "Box": "androidx.compose.foundation.layout.Box", "Text": "androidx.compose.material3.Text",
    "TextButton": "androidx.compose.material3.TextButton", "Button": "androidx.compose.material3.Button",
    "AlertDialog": "androidx.compose.material3.AlertDialog", "DropdownMenu": "androidx.compose.material3.DropdownMenu",
    "DropdownMenuItem": "androidx.compose.material3.DropdownMenuItem", "OutlinedTextField": "androidx.compose.material3.OutlinedTextField",
    "RadioButton": "androidx.compose.material3.RadioButton", "MaterialTheme": "androidx.compose.material3.MaterialTheme",
    "Composable": "androidx.compose.runtime.Composable", "remember": "androidx.compose.runtime.remember",
    "mutableStateOf": "androidx.compose.runtime.mutableStateOf", "mutableIntStateOf": "androidx.compose.runtime.mutableIntStateOf",
    "mutableStateListOf": "androidx.compose.runtime.mutableStateListOf", "mutableStateMapOf": "androidx.compose.runtime.mutableStateMapOf",
    "LaunchedEffect": "androidx.compose.runtime.LaunchedEffect", "rememberCoroutineScope": "androidx.compose.runtime.rememberCoroutineScope",
    "dp": "androidx.compose.ui.unit.dp", "sp": "androidx.compose.ui.unit.sp",
    "Color": "androidx.compose.ui.graphics.Color", "SolidColor": "androidx.compose.ui.graphics.SolidColor",
    "FontFamily": "androidx.compose.ui.text.font.FontFamily", "TextStyle": "androidx.compose.ui.text.TextStyle",
    "AnnotatedString": "androidx.compose.ui.text.AnnotatedString", "SpanStyle": "androidx.compose.ui.text.SpanStyle",
    "BasicTextField": "androidx.compose.foundation.text.BasicTextField",
    "KeyboardOptions": "androidx.compose.foundation.text.KeyboardOptions", "KeyboardActions": "androidx.compose.foundation.text.KeyboardActions",
    "LazyColumn": "androidx.compose.foundation.lazy.LazyColumn", "LazyRow": "androidx.compose.foundation.lazy.LazyRow",
    "rememberScrollState": "androidx.compose.foundation.rememberScrollState", "verticalScroll": "androidx.compose.foundation.verticalScroll",
    "horizontalScroll": "androidx.compose.foundation.horizontalScroll", "clickable": "androidx.compose.foundation.clickable",
    "background": "androidx.compose.foundation.background", "border": "androidx.compose.foundation.border",
    "padding": "androidx.compose.foundation.layout.padding", "fillMaxSize": "androidx.compose.foundation.layout.fillMaxSize",
    "fillMaxWidth": "androidx.compose.foundation.layout.fillMaxWidth", "fillMaxHeight": "androidx.compose.foundation.layout.fillMaxHeight",
    "size": "androidx.compose.foundation.layout.size", "width": "androidx.compose.foundation.layout.width", "height": "androidx.compose.foundation.layout.height",
    "FocusRequester": "androidx.compose.ui.focus.FocusRequester", "focusRequester": "androidx.compose.ui.focus.focusRequester",
    "AndroidView": "androidx.compose.ui.viewinterop.AndroidView", "painterResource": "androidx.compose.ui.res.painterResource",
    "LocalContext": "androidx.compose.ui.platform.LocalContext", "ImeAction": "androidx.compose.ui.text.input.ImeAction",
    "TextFieldValue": "androidx.compose.ui.text.input.TextFieldValue", "RoundedCornerShape": "androidx.compose.foundation.shape.RoundedCornerShape",
    "WebView": "android.webkit.WebView", "WebViewClient": "android.webkit.WebViewClient", "Handler": "android.os.Handler",
    "Looper": "android.os.Looper", "File": "java.io.File", "JSONObject": "org.json.JSONObject", "JSONArray": "org.json.JSONArray",
    "CompletableDeferred": "kotlinx.coroutines.CompletableDeferred", "Dispatchers": "kotlinx.coroutines.Dispatchers",
    "CoroutineScope": "kotlinx.coroutines.CoroutineScope", "withContext": "kotlinx.coroutines.withContext", "delay": "kotlinx.coroutines.delay",
    "launch": "kotlinx.coroutines.launch", "Context": "android.content.Context", "Uri": "android.net.Uri",
    "ParcelFileDescriptor": "android.os.ParcelFileDescriptor", "FileInputStream": "java.io.FileInputStream", "IOException": "java.io.IOException",
    "UUID": "java.util.UUID", "Python": "com.chaquo.python.Python", "AndroidPlatform": "com.chaquo.python.android.AndroidPlatform",
}
# 'by' delegates need getValue/setValue imports
DELEGATE = {"by mutableStateOf": ("androidx.compose.runtime.getValue", "androidx.compose.runtime.setValue"),
            "by mutableIntStateOf": ("androidx.compose.runtime.getValue", "androidx.compose.runtime.setValue"),
            "by remember": ("androidx.compose.runtime.getValue",)}
# import prefixes that are available through build.gradle.kts dependencies
ALLOWED_PREFIXES = ("androidx.compose.ui", "androidx.compose.foundation", "androidx.compose.material3", "androidx.compose.runtime",
                    "androidx.compose.animation", "androidx.activity", "androidx.core", "androidx.webkit", "kotlinx.coroutines",
                    "com.chaquo.python", "android.", "java.", "javax.", "kotlin.", "org.json", "com.atharv.kodex")


def declared_names(files):
    names = set()
    for src in files.values():
        for m in re.finditer(r"^(?:private |internal |data |sealed |enum |abstract |open |inner )*(?:class|object|interface|fun|const val|val|var)\s+(?:<[^>]*>\s*)?(?:[A-Za-z0-9_.]+\.)?([A-Za-z_][A-Za-z0-9_]*)", src, re.MULTILINE):
            names.add(m.group(1))
    return names


def check_kotlin():
    files = {}
    for base, _, names in os.walk(KT):
        for n in names:
            if n.endswith(".kt"):
                p = os.path.join(base, n)
                files[p] = open(p, encoding="utf-8").read()
    if not files:
        err("no Kotlin sources found"); return files
    top = declared_names(files)
    for path, raw in files.items():
        rel = os.path.relpath(path, ROOT)
        src = strip_kotlin(raw)
        if src.count("{") != src.count("}") or src.count("(") != src.count(")") or src.count("[") != src.count("]"):
            err("%s: unbalanced braces/parentheses (%d/%d, %d/%d)" % (rel, src.count("{"), src.count("}"), src.count("("), src.count(")")))
        m = re.search(r"^package\s+([\w.]+)", raw, re.MULTILINE)
        expected = "com.atharv.kodex" + "".join("." + p for p in os.path.relpath(os.path.dirname(path), KT).split(os.sep) if p != ".")
        if not m or m.group(1) != expected:
            err("%s: package %r does not match folder (expected %s)" % (rel, m.group(1) if m else None, expected))
        imports = set(re.findall(r"^import\s+([\w.]+)(?:\s+as\s+\w+)?\s*$", raw, re.MULTILINE))
        for imp in imports:
            if not imp.startswith(ALLOWED_PREFIXES):
                err("%s: import %s is not covered by a declared dependency" % (rel, imp))
            if imp.startswith("com.atharv.kodex.") and imp.rsplit(".", 1)[1] not in top and imp.rsplit(".", 1)[1] != "R":
                err("%s: import %s does not exist in this project" % (rel, imp))
        local = set(re.findall(r"^(?:private |internal |data |sealed |enum |abstract |open )*(?:class|object|interface)\s+(\w+)", src, re.MULTILINE))
        same_package_ok = {n for n in top}
        for symbol, imp in KNOWN.items():
            used = re.search(r"(?<![\w.\"])%s\b(?!\s*=)" % re.escape(symbol), src)
            if symbol in ("dp", "sp"):
                used = re.search(r"\d\.(?:%s)\b" % symbol, src) or re.search(r"\)\.%s\b" % symbol, src)
            if symbol in ("size", "width", "height", "padding", "background", "border", "clickable", "fillMaxSize", "fillMaxWidth", "fillMaxHeight", "verticalScroll", "horizontalScroll", "launch", "delay", "withContext"):
                used = re.search(r"(?:\.|\b)%s\(" % symbol, src) and re.search(r"(?:Modifier|\.)%s\(" % symbol, src)
                if symbol in ("size", "width", "height") and not re.search(r"Modifier[\w.()\s,=]*\.%s\(" % symbol, src):
                    used = None
                if symbol == "launch":
                    used = re.search(r"\.launch\s*[({]", src) or re.search(r"(?<![\w.])launch\s*[({]", src)
                elif symbol in ("delay", "withContext"):
                    used = re.search(r"(?<![\w.])%s\s*[({]" % symbol, src)
            if used and imp not in imports and symbol not in local and not re.search(r"(?:class|object|fun|val|var)\s+%s\b" % symbol, src):
                # same package declaration needs no import
                if imp.startswith("com.atharv.kodex") and os.path.dirname(path) == KT:
                    continue
                err("%s: uses %s but does not import %s" % (rel, symbol, imp))
        for token, needed in DELEGATE.items():
            if token in src:
                for imp in needed:
                    if imp not in imports:
                        err("%s: '%s' needs import %s" % (rel, token, imp))
    return files


def check_native_and_python(files):
    kt_nativewasm = open(os.path.join(KT, "NativeWasm.kt")).read()
    jni = open(os.path.join(APP, "cpp", "kodex_jni.c")).read()
    for fn in re.findall(r"external fun (\w+)", kt_nativewasm):
        if "Java_com_atharv_kodex_NativeWasm_%s" % fn not in jni:
            err("JNI function Java_com_atharv_kodex_NativeWasm_%s missing in kodex_jni.c" % fn)
    # nativeRun parameter count: Kotlin 8, C (env, clazz + 8)
    m = re.search(r"external fun nativeRun\((.*?)\)\s*:\s*Int", kt_nativewasm, re.S)
    c = re.search(r"Java_com_atharv_kodex_NativeWasm_nativeRun\((.*?)\)\s*\{", jni, re.S)
    if m and c and len([p for p in m.group(1).split(",") if p.strip()]) + 2 != len([p for p in c.group(1).split(",") if p.strip()]):
        err("nativeRun parameter count differs between Kotlin and JNI")
    cmake = open(os.path.join(APP, "cpp", "CMakeLists.txt")).read()
    for f in re.findall(r"add_library\(kodex_native SHARED ([^$)]*)", cmake)[0].split():
        if f.startswith("${"):
            continue
        if not os.path.exists(os.path.join(APP, "cpp", f)):
            err("CMake source missing: %s" % f)
    if not os.path.exists(os.path.join(APP, "cpp", "wamr_flags.cmake")):
        err("wamr_flags.cmake missing")
    # python modules referenced from Kotlin
    pydir = os.path.join(APP, "python")
    allkt = "\n".join(files.values())
    for mod in set(re.findall(r'getModule\("(\w+)"\)', allkt)):
        if mod in ("sys", "os"):
            continue
        if not os.path.exists(os.path.join(pydir, mod + ".py")):
            err("Kotlin calls Python module %s but app/src/main/python/%s.py does not exist" % (mod, mod))
    # Python functions called from Kotlin exist
    for mod, fn in re.findall(r'getModule\("(kodex_\w+|atharv_runner)"\)\.callAttr\("(\w+)"', allkt) + re.findall(r'module\(\)\.callAttr\("(\w+)"', allkt) and []:
        pass
    def has_def(modname, fn):
        return re.search(r"^def %s\(" % fn, open(os.path.join(pydir, modname + ".py")).read(), re.MULTILINE) is not None
    for mod, fn in set(re.findall(r'getModule\("(\w+)"\)\s*\.callAttr\("(\w+)"', allkt)):
        if mod in ("sys", "os"):
            continue
        if not has_def(mod, fn):
            err("Kotlin calls %s.%s via getModule().callAttr but it is not defined" % (mod, fn))
    for fn in set(re.findall(r'module\.callAttr\("(\w+)"', open(os.path.join(KT, "PythonRuntime.kt")).read())):
        if not has_def("kodex_android", fn):
            err("PythonRuntime.kt calls kodex_android.%s which is not defined" % fn)
    for fn in set(re.findall(r'module\(\)\.callAttr\("(\w+)"', open(os.path.join(KT, "SqlShell.kt")).read())):
        if not has_def("kodex_sql", fn):
            err("SqlShell.kt calls kodex_sql.%s which is not defined" % fn)
    for fn in set(re.findall(r'callRunner\(context, "(\w+)"', open(os.path.join(KT, "PythonRuntime.kt")).read())):
        if not has_def("atharv_runner", fn):
            err("PythonRuntime.kt calls atharv_runner.%s which is not defined" % fn)
    # console kinds: Kotlin ordinal order must equal kodex_sql constants
    kinds = re.findall(r"^\s+([A-Z]+)\(Color", open(os.path.join(KT, "ConsoleModel.kt")).read(), re.MULTILINE)
    if kinds != ["OUTPUT", "ERROR", "WARNING", "COMPILER", "INPUT", "SYSTEM"]:
        err("ConsoleKind order must be OUTPUT, ERROR, WARNING, COMPILER, INPUT, SYSTEM (matches kodex_sql.py); found %s" % kinds)
    if "OUTPUT, ERROR, WARNING, COMPILER, INPUT, SYSTEM = range(6)" not in open(os.path.join(pydir, "kodex_sql.py")).read():
        err("kodex_sql.py kind constants changed")


def check_resources_manifest_gradle(files):
    manifest = os.path.join(APP, "AndroidManifest.xml")
    try:
        tree = ET.parse(manifest)
    except ET.ParseError as exc:
        err("AndroidManifest.xml is not well-formed: %s" % exc); return
    ns = "{http://schemas.android.com/apk/res/android}"
    app = tree.getroot().find("application")
    for cls in [app.get(ns + "name")] + [a.get(ns + "name") for a in app.findall("activity")]:
        simple = cls.lstrip(".")
        if not os.path.exists(os.path.join(KT, simple + ".kt")):
            err("manifest references class %s but %s.kt does not exist" % (cls, simple))
    for attr in ("icon", "roundIcon"):
        ref = app.get(ns + attr)
        if ref and ref.startswith("@mipmap/"):
            name = ref.split("/")[1]
            hits = [f for d in os.listdir(os.path.join(APP, "res")) if d.startswith("mipmap") for f in os.listdir(os.path.join(APP, "res", d)) if f.split(".")[0] == name]
            if not hits:
                err("manifest %s -> %s not found in res/mipmap*" % (attr, ref))
    if tree.getroot().findall("uses-permission"):
        err("Kodex must stay offline: no <uses-permission> expected")
    # every XML resource parses; every @drawable/@mipmap/@style/@string reference resolves
    res = os.path.join(APP, "res")
    defined = set()
    for d in os.listdir(res):
        for f in os.listdir(os.path.join(res, d)):
            p = os.path.join(res, d, f)
            if f.endswith(".xml"):
                try:
                    ET.parse(p)
                except ET.ParseError as exc:
                    err("%s not well-formed: %s" % (os.path.relpath(p, ROOT), exc))
            kind = d.split("-")[0]
            if kind in ("drawable", "mipmap"):
                defined.add((kind, f.split(".")[0]))
    for f in os.listdir(os.path.join(res, "values")):
        text = open(os.path.join(res, "values", f)).read()
        for n in re.findall(r'<string name="(\w+)"', text): defined.add(("string", n))
        for n in re.findall(r'<style name="([\w.]+)"', text): defined.add(("style", n.replace(".", "_")))
    refs = open(manifest).read() + "".join(open(os.path.join(res, d, f)).read() for d in os.listdir(res) for f in os.listdir(os.path.join(res, d)) if f.endswith(".xml"))
    for kind, name in re.findall(r"@(drawable|mipmap|string|style)/([\w.]+)", refs):
        if (kind, name.replace(".", "_")) not in defined:
            err("resource @%s/%s is referenced but not defined" % (kind, name))
    for m in re.finditer(r"R\.(drawable|mipmap|string)\.(\w+)", "\n".join(files.values())):
        if (m.group(1), m.group(2)) not in defined:
            err("Kotlin uses R.%s.%s which does not exist" % (m.group(1), m.group(2)))
    # icon sizes
    try:
        from PIL import Image
        for n in ("ic_launcher_background", "ic_launcher_foreground"):
            if Image.open(os.path.join(res, "mipmap-xxxhdpi", n + ".png")).size != (432, 432):
                err("%s must be 432x432" % n)
    except ImportError:
        notes.append("PIL not available: icon sizes not checked")
    # gradle
    app_gradle = open(os.path.join(ROOT, "app", "build.gradle.kts")).read()
    root_gradle = open(os.path.join(ROOT, "build.gradle.kts")).read()
    for needle in ('id("com.chaquo.python") version "17.0.0"', "org.jetbrains.kotlin.plugin.compose"):
        if needle not in root_gradle:
            err("build.gradle.kts missing %s" % needle)
    for needle in ('namespace = "com.atharv.kodex"', 'applicationId = "com.atharv.kodex"', 'abiFilters += listOf("arm64-v8a", "x86_64")', "CMakeLists.txt", "chaquopy", "webkit"):
        if needle not in app_gradle:
            err("app/build.gradle.kts missing %s" % needle)
    if "x86_64" not in open(os.path.join(APP, "cpp", "CMakeLists.txt")).read() or "arm64-v8a" not in open(os.path.join(APP, "cpp", "CMakeLists.txt")).read():
        err("CMake must handle both arm64-v8a and x86_64")
    # assets
    for f in ("host.html", "host.js"):
        if not os.path.exists(os.path.join(APP, "assets", "toolchain", f)):
            err("assets/toolchain/%s missing" % f)
    for rel, producer in {"app/src/main/assets/toolchain/clang/gen/bundle.js": "scripts/fetch_clang_toolchain.sh",
                          "third_party/wamr/build-scripts/runtime_lib.cmake": "scripts/fetch_wamr.sh"}.items():
        if not os.path.exists(os.path.join(ROOT, rel)):
            (err if STRICT else notes.append)("build dependency %s missing (created by %s)" % (rel, producer))


def main():
    files = check_kotlin()
    if files:
        check_native_and_python(files)
        check_resources_manifest_gradle(files)
    for n in notes:
        print("note:", n)
    if errors:
        for e in errors:
            print("ERROR:", e)
        print("FAIL: %d error(s)" % len(errors))
        return 1
    print("OK: Android project is consistent (%d Kotlin files)%s." % (len(files), " [strict]" if STRICT else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
