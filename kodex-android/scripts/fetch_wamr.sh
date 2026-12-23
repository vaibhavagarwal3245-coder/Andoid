#!/bin/bash
# Fetches the WAMR source (built by CMake from app/src/main/cpp/CMakeLists.txt).
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/deps.env
DEST="third_party/wamr"
if [ -f "$DEST/build-scripts/runtime_lib.cmake" ] && [ "$(cat "$DEST/.version" 2>/dev/null)" = "$WAMR_TAG" ]; then
  echo "WAMR ${WAMR_TAG} already present."; exit 0
fi
rm -rf "$DEST"
git clone --depth 1 --branch "$WAMR_TAG" https://github.com/bytecodealliance/wasm-micro-runtime.git "$DEST"
echo "WAMR commit: $(git -C "$DEST" rev-parse HEAD)"
[ -d "$DEST/core/shared/platform/android" ] || { echo "error: WAMR has no android platform in this release"; exit 1; }
echo "$WAMR_TAG" > "$DEST/.version"
rm -rf "$DEST/.git"
