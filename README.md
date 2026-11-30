# PORTER STUDIO
PC to Android Intelligent Porting Suite

Android-native toolkit for inspecting desktop and legacy software and preparing realistic porting plans.

## Current Android capabilities
- Select files using Android's system file picker.
- Recognize common signatures: Windows PE (EXE/DLL), ELF, SWF, ISO 9660, APK, JAR, ZIP, RAR, 7Z, CAB and DEX.
- Detect PE and ELF CPU architecture when possible.
- Produce Spanish diagnostics with a suggested porting route and limitations.
- Inspect ISO 9660 directory metadata and identify candidate executables.
- Show a native Porter Studio process card with progress states and friendly Spanish status labels.

## Ghidra reverse-engineering engine
The branch includes a pinned Ghidra 12.2 worker image and an isolated Docker runner integration. The analysis worker is not installed inside the Android APK; the app uses it through the Porter Studio service so the UI remains a single workflow.

The Ghidra post-analysis report currently aims to provide:
- executable format, language/architecture and compiler information;
- memory blocks, address ranges and read/write/execute flags;
- a bounded function inventory with entry addresses and signatures;
- decompiled C pseudocode samples for up to 10 functions;
- extracted strings and symbol inventory;
- input SHA-256 and diagnostic logs.

Ghidra performs static reverse engineering only. **It does not itself convert a Windows/Linux/game executable into an Android APK.** The report is intended to guide subsequent compatibility, recompilation, runtime, or adaptation engines.

## Automatic porting architecture
- Builds an execution route based on detected file format and architecture.
- Selects relevant tools rather than running every engine for every input.
- Models jobs and stages.
- Shows only progress confirmed by the service.
- Keeps engine implementation details out of the ordinary UI.

After local file analysis, the main screen presents one **PORTEAR** action. The remote service settings are kept under Porter Studio service configuration. The backend and runner must still be deployed and configured before remote analysis can run for real.

## Backend and deployment
The FastAPI API, isolated runner, Docker image, deployment scaffolding and tests are under `backend/`. The service supports authenticated uploads and job status/report retrieval. Ghidra analysis jobs can finish with `NEEDS_INPUT`: this means reverse engineering is complete, but Android adaptation and APK building remain future stages.

No production server is deployed by this repository. Public deployment requires a dedicated host, HTTPS, OIDC setup, storage/queue hardening and security review; the runner's Docker access is host-privileged and must not be exposed to arbitrary uploads on an untrusted host.

## Roadmap
1. Finish and validate Ghidra analysis/reporting and the remote job UX.
2. Deploy the service on a dedicated, secured server and test the Android client end-to-end.
3. Integrate other format-specific engines and compatibility runtimes.
4. Build/adapt Android outputs only where the source, runtime and platform requirements allow.
5. Add APK validation and real device/emulator tests before claiming a port succeeded.

## Build
GitHub Actions builds the debug APK. Download the `PORTER-STUDIO-debug-apk` artifact from the successful Android workflow.

Package: `com.ezequiel.porterstudio`. Minimum Android: API 23. Language: Kotlin.

Never commit passwords, signing keys, API tokens, private files, or copyrighted software assets.

## Reverse-engineering experience in Android

When a deployed Porter Studio service returns a Ghidra static-analysis report, the Android app displays a native progress card, a concise program summary, and a dedicated report explorer for metadata, function signatures and bounded decompiled C, strings, symbols, and memory-block permissions. Engine implementation details are presented as Porter Studio stages. This UI integration does not mean the remote service is deployed or that the analyzer builds an APK: Ghidra remains a static-analysis engine, and later adaptation/build stages must be implemented separately.
