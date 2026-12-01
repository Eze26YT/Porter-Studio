#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROOT_REPOSITORY="https://github.com/berilevi/proot-static.git"
PROOT_COMMIT="6f8ebfd8e24887dfba64c3f2d7d5fe9dc059b60e"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-${NDK:-}}}"
API="${ANDROID_API_LEVEL:-23}"
BUILD_ROOT="${PROOT_BUILD_ROOT:-${RUNNER_TEMP:-/tmp}/porter-proot-build}"
SOURCE_DIR="$BUILD_ROOT/source"
ARTIFACT_DIR="$BUILD_ROOT/artifacts"
JNI_DIR="$ROOT_DIR/app/build/generated/porterProbeJniLibs/arm64-v8a"

if [[ -z "$NDK" || ! -d "$NDK" ]]; then
  echo "Android NDK directory is required (ANDROID_NDK_HOME)." >&2
  exit 1
fi

rm -rf "$SOURCE_DIR" "$ARTIFACT_DIR"
mkdir -p "$BUILD_ROOT" "$ARTIFACT_DIR" "$JNI_DIR"

git clone --filter=blob:none "$PROOT_REPOSITORY" "$SOURCE_DIR"
git -C "$SOURCE_DIR" checkout --detach "$PROOT_COMMIT"
ACTUAL_COMMIT="$(git -C "$SOURCE_DIR" rev-parse HEAD)"
if [[ "$ACTUAL_COMMIT" != "$PROOT_COMMIT" ]]; then
  echo "Unexpected PRoot source revision: $ACTUAL_COMMIT" >&2
  exit 1
fi

(
  cd "$SOURCE_DIR"
  NDK="$NDK" API="$API" OUT="$BUILD_ROOT/out" \
    REPO_ARTIFACT_DIR="$ARTIFACT_DIR" \
    bash tools/build-static-aarch64.sh
)

for artifact in proot loader; do
  if [[ ! -s "$ARTIFACT_DIR/$artifact" ]]; then
    echo "Missing PRoot build artifact: $artifact" >&2
    exit 1
  fi
done

install -m 0755 "$ARTIFACT_DIR/proot" "$JNI_DIR/libporter_proot.so"
install -m 0755 "$ARTIFACT_DIR/loader" "$JNI_DIR/libporter_proot_loader.so"
if [[ -s "$ARTIFACT_DIR/loader32" ]]; then
  install -m 0755 "$ARTIFACT_DIR/loader32" "$JNI_DIR/libporter_proot_loader32.so"
fi

echo "PORTER_PROOT_BUILD_OK"
echo "source=$PROOT_REPOSITORY"
echo "commit=$ACTUAL_COMMIT"
echo "android_api=$API"
echo "ndk=$NDK"
sha256sum "$JNI_DIR"/libporter_proot*.so
