#!/bin/bash
# Installs the DEBUG apk on the running emulator, starts the self-test and waits for the JSON report.
# Usage: scripts/run_emulator_selftest.sh <debug.apk> <output-dir> [timeout-seconds]
set -uo pipefail
APK="$1"; OUT="$2"; TIMEOUT="${3:-1800}"
PKG=com.atharv.kodex
mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
exec > >(tee "$OUT/selftest-script.log") 2>&1
adb wait-for-device
adb shell getprop ro.build.version.release; adb shell getprop ro.product.cpu.abi
adb install -r -t "$APK" || { echo "install failed"; exit 2; }
adb logcat -c || true
adb shell am start -n "$PKG/.MainActivity" --ez kodex_selftest true
START=$(date +%s); LAST=""
while true; do
  CUR=$(adb shell run-as "$PKG" cat files/selftest-progress.txt 2>/dev/null | tail -n1 | tr -d '\r')
  [ -n "$CUR" ] && [ "$CUR" != "$LAST" ] && { echo "[$(( $(date +%s) - START ))s] $CUR"; LAST="$CUR"; }
  adb shell run-as "$PKG" cat files/selftest.json > "$OUT/ATHARV-selftest.json" 2>/dev/null && [ -s "$OUT/ATHARV-selftest.json" ] && break
  if [ $(( $(date +%s) - START )) -gt "$TIMEOUT" ]; then echo "TIMEOUT after ${TIMEOUT}s"; break; fi
  if [ -z "$(adb shell pidof "$PKG" | tr -d '\r')" ]; then
    sleep 3
    adb shell run-as "$PKG" cat files/selftest.json > "$OUT/ATHARV-selftest.json" 2>/dev/null && [ -s "$OUT/ATHARV-selftest.json" ] && break
    echo "app is no longer running (crash?)"; break
  fi
  sleep 5
done
adb shell run-as "$PKG" cat files/selftest-progress.txt > "$OUT/progress.txt" 2>/dev/null || true
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
[ -s "$OUT/ATHARV-selftest.json" ] || { echo "NO REPORT PRODUCED: self-test did not complete"; rm -f "$OUT/ATHARV-selftest.json"; exit 1; }
python3 - "$OUT/ATHARV-selftest.json" <<'PY'
import json, sys
r = json.load(open(sys.argv[1]))
print("Device: %s Android %s (%s) | Python: %s | toolchain bundled: %s" % (r["device"], r["systemVersion"], r["abi"], (r["pythonVersion"] or "?").split()[0], r["toolchainBundled"]))
for t in r["results"]:
    print("%-5s %-20s %6.1fs" % ("PASS" if t["passed"] else "FAIL", t["name"], t["seconds"]))
    if not t["passed"]: print("      " + t["detail"].replace("\n", "\n      "))
print("SELF-TEST: %d passed, %d failed" % (r["passed"], r["failed"]))
sys.exit(1 if r["failed"] else 0)
PY
