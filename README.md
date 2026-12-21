# Kodex for Android 1.6

Offline-first coding workspace on Android. Made by Atharv.

| Feature | Status |
|---------|--------|
| Python 3.12 | Embedded via Chaquopy (real CPython) |
| SQL | Native Android SQLite workspace |
| HTML | WebView live preview |
| Terminal | Coloured console + stdin input (auto-focus) |
| C / C++ | **Not included** in this Android build (keeps CI fast) |

## Layout

- Left: file explorer (create files/folders, open samples)
- Center: code editor
- Bottom: terminal (Run Python → type input when prompted)
- SQL workspace: storage icon in the top bar
- HTML preview: open an `.html` file and press Run (or the globe icon)

Sample files are created on first launch: `hello.py`, `demo.sql`, `index.html`.

## Build (GitHub Actions)

Push to `main` or run **Build Kodex Android APK**.

- Runner: `ubuntu-latest`
- Produces a **debug APK** artifact: `Kodex-android-APK`
- No self-test simulator step (fast path)

Install the APK on a device/emulator (enable unknown sources / use `adb install`).

## Local build

```bash
# needs JDK 17 + Android SDK
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Limits

- C and C++ (Clang → Wasm → WAMR) are iOS-only in Kodex for now
- Python: stdlib via Chaquopy; heavy native wheels are not bundled
- Debug APK is unsigned for sideload; release signing is left to you

## Version

`1.6` (build 16) — matches the iOS line where possible for Python / SQL / HTML.
