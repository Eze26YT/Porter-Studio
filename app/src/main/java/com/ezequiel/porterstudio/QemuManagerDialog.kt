package com.ezequiel.porterstudio

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal object QemuManagerDialog {
    fun show(context: Context, uri: Uri, fileName: String, details: String) {
        val arch = when {
            details.contains("AMD64 / x86-64") -> "x86_64"
            details.contains("Intel x86") -> "i386"
            details.contains("AArch64 / ARM64") -> "aarch64"
            details.contains("ARM") -> "arm"
            details.contains("MIPS") -> "mips"
            details.contains("PowerPC") -> "ppc"
            details.contains("RISC-V") -> "riscv"
            else -> "desconocida"
        }
        val qemu = when (arch) {
            "x86_64" -> "qemu-x86_64"
            "i386" -> "qemu-i386"
            "aarch64" -> "qemu-aarch64"
            "arm" -> "qemu-arm"
            "mips" -> "qemu-mips"
            "ppc" -> "qemu-ppc"
            "riscv" -> "qemu-riscv64 (confirmar ELF)"
            else -> "No determinado"
        }
        val caveat = when (arch) {
            "aarch64" -> "La CPU ARM64 del teléfono puede coincidir, pero un ejecutable Linux todavía requiere loader, bibliotecas y entorno compatibles. QEMU no elimina estas diferencias."
            "arm" -> "Hay que confirmar variante ARM, ABI, loader y bibliotecas del programa."
            "x86_64", "i386" -> "En el teléfono ARM64 se necesita emulación de CPU y un rootfs Linux con bibliotecas de la arquitectura objetivo."
            else -> "La arquitectura detectada necesita validar el soporte del binario, sistema operativo invitado y bibliotecas."
        }
        val commandTemplate = if (arch == "desconocida") "No se generó plantilla: arquitectura no identificada."
            else "$qemu -L [ROOTFS] [EJECUTABLE]"
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
        }
        val scroll = ScrollView(context)
        scroll.addView(layout)
        fun block(text: String, size: Float = 14f, color: Int = 0xFFE8EEF2.toInt(), padBottom: Int = 10) {
            layout.addView(TextView(context).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                setPadding(0, 0, 0, dp(context, padBottom))
            })
        }
        block("PERFIL QEMU · PREPARACIÓN DE EMULACIÓN", 16f, 0xFF55D6BE.toInt())
        block("Archivo: $fileName")
        block("CPU / arquitectura: $arch")
        block("Motor de usuario sugerido: $qemu")
        block("Plantilla orientativa (todavía no ejecutable desde la app):\n$commandTemplate", 13f)
        block("Limitaciones\n$caveat\n\nEsta etapa solo inspecciona el ELF y prepara el perfil. QEMU todavía no está compilado ni conectado para ejecutar archivos localmente.", 14f)
        val copy = android.widget.Button(context).apply {
            text = "COPIAR PLANTILLA"
            setOnClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("QEMU profile", commandTemplate))
                AlertDialog.Builder(context).setMessage("Plantilla copiada. Es una referencia; aún necesita QEMU, un rootfs y rutas reales.")
                    .setPositiveButton("OK", null).show()
            }
        }
        layout.addView(copy)
        AlertDialog.Builder(context).setTitle("QEMU · Perfil de archivo")
            .setView(scroll).setPositiveButton("Cerrar", null).show()
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
