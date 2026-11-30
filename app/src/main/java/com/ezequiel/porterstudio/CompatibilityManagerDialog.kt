package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal object CompatibilityManagerDialog {
    private data class Engine(val name: String, val target: String, val status: String, val details: String)

    private val engines = listOf(
        Engine("QEMU", "Emulación de CPU / sistemas", "Motor cloud preparado · integración local pendiente",
            "QEMU permite emular arquitecturas. Porter Studio ya tiene un perfil cloud que instala QEMU-user para diagnóstico. Todavía falta incorporar el binario Android y conectar ejecución de archivos desde esta interfaz."),
        Engine("Box86 / Box64", "Ejecutables Linux x86 / x64 en ARM", "Integración Android pendiente",
            "Box86/Box64 requieren un entorno Linux compatible, bibliotecas y configuración de ejecución. El plan es compilar el motor para Android ARM64 y crear una capa interna para gestionar archivos, dependencias y logs."),
        Engine("Wine", "APIs de Windows", "Integración pendiente",
            "Wine traduce llamadas de Windows a APIs de Linux. No funciona solo: necesita un entorno Linux y, en ARM, una capa de traducción x86/x64 para muchas aplicaciones."),
        Engine("Proton", "Compatibilidad de juegos Windows", "No es un motor Android autónomo",
            "Proton está pensado principalmente para Linux de escritorio y juegos PC. Su integración directa en Android requiere adaptar múltiples componentes, drivers y entorno gráfico; no se puede prometer que funcione en cualquier teléfono."),
        Engine("Winlator", "Entorno combinado Windows/Linux en Android", "Referencia de arquitectura · no se abre externamente",
            "Winlator reúne componentes de compatibilidad para ejecutar software Windows en Android. Porter Studio estudiará una integración equivalente, con interfaz y gestión propias, sin redirigirte a otra app.")
    )

    fun show(context: Context) {
        val scroll = ScrollView(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
        }
        scroll.addView(list)
        list.addView(TextView(context).apply {
            text = "COMPATIBILIDAD · GESTIÓN DENTRO DE PORTER STUDIO\n\nEsta pantalla no abre sitios ni aplicaciones externas. Los motores todavía se están integrando: mostramos claramente qué está preparado y qué falta."
            textSize = 15f
            setTextColor(0xFFE8EEF2.toInt())
            setPadding(0, 0, 0, dp(context, 14))
        })
        engines.forEach { engine ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
                setBackgroundColor(0xFF1B2935.toInt())
            }
            card.addView(TextView(context).apply {
                text = engine.name
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFF55D6BE.toInt())
            })
            card.addView(TextView(context).apply {
                text = engine.target + "\n\n" + engine.status
                textSize = 13f
                setTextColor(0xFFE8EEF2.toInt())
                setPadding(0, dp(context, 6), 0, dp(context, 8))
            })
            card.addView(android.widget.Button(context).apply {
                text = "DETALLES DE INTEGRACIÓN"
                setOnClickListener {
                    AlertDialog.Builder(context).setTitle(engine.name).setMessage(engine.details)
                        .setPositiveButton("Volver", null).show()
                }
            })
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 10) })
        }
        AlertDialog.Builder(context).setTitle("Porter Studio · Compatibilidad")
            .setView(scroll).setPositiveButton("Cerrar", null).show()
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
