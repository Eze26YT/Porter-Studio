# PORTER STUDIO
PC to Android Intelligent Porting Suite

Android-native toolkit for inspecting desktop and legacy software and preparing realistic porting plans.

## Current capabilities
- Select local files through Android's system file picker.
- Recognize common signatures: Windows PE (EXE/DLL), ELF, SWF, ISO 9660, APK, JAR, ZIP, RAR, 7Z, CAB and DEX.
- Detect PE and ELF CPU architecture when possible.
- Produce a Spanish diagnostic report with a suggested porting route and limitations.
- Build a debug APK automatically with GitHub Actions.

## Important
A file analyzer is not a universal converter. A real Android port may require source code, compatible libraries, replacement APIs, a suitable runtime, and permission to redistribute the original software.

## Build
Push to main or run Build Android APK in Actions. Download the PORTER-STUDIO-debug-apk artifact.

Package: com.ezequiel.porterstudio. Minimum Android: API 23. Language: Kotlin.
Never commit passwords, signing keys, API tokens, private files, or copyrighted game/program assets. This repository is public.
