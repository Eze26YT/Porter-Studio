package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Typeface
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Integrated tool dashboard. Tool execution is delegated to configured cloud profiles. */
internal object ToolManagerDialog {
    private const val RUNNER_URL =
        "https://github.com/Eze26YT/Porter-Studio/actions/workflows/porting-tool-runner.yml"

    fun show(context: Context) {
        val scroll = ScrollView(context)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 18))
        }
        scroll.addView(column)
        column.addView(TextView(context).apply {
            text = "CENTRO DE MOTORES\n\nSeleccioná una herramienta. INFO DEL MOTOR muestra cómo se integra; EJECUTAR EN NUBE abre el panel del motor cloud de Porter Studio. La ejecución remota está en fase inicial: por ahora prepara y verifica toolchains, todavía no procesa automáticamente archivos privados del teléfono."
            textSize = 15f
            setPadding(0, 0, 0, dp(context, 14))
        })
        PortingToolRegistry.tools.forEach { tool ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
                setBackgroundColor(0xFF1B2935.toInt())
            }
            card.addView(TextView(context).apply {
                text = tool.name
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFF55D6BE.toInt())
            })
            card.addView(TextView(context).apply {
                text = "${tool.purpose}\n\nModo: ${tool.mode.name}\nEntorno: ${tool.availability.name.replace('_', ' ')}\nPlataformas: ${tool.platforms}"
                textSize = 13f
                setTextColor(0xFFE8EEF2.toInt())
                setPadding(0, dp(context, 6), 0, dp(context, 8))
            })
            val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(context).apply {
                text = "INFO DEL MOTOR"
                setOnClickListener {
                    AlertDialog.Builder(context)
                        .setTitle(tool.name)
                        .setMessage("${tool.purpose}\n\n${tool.notes}\n\nEntorno asignado: ${tool.availability.name.replace('_', ' ')}\n\nEsta ficha forma parte de Porter Studio. No implica que el motor ya esté ejecutándose localmente.")
                        .setPositiveButton("Entendido", null).show()
                }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            actions.addView(Button(context).apply {
                text = "EJECUTAR EN NUBE"
                setOnClickListener { openRunner(context, runnerProfile(tool.name)) }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            card.addView(actions)
            column.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 10) })
        }
        column.addView(TextView(context).apply {
            text = "MOTOR CLOUD DISPONIBLE: perfiles Android Native, Multimedia, Flash, Reverse Engineering, Compatibility, Xbox 360 y Diagnostics."
            textSize = 14f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(context, 8), 0, 0)
        })
        AlertDialog.Builder(context).setTitle("Porter Studio · Motores")
            .setView(scroll).setPositiveButton("Cerrar", null).show()
    }

    private fun runnerProfile(name: String): String = when (name) {
        "Android SDK + NDK", "LLVM / Clang", "CMake + Ninja", "Git" -> "android_native"
        "FFmpeg", "SDL2 / SDL3" -> "multimedia"
        "Ruffle" -> "flash"
        "JADX", "Apktool", "Ghidra", "Binary Ninja", "x64dbg", "RenderDoc" -> "reverse_engineering"
        "QEMU", "Box86 / Box64", "Wine", "Proton" -> "compatibility"
        "XenonRecomp" -> "xbox360"
        else -> "diagnostics"
    }

    private fun openRunner(context: Context, profile: String) {
        // GitHub workflow_dispatch currently asks the user to choose the profile.
        val url = RUNNER_URL
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            AlertDialog.Builder(context).setMessage("No se pudo abrir el motor cloud.\n\n$url")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
