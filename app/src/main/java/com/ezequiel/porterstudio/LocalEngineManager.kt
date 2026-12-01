package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * First local-engine storage foundation.
 *
 * This manager only prepares and verifies app-private storage. It does not
 * download, install, or execute third-party engines.
 */
internal object LocalEngineManager {
    private const val ROOT_DIRECTORY = "engines"
    private const val PROBE_FILE = ".porter_storage_probe.tmp"

    data class StorageReport(
        val rootPath: String,
        val engineDirectories: Int,
        val freeBytes: Long,
        val probeHash: String
    )

    fun runStorageSelfTest(context: Context): StorageReport {
        val root = File(context.filesDir, ROOT_DIRECTORY)
        if (!root.exists() && !root.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio privado de motores.")
        }
        if (!root.isDirectory) {
            throw IllegalStateException("La ruta de motores existe, pero no es un directorio.")
        }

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

            val directories = root.listFiles()
                ?.count { it.isDirectory && !it.name.startsWith(".") } ?: 0

            return StorageReport(
                rootPath = root.absolutePath,
                engineDirectories = directories,
                freeBytes = root.usableSpace,
                probeHash = readHash
            )
        } finally {
            if (probe.exists() && !probe.delete()) {
                // A leftover probe is harmless; no engine data is touched.
            }
        }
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
            text = "ADMINISTRADOR DE MOTORES LOCALES\n\nEste espacio privado pertenece a Porter Studio. Aquí se guardarán las herramientas y sus versiones, sin depender de Termux ni de Ubuntu.\n\nEstado actual: base de almacenamiento en preparación. Todavía no hay motores instalados."
            textSize = 14f
            setTextColor(0xFFE8EEF2.toInt())
            setPadding(0, 0, 0, dp(context, 14))
        }
        column.addView(explanation)

        val result = TextView(context).apply {
            text = "La prueba comprobará si Porter Studio puede crear su carpeta privada, escribir un archivo temporal, leerlo y verificar su SHA-256."
            textSize = 13f
            setTextColor(0xFFB7C7D3.toInt())
            setPadding(0, 0, 0, dp(context, 12))
            setTextIsSelectable(true)
        }
        column.addView(result)

        val testButton = Button(context).apply {
            text = "PROBAR ALMACENAMIENTO LOCAL"
            setOnClickListener {
                isEnabled = false
                text = "COMPROBANDO…"
                result.text = "Ejecutando prueba de almacenamiento privado…"
                thread(name = "porter-storage-test") {
                    val message = try {
                        val report = LocalEngineManager.runStorageSelfTest(context)
                        "ALMACENAMIENTO LOCAL CONFIRMADO\n\n" +
                            "Directorio privado:\n${report.rootPath}\n\n" +
                            "Prueba de escritura y lectura: CORRECTA\n" +
                            "Integridad SHA-256: CORRECTA\n" +
                            "SHA-256: ${report.probeHash}\n\n" +
                            "Carpetas de motores detectadas: ${report.engineDirectories}\n" +
                            "Espacio disponible aproximado: ${formatBytes(report.freeBytes)}\n\n" +
                            "No se instaló ni descargó ningún motor."
                    } catch (error: Exception) {
                        "PRUEBA DE ALMACENAMIENTO FALLIDA\n\n" +
                            "${error.javaClass.simpleName}: ${error.message ?: "Sin detalle"}"
                    }
                    (context as? android.app.Activity)?.runOnUiThread {
                        result.text = message
                        isEnabled = true
                        text = "VOLVER A PROBAR"
                    }
                }
            }
        }
        column.addView(testButton, LinearLayout.LayoutParams(-1, dp(context, 52)))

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
