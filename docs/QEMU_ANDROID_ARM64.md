# QEMU para Porter Studio (Android ARM64)

## Estado

La app actualmente inspecciona ELF y prepara perfiles. Todavía no ejecuta binarios con QEMU.

Esta etapa añade una compilación experimental del motor **QEMU linux-user** para Android ARM64. El objetivo inicial es obtener los emuladores de usuario (x86_64, i386, ARM, AArch64, MIPS, PowerPC y RISC-V) como paquete Android/Termux; no es una máquina virtual completa y no incluye un rootfs Linux invitado.

## Compilación

En GitHub Actions, ejecutar manualmente:

- Workflow: **Build QEMU Android ARM64 (experimental)**
- Acción: **Run workflow**

El workflow usa el sistema de paquetes de Termux y una receta comunitaria adaptada a Android. La compilación está separada del APK principal para que los fallos de dependencias o parches no rompan la app.

Si termina correctamente, descarga el artefacto:

`porter-studio-qemu-android-arm64-deb`

## Avisos técnicos

- Esta compilación es experimental y depende de parches comunitarios; hay que revisar y validar su procedencia antes de distribuirla.
- El paquete generado no debe instalarse directamente en el teléfono ni copiarse todavía al APK.
- Antes de integrarlo, hay que inspeccionar el paquete, identificar todas sus bibliotecas compartidas, comprobar la ABI y el API mínimo, y ejecutar pruebas de humo en Android ARM64.
- QEMU linux-user requiere un entorno de bibliotecas invitadas (rootfs) y un cargador compatible para ejecutar programas Linux de otras arquitecturas.
- Android usa Bionic, mientras que muchas aplicaciones Linux esperan glibc. La emulación de CPU por sí sola no resuelve esa diferencia.
- No se debe ejecutar software no confiable sin aislamiento, límites de recursos y controles de acceso.

## Próximo hito

Validar el paquete ARM64 y sus dependencias; después diseñar el empaquetado privado dentro del directorio de datos de Porter Studio y la consola de ejecución. No se redirigirá al usuario a páginas externas.
