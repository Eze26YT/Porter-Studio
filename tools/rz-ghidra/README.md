# Selective rz-ghidra Sleigh build patch

This patch is maintained by Porter Studio for the upstream `rizinorg/rz-ghidra`
source tree. It does not modify Ghidra's decompiler or Sleigh language loader.

## Pinned source

- Rizin tag: `v0.9.1`, commit `c3a90e9226d977f58f4e9c75f78fa6b07afe13c7`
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

The lightweight GitHub Actions workflow
(`.github/workflows/rz-ghidra-patch.yml`) checks patch applicability without
performing a full native build.

## Native Linux build workflow

The separate workflow
(`.github/workflows/rz-ghidra-build.yml`) performs a full native Linux build:

1. Builds and installs the shared Rizin 0.9.1 SDK from its pinned commit, using
   Rizin's pinned Capstone 5 Meson subproject rather than Ubuntu 24.04's older
   system Capstone 4 package.
2. Applies the Porter patch to rz-ghidra v0.9.0 and fetches the pinned Ghidra
   submodule and its nested submodules.
3. Compiles the selected Sleigh language specifications and `core_ghidra`.
4. Installs the plugin and language catalog into a staging directory.
5. Checks shared-library dependencies and loads the plugin in the Rizin CLI.
6. Uploads the staged result as a GitHub Actions artifact for 14 days.

The artifact is explicitly **Linux x86-64**, because the workflow uses
`ubuntu-24.04`. It is a CI build and load test, not an Android ARM64 binary.
The workflow runs for relevant pushes and pull requests and can also be
started manually. Because the repository default branch is `main`, a small
manual launcher lives at `.github/workflows/rz-ghidra-launcher.yml` on `main`.
It calls this reusable workflow from `feature/porting-orchestrator-foundation`,
so the **Run workflow** button is available from the default branch.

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
- The Linux workflow proves that the pinned source can be built and loaded on
  Linux x86-64. It does not solve the separate requirement to build Rizin and
  the plugin for the Android ARM64 ABI or connect the plugin to the Android app.
- The workflow does not build the standalone Ghidra Headless worker image used
  by the separate backend runner.
- Running the workflow does not compile or install anything on the device.


## Temporary stack-variable diagnostics (0.3.6)

The ARM64 build applies `patches/0002-stack-variable-diagnostics.patch` after initializing the pinned Ghidra submodule. It adds temporary warning records to the decompiler output:

- `PORTER_DIAG_IMPORT`: each Rizin variable imported into the Ghidra scope, including address, size, argument status, type-lock status, category, and datatype.
- `PORTER_DIAG_UNMAP`: each stack range Ghidra attempts to mark as unmapped.
- `PORTER_DIAG_OVERLAP`: each imported symbol overlapping that range, including flags, category, and whether the type is locked.

These records are diagnostic only; they do not change variable mapping decisions. They intentionally appear in the pseudocode warning output and should be removed after the cause is identified.
