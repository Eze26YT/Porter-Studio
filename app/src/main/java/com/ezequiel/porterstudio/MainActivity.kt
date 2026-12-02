package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import android.widget.ProgressBar
import android.app.AlertDialog
import java.io.InputStream
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var progressPanel: LinearLayout
    private lateinit var progressTitle: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var progressDetails: TextView
    private lateinit var reverseEngineeringButton: Button
    private var reverseEngineeringData: org.json.JSONObject? = null
    private lateinit var chooseButton: Button
    private lateinit var extractButton: Button
    private lateinit var compatibilityButton: Button
    private lateinit var elfButton: Button
    private lateinit var qemuButton: Button
    private lateinit var portButton: Button
    private var lastPortingInput: PortingInput? = null
    private var lastAnalysisReport: String = ""
    private var backendBaseUrl: String = ""
    private var backendToken: String = ""
    private var activeBackendJobId: String? = null
    private var archiveUri: Uri? = null
    private var archiveName: String = "archivo"
    private val accent = 0xFF55D6BE.toInt()
    private val backgroundColorValue = 0xFF101820.toInt()
    private val panelColorValue = 0xFF1B2935.toInt()
    private val muted = 0xFFB7C7D3.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColorValue)
            setPadding(dp(22), dp(28), dp(22), dp(22))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val brand = TextView(this).apply {
            text = "PORTER STUDIO"
            textSize = 27f
            setTextColor(-1)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "PC TO ANDROID INTELLIGENT PORTING SUITE"
            textSize = 11f
            setTextColor(accent)
            letterSpacing = 0.08f
            setPadding(0, dp(5), 0, dp(22))
        }
        chooseButton = Button(this).apply {
            text = "SELECCIONAR ARCHIVO"
            setOnClickListener { openFilePicker() }
        }
        report = TextView(this).apply {
            text = "LISTO PARA ANALIZAR\n\nSeleccioná un archivo de tu teléfono. PORTER STUDIO examinará su formato, arquitectura y posibles rutas de adaptación a Android.\n\nTodavía no convierte automáticamente programas: primero identifica qué necesita cada proyecto."
            textSize = 15f
            setTextColor(-1)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(panelColorValue)
            setTextIsSelectable(true)
        }
        val footer = TextView(this).apply {
            text = "VERSIÓN 0.1.0  •  ANALIZADOR LOCAL"
            textSize = 11f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(8))
        }
        content.addView(brand)
        content.addView(subtitle)
        content.addView(chooseButton, LinearLayout.LayoutParams(-1, dp(54)))
        extractButton = Button(this).apply { text = "EXTRAER ARCHIVOS (ZIP / TAR / XZ)"; setOnClickListener { selectArchive() } }
        content.addView(extractButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        compatibilityButton = Button(this).apply { text = "MOTORES DE COMPATIBILIDAD"; setOnClickListener { openCompatibilityTools() } }
        content.addView(compatibilityButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val backendButton = Button(this).apply { text = "MOTORES Y CAPACIDADES"; setOnClickListener { showEngineStatus() } }
        content.addView(backendButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val nativeProbeButton = Button(this).apply {
            text = "PROBAR MOTOR NATIVO ARM64"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, NativeRuntimeProbeActivity::class.java))
            }
        }
        content.addView(nativeProbeButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val linuxButton = Button(this).apply { text = "ENTORNO LINUX PRIVADO"; setOnClickListener { showLinuxEnvironmentStatus() } }
        content.addView(linuxButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val debianButton = Button(this).apply {
            text = "INSTALAR ENTORNO DEBIAN ARM64"
            setOnClickListener {
                try {
                    startActivity(Intent(this@MainActivity, DebianRootfsDownloadActivity::class.java))
                } catch (error: Exception) {
                    val diagnostic = error.stackTraceToString()
                    try { java.io.File(filesDir, "porter-startup-error.txt").writeText(diagnostic) } catch (_: Exception) { }
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("No se pudo abrir Debian")
                        .setMessage((error.message ?: error.javaClass.simpleName) + "\n\nDiagnóstico guardado en archivos privados de Porter Studio.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
        content.addView(debianButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val debianTerminalButton = Button(this).apply {
            text = "TERMINAL DEBIAN · PROOT"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, DebianTerminalActivity::class.java))
            }
        }
        content.addView(debianTerminalButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val toolsButton = Button(this).apply { text = "GESTOR DE HERRAMIENTAS"; setOnClickListener { ToolManagerDialog.show(this@MainActivity) } }
        content.addView(toolsButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val localEnginesButton = Button(this).apply {
            text = "ADMINISTRADOR DE MOTORES LOCALES"
            setOnClickListener { LocalEngineManagerDialog.show(this@MainActivity) }
        }
        content.addView(localEnginesButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val importRizinButton = Button(this).apply {
            text = "IMPORTAR MOTOR RIZIN + GHIDRA (ZIP)"
            setOnClickListener { openRizinPackagePicker() }
        }
        content.addView(importRizinButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val rizinGhidraButton = Button(this).apply {
            text = "INGENIERÍA INVERSA · RIZIN + GHIDRA"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, RizinGhidraActivity::class.java))
            }
        }
        content.addView(rizinGhidraButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        elfButton = Button(this).apply { text = "INSPECTOR ELF / LINUX"; setOnClickListener { openElfPicker() } }
        content.addView(elfButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        qemuButton = Button(this).apply { text = "QEMU · PERFIL DE EMULACIÓN"; setOnClickListener { openQemuPicker() } }
        content.addView(qemuButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        content.addView(report, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        progressPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panelColorValue)
            visibility = View.GONE
        }
        progressTitle = TextView(this).apply {
            text = "PROCESO DE PORTER STUDIO"
            textSize = 16f
            setTextColor(-1)
            typeface = Typeface.DEFAULT_BOLD
        }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        progressDetails = TextView(this).apply {
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(10), 0, 0)
        }
        progressPanel.addView(progressTitle)
        progressPanel.addView(progressBar, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(12) })
        progressPanel.addView(progressDetails)
        content.addView(progressPanel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        reverseEngineeringButton = Button(this).apply {
            text = "VER INFORME DE INGENIERÍA INVERSA"
            visibility = View.GONE
            setOnClickListener { showReverseEngineeringReport() }
        }
        content.addView(reverseEngineeringButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        portButton = Button(this).apply {
            text = "PORTEAR"
            visibility = View.GONE
            setOnClickListener { preparePortingRoute() }
        }
        content.addView(portButton, LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(14) })
        content.addView(footer)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun showLinuxEnvironmentStatus() {
        val status = LinuxRootfsLayout.prepare(filesDir)
        val marker = java.io.File(filesDir, "porter-linux/rootfs-installed.txt")
        val osRelease = java.io.File(status.rootDirectory, "etc/os-release")
        val installed = marker.isFile && osRelease.isFile
        val details = if (installed) {
            "Estado: DEBIAN ARM64 INSTALADO Y ESTRUCTURA PRESENTE.\n\n" + marker.readText()
        } else {
            "Estado: Debian todavía no está instalado. La carpeta privada está preparada; abre INSTALAR ENTORNO DEBIAN ARM64 para continuar."
        }
        AlertDialog.Builder(this)
            .setTitle("ENTORNO LINUX · ESTADO")
            .setMessage(status.summary + "\n\nUbicación privada:\n" +
                status.rootDirectory.absolutePath + "\n\n" + details)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun selectArchive() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_ARCHIVE)
    }

    private fun openCompatibilityTools() {
        CompatibilityManagerDialog.show(this)
        report.text = "CENTRO DE COMPATIBILIDAD\n\nLos motores se gestionan desde Porter Studio. No se abren páginas ni aplicaciones externas. La integración local se está construyendo por etapas."
    }

    private fun openQemuPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        startActivityForResult(intent, REQUEST_QEMU)
    }

    private fun openElfPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        startActivityForResult(intent, REQUEST_ELF)
    }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_FILE)
    }

    private fun openRizinPackagePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_RIZIN_PACKAGE)
    }

    @Deprecated("Using the platform result callback for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ARCHIVE && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                archiveUri = uri
                archiveName = queryName(uri)
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                val folder = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(folder, REQUEST_OUTPUT)
            }
        } else if (requestCode == REQUEST_OUTPUT && resultCode == RESULT_OK) {
            val tree = data?.data
            val source = archiveUri
            if (tree != null && source != null) {
                try { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
                extractButton.isEnabled = false
                report.text = "EXTRAYENDO ARCHIVO…\\n\\nFormato: $archiveName\\nLa extracción se ejecuta en segundo plano. No cierres Porter Studio."
                Thread {
                    try {
                        val result = ArchiveExtractor.extract(source, archiveName, tree, contentResolver)
                        runOnUiThread { report.text = result; extractButton.isEnabled = true }
                    } catch (e: Exception) {
                        val message = when (e) {
                            is java.io.FileNotFoundException, is SecurityException -> "Android no puede acceder al archivo seleccionado. Volvé a seleccionarlo desde el selector de archivos, preferentemente en Descargas, y concedé acceso."
                            else -> e.message ?: "Error desconocido durante la extracción."
                        }
                        runOnUiThread { report.text = "EXTRACCIÓN FALLIDA\\n\\n$message\\n\\nArchivo: $archiveName"; extractButton.isEnabled = true }
                    }
                }.start()
            }
        } else if (requestCode == REQUEST_RIZIN_PACKAGE && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                val packageName = queryName(uri)
                report.text = "IMPORTANDO RIZIN + GHIDRA…\\n\\nArchivo: $packageName\\nPrimero se verificará el SHA-256 oficial. Después se extraerá en una carpeta nueva dentro de Debian. No cierres Porter Studio."
                Thread {
                    try {
                        val result = RizinGhidraPackageImporter.import(contentResolver, uri, filesDir)
                        val message = buildString {
                            appendLine("MOTOR RIZIN + GHIDRA IMPORTADO CORRECTAMENTE")
                            appendLine()
                            appendLine("SHA-256 oficial: VERIFICADO")
                            appendLine("Archivos extraídos: ${result.extractedFiles}")
                            appendLine("Datos extraídos: ${formatSize(result.extractedBytes)}")
                            appendLine()
                            appendLine("Instalado dentro de Debian:")
                            appendLine(result.installedPath)
                            appendLine()
                            appendLine("ZIP original conservado:")
                            appendLine(result.archivePath)
                            appendLine()
                            append("Siguiente paso: probar run-rizin.sh desde la terminal Debian.")
                        }
                        runOnUiThread { report.text = message }
                    } catch (error: Exception) {
                        runOnUiThread {
                            report.text = "IMPORTACIÓN NO COMPLETADA\\n\\n${error.javaClass.simpleName}: ${error.message ?: "Error desconocido"}\\n\\nNo se sobrescribió ninguna versión existente. El ZIP seleccionado permanece en Descargas y la copia privada se conserva para diagnóstico."
                        }
                    }
                }.start()
            }
        } else if (requestCode == REQUEST_QEMU && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                try {
                    val name = queryName(uri)
                    val details = ElfInspector.inspect(uri, contentResolver)
                    QemuManagerDialog.show(this, uri, name, details)
                    report.text = "QEMU · PERFIL PREPARADO\\n\\nArchivo: $name\\n\\nSe analizó el ELF para sugerir el motor de emulación. La ejecución local de QEMU todavía está pendiente de integración."
                } catch (e: Exception) {
                    report.text = "QEMU · NO SE PUDO PREPARAR EL PERFIL\\n\\n" + (e.message ?: "Seleccioná un ELF Linux válido.")
                }
            }
        } else if (requestCode == REQUEST_ELF && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                inspectElf(uri)
            }
        } else if (requestCode == REQUEST_FILE && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) { }
                analyze(uri)
            }
        }
    }

    private fun inspectElf(uri: Uri) {
        elfButton.isEnabled = false
        report.text = "INSPECCIONANDO ELF / LINUX…"
        try {
            val name = queryName(uri)
            val size = querySize(uri)
            val details = ElfInspector.inspect(uri, contentResolver)
            report.text = "ARCHIVO: $name\\nTamaño: ${formatSize(size)}\\n\\n$details"
        } catch (e: Exception) {
            report.text = "INSPECCIÓN ELF FALLIDA\\n\\n" + (e.message ?: "No se pudo leer el ejecutable.")
        } finally { elfButton.isEnabled = true }
    }

    private fun analyze(uri: Uri) {
        lastSelectedUriString = uri.toString()
        reverseEngineeringData = null
        reverseEngineeringButton.visibility = View.GONE
        progressPanel.visibility = View.GONE
        chooseButton.isEnabled = false
        portButton.visibility = View.GONE
        lastPortingInput = null
        lastAnalysisReport = ""
        report.text = "ANALIZANDO ARCHIVO…"
        try {
            val name = queryName(uri)
            val size = querySize(uri)
            val bytes = contentResolver.openInputStream(uri)?.use { readHeader(it, 65536) }
                ?: throw IllegalStateException("Android no permitió leer el archivo.")
            val result = FileAnalyzer.inspect(name, bytes)
            lastPortingInput = PortingInput(
                fileName = name,
                detectedFormat = result.format,
                architecture = result.architecture,
                hasSourceCode = false
            )
            portButton.visibility = View.VISIBLE
            portButton.isEnabled = true
            portButton.text = "PORTEAR"
            val isoDetails = if (result.format.startsWith("Imagen de disco ISO")) {
                try { "\n\n" + IsoInspector.inspect(uri, contentResolver) }
                catch (isoError: Exception) { "\n\nISO INSPECTOR\nNo se pudo examinar el contenido: " + (isoError.message ?: "error de lectura") }
            } else ""
            val xexDetails = if (bytes.size >= 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "XEX2") {
                try { "\n\n" + XexInspector.inspect(uri, contentResolver) }
                catch (xexError: Exception) { "\n\nXEX INSPECTOR\nNo se pudo examinar la cabecera: " + (xexError.message ?: "error de lectura") }
            } else ""
            lastAnalysisReport = buildString {
                appendLine("INFORME DE ANÁLISIS")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                appendLine("Archivo: " + name)
                appendLine("Tamaño: " + formatSize(size))
                appendLine()
                appendLine("FORMATO DETECTADO")
                appendLine(result.format)
                appendLine("Arquitectura: " + result.architecture)
                appendLine("Confianza: " + result.confidence)
                appendLine()
                appendLine("DIAGNÓSTICO")
                appendLine(result.diagnosis)
                appendLine()
                appendLine("RUTA RECOMENDADA")
                appendLine(result.route)
                appendLine()
                appendLine("REQUISITOS / LIMITACIONES")
                appendLine(result.notes)
                appendLine()
                appendLine("Evaluación inicial basada en el encabezado y nombre del archivo. No garantiza que el programa pueda portearse.")
                append(isoDetails)
                append(xexDetails)
            }
            report.text = lastAnalysisReport
        } catch (e: Exception) {
            lastPortingInput = null
            portButton.visibility = View.GONE
            report.text = "NO SE PUDO ANALIZAR\n\n" + (e.message ?: "Error de lectura desconocido.") +
                "\n\nProbá seleccionar el archivo desde el almacenamiento del dispositivo."
        } finally {
            chooseButton.isEnabled = true
        }
    }


    /**
     * Builds the automatic route from the analyzed file. This is deliberately
     * not presented as an executed port: the authenticated cloud runner and
     * engine adapters are not connected yet.
     */
    private fun preparePortingRoute() {
        val input = lastPortingInput ?: run {
            report.text = "Primero seleccioná y analizá un archivo."
            portButton.visibility = View.GONE
            return
        }
        portButton.isEnabled = false
        portButton.text = "PREPARANDO RUTA…"
        try {
            val plan = PortingOrchestrator.createPlan(input)
            val job = PortingOrchestrator.newJob(plan)
            report.text = lastAnalysisReport + "\\n\\n" + plan.asReport() + "\\n\\nTu proyecto está listo para enviarse al servicio de porteo."
            if (backendBaseUrl.isNotBlank() && backendToken.isNotBlank()) {
                submitRemoteJob(input, plan)
            } else {
                report.text = lastAnalysisReport + "\\n\\n" + plan.asReport() +
                    "\\n\\nRUTA PREPARADA — SIN EJECUCIÓN" +
                    "\\nEl análisis local y la planificación están disponibles." +
                    "\\nLos motores de ejecución avanzada todavía no están integrados en esta instalación." +
                    "\\nNo se envió tu archivo a ningún servidor ni se generó un APK."
            }
        } catch (e: Exception) {
            report.text = "NO SE PUDO PREPARAR LA RUTA\n\n" + (e.message ?: "Error desconocido.")
        } finally {
            portButton.isEnabled = true
            portButton.text = "PORTEAR"
        }
    }

    private var lastSelectedUriString: String? = null


    private fun showEngineStatus() {
        AlertDialog.Builder(this)
            .setTitle("Motores de Porter Studio")
            .setMessage(
                "DISPONIBLES EN EL TELÉFONO\\n" +
                "• Identificación de formatos y arquitecturas\\n" +
                "• Inspección básica de ELF, ISO y XEX\\n" +
                "• Extracción de archivos compatible\\n" +
                "• Preparación de rutas de porteo\\n\\n" +
                "EN INTEGRACIÓN\\n" +
                "• Ghidra y análisis avanzado\\n" +
                "• Motores de compatibilidad y emulación\\n" +
                "• Adaptación, compilación y validación de APK\\n\\n" +
                "No necesitás introducir direcciones de servidor ni tokens. " +
                "Porter Studio no afirmará que un archivo fue porteado hasta que exista una compilación real y validada."
            )
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun submitRemoteJob(input: PortingInput, plan: PortingPlan) {
        portButton.isEnabled = false
        portButton.text = "ENVIANDO ARCHIVO…"
        report.text = lastAnalysisReport + "\\n\\nPREPARANDO TU PROYECTO…\\nNo cierres Porter Studio."
        showPortingProgress("Preparando el archivo", 0, "Verificando el archivo y organizando el análisis.")
        Thread {
            try {
                val result = BackendPortClient.submitAndWait(
                    baseUrl = backendBaseUrl, token = backendToken,
                    uri = android.net.Uri.parse(lastSelectedUriString ?: ""),
                    fileName = input.fileName, format = input.detectedFormat,
                    architecture = input.architecture, routeName = plan.routeName,
                    stepIds = plan.steps.map { it.id }.filter { it in BackendPortClient.allowedSteps },
                    contentResolver = contentResolver,
                    onStatus = { status -> runOnUiThread {
                        report.text = lastAnalysisReport + "\\n\\n${friendlyProgress(status)}"
                        updatePortingProgress(status)
                    } }
                )
                activeBackendJobId = result.jobId
                runOnUiThread {
                    val finalPercent = if (result.state in setOf("COMPLETED", "NEEDS_INPUT")) 100 else 0
                    updatePortingProgress("Estado: ${result.state}\\nProgreso confirmado: ${finalPercent}%\\n${result.message}")
                    reverseEngineeringData = parseReverseEngineeringReport(result.report)
                    reverseEngineeringButton.visibility = if (reverseEngineeringData != null) View.VISIBLE else View.GONE
                    val reportSummary = result.report?.let { summarizeReverseEngineering(it) } ?: ""
                    report.text = lastAnalysisReport + "\\n\\nPROCESO DE PORTER STUDIO\\n\\nID: ${result.jobId}\\nEstado: ${friendlyState(result.state)}\\n\\n${hideEngineInternals(result.message)}" +
                        (reportSummary.takeIf { it.isNotBlank() }?.let { "\\n\\n${it}" } ?: "")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showPortingProgress("No se pudo completar", 0, "El servicio no pudo procesar el archivo. Podés volver a intentarlo.")
                    report.text = lastAnalysisReport + "\n\nNO SE PUDO INICIAR EL PROCESO\n\n${e.message ?: e.javaClass.simpleName}\n\nPodés configurar el backend o volver a intentar PORTEAR."
                }
            } finally {
                runOnUiThread { portButton.isEnabled = true; portButton.text = "PORTEAR" }
            }
        }.start()
    }
    private fun showPortingProgress(title: String, percent: Int, detail: String) {
        progressPanel.visibility = View.VISIBLE
        progressTitle.text = title
        progressBar.isIndeterminate = percent == 0 && title !in setOf("Análisis completado", "Proceso finalizado", "No se pudo completar", "Proceso cancelado")
        progressBar.progress = percent.coerceIn(0, 100)
        progressDetails.text = detail
    }

    private fun updatePortingProgress(raw: String) {
        val percentMatch = Regex("Progreso confirmado: ([0-9]{1,3})%").find(raw)
        val percent = percentMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100) ?: 0
        val state = Regex("Estado: ([A-Z_]+)").find(raw)?.groupValues?.get(1)
        val title = when {
            state == "NEEDS_INPUT" -> "Análisis completado"
            state == "COMPLETED" -> "Proceso finalizado"
            state == "FAILED" -> "No se pudo completar"
            state == "CANCELLED" -> "Proceso cancelado"
            state == "BLOCKED" -> "Pendiente de requisitos"
            raw.contains("Subiendo archivo", true) -> "Enviando archivo"
            raw.contains("Verificando carga", true) -> "Validando archivo"
            raw.contains("Creando autorización", true) -> "Preparando archivo"
            state == "ANALYZING" || raw.contains("análisis", true) -> "Analizando archivo"
            else -> "Procesando tu proyecto"
        }
        val detail = when {
            state == "NEEDS_INPUT" -> "El análisis terminó. Todavía faltan las etapas de adaptación y compilación para generar un APK."
            state == "COMPLETED" -> "El servicio confirmó que el trabajo terminó."
            state == "FAILED" -> "El proceso falló. Los detalles se muestran abajo."
            raw.contains("Subiendo archivo", true) -> "Enviando el archivo seleccionado de forma segura."
            percent > 0 -> "Progreso confirmado por el servicio: $percent%"
            else -> friendlyProgress(raw).take(240)
        }
        showPortingProgress(title, percent, detail)
    }

    private fun friendlyState(state: String): String = when (state) {
        "QUEUED" -> "En cola"
        "RUNNING", "ANALYZING" -> "En proceso"
        "NEEDS_INPUT" -> "Necesita revisión"
        "COMPLETED" -> "Finalizado"
        "FAILED" -> "No se pudo completar"
        "CANCELLED" -> "Cancelado"
        "BLOCKED" -> "Pendiente de requisitos"
        else -> state
    }

    private fun friendlyProgress(raw: String): String {
        return raw
            .replace("Ghidra Headless", "Motor de análisis")
            .replace("Ghidra", "Motor de análisis")
            .replace("Docker", "sistema aislado")
            .replace("runner", "motor de procesamiento")
            .lines()
            .joinToString("\n") { line ->
                val trimmed = line.trim()
                val state = trimmed.substringAfter("Estado: ", "").trim()
                if (state.isNotEmpty() && state != trimmed) line.replace(state, friendlyState(state)) else line
            }
    }

    private fun hideEngineInternals(text: String): String {
        val safeText = text
            .replace("Ghidra Headless", "Motor de análisis")
            .replace("Ghidra", "Motor de análisis")
            .replace("Docker", "sistema aislado")
            .replace("runner", "motor de procesamiento")
        return try {
            val root = org.json.JSONObject(safeText)
            val reverse = root.optJSONObject("reverse_engineering") ?: return safeText
            val program = reverse.optJSONObject("program") ?: org.json.JSONObject()
            val summary = reverse.optJSONObject("summary") ?: org.json.JSONObject()
            val functions = reverse.optJSONArray("functions")
            val strings = reverse.optJSONArray("strings")
            val blocks = reverse.optJSONArray("memory_blocks")
            val symbols = reverse.optJSONArray("symbols")
            buildString {
                appendLine("ANÁLISIS DE INGENIERÍA INVERSA")
                appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                appendLine("Formato: " + program.optString("format", "No identificado"))
                appendLine("Lenguaje/arquitectura: " + program.optString("language", "No disponible"))
                appendLine("Compilador: " + program.optString("compiler", "No disponible"))
                appendLine("Funciones detectadas: " + summary.optInt("function_count", 0))
                appendLine("Bloques de memoria: " + summary.optInt("memory_block_count", 0))
                appendLine()
                appendLine("FUNCIONES")
                val count = functions?.length() ?: 0
                for (i in 0 until minOf(count, 30)) {
                    val fn = functions?.optJSONObject(i) ?: continue
                    appendLine("${fn.optString("entry")} · ${fn.optString("name")}")
                    appendLine("  ${fn.optString("signature")}")
                }
                if (count > 30) appendLine("… y ${count - 30} funciones adicionales en el informe.")
                appendLine()
                appendLine("CADENAS DETECTADAS")
                val stringCount = strings?.length() ?: 0
                for (i in 0 until minOf(stringCount, 40)) {
                    val item = strings?.optJSONObject(i) ?: continue
                    appendLine("${item.optString("address")}: ${item.optString("value")}")
                }
                if (stringCount > 40) appendLine("… y ${stringCount - 40} cadenas adicionales.")
                appendLine()
                appendLine("BLOQUES DE MEMORIA")
                val blockCount = blocks?.length() ?: 0
                for (i in 0 until minOf(blockCount, 20)) {
                    val block = blocks?.optJSONObject(i) ?: continue
                    val flags = buildString {
                        if (block.optBoolean("read")) append("R")
                        if (block.optBoolean("write")) append("W")
                        if (block.optBoolean("execute")) append("X")
                    }
                    appendLine("${block.optString("name")} · ${block.optString("start")}–${block.optString("end")} · ${block.optLong("size")} bytes · $flags")
                }
                appendLine()
                appendLine("PSEUDOCÓDIGO DECOMPILADO (MUESTRA)")
                var shown = 0
                for (i in 0 until minOf(count, 10)) {
                    val fn = functions?.optJSONObject(i) ?: continue
                    val code = fn.optString("decompiled")
                    if (code.isBlank()) continue
                    appendLine("---- ${fn.optString("name")} ----")
                    appendLine(code.take(1200))
                    if (code.length > 1200) appendLine("[Fragmento recortado en la vista]")
                    appendLine()
                    shown++
                }
                if (shown == 0) appendLine("No se generó pseudocódigo en la muestra.")
                appendLine("SÍMBOLOS")
                val symbolCount = symbols?.length() ?: 0
                for (i in 0 until minOf(symbolCount, 25)) {
                    val item = symbols?.optJSONObject(i) ?: continue
                    appendLine("${item.optString("address")} · ${item.optString("type")} · ${item.optString("name")}")
                }
                if (symbolCount > 25) appendLine("… y ${symbolCount - 25} símbolos adicionales.")
                appendLine()
                appendLine("Este informe es un análisis estático. No genera un APK ni garantiza que el binario sea portable.")
            }
        } catch (_: Exception) {
            safeText
        }
    }


    private fun parseReverseEngineeringReport(raw: String?): org.json.JSONObject? {
        if (raw.isNullOrBlank()) return null
        return try {
            val outer = org.json.JSONObject(raw)
            val reverse = outer.optJSONObject("reverse_engineering")
            if (reverse == null || reverse.optJSONObject("summary") == null) null else reverse
        } catch (_: Exception) { null }
    }

    private fun summarizeReverseEngineering(raw: String): String {
        val data = parseReverseEngineeringReport(raw) ?: return ""
        val program = data.optJSONObject("program") ?: org.json.JSONObject()
        val summary = data.optJSONObject("summary") ?: org.json.JSONObject()
        return buildString {
            appendLine("RESUMEN DE INGENIERÍA INVERSA")
            appendLine("Formato: " + program.optString("format", "No identificado"))
            appendLine("Lenguaje: " + program.optString("language", "No identificado"))
            appendLine("Compilador: " + program.optString("compiler", "No identificado"))
            appendLine("Funciones: " + summary.optInt("function_count", 0))
            appendLine("Bloques de memoria: " + summary.optInt("memory_block_count", 0))
            appendLine()
            appendLine("Informe detallado disponible en el botón de ingeniería inversa.")
            appendLine("Análisis estático: no ejecuta el archivo ni crea un APK.")
        }
    }

    private fun showReverseEngineeringReport() {
        val data = reverseEngineeringData ?: return
        val sections = arrayOf("Resumen", "Funciones / decompilado", "Cadenas", "Símbolos", "Memoria")
        AlertDialog.Builder(this)
            .setTitle("Informe de ingeniería inversa")
            .setItems(sections) { _, which ->
                val output = when (which) {
                    0 -> {
                        val p = data.optJSONObject("program") ?: org.json.JSONObject()
                        val s = data.optJSONObject("summary") ?: org.json.JSONObject()
                        buildString {
                            appendLine("PROGRAMA")
                            appendLine("Nombre: " + p.optString("name", "N/D"))
                            appendLine("Formato: " + p.optString("format", "N/D"))
                            appendLine("Lenguaje: " + p.optString("language", "N/D"))
                            appendLine("Compilador: " + p.optString("compiler", "N/D"))
                            appendLine()
                            appendLine("Funciones totales: " + s.optInt("function_count", 0))
                            appendLine("Bloques de memoria: " + s.optInt("memory_block_count", 0))
                            appendLine("Funciones incluidas: " + (data.optJSONArray("functions")?.length() ?: 0))
                            appendLine("Cadenas incluidas: " + (data.optJSONArray("strings")?.length() ?: 0))
                            appendLine("Símbolos incluidos: " + (data.optJSONArray("symbols")?.length() ?: 0))
                            appendLine()
                            appendLine("LÍMITES: hasta 250 funciones, 250 cadenas, 500 símbolos y 10 funciones decompiladas.")
                        }
                    }
                    1 -> formatReportArray(data.optJSONArray("functions")) { item ->
                        buildString {
                            appendLine(item.optString("name", "Función"))
                            appendLine("Dirección: " + item.optString("entry", "N/D"))
                            appendLine("Firma: " + item.optString("signature", "N/D"))
                            appendLine("Direcciones en el cuerpo: " + item.optInt("body_address_count", 0))
                            val code = item.optString("decompiled", "")
                            if (code.isNotBlank()) { appendLine(); appendLine("CÓDIGO DECOMPILADO:"); appendLine(code) }
                            else appendLine("Decompilado no disponible.")
                        }
                    }
                    2 -> formatReportArray(data.optJSONArray("strings")) { item ->
                        item.optString("address", "?") + "  •  " + item.optString("value", "")
                    }
                    3 -> formatReportArray(data.optJSONArray("symbols")) { item ->
                        item.optString("address", "?") + "  •  " + item.optString("type", "") + "  •  " + item.optString("name", "")
                    }
                    else -> formatReportArray(data.optJSONArray("memory_blocks")) { item ->
                        buildString {
                            append(item.optString("name", "Bloque"))
                            appendLine()
                            append(item.optString("start", "?") + " – " + item.optString("end", "?"))
                            appendLine()
                            append("Bytes: " + item.optLong("size", 0))
                            append("  R:" + item.optBoolean("read") + " W:" + item.optBoolean("write") + " X:" + item.optBoolean("execute"))
                        }
                    }
                }
                showReportSection(sections[which], output)
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun formatReportArray(array: org.json.JSONArray?, format: (org.json.JSONObject) -> String): String {
        if (array == null || array.length() == 0) return "No hay datos en esta sección."
        return buildString {
            appendLine("Elementos: " + array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                appendLine("--------------------------------")
                appendLine(format(item))
                appendLine()
            }
        }
    }

    private fun showReportSection(title: String, text: String) {
        val content = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("Cerrar", null).show()
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "archivo"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
    }

    private fun querySize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
        }
        return -1L
    }

    private fun readHeader(input: InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val count = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (count <= 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 0) return "No disponible"
        if (bytes < 1024) return "$bytes bytes"
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.2f KB", bytes / 1024.0)
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object { private const val REQUEST_FILE = 4102; private const val REQUEST_ARCHIVE = 4103; private const val REQUEST_OUTPUT = 4104; private const val REQUEST_ELF = 4105; private const val REQUEST_QEMU = 4106; private const val REQUEST_RIZIN_PACKAGE = 4107 }
}

private data class AnalysisResult(
    val format: String,
    val architecture: String,
    val confidence: String,
    val diagnosis: String,
    val route: String,
    val notes: String
)

private object FileAnalyzer {
    fun inspect(fileName: String, b: ByteArray): AnalysisResult {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        fun u(i: Int) = if (i in b.indices) b[i].toInt() and 0xFF else 0
        fun ascii(offset: Int, value: String): Boolean =
            offset >= 0 && offset + value.length <= b.size &&
                value.indices.all { u(offset + it) == value[it].code }

        if (ascii(0, "XEX2")) return AnalysisResult(
            "Ejecutable Xbox 360 XEX2", "PowerPC personalizado de Xbox 360", "Alta: firma XEX2",
            "Se detectó un ejecutable de Xbox 360. No es un ejecutable Windows ni Android.",
            "Analizar la cabecera XEX, sus metadatos y dependencias; después evaluar las opciones reales de emulación o recompilación.",
            "El formato XEX no se convierte directamente en APK. La compatibilidad depende del hardware, sistema y servicios de Xbox 360."
        )

        if (ascii(0, "MZ")) {
            val peOffset = if (b.size >= 0x40) u(0x3C) or (u(0x3D) shl 8) or (u(0x3E) shl 16) or (u(0x3F) shl 24) else -1
            if (peOffset >= 0 && peOffset + 6 <= b.size && ascii(peOffset, "PE\u0000\u0000")) {
                val machine = u(peOffset + 4) or (u(peOffset + 5) shl 8)
                val arch = when (machine) {
                    0x014c -> "x86 (32 bits)"
                    0x8664 -> "x86-64 (64 bits)"
                    0x01c0, 0x01c4 -> "ARM (32 bits)"
                    0xAA64 -> "ARM64"
                    else -> "Desconocida (PE machine 0x" + machine.toString(16) + ")"
                }
                val dll = ext == "dll"
                return AnalysisResult(if (dll) "Biblioteca Windows PE (DLL)" else "Ejecutable Windows PE", arch, "Alta: encabezado PE válido",
                    "El archivo usa el formato ejecutable de Windows. Android no ejecuta PE de forma nativa.",
                    if (dll) "Identificar dependencias y buscar equivalentes Android/NDK; una DLL no se transforma directamente en una biblioteca .so."
                    else "Si existe código fuente, recompilar y adaptar APIs. Sin código fuente, estudiar una capa de compatibilidad como Wine/Box64 según arquitectura.",
                    "Las APIs Win32, DirectX, .NET y dependencias externas pueden requerir sustituciones. La arquitectura x86/x64 no coincide necesariamente con el procesador ARM del teléfono.")
            }
            return AnalysisResult("Ejecutable DOS/Windows (cabecera MZ)", "No determinada", "Media",
                "Se encontró una cabecera MZ, pero no se pudo validar el encabezado PE dentro de los primeros bytes.",
                "Analizar el formato completo y sus dependencias antes de elegir entre recompilación o compatibilidad.",
                "Puede ser un ejecutable DOS, un archivo truncado o un formato empaquetado.")
        }

        if (u(0) == 0x7F && ascii(1, "ELF")) {
            val bits = when (u(4)) { 1 -> "32 bits"; 2 -> "64 bits"; else -> "clase desconocida" }
            val machine = u(18) or (u(19) shl 8)
            val arch = when (machine) {
                3 -> "x86 (" + bits + ")"
                40 -> "ARM (" + bits + ")"
                62 -> "x86-64 (" + bits + ")"
                183 -> "ARM64 (" + bits + ")"
                8 -> "MIPS (" + bits + ")"
                else -> "ELF machine " + machine + " (" + bits + ")"
            }
            return AnalysisResult("Ejecutable o biblioteca ELF", arch, "Alta: cabecera ELF válida",
                "ELF es un formato habitual en Linux y sistemas Unix. No implica compatibilidad Android automática.",
                "Comprobar ABI, libc y dependencias. Si es código propio, recompilar con Android NDK para la ABI compatible.",
                "Los binarios Linux suelen depender de glibc u otras bibliotecas que no están disponibles igual en Android (Bionic).")
        }

        if (ascii(0, "FWS") || ascii(0, "CWS") || ascii(0, "ZWS")) {
            val compression = when (u(0).toChar()) { 'F' -> "sin compresión"; 'C' -> "zlib"; else -> "LZMA" }
            return AnalysisResult("Adobe Flash SWF (" + compression + ")", "Bytecode ActionScript; no aplica CPU nativa", "Alta: firma SWF",
                "Se detectó un archivo Flash. La compatibilidad depende de la versión de ActionScript y de las funciones usadas.",
                "Probar con Ruffle. Si hay incompatibilidades, revisar ActionScript, contenido externo, publicidad y llamadas del navegador.",
                "Ruffle no garantiza compatibilidad total con todos los juegos, especialmente algunos proyectos AS3 o que dependan de servidores externos.")
        }

        if (ascii(0x8001, "CD001")) return AnalysisResult("Imagen de disco ISO 9660", "Depende del contenido", "Alta: firma ISO 9660",
            "Es una imagen de disco, no una aplicación Android instalable.",
            "Montar o extraer el contenido, identificar el ejecutable principal y sus recursos; después analizar cada componente.",
            "La ISO por sí sola no revela si el programa puede ejecutarse en Android.")

        if (ascii(0, "PK\u0003\u0004")) {
            val type = when (ext) {
                "apk" -> "Paquete Android APK (contenedor ZIP)"
                "jar" -> "Archivo Java JAR"
                else -> "Archivo ZIP / contenedor comprimido"
            }
            return AnalysisResult(type, "Depende del contenido", "Alta: firma ZIP",
                "El archivo es un contenedor ZIP. La extensión orienta, pero no demuestra que su contenido sea compatible.",
                when (ext) {
                    "apk" -> "Verificar manifiesto, SDK, ABI y firma; instalar solo si procede de una fuente confiable."
                    "jar" -> "Inspeccionar versión de Java y dependencias; Android no ejecuta cualquier JAR de escritorio directamente."
                    else -> "Extraer el contenido y analizar el ejecutable, bibliotecas y recursos internos."
                },
                "Este analizador reconoce la firma del contenedor, pero todavía no inspecciona todos los archivos internos.")
        }

        if (ascii(0, "Rar!\u001A\u0007")) return archive("Archivo RAR", "Extraer y analizar su contenido.")
        if (u(0) == 0x37 && u(1) == 0x7A && u(2) == 0xBC && u(3) == 0xAF)
            return archive("Archivo 7Z", "Extraer y analizar su contenido.")
        if (ascii(0, "MSCF")) return archive("Archivo CAB de Windows", "Extraer y analizar sus componentes.")
        if (b.size > 132 && ascii(128, "DICM")) return unknown("Archivo con firma DICOM", "Identificar qué aplicación utiliza este formato.")
        if (ascii(0, "SQLite format 3")) return unknown("Base de datos SQLite", "Identificar qué aplicación utiliza esta base de datos.")
        if (ascii(0, "dex\n")) return AnalysisResult("Bytecode Android DEX", "Bytecode Dalvik/ART", "Alta: firma DEX",
            "Se detectó bytecode usado por aplicaciones Android.",
            "Analizar el APK contenedor, manifiesto, permisos y bibliotecas nativas asociadas.",
            "Un DEX aislado no suele ser suficiente para instalar una aplicación.")

        return AnalysisResult(
            when (ext) {
                "bin" -> "Archivo BIN (formato ambiguo)"
                "exe" -> "Archivo con extensión EXE (firma no reconocida)"
                "iso" -> "Archivo con extensión ISO (firma no reconocida)"
                "apk" -> "Archivo con extensión APK (firma no reconocida)"
                else -> "Formato no identificado"
            },
            "No determinada", "Baja: extensión o contenido insuficiente",
            "No se reconoció una firma compatible en el encabezado. El archivo puede estar cifrado, comprimido, incompleto o usar otro formato.",
            "Obtener más información sobre el programa, inspeccionar el contenido completo y localizar código fuente o documentación técnica.",
            "No se debe elegir un motor de compatibilidad basándose únicamente en la extensión.")
    }

    private fun archive(format: String, route: String) = AnalysisResult(format, "Depende del contenido", "Alta: firma reconocida",
        "Se reconoció un contenedor. Todavía no se ha inspeccionado su contenido interno.", route,
        "Extraer archivos de forma segura y analizar cada ejecutable y biblioteca por separado.")

    private fun unknown(format: String, route: String) = AnalysisResult(format, "No aplica", "Alta: firma reconocida",
        "Se identificó un formato de datos, no necesariamente un programa ejecutable.", route,
        "El análisis de portabilidad depende de la aplicación que consuma este archivo.")
}
