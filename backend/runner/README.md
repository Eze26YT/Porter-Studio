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
