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


### Etapa 2B — ejecutar un ELF ARM64 desde almacenamiento privado

Compilar con Android NDK un ejecutable mínimo para ARM64, empaquetarlo como asset, copiarlo al directorio privado de Porter Studio y probar `execve()`. Registrar si el sistema permite ejecutarlo, el error del sistema cuando no, stdout y código de salida. Esta prueba separa la capacidad de ejecutar comandos del sistema Android de la capacidad de ejecutar binarios propios desde `filesDir`. Un resultado positivo solo valida ELF Android/Bionic; no demuestra que un ELF Linux/glibc pueda ejecutarse.

### Etapa 3 — validar PRoot sin rootfs completo

Compilar o adaptar una versión de PRoot para Android/Bionic y probarla primero con un entorno mínimo y descartable. Comprobar ejecución del propio PRoot, interceptores ptrace, llamadas al sistema, señales, rutas, permisos y acceso al almacenamiento privado. No descargar una distribución completa hasta que una prueba mínima funcione en el dispositivo. Si no puede ejecutarse desde el sandbox, investigar una implementación Android/Bionic alternativa sin prometer compatibilidad glibc.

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
