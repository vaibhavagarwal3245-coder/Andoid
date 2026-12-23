#!/bin/bash
# Fetches the YoWASP Clang/LLD (WebAssembly) npm package into the APK's assets.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/deps.env

DEST="app/src/main/assets/toolchain/clang"
if [ -f "$DEST/gen/bundle.js" ] && [ "$(cat "$DEST/.version" 2>/dev/null)" = "$YOWASP_CLANG_VERSION" ]; then
  echo "@yowasp/clang ${YOWASP_CLANG_VERSION} already present."; exit 0
fi
WORK="build/clang-npm"
rm -rf "$WORK" "$DEST" && mkdir -p "$WORK" "$DEST"
( cd "$WORK" && npm pack "@yowasp/clang@${YOWASP_CLANG_VERSION}" --silent )
TARBALL=$(ls "$WORK"/*.tgz | head -n1)
echo "sha256: $(sha256sum "$TARBALL" | awk '{print $1}')"
tar -xzf "$TARBALL" -C "$WORK"
[ -d "$WORK/package/gen" ] || { echo "error: package/gen missing in the npm tarball"; exit 1; }
cp -R "$WORK/package/gen" "$DEST/gen"
cp "$WORK/package/LICENSE.txt" "$DEST/" 2>/dev/null || true
cp "$WORK/package/package.json" "$DEST/"
echo "$YOWASP_CLANG_VERSION" > "$DEST/.version"
[ -f "$DEST/gen/bundle.js" ] || { echo "error: gen/bundle.js missing"; exit 1; }
# Android's asset packer silently skips files/folders starting with '.' or '_' - fail loudly instead.
BAD=$(find "$DEST/gen" \( -name '.*' -o -name '_*' \) | head -5)
[ -z "$BAD" ] || { echo "error: asset names that Android would skip: $BAD"; exit 1; }
du -sh "$DEST"; ls -la "$DEST/gen" | head -20
