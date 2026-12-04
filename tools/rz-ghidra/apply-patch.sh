#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PATCH_FILE="$ROOT_DIR/tools/rz-ghidra/patches/0001-selective-sleigh-processors.patch"

RZ_GHIDRA_TAG="v0.9.0"
EXPECTED_GHIDRA_SUBMODULE="3e5d774389b3c4ff1c089ddf822f071c10f548a8"
UPSTREAM_URL="https://github.com/rizinorg/rz-ghidra.git"

if [[ ! -f "$PATCH_FILE" ]]; then
  echo "ERROR: patch file not found: $PATCH_FILE" >&2
  exit 1
fi

WORK_DIR="${RZ_GHIDRA_WORK_DIR:-$(mktemp -d "${TMPDIR:-/tmp}/porter-rz-ghidra.XXXXXX")}"

if [[ -e "$WORK_DIR" && -n "${RZ_GHIDRA_WORK_DIR:-}" ]]; then
  echo "ERROR: RZ_GHIDRA_WORK_DIR already exists; refusing to overwrite it: $WORK_DIR" >&2
  exit 1
fi

mkdir -p "$(dirname "$WORK_DIR")"

echo "=== Cloning pinned upstream source ==="
git clone --quiet --depth 1 --branch "$RZ_GHIDRA_TAG" "$UPSTREAM_URL" "$WORK_DIR"

ACTUAL_TAG="$(git -C "$WORK_DIR" describe --tags --exact-match)"
if [[ "$ACTUAL_TAG" != "$RZ_GHIDRA_TAG" ]]; then
  echo "ERROR: expected $RZ_GHIDRA_TAG, got $ACTUAL_TAG" >&2
  exit 1
fi

ACTUAL_SUBMODULE="$(git -C "$WORK_DIR" ls-tree HEAD ghidra/ghidra | awk '{print $3}')"
if [[ "$ACTUAL_SUBMODULE" != "$EXPECTED_GHIDRA_SUBMODULE" ]]; then
  echo "ERROR: unexpected Ghidra submodule commit: $ACTUAL_SUBMODULE" >&2
  exit 1
fi

echo "=== Checking patch applicability ==="
git -C "$WORK_DIR" apply --check "$PATCH_FILE"

echo "=== Applying Porter Studio patch ==="
git -C "$WORK_DIR" apply "$PATCH_FILE"

echo "=== Verifying patched source ==="
grep -Fq 'get_filename_component(sleigh_name "${slaspec_file}" NAME_WLE)' "$WORK_DIR/ghidra/CMakeLists.txt"
grep -Fq 'ProtoModel *proto = fcn->cc ? arch->protoModelFromRizinCC(fcn->cc) : arch->defaultfp;' "$WORK_DIR/src/RizinScope.cpp"
grep -Fq 'const bool isImported = fcn->type == RZ_ANALYSIS_FCN_TYPE_IMP ||' "$WORK_DIR/src/RizinScope.cpp"
grep -Fq 'strncmp(fcn->name, "sym.imp."' "$WORK_DIR/src/RizinScope.cpp"
git -C "$WORK_DIR" diff --check

echo "=== Patch integration successful ==="
echo "rz-ghidra tag: $ACTUAL_TAG"
echo "Ghidra submodule pin: $ACTUAL_SUBMODULE"
echo "Patched source directory: $WORK_DIR"
