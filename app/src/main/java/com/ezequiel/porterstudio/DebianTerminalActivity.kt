package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class DebianTerminalActivity : Activity() {
    private lateinit var commandInput: EditText
    private lateinit var output: TextView
    private lateinit var runButton: Button
    private lateinit var testButton: Button

    private external fun nativeRunCommand(
        executablePath: String,
        loaderPath: String,
        rootfsPath: String,
        tempPath: String,
        commandPath: String,
        commandArg: String?,
        bindSystem: Boolean
    ): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            System.loadLibrary("porter_native_probe")
        } catch (error: UnsatisfiedLinkError) {
            showFatal("No se pudo cargar el motor nativo de Porter Studio.\n\n${error.message}")
            return
        }

        val rootfs = File(filesDir, "porter-linux/rootfs")
        if (!File(filesDir, "porter-linux/rootfs-installed.txt").isFile ||
            !File(rootfs, "etc/os-release").isFile) {
            showFatal("Debian ARM64 no aparece instalado. Conserva tus archivos y vuelve a revisar la instalación.")
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(18))
            setBackgroundColor(0xFF101820.toInt())
        }
        val heading = TextView(this).apply {
            text = "TERMINAL DEBIAN ARM64"
            textSize = 22f
            setTextColor(-1)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "PRoot integrado · ejecución local dentro del rootfs"
            textSize = 12f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(5), 0, dp(14))
        }
        commandInput = EditText(this).apply {
            setTextColor(-1)
            setHintTextColor(0xFFB7C7D3.toInt())
            setHint("Escribe comandos de Debian…")
            textSize = 14f
            minLines = 3
            maxLines = 7
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFF1B2935.toInt())
            setText("uname -a\nid\ncat /etc/os-release")
        }
        runButton = Button(this).apply {
            text = "EJECUTAR EN DEBIAN"
            setOnClickListener { executeCommand() }
        }
        testButton = Button(this).apply {
            text = "PRUEBA DEL ENTORNO"
            setOnClickListener {
                commandInput.setText("echo 'PORTER_DEBIAN_SHELL_OK'\nuname -m\nid\npwd\nls -la /\ncat /etc/os-release")
                executeCommand()
            }
        }
        output = TextView(this).apply {
            text = "Debian está instalado. Ejecuta la prueba para verificar que PRoot pueda iniciar /bin/sh dentro de la distribución."
            textSize = 13f
            setTextColor(-1)
            setTextIsSelectable(true)
            typeface = Typeface.MONOSPACE
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(0xFF1B2935.toInt())
        }
        container.addView(heading)
        container.addView(subtitle)
        container.addView(commandInput, LinearLayout.LayoutParams(-1, -2))
        container.addView(runButton, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })
        container.addView(testButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        container.addView(output, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        val scroll = ScrollView(this).apply { addView(container) }
        setContentView(scroll)
    }

    private fun executeCommand() {
        val command = commandInput.text?.toString()?.trim().orEmpty()
        if (command.isBlank()) {
            output.text = "Escribe al menos un comando."
            return
        }
        if (command.length > 12000 || command.indexOf('\u0000') >= 0) {
            output.text = "El comando supera el límite permitido o contiene un carácter no válido."
            return
        }

        runButton.isEnabled = false
        testButton.isEnabled = false
        output.text = "Iniciando /bin/sh dentro de Debian mediante PRoot…\nNo cierres Porter Studio."
        Thread {
            val result = try {
                runDebianShell(command)
            } catch (error: Exception) {
                "PORTER_DEBIAN_TERMINAL_ERROR\n${error.javaClass.simpleName}: ${error.message ?: "sin detalle"}"
            }
            runOnUiThread {
                output.text = result
                runButton.isEnabled = true
                testButton.isEnabled = true
            }
        }.start()
    }

    private fun runDebianShell(command: String): String {
        val rootfs = File(filesDir, "porter-linux/rootfs")
        val nativeDir = File(applicationInfo.nativeLibraryDir)
        val proot = File(nativeDir, "libporter_proot.so")
        val loader = File(nativeDir, "libporter_proot_loader.so")
        if (!proot.isFile || !loader.isFile) {
            return "PORTER_PROOT_NOT_FOUND\nNo se encontraron el ejecutable PRoot ARM64 y su loader en las bibliotecas instaladas de Porter Studio."
        }
        val shell = File(rootfs, "bin/sh")
        if (!shell.exists()) {
            return "PORTER_DEBIAN_SHELL_MISSING\nDebian está instalado, pero no se encontró /bin/sh."
        }
        val tempDir = File(filesDir, "porter-linux/cache/proot-tmp")
        if (!tempDir.exists() && !tempDir.mkdirs()) {
            return "PORTER_PROOT_TEMP_ERROR\nNo se pudo preparar el directorio temporal de PRoot."
        }
        val guestTmp = File(rootfs, "tmp")
        if (!guestTmp.exists() && !guestTmp.mkdirs()) {
            return "PORTER_DEBIAN_TMP_ERROR\nNo se pudo preparar /tmp dentro de Debian."
        }
        val script = File(guestTmp, "porter-studio-command.sh")
        script.writeText(
            "#!/bin/sh\n" +
                "export HOME=/root\n" +
                "export USER=root\n" +
                "export LOGNAME=root\n" +
                "export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin\n" +
                "export TMPDIR=/tmp\n" +
                "export LANG=C.UTF-8\n" +
                "cd /root 2>/dev/null || cd /\n" +
                command + "\n",
            Charsets.UTF_8
        )
        return try {
            nativeRunCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/sh",
                "/tmp/porter-studio-command.sh",
                true
            )
        } finally {
            try { script.delete() } catch (_: Exception) { }
        }
    }

    private fun showFatal(message: String) {
        val text = TextView(this).apply {
            text = "TERMINAL DEBIAN\n\n$message"
            textSize = 15f
            setTextColor(-1)
            setPadding(dp(24), dp(36), dp(24), dp(24))
            setBackgroundColor(0xFF101820.toInt())
        }
        setContentView(text)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
