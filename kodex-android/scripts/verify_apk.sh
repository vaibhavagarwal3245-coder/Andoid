#!/bin/bash
# Verifies the structure of a built APK. Usage: scripts/verify_apk.sh <apk> [expected-version-name]
set -uo pipefail
APK="$1"; VERSION="${2:-1.0}"
FAILS=0
fail () { echo "APK CHECK FAILED: $*"; FAILS=$((FAILS+1)); }
ok () { echo "ok: $*"; }
unzip -tq "$APK" >/dev/null || { echo "APK CHECK FATAL: archive corrupt"; exit 1; }
LIST=$(unzip -l "$APK")
has () { echo "$LIST" | grep -q "$1"; }
has "AndroidManifest.xml" && ok "manifest" || fail "AndroidManifest.xml missing"
has "classes.dex" && ok "classes.dex" || fail "classes.dex missing"
for abi in arm64-v8a x86_64; do
  has "lib/$abi/libkodex_native.so" && ok "libkodex_native.so ($abi)" || fail "libkodex_native.so missing for $abi"
  has "lib/$abi/libpython3.12.so" && ok "libpython3.12.so ($abi)" || fail "Python runtime missing for $abi"
done
has "assets/toolchain/host.html" && has "assets/toolchain/host.js" && ok "toolchain host" || fail "toolchain host files missing"
has "assets/toolchain/clang/gen/bundle.js" && ok "clang bundle.js" || fail "clang bundle.js missing"
WASM=$(echo "$LIST" | grep -c '\.wasm$' || true)
[ "$WASM" -ge 1 ] && ok "$WASM wasm module(s)" || fail "no .wasm files in the APK"
has "assets/chaquopy" && ok "Python stdlib/app (chaquopy assets)" || fail "chaquopy assets missing"
has "res/mipmap-xxxhdpi" && ok "launcher icon layers" || fail "launcher icon missing"

AAPT2=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -n1)
if [ -n "$AAPT2" ]; then
  BADGE=$("$AAPT2" dump badging "$APK" 2>/dev/null)
  echo "$BADGE" | grep -q "package: name='com.atharv.kodex'" && ok "package com.atharv.kodex" || fail "wrong package name"
  echo "$BADGE" | grep -q "versionName='$VERSION'" && ok "version $VERSION" || fail "versionName is not $VERSION"
  echo "$BADGE" | grep -q "application-label:'Kodex'" && ok "label Kodex" || fail "app label is not Kodex"
  echo "$BADGE" | grep -q "launchable-activity" && ok "launchable activity" || fail "no launcher activity"

  # Allow the AndroidX-generated dynamic-receiver guard; reject anything else
  PERMS=$(echo "$BADGE" | grep '^uses-permission' || true)
  if [ -z "$PERMS" ]; then
    ok "no permissions (fully offline)"
  else
    EXTRA=$(echo "$PERMS" | grep -v "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" || true)
    if [ -z "$EXTRA" ]; then
      ok "no user permissions (AndroidX dynamic-receiver guard only)"
    else
      fail "unexpected permission: $(echo "$EXTRA" | head -2)"
    fi
  fi
else
  echo "note: aapt2 not found, badging checks skipped"
fi
ls -lh "$APK" | awk '{print "APK size: " $5}'
[ "$FAILS" -eq 0 ] || { echo "APK STRUCTURE CHECK FAILED: $FAILS problem(s)"; exit 1; }
echo "APK STRUCTURE OK"
