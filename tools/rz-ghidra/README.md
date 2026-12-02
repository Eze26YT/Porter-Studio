# Selective rz-ghidra Sleigh build patch

This patch is maintained by Porter Studio for the upstream `rizinorg/rz-ghidra`
source tree. It does not modify Ghidra's decompiler or Sleigh language loader.

## Pinned source

- rz-ghidra tag: `v0.9.0` (compatible with Rizin 0.9.x)
- Ghidra submodule commit: `3e5d774389b3c4ff1c089ddf822f071c10f548a8`
- Patch targets: `ghidra/CMakeLists.txt` and `src/RizinScope.cpp`

## Default processor families

`AARCH64;ARM;x86;MIPS;RISCV;PowerPC;Dalvik;JVM`

The selection includes ARM/AArch64, PC x86/x64, MIPS, RISC-V,
PowerPC, Android Dalvik/DEX and JVM bytecode. Override it with
`-DRZ_GHIDRA_PROCESSORS="AARCH64;ARM;..."`.

The patch compiles only selected `.slaspec` files and installs only their
`.ldefs`, `.pspec`, and `.cspec` metadata. It preserves the standard
`Ghidra/Processors/<family>/data/languages` directory hierarchy expected by
Ghidra's Sleigh directory scanner. It also rejects missing processor folders,
empty selections, and duplicate metadata or generated SLA basenames.

## Reproducible patch application

From the Porter Studio repository root, run:

```sh
bash tools/rz-ghidra/apply-patch.sh
```

The script clones the pinned upstream `v0.9.0` tag into a fresh temporary
directory, verifies the Ghidra submodule gitlink commit, checks that the patch
applies cleanly, applies it, and verifies both modified source locations.
It prints the resulting source directory. It refuses to overwrite a directory
provided through `RZ_GHIDRA_WORK_DIR`.

A separate GitHub Actions workflow
(`.github/workflows/rz-ghidra-patch.yml`) runs this patch-application check
for relevant pushes and pull requests, and can also be started manually.

This is source preparation and patch validation only. It does not build
Rizin, compile `core_ghidra`, package a native Android library, or connect
the plugin to the Android app yet.

## Suggested configure options

```sh
cmake -S . -B build \
  -DRZ_GHIDRA_PROCESSORS="AARCH64;ARM;x86;MIPS;RISCV;PowerPC;Dalvik;JVM" \
  -DBUILD_SLASPECS=ON \
  -DBUILD_SLEIGH_PLUGIN=OFF \
  -DBUILD_CUTTER_PLUGIN=OFF \
  -DBUILD_DECOMPILE_EXECUTABLE=OFF \
  -DBUILD_DECOMPILE_CLI_EXECUTABLE=OFF
```

## Important boundaries

- `BUILD_SLEIGH_PLUGIN=OFF` skips the separate Sleigh assembly/analysis
  plugins; it does not remove the Sleigh implementation used internally by
  `core_ghidra`.
- `BUILD_SLASPECS=ON` remains required for the selected language catalog.
- This patch only narrows the architecture catalog. It does not solve the
  separate requirement to build Rizin as a shared library/SDK compatible with
  the Android plugin ABI.
- Adding the patch does not compile or install anything on the device.
