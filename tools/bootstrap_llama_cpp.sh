#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/android-app/app/src/main/cpp/llama.cpp"
REPO="https://github.com/ggml-org/llama.cpp.git"
TAG="v1.1.1"
COMMIT="1579b02545274244eb159d204218d8dfab37baf0"

if ! command -v git >/dev/null 2>&1; then
  echo "ERROR: Git is required." >&2
  exit 1
fi

mkdir -p "$(dirname "$DEST")"
if [[ -e "$DEST" ]]; then
  rm -rf "$DEST"
fi

# Clone the immutable release tag, then verify its exact commit. Fetching an
# unadvertised raw SHA can be rejected by some Git transports.
git clone --depth 1 --branch "$TAG" "$REPO" "$DEST"

ACTUAL="$(git -C "$DEST" rev-parse HEAD)"
if [[ "$ACTUAL" != "$COMMIT" ]]; then
  echo "ERROR: llama.cpp revision mismatch: expected $COMMIT, got $ACTUAL" >&2
  exit 1
fi

if [[ ! -f "$DEST/CMakeLists.txt" || ! -f "$DEST/include/llama.h" ]]; then
  echo "ERROR: llama.cpp checkout is incomplete." >&2
  exit 1
fi

# Apply the minimal, runtime-dispatched Android I8MM backend variant set.
git -C "$DEST" apply "$ROOT/tools/patches/llama-cpp-android-i8mm-only.patch"
git -C "$DEST" diff --check
if ! grep -q "ggml_add_cpu_backend_variant(android_armv8.6_1" "$DEST/ggml/src/CMakeLists.txt"; then
  echo "ERROR: Android I8MM backend patch was not applied." >&2
  exit 1
fi

echo "llama.cpp $TAG ready at $ACTUAL"
echo "Next: open android-app in Android Studio and build :app:assembleDebug."
