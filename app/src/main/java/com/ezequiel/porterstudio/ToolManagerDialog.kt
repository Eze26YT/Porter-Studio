package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Tool center stays in-app. Remote execution will be connected through authenticated dispatch. */
internal object ToolManagerDialog {
    fun show(context: Context) {
        val scroll = ScrollView(context)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 18))
        }
        scroll.addView(column)
        column.addView(TextView(context).apply {
            text = "CENTRO DE HERRAMIENTAS\n\nTodas las fichas y opciones se mantienen dentro de Porter Studio. No te redirigimos a páginas externas. Los motores cloud ya tienen perfiles de provisión; la conexión automática desde la app necesita una autenticación segura que todavía no incorporamos."
            textSize = 15f
            setTextColor(0xFFE8EEF2.toInt())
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
                text = "${tool.purpose}\n\nModo: ${tool.mode.name}\nEstado: ${tool.availability.name.replace('_', ' ')}\nPlataformas: ${tool.platforms}"
                textSize = 13f
                setTextColor(0xFFE8EEF2.toInt())
                setPadding(0, dp(context, 6), 0, dp(context, 8))
            })
            val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(context).apply {
                text = "INFO"
                setOnClickListener {
                    AlertDialog.Builder(context).setTitle(tool.name)
                        .setMessage("${tool.purpose}\n\n${tool.notes}\n\nEstado real: ${tool.availability.name.replace('_', ' ')}. Esta ficha no afirma que el motor esté instalado.")
                        .setPositiveButton("Cerrar", null).show()
                }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            actions.addView(Button(context).apply {
                text = "PERFIL DEL MOTOR"
                setOnClickListener { showProfile(context, tool.name, runnerProfile(tool.name)) }
            }, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
            card.addView(actions)
            column.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 10) })
        }
        column.addView(TextView(context).apply {
            text = "PRÓXIMO PASO: conectar ejecución remota segura y luego incorporar binarios Android para los motores locales."
            textSize = 14f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(context, 8), 0, 0)
        })
        AlertDialog.Builder(context).setTitle("Porter Studio · Herramientas")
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

    private fun showProfile(context: Context, name: String, profile: String) {
        val profileInfo = when (profile) {
            "android_native" -> "Linux cloud: build-essential, Clang/LLVM, CMake y Ninja."
            "multimedia" -> "Linux cloud: FFmpeg y bibliotecas SDL2 para desarrollo."
            "flash" -> "Linux cloud: Node/npm y preparación de recursos web Ruffle."
            "reverse_engineering" -> "Linux cloud: JADX, Apktool y utilidades de análisis. Algunas herramientas avanzadas tienen restricciones de licencia o plataforma."
            "compatibility" -> "Linux cloud: QEMU-user para pruebas de arquitectura. Wine/Box/Proton aún no se instalan como un runtime Android embebido."
            "xbox360" -> "Linux cloud: dependencias de compilación para investigar XenonRecomp. Aún no recompila juegos automáticamente."
            else -> "Linux cloud: conjunto de diagnósticos de compilación, multimedia y emulación."
        }
        val config = "Repositorio: Eze26YT/Porter-Studio\nWorkflow: porting-tool-runner.yml\nMotor: $name\nPerfil: $profile\n\nEste perfil se prepara desde el workflow manual. La app aún no puede iniciarlo automáticamente."
        AlertDialog.Builder(context)
            .setTitle("Perfil · $name")
            .setMessage("$profileInfo\n\n$profile\n\nEjecución automática desde la app: pendiente de conectar autenticación segura.")
            .setNeutralButton("COPIAR CONFIG") { _, _ ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Porter Studio engine profile", config))
                Toast.makeText(context, "Configuración copiada", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
