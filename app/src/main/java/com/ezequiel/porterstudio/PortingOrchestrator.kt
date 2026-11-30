package com.ezequiel.porterstudio

/**
 * Automatic route planner and job-state model for Porter Studio.
 *
 * This layer decides which engines belong in a porting plan. It does not claim
 * that an engine is installed or execute third-party binaries by itself.
 * A runner must explicitly report each step as completed before progress moves.
 */
internal enum class PortingJobState {
    QUEUED, ANALYZING, PLANNING, READY, RUNNING, BUILDING, TESTING,
    COMPLETED, NEEDS_INPUT, BLOCKED, FAILED, CANCELLED
}

internal enum class PortingStepState { PENDING, RUNNING, COMPLETED, SKIPPED, BLOCKED, FAILED }

internal enum class EngineExecution {
    /** A workflow adapter and runtime still need to be connected. */
    INTEGRATION_REQUIRED,
    /** Requires a separately provisioned host or platform. */
    PLATFORM_REQUIRED,
    /** Requires a valid commercial license or user-provided installation. */
    LICENSE_REQUIRED,
    /** Tool can be selected only after inspecting the inner files. */
    CONDITIONAL
}

internal data class PortingInput(
    val fileName: String,
    val detectedFormat: String,
    val architecture: String,
    val hasSourceCode: Boolean = false,
    val target: String = "Android ARM64"
)

internal data class PortingStep(
    val id: String,
    val title: String,
    val engines: List<String>,
    val explanation: String,
    val execution: EngineExecution,
    val state: PortingStepState = PortingStepState.PENDING,
    val outputSummary: String? = null
)

internal data class PortingPlan(
    val input: PortingInput,
    val routeName: String,
    val feasibility: String,
    val summary: String,
    val limitations: List<String>,
    val steps: List<PortingStep>
) {
    val hasPlatformOrLicensePrerequisites: Boolean
        get() = steps.any { it.execution == EngineExecution.PLATFORM_REQUIRED ||
            it.execution == EngineExecution.LICENSE_REQUIRED }

    fun asReport(): String = buildString {
        appendLine("PLAN AUTOMÁTICO DE PORTABILIDAD")
        appendLine("Archivo: ${input.fileName}")
        appendLine("Formato: ${input.detectedFormat}")
        appendLine("Arquitectura: ${input.architecture}")
        appendLine("Destino: ${input.target}")
        appendLine()
        appendLine("Ruta: $routeName")
        appendLine("Viabilidad inicial: $feasibility")
        appendLine(summary)
        appendLine()
        appendLine("ETAPAS")
        steps.forEachIndexed { index, step ->
            appendLine("${index + 1}. ${step.title}")
            appendLine("   Motores: ${step.engines.joinToString().ifBlank { "Ninguno asignado" }}")
            appendLine("   Estado: ${step.execution.name}")
            appendLine("   ${step.explanation}")
        }
        if (limitations.isNotEmpty()) {
            appendLine()
            appendLine("LIMITACIONES DETECTADAS")
            limitations.forEach { appendLine("• $it") }
        }
        appendLine()
        appendLine("Este documento es un plan. No significa que los motores se hayan ejecutado ni que exista un APK.")
    }
}

/**
 * Progress is derived only from steps explicitly marked COMPLETED by a runner.
 * Pending, running, skipped, blocked and failed steps do not count as finished.
 */
internal data class PortingJob(
    val id: String,
    val state: PortingJobState,
    val plan: PortingPlan,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val errorMessage: String? = null
) {
    val completedSteps: Int
        get() = plan.steps.count { it.state == PortingStepState.COMPLETED || it.state == PortingStepState.SKIPPED }

    val progressPercent: Int
        get() = if (plan.steps.isEmpty()) 0 else (completedSteps * 100) / plan.steps.size

    val currentStep: PortingStep?
        get() = plan.steps.firstOrNull { it.state == PortingStepState.RUNNING }
            ?: plan.steps.firstOrNull { it.state == PortingStepState.PENDING }
}

internal object PortingOrchestrator {
    fun createPlan(input: PortingInput): PortingPlan {
        val format = input.detectedFormat.lowercase()
        val arch = input.architecture.lowercase()
        val steps = mutableListOf<PortingStep>()
        val limits = mutableListOf<String>()

        fun step(
            id: String,
            title: String,
            engines: List<String>,
            explanation: String,
            execution: EngineExecution = EngineExecution.INTEGRATION_REQUIRED
        ) {
            steps += PortingStep(id, title, engines, explanation, execution)
        }

        step(
            "deep-inspection", "Inspección profunda del archivo y sus dependencias",
            listOf("Ghidra"),
            "Identificar secciones, imports, bibliotecas, recursos y puntos de entrada. La integración headless de Ghidra aún debe conectarse al runner."
        )

        val route: String
        val feasibility: String
        val summary: String

        when {
            format.contains("xex") || format.contains("xbox 360") -> {
                route = "Xbox 360 → recompilación especializada → Android"
                feasibility = "Experimental / muy dependiente del juego"
                summary = "El archivo parece pertenecer a Xbox 360. Se requiere analizar el XEX y evaluar una recompilación específica; no es una conversión directa."
                step("xex-analysis", "Analizar estructura y metadatos XEX", listOf("Ghidra"), "Validar cabecera, imports, módulos y formato de entrada.")
                step("xenon-recomp", "Evaluar recompilación PowerPC", listOf("XenonRecomp"), "XenonRecomp debe transformar el código compatible y generar un proyecto C++; no basta con instalar sus dependencias.")
                step("android-adaptation", "Adaptar APIs, gráficos, audio y controles", listOf("Android NDK", "SDL2 / SDL3"), "Reemplazar servicios específicos de Xbox 360 y adaptar el código generado.")
                step("android-build", "Compilar para Android ARM64", listOf("LLVM / Clang", "CMake + Ninja", "Android NDK"), "Solo puede compilarse si la recompilación y las dependencias quedan resueltas.")
                limits += "XenonRecomp no es un convertidor universal de juegos Xbox 360."
                limits += "La compatibilidad de GPU, servicios de consola, DRM y dependencias debe evaluarse para cada título."
            }
            format.contains("pe") || format.contains("windows") || format.contains("dll") || format.contains("exe") -> {
                route = "Windows PE → análisis → compatibilidad o recompilación"
                feasibility = if (input.hasSourceCode) "Posible con adaptación del código" else "Condicional; no garantizada"
                summary = "Se detectó un ejecutable o biblioteca de Windows. El plan prioriza descubrir dependencias y decidir entre recompilar con código fuente o usar una capa de compatibilidad."
                step("static-analysis", "Analizar ejecutable y dependencias", listOf("Ghidra", "Binary Ninja"), "Binary Ninja es una alternativa de análisis y puede requerir licencia; no se ejecutan ambos motores sin necesidad.", EngineExecution.LICENSE_REQUIRED)
                step("windows-debug", "Depuración dinámica cuando haga falta", listOf("x64dbg"), "x64dbg requiere un entorno Windows x86/x64 separado; no forma parte del runner Linux estándar.", EngineExecution.PLATFORM_REQUIRED)
                if (input.hasSourceCode) {
                    step("source-port", "Adaptar el código fuente a Android", listOf("Android NDK", "LLVM / Clang", "CMake + Ninja"), "Recompilar y sustituir APIs de Windows por alternativas Android.")
                } else {
                    step("compatibility-runtime", "Evaluar capa de compatibilidad", listOf("Wine", "Proton", "Box86 / Box64"), "Seleccionar runtime y traductor según arquitectura y APIs. Wine/Proton no convierten el programa en una app Android nativa.")
                    step("graphics-diagnostics", "Diagnosticar compatibilidad gráfica si corresponde", listOf("RenderDoc"), "RenderDoc se usa solo si el entorno gráfico y la API permiten capturas; no convierte DirectX por sí solo.", EngineExecution.CONDITIONAL)
                }
                step("android-package", "Preparar empaquetado Android", listOf("Android SDK + NDK"), "Generar APK solo después de disponer de un runtime o port que funcione en Android.")
                limits += "Una DLL aislada no suele ser una aplicación instalable; necesita el programa que la carga."
                limits += "Wine, Proton y Box86/Box64 requieren integración y pruebas específicas en Android ARM64."
            }
            format.contains("elf") || format.contains("linux") -> {
                route = "Linux ELF → ABI/dependencias → recompilación o compatibilidad"
                feasibility = if (input.hasSourceCode) "Posible con adaptación" else "Condicional según ABI y bibliotecas"
                summary = "Se analizarán la arquitectura, el cargador dinámico y las bibliotecas. Un ELF Linux no equivale automáticamente a una aplicación Android."
                step("elf-dependencies", "Inspeccionar ABI, imports y bibliotecas", listOf("Ghidra", "LLVM / Clang"), "Comprobar libc, loader, arquitectura y dependencias externas.")
                if (input.hasSourceCode) {
                    step("native-rebuild", "Recompilar para Android", listOf("Android NDK", "LLVM / Clang", "CMake + Ninja"), "Adaptar glibc y APIs Linux a Bionic y a las APIs disponibles en Android.")
                } else if (arch.contains("x86-64") || arch.contains("x86_64") || arch.contains("x64")) {
                    step("box64-runtime", "Probar compatibilidad x86-64 sobre ARM64", listOf("Box64"), "Box64 requiere un entorno Linux ARM64 compatible y las bibliotecas de usuario correspondientes.")
                    step("qemu-fallback", "Evaluar emulación alternativa", listOf("QEMU"), "QEMU linux-user puede ser una alternativa para ciertos binarios; no sustituye el sistema ni sus bibliotecas.")
                } else if (arch.contains("x86")) {
                    step("box86-runtime", "Probar compatibilidad x86 de 32 bits", listOf("Box86"), "Box86 requiere runtime y bibliotecas compatibles de 32 bits.")
                    step("qemu-fallback", "Evaluar emulación alternativa", listOf("QEMU"), "Validar soporte de arquitectura y root filesystem.")
                } else {
                    step("qemu-runtime", "Validar ejecución con QEMU", listOf("QEMU"), "Comprobar si la arquitectura y el entorno de usuario pueden ejecutarse en el dispositivo.")
                }
                limits += "Los binarios Linux suelen depender de glibc; Android usa Bionic."
            }
            format.contains("iso") -> {
                route = "Imagen ISO → inspección del sistema de archivos → análisis de contenido"
                feasibility = "Pendiente de identificar el ejecutable interno"
                summary = "La ISO es un contenedor. Primero hay que enumerar y extraer de forma segura sus archivos; después se genera un plan específico para el ejecutable encontrado."
                step("iso-index", "Enumerar archivos y detectar ejecutables", listOf("ISO Inspector"), "Inspeccionar metadatos y localizar EXE, ELF, XEX, bibliotecas y recursos.")
                step("inner-analysis", "Analizar los componentes internos", listOf("Ghidra", "QEMU"), "El motor definitivo se selecciona después de identificar el formato interno.", EngineExecution.CONDITIONAL)
                limits += "No se puede elegir correctamente un motor basándose solo en la extensión ISO."
            }
            format.contains("swf") || format.contains("flash") -> {
                route = "Flash SWF → runtime Ruffle → validación Android"
                feasibility = "Variable según ActionScript y APIs utilizadas"
                summary = "Se propone ejecutar el contenido con Ruffle y comprobar compatibilidad, recursos externos y controles táctiles."
                step("ruffle-runtime", "Preparar runtime Flash", listOf("Ruffle"), "Ruffle puede cubrir parte del contenido Flash; hay que validar el juego concreto.")
                step("android-wrapper", "Adaptar presentación y controles", listOf("Android SDK"), "Crear una interfaz Android y mapear entrada táctil.")
                limits += "Ruffle no garantiza compatibilidad total con todos los proyectos ActionScript."
            }
            format.contains("apk") || format.contains("dex") -> {
                route = "Android APK/DEX → inspección y reconstrucción controlada"
                feasibility = "Depende de SDK, ABI, firma y dependencias"
                summary = "El archivo ya pertenece al ecosistema Android; el trabajo consiste en inspeccionarlo y comprobar si puede reconstruirse o adaptarse."
                step("android-package-analysis", "Inspeccionar manifiesto, bytecode y recursos", listOf("JADX", "Apktool"), "Analizar permisos, SDK, recursos y bibliotecas nativas.")
                step("native-libraries", "Evaluar bibliotecas nativas", listOf("Ghidra", "Android NDK"), "Comprobar ABI y dependencias nativas.")
                limits += "Modificar un APK puede invalidar su firma y no garantiza que pueda reconstruirse o redistribuirse."
            }
            format.contains("zip") || format.contains("rar") || format.contains("7z") || format.contains("cab") || format.contains("comprim") -> {
                route = "Archivo comprimido → extracción segura → análisis recursivo"
                feasibility = "Pendiente de identificar el contenido"
                summary = "El contenedor no define la ruta de portabilidad. Se deben extraer sus componentes y analizar los ejecutables encontrados."
                step("safe-extract", "Extraer y clasificar el contenido", listOf("Archive Extractor"), "Aplicar límites de tamaño, rutas seguras y prevención de archivos comprimidos maliciosos.")
                step("recursive-analysis", "Analizar cada componente", listOf("Ghidra", "QEMU"), "Elegir motores después de conocer los formatos internos.", EngineExecution.CONDITIONAL)
                limits += "Un archivo comprimido puede contener varios programas distintos o solo datos."
            }
            else -> {
                route = "Identificación avanzada → decisión de viabilidad"
                feasibility = "No determinada"
                summary = "No hay información suficiente para elegir una ruta segura. Se necesita identificar el formato real antes de ejecutar motores."
                step("format-identification", "Identificar formato y estructura", listOf("Ghidra", "Binary Ninja"), "Inspección estática adicional; Binary Ninja puede requerir licencia.", EngineExecution.LICENSE_REQUIRED)
                limits += "No se ejecutarán herramientas de emulación o recompilación hasta conocer el formato y la arquitectura."
            }
        }

        return PortingPlan(input, route, feasibility, summary, limits, steps)
    }

    fun newJob(plan: PortingPlan, nowEpochMillis: Long = System.currentTimeMillis()): PortingJob =
        PortingJob(
            id = "porter-${nowEpochMillis}-${plan.input.fileName.hashCode().toUInt().toString(16)}",
            state = PortingJobState.READY,
            plan = plan,
            createdAtEpochMillis = nowEpochMillis,
            updatedAtEpochMillis = nowEpochMillis
        )
}
