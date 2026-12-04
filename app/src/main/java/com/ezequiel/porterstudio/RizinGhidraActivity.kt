package com.ezequiel.porterstudio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.AdapterView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.UUID

/**
 * Runs the locally imported Rizin + Ghidra package inside the existing Debian/PRoot rootfs.
 * Input binaries are copied into a unique app-private job directory under Debian's /root.
 */
class RizinGhidraActivity : Activity() {
    private lateinit var selectedLabel: TextView
    private lateinit var output: TextView
    private lateinit var diagnosticHeader: TextView
    private lateinit var diagnosticOutput: TextView
    private lateinit var diagnosticScroll: ScrollView
    private lateinit var chooseButton: Button
    private lateinit var useRizinButton: Button
    private lateinit var analyzeButton: Button
    private lateinit var disassembleButton: Button
    private lateinit var decompileButton: Button
    private lateinit var resultSummary: TextView
    private lateinit var resultHeader: TextView
    private lateinit var functionSpinner: Spinner
    private lateinit var functionLabel: TextView
    private val functions = mutableListOf<FunctionEntry>()
    private var selectedFunction: FunctionEntry? = null
    private val resultTabs = mutableMapOf<EngineAction, Button>()
    private val results = mutableMapOf<EngineAction, String>()
    private val resultFunctionNames = mutableMapOf<EngineAction, String>()
    private val resultFunctionAddresses = mutableMapOf<EngineAction, Long>()
    private var activeResultAction: EngineAction? = null
    private var selectedBinary: File? = null
    private var selectedDisplayName: String = ""

    private external fun nativeRunCommand(
        executablePath: String,
        loaderPath: String,
        rootfsPath: String,
        tempPath: String,
        commandPath: String,
        commandArg: String?,
        bindSystem: Boolean
    ): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            System.loadLibrary("porter_native_probe")
        } catch (error: UnsatisfiedLinkError) {
            showFatal("No se pudo cargar el ejecutor nativo de Porter Studio.\n\n${error.message}")
            return
        }
        buildScreen()
        val rootfs = File(filesDir, "porter-linux/rootfs")
        if (!File(filesDir, "porter-linux/rootfs-installed.txt").isFile ||
            !File(rootfs, "etc/os-release").isFile) {
            setBusy(false)
            output.text = "DEBIAN NO ESTÁ DISPONIBLE\n\nDeja que Porter Studio termine la preparación automática de Debian ARM64. No se modificó ningún archivo."
            chooseButton.isEnabled = false
            return
        }
        val engine = File(rootfs, "opt/porter-engines/rizin-ghidra/0.9.1-ghidra-0.9.0-arm64-clean1")
        if (!File(engine, "run-rizin.sh").isFile ||
            !File(engine, "rizin/bin/rizin").isFile ||
            !File(engine, "lib/rizin/plugins/core_ghidra.so").isFile) {
            output.text = "MOTOR RIZIN + GHIDRA NO ENCONTRADO\n\nDeja que termine la preparación automática del entorno integrado y vuelve a abrir esta pantalla."
            chooseButton.isEnabled = false
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(18))
            setBackgroundColor(0xFF101820.toInt())
        }
        val title = TextView(this).apply {
            text = "INGENIERÍA INVERSA"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(-1)
        }
        val subtitle = TextView(this).apply {
            text = "RIZIN 0.9.1 · GHIDRA · SLEIGH ARM64"
            textSize = 12f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(5), 0, dp(14))
        }
        selectedLabel = TextView(this).apply {
            text = "Ningún ejecutable seleccionado."
            textSize = 13f
            setTextColor(0xFFB7C7D3.toInt())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF1B2935.toInt())
        }
        chooseButton = Button(this).apply {
            text = "SELECCIONAR ELF EXTERNO"
            setOnClickListener { openBinaryPicker() }
        }
        useRizinButton = Button(this).apply {
            text = "USAR EJECUTABLE RIZIN INSTALADO"
            setOnClickListener { prepareBundledRizin() }
        }
        analyzeButton = makeActionButton("ANALIZAR ELF · LISTAR FUNCIONES") { runEngine(EngineAction.ANALYZE) }
        functionLabel = TextView(this).apply {
            text = "FUNCIÓN SELECCIONADA: analiza primero el ejecutable"
            textSize = 12f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(dp(4), dp(10), dp(4), dp(4))
        }
        functionSpinner = Spinner(this).apply {
            isEnabled = false
            setBackgroundColor(0xFF1B2935.toInt())
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) { selectedFunction = null }
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedFunction = functions.getOrNull(position)
                    val fn = selectedFunction
                    functionLabel.text = if (fn == null) "FUNCIÓN SELECCIONADA: ninguna" else
                        "FUNCIÓN: ${fn.name} · 0x${fn.offset.toString(16).uppercase()} · ${fn.size} bytes"
                    if (::resultSummary.isInitialized) updateResultSummary()
                }
            }
        }
        disassembleButton = makeActionButton("DESENSAMBLAR FUNCIÓN SELECCIONADA") { runEngine(EngineAction.DISASSEMBLE) }
        decompileButton = makeActionButton("DESCOMPILAR FUNCIÓN · GHIDRA") { runEngine(EngineAction.DECOMPILE) }
        resultHeader = TextView(this).apply {
            text = "PANEL DE RESULTADOS · elige una pestaña cuando haya datos disponibles"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFE7EEF4.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFF1B2935.toInt())
        }
        resultSummary = TextView(this).apply {
            text = "ESTADO DE RESULTADOS\nAún no hay operaciones ejecutadas."
            textSize = 11f
            setTextColor(0xFF9FB2C1.toInt())
            setPadding(dp(4), dp(8), dp(4), dp(6))
        }
        setBusy(false)
        output = TextView(this).apply {
            text = "Selecciona un ejecutable ELF para comenzar.\n\nEl archivo se copiará a un directorio privado de Debian. El original seleccionado no se modifica."
            textSize = 12f
            setTextColor(0xFFE7EEF4.toInt())
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF17232D.toInt())
        }
        val scroll = ScrollView(this).apply {
            addView(output)
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarFadeDuration = 0
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            verticalScrollbarPosition = View.SCROLLBAR_POSITION_RIGHT
        }
        diagnosticHeader = TextView(this).apply {
            text = "DIAGNÓSTICO DE VARIABLES RIZIN"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF55D6BE.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFF1B2935.toInt())
        }
        diagnosticOutput = TextView(this).apply {
            text = "El diagnóstico aparecerá aquí al descompilar una función."
            textSize = 11f
            setTextColor(0xFFE7EEF4.toInt())
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF17232D.toInt())
        }
        diagnosticScroll = ScrollView(this).apply {
            addView(diagnosticOutput)
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarFadeDuration = 0
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            verticalScrollbarPosition = View.SCROLLBAR_POSITION_RIGHT
            visibility = View.GONE
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(selectedLabel, LinearLayout.LayoutParams(-1, -2))
        root.addView(chooseButton, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })
        root.addView(useRizinButton, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(6) })
        root.addView(analyzeButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        root.addView(functionLabel, LinearLayout.LayoutParams(-1, -2))
        root.addView(functionSpinner, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) })
        root.addView(disassembleButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        root.addView(decompileButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        addResultTab(tabs, EngineAction.ANALYZE, "FUNCIONES")
        addResultTab(tabs, EngineAction.DISASSEMBLE, "ASM")
        addResultTab(tabs, EngineAction.DECOMPILE, "GHIDRA")
        root.addView(tabs, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(resultHeader, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        root.addView(resultSummary, LinearLayout.LayoutParams(-1, -2))
        // Keep an independently scrollable results panel inside the scrollable full section.
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(380)).apply { topMargin = dp(6) })
        root.addView(diagnosticHeader, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        root.addView(diagnosticScroll, LinearLayout.LayoutParams(-1, dp(240)).apply { topMargin = dp(4) })
        diagnosticHeader.visibility = View.GONE
        val sectionScroll = ScrollView(this).apply {
            addView(root)
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarFadeDuration = 0
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            verticalScrollbarPosition = View.SCROLLBAR_POSITION_RIGHT
        }
        setContentView(sectionScroll)
    }

    private fun makeActionButton(label: String, action: () -> Unit): Button =
        Button(this).apply { text = label; setOnClickListener { action() } }

    private fun addResultTab(parent: LinearLayout, action: EngineAction, label: String) {
        val tab = Button(this).apply {
            text = label
            isEnabled = false
            textSize = 10f
            setPadding(dp(2), 0, dp(2), 0)
            setOnClickListener { showResult(action) }
        }
        resultTabs[action] = tab
        styleResultTab(action)
        parent.addView(tab, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
    }

    private fun styleResultTab(action: EngineAction) {
        val tab = resultTabs[action] ?: return
        val active = activeResultAction == action
        tab.isSelected = active
        tab.setTextColor(if (active) 0xFF071B1B.toInt() else 0xFFB7C7D3.toInt())
        tab.setBackgroundColor(if (active) 0xFF55D6BE.toInt() else 0xFF1B2935.toInt())
    }

    private fun refreshResultTabStyles() {
        for (action in resultTabs.keys) styleResultTab(action)
    }

    private fun showResult(action: EngineAction) {
        val raw = results[action] ?: return
        activeResultAction = action
        val diagnosticMarker = "\n\n=== DIAGNÓSTICO DE VARIABLES RIZIN · afvlj ===\n"
        val hasDiagnostic = action == EngineAction.DECOMPILE && raw.contains(diagnosticMarker)
        val mainRaw = if (hasDiagnostic) raw.substringBefore(diagnosticMarker) else raw
        val diagnosticRaw = if (hasDiagnostic) raw.substringAfter(diagnosticMarker) else ""
        diagnosticHeader.visibility = if (action == EngineAction.DECOMPILE) View.VISIBLE else View.GONE
        diagnosticScroll.visibility = if (action == EngineAction.DECOMPILE) View.VISIBLE else View.GONE
        if (action == EngineAction.DECOMPILE) {
            diagnosticHeader.text = "DIAGNÓSTICO DE VARIABLES RIZIN · afvlj"
            diagnosticOutput.text = if (hasDiagnostic && diagnosticRaw.isNotBlank()) diagnosticRaw
                else "No se recibió el bloque de diagnóstico en esta ejecución."
            diagnosticScroll.post { diagnosticScroll.scrollTo(0, 0) }
        }
        val lines = mainRaw.lines()
        val preview = lines.take(MAX_PREVIEW_LINES).joinToString("\n")
        val clipped = lines.size > MAX_PREVIEW_LINES || mainRaw.length > MAX_PREVIEW_CHARS
        val safePreview = if (preview.length > MAX_PREVIEW_CHARS) preview.take(MAX_PREVIEW_CHARS) else preview
        val title = when (action) {
            EngineAction.ANALYZE -> "FUNCIONES Y DATOS ELF"
            EngineAction.DISASSEMBLE -> "DESENSAMBLADO · ${resultFunctionNames[action] ?: "FUNCIÓN"}"
            EngineAction.DECOMPILE -> "PSEUDOCÓDIGO · ${resultFunctionNames[action] ?: "GHIDRA"}"
        }
        val functionName = resultFunctionNames[action]
        val functionAddress = resultFunctionAddresses[action]
        val context = if (action == EngineAction.ANALYZE) {
            "Funciones detectadas: ${functions.size}"
        } else {
            "Función: ${functionName ?: "N/D"} · Dirección: ${functionAddress?.let { "0x${it.toString(16).uppercase()}" } ?: "N/D"}"
        }
        resultHeader.text = "$title\n$context\nMotor: ${if (action == EngineAction.DECOMPILE) "Ghidra" else "Rizin"}"
        output.text = "$title\nARCHIVO: $selectedDisplayName\n$context\nLíneas recibidas: ${lines.size}" +
            (if (clipped) "\nVista resumida: se muestran las primeras $MAX_PREVIEW_LINES líneas. El resultado completo permanece guardado durante esta sesión." else "") +
            "\n\n" + safePreview
        resultTabs[action]?.isEnabled = true
        refreshResultTabStyles()
    }

    private fun updateResultSummary() {
        val labels = listOf(
            EngineAction.ANALYZE to "Funciones",
            EngineAction.DISASSEMBLE to "Desensamblado",
            EngineAction.DECOMPILE to "Ghidra"
        )
        resultSummary.text = buildString {
            append("ESTADO DE RESULTADOS\n")
            val current = selectedFunction
            if (current != null) append("Selección actual: ${current.name} · 0x${current.offset.toString(16).uppercase()}\n")
            for ((action, label) in labels) {
                val raw = results[action]
                append(label).append(": ")
                if (raw == null) {
                    append("Pendiente")
                } else {
                    append("${raw.lines().size} líneas")
                    val name = resultFunctionNames[action]
                    val address = resultFunctionAddresses[action]
                    if (name != null && address != null) {
                        append(" · $name @ 0x${address.toString(16).uppercase()}")
                        if (current != null && current.offset != address) append(" (otra función)")
                    }
                }
                appendLine()
            }
            append("Los paneles ASM y GHIDRA son independientes; cada uno identifica la función que analizó.")
        }
    }

    private fun setBusy(busy: Boolean) {
        if (::chooseButton.isInitialized) chooseButton.isEnabled = !busy
        if (::useRizinButton.isInitialized) useRizinButton.isEnabled = !busy
        if (::analyzeButton.isInitialized) analyzeButton.isEnabled = !busy && selectedBinary != null
        if (::disassembleButton.isInitialized) disassembleButton.isEnabled = !busy && selectedBinary != null
        if (::decompileButton.isInitialized) decompileButton.isEnabled = !busy && selectedBinary != null
        if (::functionSpinner.isInitialized) functionSpinner.isEnabled = !busy && functions.isNotEmpty()
    }

    private fun resetAnalysisState() {
        functions.clear()
        selectedFunction = null
        results.clear()
        resultFunctionNames.clear()
        resultFunctionAddresses.clear()
        activeResultAction = null
        if (::resultHeader.isInitialized) resultHeader.text = "PANEL DE RESULTADOS · elige una pestaña cuando haya datos disponibles"
        if (::functionSpinner.isInitialized) {
            functionSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, emptyList<String>())
            functionSpinner.isEnabled = false
        }
        if (::functionLabel.isInitialized) functionLabel.text = "FUNCIÓN SELECCIONADA: analiza primero el ejecutable"
        if (::resultSummary.isInitialized) resultSummary.text = "RESULTADOS\nAún no hay operaciones ejecutadas."
        for (tab in resultTabs.values) tab.isEnabled = false
        refreshResultTabStyles()
    }

    /**
     * Selects the already-installed Rizin ELF from the app-private Debian rootfs.
     * This avoids Android's document picker, which cannot browse the private rootfs.
     */
    private fun prepareBundledRizin() {
        val rootfs = File(filesDir, "porter-linux/rootfs")
        val source = File(rootfs, "opt/porter-engines/rizin-ghidra/0.9.1-ghidra-0.9.0-arm64-clean1/rizin/bin/rizin")
        if (!source.isFile || !source.canRead()) {
            output.text = "NO SE ENCONTRÓ EL EJECUTABLE RIZIN\n\nRuta esperada dentro de Debian:\n/opt/porter-engines/rizin-ghidra/0.9.1-ghidra-0.9.0-arm64-clean1/rizin/bin/rizin"
            return
        }
        setBusy(true)
        output.text = "PREPARANDO EL EJECUTABLE RIZIN INSTALADO…"
        Thread {
            try {
                val jobId = UUID.randomUUID().toString().replace("-", "").take(16)
                val jobDir = File(rootfs, "root/porter-studio-jobs/$jobId")
                check(jobDir.mkdirs()) { "No se pudo crear un directorio privado de trabajo." }
                val target = File(jobDir, "rizin")
                source.inputStream().use { input ->
                    val header = ByteArray(4)
                    var read = 0
                    while (read < header.size) {
                        val count = input.read(header, read, header.size - read)
                        if (count <= 0) break
                        read += count
                    }
                    require(read == 4 && header.contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46))) {
                        "El ejecutable instalado no tiene una cabecera ELF válida."
                    }
                    target.outputStream().use { out ->
                        out.write(header)
                        val buffer = ByteArray(64 * 1024)
                        var total = header.size.toLong()
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 512L * 1024L * 1024L) { "El ejecutable supera el límite de 512 MiB." }
                            out.write(buffer, 0, count)
                        }
                    }
                }
                check(target.isFile && target.length() > 4L) { "La copia del ejecutable está vacía o incompleta." }
                runOnUiThread {
                    selectedBinary = target
                    resetAnalysisState()
                    selectedDisplayName = "Rizin instalado (rizin)"
                    selectedLabel.text = "Archivo: Rizin instalado\nTamaño: ${formatSize(target.length())}\nCopia privada: /root/porter-studio-jobs/$jobId/rizin"
                    output.text = "EJECUTABLE RIZIN PREPARADO\n\nSe copió una copia de trabajo del motor instalado. El original permanece intacto. Ahora puedes probar las operaciones."
                    setBusy(false)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    output.text = "NO SE PUDO PREPARAR RIZIN\n\n${error.message ?: error.javaClass.simpleName}"
                    setBusy(false)
                }
            }
        }.start()
    }

    private fun openBinaryPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_BINARY)
    }

    @Deprecated("Using the platform result callback for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_BINARY || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        chooseButton.isEnabled = false
        output.text = "COPIANDO EJECUTABLE A DEBIAN…"
        Thread {
            try {
                val displayName = queryName(uri)
                val rootfs = File(filesDir, "porter-linux/rootfs")
                val jobId = UUID.randomUUID().toString().replace("-", "").take(16)
                val jobDir = File(rootfs, "root/porter-studio-jobs/$jobId")
                check(jobDir.mkdirs()) { "No se pudo crear un directorio privado de trabajo." }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "input.elf" }
                val target = File(jobDir, safeName)
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Android no permitió leer el archivo seleccionado.")
                input.use { source ->
                    val header = ByteArray(4)
                    var headerRead = 0
                    while (headerRead < header.size) {
                        val count = source.read(header, headerRead, header.size - headerRead)
                        if (count <= 0) break
                        headerRead += count
                    }
                    require(headerRead == 4 && header.contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46))) {
                        "El archivo seleccionado no tiene una cabecera ELF válida."
                    }
                    target.outputStream().use { outputStream ->
                        outputStream.write(header)
                        val buffer = ByteArray(64 * 1024)
                        var total = header.size.toLong()
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 512L * 1024L * 1024L) {
                                "El ejecutable supera el límite inicial de 512 MiB."
                            }
                            outputStream.write(buffer, 0, count)
                        }
                    }
                }
                if (!target.isFile || target.length() <= 4L) throw IllegalStateException("El archivo está vacío o incompleto.")
                runOnUiThread {
                    selectedBinary = target
                    resetAnalysisState()
                    selectedDisplayName = displayName
                    selectedLabel.text = "Archivo: $displayName\nTamaño: ${formatSize(target.length())}\nCopia privada: /root/porter-studio-jobs/$jobId/$safeName"
                    output.text = "ARCHIVO PREPARADO\n\n$displayName\n\nLa copia está dentro de Debian. El archivo original permanece intacto. Elige una operación."
                    setBusy(false)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    output.text = "NO SE PUDO PREPARAR EL ARCHIVO\n\n${error.message ?: error.javaClass.simpleName}"
                    chooseButton.isEnabled = true
                    setBusy(false)
                }
            }
        }.start()
    }

    private data class FunctionEntry(val offset: Long, val name: String, val size: Long, val isImported: Boolean)

    /**
     * Rizin can emit ANSI terminal controls (for example ESC[2K) before JSON.
     * Do not use indexOf('['): the '[' in an ANSI sequence is not the JSON array.
     * Extract the first balanced top-level JSON array while respecting quoted strings.
     */
    private fun extractFunctionArray(raw: String): JSONArray? {
        val withoutAnsi = raw
            .replace(Regex("\u001B\\[[0-?]*[ -/]*[@-~]"), "")
            .replace("\r", "")
        val cleaned = withoutAnsi.filter { it == '\n' || it == '\t' || it >= ' ' }

        var start = -1
        for (i in cleaned.indices) {
            if (cleaned[i] != '[') continue
            var next = i + 1
            while (next < cleaned.length && cleaned[next].isWhitespace()) next++
            if (next < cleaned.length && (cleaned[next] == '{' || cleaned[next] == ']')) {
                start = i
                break
            }
        }
        if (start < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until cleaned.length) {
            val ch = cleaned[i]
            if (inString) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == '"') inString = false
                continue
            }
            when (ch) {
                '"' -> inString = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        return try {
                            JSONArray(cleaned.substring(start, i + 1))
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
        }
        return null
    }

    private fun populateFunctions(raw: String) {
        functions.clear()
        selectedFunction = null
        val array = extractFunctionArray(raw)
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val value = item.opt("offset")
                val offset = when (value) {
                    is Number -> value.toLong()
                    is String -> try {
                        if (value.startsWith("0x", true)) value.substring(2).toLong(16)
                        else value.toLong()
                    } catch (_: Exception) { -1L }
                    else -> -1L
                }
                if (offset < 0) continue
                val name = item.optString("name", "func_${offset.toString(16)}")
                    .ifBlank { "func_${offset.toString(16)}" }
                val size = item.optLong("size", 0L)
                // Rizin names imported PLT stubs with the sym.imp.* convention.
                // Keep this metadata so Ghidra is not asked to decompile a PLT trampoline.
                val symbolType = item.optString("type", "")
                val isImported = name.startsWith("sym.imp.") && (symbolType.isBlank() || symbolType == "sym")
                functions.add(FunctionEntry(offset, name, size, isImported))
            }
        }

        functions.sortBy { it.offset }
        val entryIndex = functions.indexOfFirst { it.name == "entry0" }.let { if (it >= 0) it else 0 }
        val labels = functions.map { fn ->
            "${fn.name}${if (fn.isImported) "  ·  IMPORTADA/PLT" else ""}  ·  0x${fn.offset.toString(16).uppercase()}  ·  ${fn.size} B"
        }
        functionSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        functionSpinner.isEnabled = functions.isNotEmpty()
        if (functions.isNotEmpty()) functionSpinner.setSelection(entryIndex)
        functionLabel.text = if (functions.isEmpty()) {
            "No se pudieron interpretar funciones. Revisa la salida de Rizin."
        } else {
            "FUNCIONES DETECTADAS: ${functions.size} · selecciona una para analizarla"
        }
    }

    private enum class EngineAction { ANALYZE, DISASSEMBLE, DECOMPILE }

    private fun runEngine(action: EngineAction) {
        val binary = selectedBinary ?: return
        val rootfs = File(filesDir, "porter-linux/rootfs")
        val nativeDir = File(applicationInfo.nativeLibraryDir)
        val proot = File(nativeDir, "libporter_proot.so")
        val loader = File(nativeDir, "libporter_proot_loader.so")
        val temp = File(filesDir, "porter-linux/cache/proot-tmp")
        if (!proot.isFile || !loader.isFile) {
            output.text = "No se encontraron los componentes PRoot/loader de Porter Studio."
            return
        }
        if (!temp.exists() && !temp.mkdirs()) {
            output.text = "No se pudo preparar el directorio temporal de PRoot."
            return
        }
        val jobDir = binary.parentFile ?: return
        val engine = "/opt/porter-engines/rizin-ghidra/0.9.1-ghidra-0.9.0-arm64-clean1"
        val guestBinary = "/root/porter-studio-jobs/${jobDir.name}/${binary.name}"
        val script = File(jobDir, when (action) {
            EngineAction.ANALYZE -> "analyze.sh"
            EngineAction.DISASSEMBLE -> "disassemble.sh"
            EngineAction.DECOMPILE -> "decompile.sh"
        })
        // Read the Spinner's live position at click time instead of trusting a cached callback value.
        // This prevents Ghidra/Rizin from reusing the previously selected function if the selection
        // callback has not yet synchronized selectedFunction.
        val targetFunction = if (action == EngineAction.ANALYZE) null else
            functions.getOrNull(functionSpinner.selectedItemPosition).also { selectedFunction = it }
        if (action != EngineAction.ANALYZE && targetFunction == null) {
            output.text = "PRIMERO ANALIZA EL EJECUTABLE\n\nSelecciona una función detectada antes de desensamblarla o descompilarla."
            return
        }
        if (action == EngineAction.DECOMPILE && targetFunction?.isImported == true) {
            val imported = targetFunction
            val explanation = buildString {
                appendLine("SÍMBOLO IMPORTADO · ENTRADA PLT")
                appendLine()
                appendLine("${imported.name} no es una función con lógica propia dentro de este ejecutable.")
                appendLine("Es una entrada PLT de ARM64 que carga la dirección de la función externa y transfiere el control mediante un salto indirecto (br x17).")
                appendLine()
                appendLine("Por eso Ghidra mostraba «Could not recover jumptable» al intentar tratar ese salto como una tabla de saltos. No es una función ausente ni demuestra que el ELF esté dañado.")
                appendLine()
                appendLine("Porter Studio omitió la descompilación de este stub para evitar ese aviso engañoso. Puedes usar DESENSAMBLAR para inspeccionar sus instrucciones, o elegir una función normal para descompilarla con Ghidra.")
            }
            results[EngineAction.DECOMPILE] = explanation
            resultFunctionNames[EngineAction.DECOMPILE] = imported.name
            resultFunctionAddresses[EngineAction.DECOMPILE] = imported.offset
            updateResultSummary()
            resultTabs[EngineAction.DECOMPILE]?.isEnabled = true
            showResult(EngineAction.DECOMPILE)
            setBusy(false)
            return
        }
        val targetAddress = targetFunction?.let { "0x${it.offset.toString(16)}" }
        // Full-binary analysis belongs only to the inventory operation. For a
        // selected function, analyze that function locally to avoid triggering
        // unrelated jump-table/decompiler warnings elsewhere in the ELF.
        val rizinCommand = when (action) {
            EngineAction.ANALYZE -> "aflj"
            EngineAction.DISASSEMBLE -> "s ${targetAddress}; af; pdf"
            EngineAction.DECOMPILE -> "s ${targetAddress}; af; pdg"
        }
        try {
            val guestOutput = "/root/porter-studio-jobs/${jobDir.name}/functions.json"
            val outputRedirect = if (action == EngineAction.ANALYZE) " > '$guestOutput'" else ""
            val variableCapture = if (action == EngineAction.DECOMPILE) {
                val guestVariables = "/root/porter-studio-jobs/${jobDir.name}/function_vars.json"
                val guestVariablesErrors = "/root/porter-studio-jobs/${jobDir.name}/function_vars.stderr"
                "if ! '$engine/run-rizin.sh' -q -e scr.color=0 -c 's ${targetAddress}; af; afvlj' '$guestBinary' > '$guestVariables' 2> '$guestVariablesErrors'; then\n" +
                    "  echo 'PORTER_VARIABLE_CAPTURE_FAILED' > '$guestVariables'\nfi\n"
            } else ""
            val analysisOption = if (action == EngineAction.ANALYZE) "-A " else ""
            val scriptText = "#!/bin/sh\nset -eu\n" + variableCapture +
                "exec '$engine/run-rizin.sh' -q -e scr.color=0 ${analysisOption}-c '$rizinCommand' '$guestBinary'$outputRedirect\n"
            script.writeText(scriptText)
            check(script.setExecutable(true, false)) { "No se pudo marcar el script de análisis como ejecutable." }
        } catch (error: Exception) {
            output.text = "NO SE PUDO PREPARAR EL COMANDO\n\n${error.message}"
            return
        }
        setBusy(true)
        output.text = when (action) {
            EngineAction.ANALYZE -> "ANALIZANDO FUNCIONES CON RIZIN…\n\nSe está generando el inventario de funciones del ejecutable."
            EngineAction.DISASSEMBLE -> "DESENSAMBLANDO ${targetFunction?.name}…\n\nSe está solicitando el código de máquina de la función seleccionada."
            EngineAction.DECOMPILE -> "DESCOMPILANDO ${targetFunction?.name} CON GHIDRA…\n\nLa operación se ejecuta dentro de Debian/PRoot."
        }
        Thread {
            val commandResult = try {
                nativeRunCommand(
                    proot.absolutePath, loader.absolutePath, rootfs.absolutePath,
                    temp.absolutePath, "/root/porter-studio-jobs/${jobDir.name}/${script.name}",
                    null, true
                )
            } catch (error: Exception) {
                "PORTER_RIZIN_EXECUTION_ERROR\n${error.javaClass.simpleName}: ${error.message}"
            }
            val result = if (action == EngineAction.ANALYZE &&
                commandResult.startsWith("PORTER_PROOT_COMMAND_OK")) {
                try {
                    val analysisFile = File(jobDir, "functions.json")
                    check(analysisFile.isFile) { "Rizin terminó, pero no creó functions.json." }
                    check(analysisFile.length() <= 32L * 1024L * 1024L) {
                        "La lista de funciones supera el límite seguro de 32 MiB."
                    }
                    commandResult + "\n" + analysisFile.readText(Charsets.UTF_8)
                } catch (error: Exception) {
                    commandResult + "\nPORTER_RIZIN_OUTPUT_FILE_ERROR\n" +
                        "${error.message ?: error.javaClass.simpleName}"
                }
            } else if (action == EngineAction.DECOMPILE) {
                buildString {
                    append(commandResult)
                    append("\n\n=== DIAGNÓSTICO DE VARIABLES RIZIN · afvlj ===\n")
                    try {
                        val variablesFile = File(jobDir, "function_vars.json")
                        check(variablesFile.isFile) { "Rizin no creó function_vars.json." }
                        check(variablesFile.length() <= 8L * 1024L * 1024L) {
                            "El diagnóstico supera el límite seguro de 8 MiB."
                        }
                        val variablesJson = variablesFile.readText(Charsets.UTF_8).trim()
                        val parsed = JSONTokener(variablesJson).nextValue()
                        check(parsed is JSONArray || parsed is JSONObject) {
                            "afvlj no devolvió un objeto o array JSON válido."
                        }
                        append(variablesJson)
                    } catch (error: Exception) {
                        append("PORTER_VARIABLE_CAPTURE_ERROR\n")
                        append(error.message ?: error.javaClass.simpleName)
                        val errorsFile = File(jobDir, "function_vars.stderr")
                        if (errorsFile.isFile && errorsFile.length() in 1..(1024L * 1024L)) {
                            append("\nSalida de error de Rizin:\n")
                            append(errorsFile.readText(Charsets.UTF_8))
                        }
                    }
                }
            } else commandResult
            runOnUiThread {
                results[action] = result
                if (action == EngineAction.ANALYZE) {
                    populateFunctions(result)
                    resultFunctionNames.remove(action)
                    resultFunctionAddresses.remove(action)
                } else {
                    resultFunctionNames[action] = targetFunction?.name ?: "FUNCIÓN"
                    targetFunction?.let { resultFunctionAddresses[action] = it.offset }
                }
                updateResultSummary()
                resultTabs[action]?.isEnabled = true
                showResult(action)
                setBusy(false)
            }
        }.start()
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0) ?: "input.elf"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "input.elf"
    }

    private fun formatSize(bytes: Long): String =
        if (bytes < 1024) "$bytes bytes" else String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))

    private fun showFatal(message: String) {
        val text = TextView(this).apply {
            text = "INGENIERÍA INVERSA\n\n$message"
            textSize = 15f
            setTextColor(-1)
            setPadding(dp(24), dp(36), dp(24), dp(24))
            setBackgroundColor(0xFF101820.toInt())
        }
        setContentView(text)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_BINARY = 4201
        private const val MAX_PREVIEW_LINES = 120
        private const val MAX_PREVIEW_CHARS = 18000
    }
}
