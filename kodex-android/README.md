# Kodex for Android — offline Python, C, C++, HTML and SQL

The Android edition of Kodex (*Made by Atharv*). Same idea as the iOS app: a code editor with a file
explorer, tabs, a colored terminal and a Run button that executes the **selected file for real, offline**.

| Language | Engine | How it runs |
|---|---|---|
| Python 3.12 | Embedded CPython via **Chaquopy** | in-process, own thread (16 MB stack), `input()` works, Stop = KeyboardInterrupt |
| C (gnu17) | Clang 21 → WebAssembly (wasm32-wasip1) | compiled offline in a hidden WebView, run by the **WAMR** interpreter (NDK) |
| C++ (gnu++20) | Clang 21 + libc++ → WebAssembly | same as C (no exceptions/RTTI/threads) |
| SQL | SQLite (Python `sqlite3`) | **mysql-style shell**: statement by statement, `sql>` / `->` prompts, tables, transactions |
| HTML/CSS/JS | Android WebView | live preview, relative files work |

Why WebAssembly for C/C++ again? Android blocks executing files written to app storage (W^X), so a real
native compile-and-run isn't possible for a normal app. The Clang→WASM→interpreter design is the one that
already passed 23/23 self-tests on the iOS app, and it shares `WasmRunner.c`, the Python runner and the
compile flags with it.

## Features (parity with iOS)
Editor with line numbers + syntax colors · explorer (new file/folder, rename, delete, import/export through the
Files picker) · tabs · autosave (also when the app goes to the background) · colored terminal
(output green, errors red, warnings amber, compiler/SQL status blue, your input cyan) · input bar that takes
keyboard focus automatically when a program waits for input and after every Enter · Stop button ·
Python package import (pure-Python `.whl`) · optimization setting for C/C++ · no permissions at all (no INTERNET).

## Build (GitHub Actions)
Copy `android.yml` to `.github/workflows/android.yml` in your repo and push this folder (e.g. as `kodex-android/`;
the workflow finds it automatically). Jobs: **checks** (Linux: static project check, JS test, 18 Python-layer tests on
CPython 3.12) → **build** (JDK 17, SDK/NDK 27, Gradle 8.10.2, Chaquopy 17): fetch pinned dependencies → strict check →
`assembleDebug assembleRelease` → APK structure check → **self-test on an Android 14 x86_64 emulator**.
Artifacts: `Kodex-APKs` (`Kodex-debug.apk`, `Kodex-release.apk`) and `android-logs-and-selftest`.
Both APKs are signed with the debug key, so they install directly (enable "install unknown apps"); publish with your own key.
Local build: `scripts/fetch_clang_toolchain.sh && scripts/fetch_wamr.sh && gradle assembleDebug`.

## Limits
* Programs run on an interpreter: slower than native. First C/C++ compile takes several seconds (the compiler is a
  ~100 MB WebAssembly module); it is unloaded after 2 minutes idle. Heavy C++ needs RAM.
* C++ exceptions/RTTI/threads, sockets and `fork/exec/system()` are unsupported. Python: no `subprocess`;
  native-extension packages (numpy…) can be bundled at build time with Chaquopy's `pip { install("numpy") }`
  in `app/build.gradle.kts` (needs internet when building), not imported at run time.
* The SQL dialect is SQLite's (e.g. `AUTOINCREMENT`), not MySQL's.
* For C/C++ the auto-focus of the input bar is a heuristic (program quiet while running), since stdin reads inside the
  interpreter can't be observed; for Python it is exact.
