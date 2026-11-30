# Ghidra Headless integration milestone

## Implemented in this branch

- A dedicated Python adapter invokes only Ghidra's `support/analyzeHeadless` executable using an argument array (no shell).
- It verifies that the input is a regular non-symlink file, enforces an input size limit, requires an empty separate output directory, applies bounded timeout/CPU settings, and records the input SHA-256.
- It writes a machine-readable `report.json`, stdout/stderr logs, Ghidra log path, and retains the Ghidra project directory.
- A worker Dockerfile requires a caller-supplied official release URL and SHA-256. It uses Java 25, runs as an unprivileged user, and does not bake a floating release into the image.
- Unit tests mock the Ghidra process and cover argument construction, symlink/size/output checks, and timeout handling.

## Not yet implemented

- No Ghidra distribution is downloaded or verified in CI yet; the exact official release archive and checksum must be pinned as build inputs.
- The image has not been built or run against a real PE/ELF sample in this milestone.
- No queue consumer, job-scoped worker authentication, event publisher, artifact upload, or API state transition is connected. Existing API jobs remain `BLOCKED`.
- The adapter currently preserves Ghidra's project and logs; structured function/import/export extraction is a follow-up.
- This stage is analysis only. It does not decompile into portable source, rebuild dependencies, or generate an APK.

## Acceptance criteria for declaring the engine integrated

1. Build the worker image from a pinned official Ghidra archive and verified SHA-256.
2. Run a benign, redistributable PE and ELF fixture in a disposable isolated container.
3. Verify report, project, logs, process exit status, resource limits, and cleanup on success/failure/timeout.
4. Connect a queue consumer using job-scoped credentials and server-owned engine selection.
5. Publish ordered runner events and store outputs under job-scoped private artifact storage.
6. Confirm end-to-end behavior from Android: a real job starts, advances only on runner events, and exposes the analysis report.

Until all criteria pass, the engine must be described as an adapter implementation in development, not a production-connected Ghidra service.
