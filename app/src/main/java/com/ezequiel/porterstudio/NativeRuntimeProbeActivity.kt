package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class NativeRuntimeProbeActivity : Activity() {
    private external fun nativeProbe(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val output = TextView(this).apply {
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(32, 40, 32, 32)
            text = "PORTER STUDIO · MOTOR NATIVO ARM64\n\nCargando biblioteca nativa…"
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
            if (nativeOutput.contains("PORTER_NATIVE_PROBE_OK")) {
                "BIBLIOTECA NATIVA JNI CONFIRMADA\n\n" +
                    nativeOutput +
                    "\n\nEsta prueba confirma que Porter Studio cargó y ejecutó código ARM64 " +
                    "mediante una biblioteca nativa Android. Todavía no demuestra que Ghidra " +
                    "o un entorno Linux completo sean compatibles."
            } else {
                "LA BIBLIOTECA JNI SE CARGÓ, PERO LA PRUEBA FALLÓ\n\n" + nativeOutput
            }
        } catch (e: UnsatisfiedLinkError) {
            "NO SE PUDO CARGAR LA BIBLIOTECA NATIVA\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle") +
                "\n\nComprobaremos la compilación y el empaquetado de libporter_native_probe.so."
        } catch (e: Exception) {
            "FALLÓ LA PRUEBA JNI\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle")
        }
    }
}
