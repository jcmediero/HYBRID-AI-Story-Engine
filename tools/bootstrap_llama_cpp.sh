#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/android-app/app/src/main/cpp/llama.cpp"
REPO="https://github.com/ggml-org/llama.cpp.git"
COMMIT="1579b02545274244eb159d204218d8dfab37baf0"

if ! command -v git >/dev/null 2>&1; then
  echo "ERROR: Git is required." >&2
  exit 1
fi

if [[ -d "$DEST/.git" ]]; then
  git -C "$DEST" fetch --depth 1 origin "$COMMIT"
  git -C "$DEST" checkout --detach "$COMMIT"
else
  if [[ -e "$DEST" ]]; then
    echo "ERROR: $DEST exists but is not a Git checkout. Move it away first." >&2
    exit 1
  fi
  mkdir -p "$(dirname "$DEST")"
  git clone --filter=blob:none --no-checkout "$REPO" "$DEST"
  git -C "$DEST" fetch --depth 1 origin "$COMMIT"
  git -C "$DEST" checkout --detach "$COMMIT"
fi

ACTUAL="$(git -C "$DEST" rev-parse HEAD)"
if [[ "$ACTUAL" != "$COMMIT" ]]; then
  echo "ERROR: llama.cpp revision mismatch: $ACTUAL" >&2
  exit 1
fi

if [[ ! -f "$DEST/CMakeLists.txt" || ! -f "$DEST/include/llama.h" ]]; then
  echo "ERROR: llama.cpp checkout is incomplete." >&2
  exit 1
fi

echo "llama.cpp ready at $ACTUAL"
echo "Next: open android-app in Android Studio and build :app:assembleDebug."
