package com.ezequiel.porterstudio

/**
 * Tool catalog for Porter Studio's future porting pipeline.
 * Entries describe tools and execution requirements; this catalog does not claim
 * that binaries are installed or that a tool can run directly on Android.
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
        PortingTool("Ghidra", "Desensamblado, decompilación y análisis de binarios", ToolMode.ANALYSIS, ToolAvailability.CLOUD_RUNNER, "Windows / Linux / macOS", "Automatizable en modo headless; requiere Java."),
        PortingTool("JADX", "Analizar y recuperar código legible de APK/DEX", ToolMode.ANALYSIS, ToolAvailability.CLOUD_RUNNER, "Android / Java", "Útil para inspección; no reconstruye el proyecto original perfectamente."),
        PortingTool("Apktool", "Decodificar recursos y reconstruir APK", ToolMode.PORT, ToolAvailability.CLOUD_RUNNER, "Android APK", "Requiere revisar firmas, recursos y modificaciones."),
        PortingTool("Android SDK + NDK", "Compilar aplicaciones y bibliotecas nativas para Android", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Android ARM / ARM64 / x86", "Herramientas de compilación, no un convertidor automático."),
        PortingTool("LLVM / Clang", "Compilar, enlazar y adaptar código nativo", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "C / C++ / LLVM", "La adaptación de APIs y dependencias sigue siendo necesaria."),
        PortingTool("CMake + Ninja", "Configurar y ejecutar builds nativos reproducibles", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Multiplataforma", "Se usará en proyectos con código fuente."),
        PortingTool("Ruffle", "Ejecutar y probar contenido Flash/SWF", ToolMode.COMPATIBILITY, ToolAvailability.CLOUD_RUNNER, "Flash / ActionScript", "La compatibilidad depende del juego y de su versión de ActionScript."),
        PortingTool("QEMU", "Emulación de arquitecturas y sistemas", ToolMode.COMPATIBILITY, ToolAvailability.CLOUD_RUNNER, "Varias arquitecturas", "Puede ser lento; no sustituye siempre a un port nativo."),
        PortingTool("Box86 / Box64", "Compatibilidad de ejecutables Linux x86/x64 en ARM", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Linux ARM", "Integración Android propia pendiente; no abre aplicaciones externas."),
        PortingTool("Wine", "Capa de compatibilidad para APIs de Windows", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Windows apps en Linux", "Integración interna pendiente; requiere runtime Linux y capas de traducción cuando corresponda."),
        PortingTool("Proton", "Perfil de compatibilidad para juegos Windows", ToolMode.COMPATIBILITY, ToolAvailability.MANUAL, "Juegos PC / Linux", "Integración Android no disponible actualmente; ficha interna, sin redirecciones."),
        PortingTool("XenonRecomp", "Recompilación de ejecutables Xbox 360", ToolMode.PORT, ToolAvailability.CLOUD_RUNNER, "Xbox 360 PowerPC", "Proyecto especializado; necesita configuración y trabajo de compatibilidad."),
        PortingTool("RenderDoc", "Captura y diagnóstico de gráficos, GPU y renderizado", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "APIs gráficas compatibles", "Herramienta de diagnóstico; no convierte gráficos por sí sola."),
        PortingTool("Binary Ninja", "Ingeniería inversa y análisis/decompilación", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "Varias arquitecturas", "La automatización depende de licencia y edición."),
        PortingTool("x64dbg", "Depuración dinámica de ejecutables Windows", ToolMode.ANALYSIS, ToolAvailability.MANUAL, "Windows x86/x64", "Se utilizará como herramienta externa o en un entorno de pruebas."),
        PortingTool("FFmpeg", "Convertir y preparar audio/video para proyectos", ToolMode.ASSET, ToolAvailability.CLOUD_RUNNER, "Multimedia", "Conversión de formatos y extracción de recursos multimedia."),
        PortingTool("SDL2 / SDL3", "Capa multiplataforma para entrada, audio y gráficos", ToolMode.PORT, ToolAvailability.CLOUD_RUNNER, "C / C++ / Android", "Puede ayudar a adaptar proyectos; requiere integración con el código."),
        PortingTool("Git", "Obtener código, gestionar revisiones y checkpoints", ToolMode.BUILD, ToolAvailability.CLOUD_RUNNER, "Repositorios", "Cada proyecto de porting conservará versiones y cambios.")
    )

    fun report(): String = buildString {
        appendLine("CATÁLOGO DE HERRAMIENTAS — PORTER STUDIO")
        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        appendLine("Catálogo inicial: herramientas previstas, no instaladas.")
        appendLine()
        tools.groupBy { it.mode }.forEach { (mode, entries) ->
            appendLine("▸ ${mode.name}")
            entries.forEach { tool ->
                appendLine("• ${tool.name} — ${tool.purpose}")
                appendLine("  Ejecución: ${tool.availability.name.replace('_', ' ')} | ${tool.platforms}")
                appendLine("  ${tool.notes}")
            }
            appendLine()
        }
        appendLine("SIGUIENTE ETAPA")
        appendLine("El gestor comprobará disponibilidad y versiones; luego se conectarán los motores a tareas de porting reales.")
    }
}
