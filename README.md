# PORTER STUDIO
PC to Android Intelligent Porting Suite

Android-native toolkit for inspecting desktop and legacy software and preparing realistic porting plans.

## Current capabilities
- Select local files through Android's system file picker.
- Recognize common signatures: Windows PE (EXE/DLL), ELF, SWF, ISO 9660, APK, JAR, ZIP, RAR, 7Z, CAB and DEX.
- Detect PE and ELF CPU architecture when possible.
- Produce a Spanish diagnostic report with a suggested porting route and limitations.
- Inspect ISO 9660 images by reading directory metadata directly, without extracting the entire image; list candidate executables and identify clues such as Xbox 360 XEX or Windows EXE/DLL.
- Build a debug APK automatically with GitHub Actions.

## Automatic porting architecture

The first Porting Orchestrator foundation lives in `app/src/main/java/com/ezequiel/porterstudio/PortingOrchestrator.kt`.

- Builds a route from the detected file format and architecture.
- Selects relevant engines instead of running every tool for every file.
- Models job states and individual step states.
- Calculates progress only from steps explicitly reported as completed by an execution runner.
- Records platform, license, and compatibility constraints before a job can be considered executable.

After the local file analysis, the main screen exposes a single **PORTEAR** action. It builds and displays the automatic route and job identifier. It explicitly reports that execution has not started until the authenticated cloud runner is connected.

The planner is not an execution backend. Cloud dispatch, authenticated job submission, persistent background execution, engine adapters, APK packaging, and device/emulator testing still need to be implemented and verified. The app must not display a successful port or a completed percentage until those operations actually finish.

## Backend API milestone

An initial FastAPI backend now lives in [`backend/`](backend/README.md). It validates OIDC access tokens, accepts streamed uploads with size and SHA-256 checks, stores upload/job metadata in SQLite for development, and exposes owner-scoped job status, events, and cancellation. Jobs intentionally remain `BLOCKED` until the isolated runner is connected; this milestone does not execute uploaded programs or generate APKs. See the backend README for local setup and required deployment hardening.

## Remote backend roadmap

The provider-neutral backend and isolated-runner architecture is documented in [`docs/REMOTE_BACKEND_IMPLEMENTATION_PLAN.md`](docs/REMOTE_BACKEND_IMPLEMENTATION_PLAN.md). The runner trust boundary and first metadata-only milestone are described in [`backend/runner/README.md`](backend/runner/README.md). These are implementation plans, not deployed services; no uploaded executable is run by the current app.

## Important
A file analyzer is not a universal converter. A real Android port may require source code, compatible libraries, replacement APIs, a suitable runtime, and permission to redistribute the original software.

## Build
Push to main or run Build Android APK in Actions. Download the PORTER-STUDIO-debug-apk artifact.

Package: com.ezequiel.porterstudio. Minimum Android: API 23. Language: Kotlin.
Never commit passwords, signing keys, API tokens, private files, or copyrighted game/program assets. This repository is public.
\n## Seamless engine experience\n\nThe Android interface presents porting as a single Porter Studio workflow. Internal analysis engines and isolated execution infrastructure are not exposed in progress messages or user-facing reports; engine names are normalized to general terms. The settings entry is labeled as the Porter Studio service, and job states are shown in Spanish. This is UI presentation only: the service still must be deployed and connected, and results are only reported as completed when the backend confirms completion.\n