# Runner contract

The runner is a separate, disposable execution environment. It is not part of the Android APK and must not run inside the API process.

## Required behavior

- Claim one queued job using a short-lived, job-scoped credential.
- Download only the input object assigned to that job.
- Verify the server-recorded SHA-256 before inspecting it.
- Create a fresh unprivileged workspace and enforce CPU, memory, disk, process-count, and wall-clock limits.
- Resolve requested steps through a server-owned allowlist. Never interpret client-provided strings as commands, paths, container images, or package names.
- Emit ordered, authenticated events and periodic heartbeats.
- Upload outputs to the job-scoped output location.
- Report an artifact only after file-type, size, hash, package metadata, and install/test validation.
- Clean the workspace on success, failure, timeout, or cancellation.

## First runner milestone

The first runner should be metadata-only: identify file signatures, architecture, archive entry paths, and dependency hints without executing the uploaded program. It must reject path traversal, symlinks escaping the workspace, oversized expanded archives, nested archive bombs, and unsupported formats.

## Engine adapters

Each adapter must declare supported input formats, host OS/architecture, required licenses, resource limits, network needs, output contract, and tests. Ghidra, Binary Ninja, XenonRecomp, x64dbg, RenderDoc, Box86/Box64, Wine/Proton, QEMU, and Android SDK/NDK are not interchangeable and must not be blindly invoked as one generic pipeline.

## First connected runner milestone (Ghidra only)

The API now accepts a job as `QUEUED` only when its submitted plan includes
`static-analysis` and the detected format is ELF or PE. Unsupported routes remain
`BLOCKED`. The worker is a separate process that polls the shared SQLite database,
claims one job atomically, and invokes the pinned Docker image:

```sh
cd backend
export PORTER_DATA_DIR=./var
python -m app.runner_worker
```

Before starting it, build the worker image from the repository root:

```sh
docker build -f backend/runner/ghidra/Dockerfile -t porter-ghidra-worker:12.2-pinned .
```

The worker host needs Docker Engine, access to the private backend data directory,
and a separate unprivileged OS account. The API and runner must share that storage
for this SQLite prototype. Do not expose the Docker socket to the API container.
The job is marked `NEEDS_INPUT` after static analysis, not `COMPLETED`: Ghidra
does not port the file or build an APK. A private owner-scoped report endpoint
(`GET /v1/jobs/{job_id}/report`) returns the JSON report after analysis.
