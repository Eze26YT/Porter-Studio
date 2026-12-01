package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class NativeRuntimeProbeActivity : Activity() {
    private external fun nativeProbe(): String
    private external fun nativeProbePtrace(): String
    private external fun nativeProbeExec(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val output = TextView(this).apply {
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(32, 40, 32, 32)
            text = "PORTER STUDIO · MOTOR NATIVO ARM64\n\nEjecutando pruebas del entorno…"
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
        return try {
            // Android loads packaged .so libraries through its supported linker.
            System.loadLibrary("porter_native_probe")
            val nativeOutput = nativeProbe()
            val ptraceOutput = nativeProbePtrace()
            val execOutput = nativeProbeExec()
            val nativeSection = if (nativeOutput.contains("PORTER_NATIVE_PROBE_OK")) {
                "BIBLIOTECA NATIVA JNI CONFIRMADA\n\n$nativeOutput"
            } else {
                "PRUEBA JNI FALLIDA\n\n$nativeOutput"
            }
            val ptraceSection = when {
                ptraceOutput.contains("PORTER_PTRACE_OK") ->
                    "PRUEBA PTRACE: DISPONIBLE\n$ptraceOutput"
                ptraceOutput.contains("PORTER_PTRACE_BLOCKED") ->
                    "PRUEBA PTRACE: BLOQUEADA\n$ptraceOutput"
                else ->
                    "PRUEBA PTRACE: INCONCLUSA\n$ptraceOutput"
            }
            val execSection = when {
                execOutput.contains("PORTER_EXEC_OK") ->
                    "PRUEBA FORK / EXEC: CORRECTA\n$execOutput"
                execOutput.contains("PORTER_EXEC_BLOCKED") ||
                    execOutput.contains("PORTER_EXEC_UNAVAILABLE") ||
                    execOutput.contains("PORTER_EXEC_FAILED") ->
                    "PRUEBA FORK / EXEC: FALLÓ\n$execOutput"
                else ->
                    "PRUEBA FORK / EXEC: INCONCLUSA\n$execOutput"
            }
            nativeSection + "\n\n" + ptraceSection + "\n\n" + execSection +
                "\n\nLa prueba ejecuta un comando del sistema Android. No demuestra que se puedan ejecutar binarios desde el almacenamiento privado ni que PRoot, glibc o Ghidra sean compatibles."
        } catch (e: UnsatisfiedLinkError) {
            "NO SE PUDO CARGAR LA BIBLIOTECA NATIVA\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle") +
                "\n\nComprobaremos la compilación y el empaquetado de libporter_native_probe.so."
        } catch (e: Exception) {
            "FALLÓ LA PRUEBA NATIVA\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle")
        }
    }
}
