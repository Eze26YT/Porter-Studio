package com.ezequiel.porterstudio

/**
 * Tool catalog for Porter Studio's porting pipeline.
 * Availability describes the current integration state, not a promise that a
 * binary is installed. A catalog entry is never an executable adapter.
 */
internal enum class ToolMode { PORT, COMPATIBILITY, ANALYSIS, ASSET, BUILD }
internal enum class ToolAvailability { ANDROID_LOCAL, CLOUD_RUNNER, EXTERNAL_APP, MANUAL }

internal data class PortingTool(
    val name: String,
    val purpose: String,
    val mode: ToolMode,
    val availability: ToolAvailability,
    val platforms: String,
    val notes: String
)

internal object PortingToolRegistry {
    val tools: List<PortingTool> = listOf(
        PortingTool("Ghidra", "Ingeniería inversa estática: funciones, decompilación C, cadenas, símbolos y memoria", ToolMode.ANALYSIS, ToolAvailability.CLOUD_RUNNER, "Runner Linux aislado (resultado visible en Android)", "El adaptador headless y el informe estructurado están implementados. Requiere desplegar el servicio/runner; no ejecuta el archivo ni crea APK."),
        PortingTool("JADX", "Analizar y recuperar código legible de APK/DEX", ToolMode.ANALYSIS, ToolAvailability.CLOUD_RUNNER, "Android / Java", "El perfil reverse_engineering descarga JADX; todavía falta un adaptador conectado a los jobs."),
        PortingTool("Apktool", "Decodificar recursos y reconstruir APK", ToolMode.PORT, ToolAvailability.CLOUD_RUNNER, "Android APK", "El perfil reverse_engineering descarga Apktool; todavía falta un adaptador conectado a los jobs."),
        PortingTool("Android SDK + NDK", "Compilar aplicaciones y bibliotecas nativas para Android", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Android ARM / ARM64 / x86", "Herramientas de compilación, no un convertidor automático; no hay pipeline de APK conectado al backend."),
        PortingTool("LLVM / Clang", "Compilar, enlazar y adaptar código nativo", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "C / C++ / LLVM", "Los perfiles cloud preparan compiladores; la adaptación de APIs y dependencias sigue siendo necesaria."),
        PortingTool("CMake + Ninja", "Configurar y ejecutar builds nativos reproducibles", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Multiplataforma", "Se provisionan en perfiles cloud; todavía no existe un worker de porting conectado."),
        PortingTool("Ruffle", "Ejecutar y probar contenido Flash/SWF", ToolMode.COMPATIBILITY, ToolAvailability.CLOUD_RUNNER, "Flash / ActionScript", "El perfil flash descarga el runtime web; falta integrarlo en un paquete Android y probar compatibilidad."),
        PortingTool("QEMU", "Emulación de arquitecturas y sistemas", ToolMode.COMPATIBILITY, ToolAvailability.CLOUD_RUNNER, "Varias arquitecturas", "Hay un workflow experimental para construir QEMU linux-user Android ARM64; no equivale a un runner de jobs desplegado."),
        PortingTool("Box86 / Box64", "Compatibilidad de ejecutables Linux x86/x64 en ARM", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Linux ARM / Android ARM64 (integración específica)", "No se compilan ni empaquetan actualmente en Porter Studio. Requieren bibliotecas y entorno Linux/Android compatibles."),
        PortingTool("Wine", "Capa de compatibilidad para APIs de Windows", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Windows apps en Linux", "No está instalado ni conectado. En ARM requiere traducción x86/x64 y un entorno gráfico, de audio y bibliotecas."),
        PortingTool("Proton", "Perfil de compatibilidad para juegos Windows", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Juegos PC / Linux", "No está instalado ni integrado en Android. Requiere componentes adicionales, runtime y compatibilidad gráfica."),
        PortingTool("XenonRecomp", "Recompilación de ejecutables Xbox 360", ToolMode.PORT, ToolAvailability.MANUAL, "Xbox 360 PowerPC", "El workflow xbox360 solo prepara dependencias; todavía no compila ni ejecuta XenonRecomp. Requiere XEX compatible y runtime/adaptación posterior."),
        PortingTool("RenderDoc", "Captura y diagnóstico de gráficos, GPU y renderizado", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "APIs gráficas compatibles", "No se instala en los workflows actuales. Diagnostica capturas compatibles; no convierte gráficos por sí sola."),
        PortingTool("Binary Ninja", "Ingeniería inversa y análisis/decompilación", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "Varias arquitecturas", "No se instala ni está conectado. La automatización headless requiere una edición y licencia válidas."),
        PortingTool("x64dbg", "Depuración dinámica de ejecutables Windows", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "Windows x86/x64", "No se instala ni está conectado. Requiere un worker Windows aislado; no puede ejecutarse en el runner Ubuntu actual."),
        PortingTool("FFmpeg", "Convertir y preparar audio/video para proyectos", ToolMode.ASSET, ToolAvailability.CLOUD_RUNNER, "Multimedia", "El perfil multimedia instala FFmpeg; falta un adaptador de jobs."),
        PortingTool("SDL2 / SDL3", "Capa multiplataforma para entrada, audio y gráficos", ToolMode.PORT, ToolAvailability.CLOUD_RUNNER, "C / C++ / Android", "Se instalan dependencias SDL2 en el perfil multimedia; adaptar el proyecto sigue siendo trabajo específico."),
        PortingTool("Git", "Obtener código, gestionar revisiones y checkpoints", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Repositorios", "Disponible en runners de GitHub Actions; no ejecuta tareas de portabilidad por sí solo.")
    )

    fun report(): String = buildString {
        appendLine("CATÁLOGO DE HERRAMIENTAS — PORTER STUDIO")
        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        appendLine("La disponibilidad indica preparación parcial; no confirma un adaptador ejecutable.")
        appendLine()
        tools.groupBy { it.mode }.forEach { (mode, entries) ->
            appendLine("▸ ${mode.name}")
            entries.forEach { tool ->
                appendLine("• ${tool.name} — ${tool.purpose}")
                appendLine("  Estado: ${tool.availability.name.replace('_', ' ')} | ${tool.platforms}")
                appendLine("  ${tool.notes}")
            }
            appendLine()
        }
        appendLine("Un motor solo se considera integrado cuando un job autenticado lo ejecuta y devuelve versión, logs y resultados verificables.")
    }
}
