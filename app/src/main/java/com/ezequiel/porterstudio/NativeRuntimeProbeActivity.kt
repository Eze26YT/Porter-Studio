package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class NativeRuntimeProbeActivity : Activity() {
    private external fun nativeProbe(): String
    private external fun nativeProbePtrace(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val output = TextView(this).apply {
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(32, 40, 32, 32)
            text = "PORTER STUDIO · MOTOR NATIVO ARM64\\n\\nEjecutando pruebas del entorno…"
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
            val nativeSection = if (nativeOutput.contains("PORTER_NATIVE_PROBE_OK")) {
                "BIBLIOTECA NATIVA JNI CONFIRMADA\\n\\n$nativeOutput"
            } else {
                "PRUEBA JNI FALLIDA\\n\\n$nativeOutput"
            }
            val ptraceSection = when {
                ptraceOutput.contains("PORTER_PTRACE_OK") ->
                    "PRUEBA PTRACE: DISPONIBLE\\n$ptraceOutput"
                ptraceOutput.contains("PORTER_PTRACE_BLOCKED") ->
                    "PRUEBA PTRACE: BLOQUEADA\\n$ptraceOutput"
                else ->
                    "PRUEBA PTRACE: INCONCLUSA\\n$ptraceOutput"
            }
            nativeSection + "\\n\\n" + ptraceSection +
                "\\n\\nPTRACE es un requisito importante para evaluar PRoot. Que esta prueba funcione " +
                "no garantiza que PRoot, glibc ni Ghidra puedan ejecutarse dentro de Android."
        } catch (e: UnsatisfiedLinkError) {
            "NO SE PUDO CARGAR LA BIBLIOTECA NATIVA\\n\\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\\nDetalle: " + (e.message ?: "sin detalle") +
                "\\n\\nComprobaremos la compilación y el empaquetado de libporter_native_probe.so."
        } catch (e: Exception) {
            "FALLÓ LA PRUEBA NATIVA\\n\\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\\nDetalle: " + (e.message ?: "sin detalle")
        }
    }
}
