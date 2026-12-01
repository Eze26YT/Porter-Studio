package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

class NativeRuntimeProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val output = TextView(this).apply {
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(32, 40, 32, 32)
            text = "PORTER STUDIO · MOTOR NATIVO ARM64\\n\\nEjecutando prueba…"
        }
        setContentView(ScrollView(this).apply {
            addView(LinearLayout(this@NativeRuntimeProbeActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(output)
            })
        })

        Thread {
            val result = runProbe()
            runOnUiThread { output.text = result }
        }.start()
    }

    private fun runProbe(): String {
        val executable = File(filesDir, "porter_native_probe")
        return try {
            assets.open("porter_native_probe").use { input ->
                executable.outputStream().use { output -> input.copyTo(output) }
            }

            if (!executable.setExecutable(true, true)) {
                return "PRUEBA NO COMPLETADA\\n\\nAndroid no permitió marcar el ejecutable como ejecutable.\\nRuta: ${executable.absolutePath}"
            }

            val process = ProcessBuilder(executable.absolutePath)
                .directory(filesDir)
                .redirectErrorStream(true)
                .start()

            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return "TIEMPO AGOTADO\\n\\nEl proceso nativo no terminó en 10 segundos."
            }

            val processOutput = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val status = process.exitValue()
            if (status == 0 && processOutput.contains("PORTER_NATIVE_PROBE_OK")) {
                "EJECUCIÓN NATIVA CONFIRMADA\\n\\n$processOutput\\n\\nCódigo de salida: $status\\n\\nEsta prueba confirma que Porter Studio pudo ejecutar un binario Android ARM64 desde su almacenamiento privado. Todavía no demuestra que Ghidra o un entorno Linux completo sean compatibles."
            } else {
                "EL BINARIO SE INICIÓ, PERO LA PRUEBA FALLÓ\\n\\n$processOutput\\n\\nCódigo de salida: $status"
            }
        } catch (e: FileNotFoundException) {
            val packagedAssets = assets.list("")?.joinToString(", ").orEmpty()
            "FALTA EL BINARIO EN LA APK\\n\\nNo se encontró el recurso: porter_native_probe\\nRecursos incluidos: ${packagedAssets.ifBlank { "(ninguno)" }}\\n\\nEsto es un problema de empaquetado, todavía no una restricción de Android al ejecutar binarios."
        } catch (e: Exception) {
            "NO SE PUDO EJECUTAR EL BINARIO\\n\\nTipo: ${e.javaClass.simpleName}\\nDetalle: ${e.message ?: "sin detalle"}\\n\\nEsta prueba aún no confirma si Android bloquea la ejecución."
        } finally {
            executable.delete()
        }
    }
}
