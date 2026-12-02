# Selective rz-ghidra Sleigh build patch

This patch is maintained by Porter Studio for the upstream `rizinorg/rz-ghidra`
source tree. It does not modify Ghidra's decompiler or Sleigh language loader.

## Pinned source

- rz-ghidra tag: `v0.9.0` (compatible with Rizin 0.9.x)
- Ghidra submodule commit: `3e5d774389b3c4ff1c089ddf822f071c10f548a8`
- Patch target: `ghidra/CMakeLists.txt`

## Default processor families

`AARCH64;ARM;x86;MIPS;RISCV;PowerPC;Dalvik;JVM`

The selection includes ARM/AArch64, PC x86/x64, MIPS, RISC-V,
PowerPC, Android Dalvik/DEX and JVM bytecode. It intentionally excludes
unselected processor families from both Sleigh compilation and the installed
language metadata.

Override the list at CMake configure time, for example:

```sh
cmake -S . -B build \
  -DRZ_GHIDRA_PROCESSORS="AARCH64;ARM;x86;MIPS;RISCV;PowerPC;Dalvik;JVM" \
  -DBUILD_SLASPECS=ON \
  -DBUILD_SLEIGH_PLUGIN=OFF \
  -DBUILD_CUTTER_PLUGIN=OFF \
  -DBUILD_DECOMPILE_EXECUTABLE=OFF \
  -DBUILD_DECOMPILE_CLI_EXECUTABLE=OFF
```

The patch recursively gathers `.slaspec`, `.cspec`, `.ldefs` and
`.pspec` files from only the selected processor directories. It rejects
unknown directories, empty selections, and filename collisions because
rz-ghidra installs this metadata into one shared directory.

## Important boundaries

- `BUILD_SLEIGH_PLUGIN=OFF` skips the separate Sleigh assembly/analysis
  plugins; it does **not** remove the Sleigh implementation used internally
  by `core_ghidra`.
- `BUILD_SLASPECS=ON` remains required for the selected language catalog.
- This patch only narrows the architecture catalog. It does not solve the
  separate requirement to build Rizin as a shared library/SDK compatible with
  the Android plugin ABI.
- No compilation or device installation is performed by adding this patch.
