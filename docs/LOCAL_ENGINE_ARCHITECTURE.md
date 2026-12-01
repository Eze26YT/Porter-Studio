# Porter Studio — arquitectura del motor local

## Objetivo

Porter Studio debe ser una única aplicación Android. El usuario final no tendrá que instalar Termux, Ubuntu, una terminal ni otra aplicación para usar los motores que Porter Studio pueda integrar.

Los motores se administrarán desde el almacenamiento privado de Porter Studio, con versiones, comprobaciones de integridad, espacio requerido, estado y registros propios.

## Principio técnico

No asumir que un ejecutable Linux ARM64 convencional puede ejecutarse directamente en Android. Android usa Bionic, políticas SELinux y restricciones de ejecución distintas de una distribución Linux glibc. Tampoco asumir que PRoot funcionará dentro del sandbox de la aplicación sin validar ptrace, permisos y rendimiento.

Cada motor deberá superar una prueba real en el dispositivo antes de aparecer como integrado.

## Arquitectura objetivo

- **Interfaz Android:** selección de archivos, planes, progreso y resultados.
- **Local Engine Manager:** inventario, instalación, actualización, integridad y eliminación segura de motores.
- **Runtime Adapter:** contrato común para consultar disponibilidad, ejecutar una tarea, cancelar y recuperar logs.
- **App-private engine storage:** archivos y datos de los motores dentro del sandbox de Porter Studio.
- **Tool adapters:** Ghidra, LLVM/Clang, CMake/Ninja, QEMU y otros, cada uno con requisitos y capacidades declarados.
- **Porting Orchestrator:** selecciona y coordina herramientas; no marca una etapa como terminada hasta recibir un resultado comprobable.

## Etapas de implementación

### Etapa 0 — prueba de ejecución Android ARM64

Construir un ejecutable mínimo ARM64 con Android NDK y comprobar desde Porter Studio qué métodos de carga/ejecución permite realmente Android en el dispositivo objetivo. Registrar ruta, código de salida, stdout, stderr y restricciones. No incluir todavía Ghidra.

### Etapa 1 — administrador local

Crear un gestor de motores con directorios privados versionados, manifiesto, hashes SHA-256, espacio requerido, estados NOT_INSTALLED, INSTALLING, READY, BROKEN y UPDATE_AVAILABLE. La instalación debe ser atómica y conservar la versión anterior hasta validar la nueva.

### Etapa 2 — validar un runtime Linux

Antes de instalar una distribución o Ghidra, ejecutar desde la propia app una prueba acotada de `fork()` y `ptrace(PTRACE_ATTACH/PTRACE_DETACH)` sobre un proceso hijo creado por Porter Studio. Registrar si Android permite la operación y limpiar siempre el proceso de prueba.

Una prueba PTRACE positiva es solo un prerrequisito parcial: no demuestra que PRoot, sus interceptores, glibc, señales, namespaces ni un rootfs completo funcionen. La siguiente comprobación ejecuta `/system/bin/toybox true` mediante `fork()` + `execve()` y recupera el código de salida. Esto valida un proceso hijo del sistema Android, registra su código de salida y distingue un fallo de `execve()` de un resultado no exitoso del comando; no valida la ejecución desde el almacenamiento privado ni de ELF Linux/glibc. Si PTRACE o fork/exec están bloqueados, no descargar ni instalar un rootfs para intentar forzarlo; evaluar una alternativa Android/Bionic.

PRoot solo será aceptado si supera pruebas reales de compatibilidad con el sandbox Android, procesos, señales, almacenamiento y rendimiento. Evaluar también qué componentes deben compilarse específicamente para Android/Bionic.


### Etapa 2B — ejecutar ELF ARM64 desde almacenamiento de la app

**Resultado confirmado en Samsung Galaxy A16:** el ELF mínimo compilado con Android NDK se ejecutó desde `filesDir` con `execve()` bloqueado (`EACCES`, errno 13). El mismo tipo de ejecutable, empaquetado en el APK bajo `lib/arm64-v8a` y extraído por Android a `nativeLibraryDir`, sí se ejecutó correctamente: `PORTER_PRIVATE_EXEC_OK`, `exit_code=0`, con stdout `PORTER_PRIVATE_EXEC_BINARY_OK` y `runtime=Android NDK ARM64 executable`. JNI, PTRACE sobre un hijo y `fork()`/`execve()` de `/system/bin/toybox true` también dieron resultados positivos.

Conclusión limitada: el dispositivo permite ejecutar este ELF Android/Bionic desde `nativeLibraryDir`, pero no desde el directorio de archivos privados probado. Esto no demuestra que un ELF Linux/glibc, PRoot ni Ghidra puedan ejecutarse. No usar `nativeLibraryDir` como almacenamiento de motores descargados: la ubicación es administrada por Android y se debe validar por separado cualquier estrategia de instalación/actualización.

### Etapa 3 — validar PRoot sin rootfs completo

**Preparación de compilación completada:** se seleccionó el fork público `berilevi/proot-static`, que contiene PRoot con parches de Termux y un script de compilación estática para Android ARM64. Porter Studio lo fija al commit `6f8ebfd8e24887dfba64c3f2d7d5fe9dc059b60e`; el workflow de Android lo compila con el NDK 27.2.12479018 y API 29. El script de Porter copia el ejecutable y su loader a la carpeta generada `jniLibs/arm64-v8a`, para que Android los extraiga a `nativeLibraryDir`. En ejecución, la prueba pasa la ruta del loader mediante `PROOT_LOADER`.

La primera compilación en el dispositivo abortó al iniciar porque el segmento TLS del ejecutable tenía alineación 8; Bionic ARM64 exige 64. Se ajustó el target de compilación de Android API 23 a API 29, que usa la disposición TLS compatible del toolchain Android. El siguiente APK debe volver a validar el arranque; no se considera corregido hasta que la prueba física pase.\n\nLa pantalla de diagnóstico ejecutará `proot --version` desde `nativeLibraryDir` y mostrará salida y código de estado. **Esta prueba solo valida que el binario PRoot Android/Bionic arranca**; no demuestra todavía que PRoot pueda interceptar syscalls, iniciar un proceso invitado ni ejecutar un rootfs Linux/glibc.

Si el arranque funciona, el siguiente paso será un directorio raíz de prueba mínimo y un comando trivial, seguido de pruebas de interceptores ptrace, llamadas al sistema, señales, rutas, permisos y acceso al almacenamiento privado. No descargar una distribución completa ni Ghidra hasta superar esas pruebas. Si falla, registrar el error exacto y adaptar el build/runtime antes de avanzar.

#### Prueba 3A — comando Android dentro de PRoot

La siguiente prueba prepara un rootfs de laboratorio vacío dentro de `filesDir/proot-lab-rootfs`, crea el destino `/system/bin` y ejecuta:

```sh
proot -r <rootfs-de-laboratorio> -b /system:/system /system/bin/toybox true
```

El ejecutable y su loader siguen cargándose desde `nativeLibraryDir`; el rootfs de prueba no descarga ni instala archivos de terceros. Un resultado `PORTER_PROOT_COMMAND_OK` con código 0 confirma que PRoot pudo iniciar y supervisar un comando Android/Bionic a través de su mecanismo de interceptación en este escenario acotado. No demuestra compatibilidad con binarios Linux/glibc, una distribución completa, namespaces ni Ghidra. Si falla, conservar stdout/stderr y el estado exacto antes de ampliar el entorno.

Fuente de compilación: [berilevi/proot-static](https://github.com/berilevi/proot-static), commit fijado indicado arriba. PRoot está bajo GPL-2.0-or-later; revisar `docs/THIRD_PARTY_NOTICES.md` antes de distribuir APKs.

### Etapa 4 — Ghidra local

Reutilizar Ghidra 12.2, scripts y exportador ya probados en Ubuntu como referencia funcional. Antes de prometer integración, demostrar que su runtime Java y los binarios nativos del decompilador pueden ejecutarse en la arquitectura elegida. Si se requiere adaptar o recompilar componentes, documentarlo.

### Etapa 5 — herramientas y pipeline

Añadir tool adapters para LLVM/Clang, CMake/Ninja, QEMU y otros motores, uno por uno. El catálogo distinguirá claramente entre disponible, instalado, validado y ejecutable.

## Requisitos de seguridad y producto

- No ejecutar archivos seleccionados por el usuario sin validación y límites.
- No solicitar root ni permisos de otras aplicaciones.
- No depender de Termux, servicios cloud ni backend remoto para análisis local.
- No descargar ni instalar motores sin mostrar tamaño, origen, versión y hash verificable.
- No borrar una instalación funcional hasta validar la sustituta.
- Limitar CPU, memoria, tiempo de ejecución y almacenamiento; permitir cancelar trabajos.
- Mantener el backend/CI únicamente como herramientas de desarrollo y pruebas, no como requisito del producto final.

## Criterio de aceptación inicial

La primera prueba solo se considera exitosa cuando una compilación instalada en el Samsung Galaxy A16 ejecuta el pequeño binario ARM64 desde el flujo de Porter Studio y muestra su salida y código de salida. Esto no demuestra todavía que Ghidra o un rootfs Linux puedan ejecutarse.
