# Auditoría de integración de motores

Fecha: 2026-11-30
Rama auditada: `feature/porting-orchestrator-foundation`

## Resultado ejecutivo

Los siete motores solicitados aparecen en el catálogo y en el planificador, pero **ninguno de los siete está conectado actualmente al endpoint de trabajos del backend como adaptador ejecutable**. El catálogo y los perfiles de GitHub Actions no equivalen a una integración en tiempo de ejecución.

| Motor | Estado comprobado en este repositorio | Trabajo necesario |
|---|---|---|
| Ghidra | Solo ficha del catálogo. No se instala en los workflows actuales. | Provisionar Ghidra y Java compatible; crear adaptador headless que importe el archivo, ejecute análisis y recoja resultados. |
| Binary Ninja | Solo ficha del catálogo. No hay binario ni licencia configurados. | Integración opcional con licencia válida; validar edición/API headless. No incluir claves en el APK ni en Git. |
| XenonRecomp | El perfil `xbox360` instala dependencias CMake/Clang, pero el propio workflow dice que todavía no compila XenonRecomp. | Fijar una revisión upstream, compilar con la versión de Clang requerida, probar XEX de prueba y recoger el C++ generado. Después hace falta runtime Xbox 360 y adaptación de APIs. |
| x64dbg | Solo ficha del catálogo; el workflow actual corre en Ubuntu. | Runner Windows aislado. Automatizar depuración solo con política explícita, límites y binario de prueba; no puede ejecutarse como herramienta Linux. |
| RenderDoc | Solo ficha del catálogo; no se instala en el workflow actual. | Provisionar la versión adecuada en host compatible y diseñar captura/replay con API gráfica compatible. Es diagnóstico, no conversor. |
| Box86 / Box64 | Solo ficha del catálogo; no hay compilación ni bundle Android integrado. | Construir y empaquetar para ABI/entorno Android concreto, resolver bibliotecas y probar binarios de prueba. Box86 cubre x86 de 32 bits; Box64 cubre x86-64. |
| Wine / Proton | Solo fichas del catálogo; el perfil `compatibility` instala QEMU user, no Wine ni Proton. | Crear un runtime Linux/Android aislado con traducción x86/x64, bibliotecas, gráficos, audio, entrada y prefijos. Proton añade componentes y requisitos específicos de juegos. |

## Hallazgos en archivos existentes

- `PortingToolRegistry.kt` es un catálogo descriptivo. Su comentario aclara que no instala ni ejecuta los motores.
- `ToolManagerDialog.kt` muestra fichas y perfiles para copiar. El propio texto indica que la app no puede iniciar los perfiles automáticamente.
- `porting-tool-runner.yml` solo se ejecuta manualmente con `workflow_dispatch`. El perfil `reverse_engineering` instala utilidades genéricas, JADX y Apktool; no Ghidra ni Binary Ninja. El perfil `compatibility` instala QEMU user; no Box86, Box64, Wine o Proton. El perfil `xbox360` instala dependencias, pero no compila XenonRecomp. No hay perfil x64dbg/Windows ni RenderDoc.
- `qemu-android-arm64.yml` es un workflow separado para construir un paquete QEMU Android ARM64. No integra los otros motores.
- `backend/app/main.py` persiste los trabajos como `BLOCKED`. No existe cola de trabajos ni runner conectado. Por tanto, pulsar PORTEAR todavía no ejecuta ninguno de estos programas.

## Restricciones técnicas importantes

- Ghidra actual requiere un JDK reciente; el workflow existente instala Java 17, por lo que no debe asumirse que esa instalación sirve para la versión actual de Ghidra.
- Binary Ninja requiere una licencia apropiada para automatización comercial/headless. Su API pública no significa que el producto comercial pueda redistribuirse libremente.
- x64dbg es un depurador Windows x86/x64; requiere un worker Windows.
- XenonRecomp se limita a ejecutables Xbox 360 compatibles. Generar C++ no proporciona por sí solo el runtime de consola ni garantiza que el juego funcione.
- Box86/Box64 traducen programas Linux x86/x86-64 en hosts ARM compatibles. No convierten un PE de Windows por sí solos: Wine/Proton y sus dependencias forman otra capa.
- RenderDoc captura/analiza gráficos en APIs y entornos compatibles; no convierte un juego automáticamente.

## Orden de integración recomendado

1. Crear adaptadores de servidor con interfaz común: detección de requisitos, disponibilidad/versionado, ejecución limitada, logs y artefactos.
2. Integrar Ghidra headless primero (herramienta abierta) y probar con fixtures benignos.
3. Integrar XenonRecomp en un worker Linux dedicado para XEX, con build reproducible y pruebas sintéticas.
4. Preparar un worker Windows separado para x64dbg y un entorno controlado de depuración.
5. Añadir RenderDoc como etapa de diagnóstico gráfico opcional.
6. Añadir Box64/Box86 y luego Wine/Proton como runtime de compatibilidad Android/Linux, con pruebas de ABI y GPU.
7. Añadir Binary Ninja como adaptador opcional activado únicamente cuando el administrador configure una licencia válida.

## Criterio de aceptación

Un motor solo puede mostrarse como **integrado** cuando exista un adaptador que lo invoque desde un job autenticado, reporte versión y estado real, tenga pruebas automatizadas con archivos de prueba no peligrosos y devuelva logs/artefactos verificables. La mera instalación en un runner o la presencia de una ficha no cumple este criterio.

No se subieron binarios de terceros, licencias, claves ni archivos de juegos. Esta auditoría no ejecuta archivos aportados por usuarios.
