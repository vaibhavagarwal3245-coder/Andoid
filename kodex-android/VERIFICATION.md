# What was actually verified (Android edition)

## Executed in the Linux sandbox
* `python3 tests/test_android_python.py` — 18 tests on real CPython 3.12 (the version Chaquopy ships): the shared runner
  through the Android bridge shim (stdout/stderr split, `input()` with several lines, EOF, tracebacks, syntax errors, stdlib
  incl. sqlite3, Stop on a busy loop and on blocked input, wheel install/remove) and the SQL shell (everything the iOS
  self-test demands: script mode, stop at first error, rollback across statements, triggers, multi-statement lines,
  quoted `;`, right-aligned numbers, SHOW/DESCRIBE/USE mapping, cancel, persistence).
* `node tests/test_host_js.mjs` — toolchain host logic incl. the Android `KodexHost` delivery path (mocked compiler).
* `scripts/verify_android_project.py` — static checks (balanced Kotlin, package/folder match, missing imports for
  known Compose/Android symbols, imports without a declared dependency, JNI names/arity, CMake sources, Python
  modules/functions called from Kotlin, resources, manifest, no permissions, ConsoleKind order, icon sizes).
  Negative-tested with 8 injected mistakes (one gap found and fixed).
* Workflow YAML parses; shell scripts pass `bash -n`; the adaptive icon was rendered and inspected.

## NOT verified — no Kotlin compiler, Gradle, Android SDK/NDK or network here
* **No Kotlin or Java was compiled.** The 22 Kotlin files were written and reviewed by hand; expect some compile
  errors on the first CI run (imports, nullability, Compose APIs).
* CMake/NDK build of WAMR for Android (`WAMR_BUILD_PLATFORM=android`), JNI wrapper, Chaquopy build and Python start.
* Clang-WASM inside Android WebView via WebViewAssetLoader (memory, speed, module loading, MIME of `.wasm`).
* Compose UI layout, keyboard auto-focus, SAF import/export, HTML preview, 16 KB page-size devices.
* Everything on real hardware. The emulator self-test (x86_64) is the first real run.
The self-test (`SelfTest.kt`) runs 23 tests (22 programs: Python 8, C 9, C++ 5; plus the SQL shell) through the real engines.
