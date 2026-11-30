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

/** Tool catalog and launch links. Cloud tools are not falsely marked as phone-installed. */
internal object ToolManagerDialog {
    private const val ACTIONS_URL = "https://github.com/Eze26YT/Porter-Studio/actions"

    fun show(context: Context) {
        val scroll = ScrollView(context)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 18))
        }
        scroll.addView(column)
        column.addView(TextView(context).apply {
            text = "GESTOR DE HERRAMIENTAS\n\nLas herramientas se organizan según su función y entorno. Las que requieren Linux/Windows se ejecutarán en el runner de la nube; las externas se abren en su página oficial. No se indica que estén instaladas en el teléfono."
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
                text = "${tool.purpose}\n\nModo: ${tool.mode.name}\nEntorno: ${tool.availability.name.replace('_', ' ')}\nPlataformas: ${tool.platforms}\n\n${tool.notes}"
                textSize = 13f
                setTextColor(0xFFE8EEF2.toInt())
                setPadding(0, dp(context, 6), 0, dp(context, 8))
            })
            val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(context).apply {
                text = "FUENTE / DESCARGA"
                setOnClickListener { open(context, officialUrl(tool.name)) }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            actions.addView(Button(context).apply {
                text = if (tool.availability == ToolAvailability.CLOUD_RUNNER) "RUNNER CLOUD" else "GUÍA / RUNNER"
                setOnClickListener { open(context, ACTIONS_URL) }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            card.addView(actions)
            column.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 10) })
        }
        column.addView(TextView(context).apply {
            text = "PRÓXIMO: conectar motores cloud a tareas reales que reciban un proyecto, ejecuten la herramienta, guarden logs y entreguen resultados."
            textSize = 14f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(context, 8), 0, 0)
        })
        AlertDialog.Builder(context).setTitle("Porter Studio · Tool Manager")
            .setView(scroll).setPositiveButton("Cerrar", null).show()
    }

    private fun officialUrl(name: String): String = when (name) {
        "Ghidra" -> "https://github.com/NationalSecurityAgency/ghidra"
        "JADX" -> "https://github.com/skylot/jadx"
        "Apktool" -> "https://github.com/iBotPeaches/Apktool"
        "Android SDK + NDK" -> "https://developer.android.com/ndk"
        "LLVM / Clang" -> "https://llvm.org/"
        "CMake + Ninja" -> "https://cmake.org/"
        "Ruffle" -> "https://github.com/ruffle-rs/ruffle"
        "QEMU" -> "https://www.qemu.org/"
        "Box86 / Box64" -> "https://github.com/ptitSeb/box64"
        "Wine" -> "https://www.winehq.org/"
        "Proton" -> "https://github.com/ValveSoftware/Proton"
        "XenonRecomp" -> "https://github.com/hedge-dev/XenonRecomp"
        "RenderDoc" -> "https://github.com/baldurk/renderdoc"
        "Binary Ninja" -> "https://binary.ninja/"
        "x64dbg" -> "https://github.com/x64dbg/x64dbg"
        "FFmpeg" -> "https://ffmpeg.org/"
        "SDL2 / SDL3" -> "https://www.libsdl.org/"
        "Git" -> "https://git-scm.com/"
        else -> ACTIONS_URL
    }

    private fun open(context: Context, url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) {
            AlertDialog.Builder(context).setMessage("No se pudo abrir el enlace:\n\n$url")
                .setPositiveButton("OK", null).show()
        }
    }
    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
