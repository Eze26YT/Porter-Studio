package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * App-private storage and catalog foundation.
 *
 * Catalog entries describe planned tools only. They are NOT installed engines.
 * No network download or third-party code execution happens here.
 */
internal object LocalEngineManager {
    private const val ROOT_DIRECTORY = "engines"
    private const val PROBE_FILE = ".porter_storage_probe.tmp"
    private const val CATALOG_FILE = "catalog.json"

    enum class EngineStatus {
        NOT_INSTALLED,
        INSTALLING,
        READY,
        BROKEN,
        UPDATE_AVAILABLE
    }

    data class EngineDefinition(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val status: EngineStatus
    )

    data class StorageReport(
        val rootPath: String,
        val installedEngineDirectories: Int,
        val freeBytes: Long,
        val probeHash: String
    )

    private val plannedEngines = listOf(
        EngineDefinition(
            id = "ghidra",
            name = "Ghidra",
            version = "12.2",
            description = "Ingeniería inversa y análisis de binarios.",
            status = EngineStatus.NOT_INSTALLED
        ),
        EngineDefinition(
            id = "llvm",
            name = "LLVM / Clang",
            version = "Por definir",
            description = "Compilador y herramientas de construcción nativa.",
            status = EngineStatus.NOT_INSTALLED
        ),
        EngineDefinition(
            id = "cmake-ninja",
            name = "CMake / Ninja",
            version = "Por definir",
            description = "Sistema de configuración y construcción.",
            status = EngineStatus.NOT_INSTALLED
        ),
        EngineDefinition(
            id = "qemu",
            name = "QEMU",
            version = "Por definir",
            description = "Emulación de arquitecturas y entornos.",
            status = EngineStatus.NOT_INSTALLED
        )
    )

    fun runStorageSelfTest(context: Context): StorageReport {
        val root = engineRoot(context)
        val probe = File(root, PROBE_FILE)
        val payload = "PORTER_STUDIO_LOCAL_STORAGE_V1\nARM64_STORAGE_CHECK\n"
            .toByteArray(Charsets.UTF_8)

        try {
            probe.writeBytes(payload)
            val writtenHash = sha256(probe.readBytes())
            val readBack = probe.readBytes()
            val readHash = sha256(readBack)

            if (!payload.contentEquals(readBack) || writtenHash != readHash) {
                throw IllegalStateException("La verificación de integridad SHA-256 no coincidió.")
            }

            val installedDirectories = root.listFiles()
                ?.count { file ->
                    file.isDirectory && !file.name.startsWith(".") &&
                        File(file, "installed.json").isFile
                } ?: 0

            return StorageReport(
                rootPath = root.absolutePath,
                installedEngineDirectories = installedDirectories,
                freeBytes = root.usableSpace,
                probeHash = readHash
            )
        } finally {
            if (probe.exists() && !probe.delete()) {
                // A leftover probe is harmless; no engine data is touched.
            }
        }
    }

    fun prepareCatalog(context: Context): List<EngineDefinition> {
        val root = engineRoot(context)
        val catalog = JSONArray()

        plannedEngines.forEach { engine ->
            catalog.put(
                JSONObject().apply {
                    put("id", engine.id)
                    put("name", engine.name)
                    put("version", engine.version)
                    put("description", engine.description)
                    put("status", EngineStatus.NOT_INSTALLED.name)
                }
            )
        }

        val target = File(root, CATALOG_FILE)
        val temporary = File(root, "$CATALOG_FILE.tmp")
        temporary.writeText(
            JSONObject().put("schemaVersion", 1).put("engines", catalog).toString(2),
            Charsets.UTF_8
        )

        val verified = JSONObject(temporary.readText(Charsets.UTF_8))
            .optJSONArray("engines")
            ?: throw IllegalStateException("El catálogo generado no es válido.")

        if (verified.length() != plannedEngines.size) {
            temporary.delete()
            throw IllegalStateException("La cantidad de motores del catálogo no coincide.")
        }

        if (target.exists() && !target.delete()) {
            temporary.delete()
            throw IllegalStateException("No se pudo reemplazar el catálogo anterior.")
        }
        if (!temporary.renameTo(target)) {
            temporary.delete()
            throw IllegalStateException("No se pudo guardar el catálogo de forma segura.")
        }

        return plannedEngines
    }

    private fun engineRoot(context: Context): File {
        val root = File(context.filesDir, ROOT_DIRECTORY)
        if (!root.exists() && !root.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio privado de motores.")
        }
        if (!root.isDirectory) {
            throw IllegalStateException("La ruta de motores existe, pero no es un directorio.")
        }
        return root
    }

    private fun sha256(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte) }
    }
}

internal object LocalEngineManagerDialog {
    fun show(context: Context) {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 18))
        }

        val explanation = TextView(context).apply {
            text = "ADMINISTRADOR DE MOTORES LOCALES\n\nEste espacio privado pertenece a Porter Studio. El catálogo organiza las herramientas y sus versiones. Preparar el catálogo NO descarga ni instala motores."
            textSize = 14f
            setTextColor(0xFFE8EEF2.toInt())
            setPadding(0, 0, 0, dp(context, 14))
        }
        column.addView(explanation)

        val result = TextView(context).apply {
            text = "Almacenamiento privado verificado. Todavía no hay motores instalados."
            textSize = 13f
            setTextColor(0xFFB7C7D3.toInt())
            setPadding(0, 0, 0, dp(context, 12))
            setTextIsSelectable(true)
        }
        column.addView(result)

        val catalogButton = Button(context).apply {
            text = "PREPARAR CATÁLOGO LOCAL"
            setOnClickListener {
                isEnabled = false
                text = "PREPARANDO…"
                thread(name = "porter-engine-catalog") {
                    val message = try {
                        val engines = LocalEngineManager.prepareCatalog(context)
                        buildString {
                            append("CATÁLOGO LOCAL PREPARADO\n\n")
                            append("Guardado en:\n")
                            append(context.filesDir.absolutePath)
                            append("/engines/catalog.json\n\n")
                            engines.forEach { engine ->
                                append("• ${engine.name} ${engine.version}\n")
                                append("  Estado: NO INSTALADO\n")
                                append("  ${engine.description}\n\n")
                            }
                            append("No se descargó ni instaló ningún motor.")
                        }
                    } catch (error: Exception) {
                        "NO SE PUDO PREPARAR EL CATÁLOGO\n\n" +
                            "${error.javaClass.simpleName}: ${error.message ?: "Sin detalle"}"
                    }
                    (context as? android.app.Activity)?.runOnUiThread {
                        result.text = message
                        isEnabled = true
                        text = "ACTUALIZAR CATÁLOGO"
                    }
                }
            }
        }
        column.addView(catalogButton, LinearLayout.LayoutParams(-1, dp(context, 52)))

        val installerTestButton = Button(context).apply {
            text = "PROBAR INSTALADOR LOCAL"
            setOnClickListener {
                isEnabled = false
                text = "PROBANDO INSTALADOR…"
                thread(name = "porter-installer-self-test") {
                    val message = try {
                        val test = LocalEngineInstaller.runSelfTest(context)
                        buildString {
                            append("PRUEBA DEL INSTALADOR LOCAL\\n\\n")
                            append("Instalación y SHA-256: ")
                            append(if (test.installedAndVerified) "CORRECTOS" else "FALLÓ")
                            append("\\nDetección de alteraciones: ")
                            append(if (test.tamperingDetected) "CORRECTA" else "FALLÓ")
                            append("\\nLimpieza de archivos de prueba: ")
                            append(if (test.temporaryDataCleaned) "CORRECTA" else "REVISAR")
                            append("\\n\\nDiagnóstico: ")
                            append(test.diagnostic)
                            append("\\n\\nSe utilizó un archivo de texto de prueba; no se descargó ni instaló ningún motor real.")
                        }
                    } catch (error: Exception) {
                        "PRUEBA DEL INSTALADOR FALLIDA\\n\\n" +
                            "${error.javaClass.simpleName}: ${error.message ?: "Sin detalle"}"
                    }
                    (context as? android.app.Activity)?.runOnUiThread {
                        result.text = message
                        isEnabled = true
                        text = "VOLVER A PROBAR INSTALADOR"
                    }
                }
            }
        }
        column.addView(installerTestButton, LinearLayout.LayoutParams(-1, dp(context, 52)).apply {
            topMargin = dp(context, 8)
        })

        val testButton = Button(context).apply {
            text = "VOLVER A PROBAR ALMACENAMIENTO"
            setOnClickListener {
                isEnabled = false
                text = "COMPROBANDO…"
                thread(name = "porter-storage-test") {
                    val message = try {
                        val report = LocalEngineManager.runStorageSelfTest(context)
                        "ALMACENAMIENTO LOCAL CONFIRMADO\n\n" +
                            "Directorio privado:\n${report.rootPath}\n\n" +
                            "Escritura y lectura: CORRECTAS\n" +
                            "Integridad SHA-256: CORRECTA\n" +
                            "SHA-256: ${report.probeHash}\n\n" +
                            "Motores instalados: ${report.installedEngineDirectories}\n" +
                            "Espacio disponible: ${formatBytes(report.freeBytes)}"
                    } catch (error: Exception) {
                        "PRUEBA FALLIDA\n\n" +
                            "${error.javaClass.simpleName}: ${error.message ?: "Sin detalle"}"
                    }
                    (context as? android.app.Activity)?.runOnUiThread {
                        result.text = message
                        isEnabled = true
                        text = "VOLVER A PROBAR ALMACENAMIENTO"
                    }
                }
            }
        }
        column.addView(testButton, LinearLayout.LayoutParams(-1, dp(context, 52)).apply {
            topMargin = dp(context, 8)
        })

        val scroll = ScrollView(context).apply { addView(column) }
        AlertDialog.Builder(context)
            .setTitle("Porter Studio · Motores locales")
            .setView(scroll)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes bytes"
        if (bytes < 1024L * 1024L) return "%.1f KB".format(bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return "%.1f MB".format(bytes / (1024.0 * 1024.0))
        return "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
