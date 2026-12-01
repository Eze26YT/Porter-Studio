package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class DebianTerminalActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var commandInput: EditText
    private lateinit var sendButton: Button
    private lateinit var startButton: Button
    @Volatile private var sessionFd: Int = -1
    @Volatile private var closing = false

    private external fun nativeStartSession(
        executablePath: String, loaderPath: String, rootfsPath: String, tempPath: String
    ): Int
    private external fun nativeReadSession(fd: Int, timeoutMs: Int): String
    private external fun nativeWriteSession(fd: Int, text: String): Int
    private external fun nativeCloseSession(fd: Int)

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
            setPadding(dp(16), dp(18), dp(16), dp(14))
            setBackgroundColor(0xFF101820.toInt())
        }
        val heading = TextView(this).apply {
            text = "TERMINAL DEBIAN ARM64"
            textSize = 21f
            setTextColor(-1)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "Sesión interactiva persistente · PRoot integrado"
            textSize = 12f
            setTextColor(0xFF55D6BE.toInt())
            setPadding(0, dp(5), 0, dp(12))
        }
        output = TextView(this).apply {
            text = "Preparado para iniciar Debian. La sesión permanecerá abierta entre comandos.\n"
            textSize = 12f
            setTextColor(0xFFE7EEF4.toInt())
            setTextIsSelectable(true)
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF17232D.toInt())
        }
        val outputScroll = ScrollView(this).apply {
            addView(output)
            isFillViewport = true
        }
        commandInput = EditText(this).apply {
            setTextColor(-1)
            setHintTextColor(0xFF9FB0BD.toInt())
            setHint("Escribe un comando, por ejemplo: uname -m")
            textSize = 14f
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(0xFF1B2935.toInt())
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendCommand(); true } else false
            }
        }
        sendButton = Button(this).apply {
            text = "ENVIAR COMANDO"
            isEnabled = false
            setOnClickListener { sendCommand() }
        }
        startButton = Button(this).apply {
            text = "INICIAR DEBIAN"
            setOnClickListener { startSession() }
        }
        val testButton = Button(this).apply {
            text = "PRUEBA RÁPIDA"
            isEnabled = false
            setOnClickListener {
                sendText("echo PORTER_PERSISTENT_SESSION_OK\nuname -m\ncat /etc/os-release | head -n 3\n")
            }
        }
        val closeButton = Button(this).apply {
            text = "CERRAR SESIÓN"
            setOnClickListener { closeSession("Sesión cerrada por el usuario.\n") }
        }

        container.addView(heading)
        container.addView(subtitle)
        container.addView(outputScroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(10) })
        container.addView(commandInput, LinearLayout.LayoutParams(-1, -2))
        container.addView(sendButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        container.addView(testButton, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(4) })
        container.addView(startButton, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(4) })
        container.addView(closeButton, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(4) })
        setContentView(container)
        startSession()
    }

    private fun startSession() {
        if (sessionFd >= 0) return
        startButton.isEnabled = false
        appendOutput("\nIniciando sesión interactiva de Debian…\n")
        Thread {
            val rootfs = File(filesDir, "porter-linux/rootfs")
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val temp = File(filesDir, "porter-linux/cache/proot-tmp")
            if (!proot.isFile || !loader.isFile) {
                runOnUiThread { appendOutput("ERROR: no se encontraron PRoot y su loader ARM64.\n"); startButton.isEnabled = true }
                return@Thread
            }
            if (!temp.exists() && !temp.mkdirs()) {
                runOnUiThread { appendOutput("ERROR: no se pudo preparar el directorio temporal.\n"); startButton.isEnabled = true }
                return@Thread
            }
            val dnsResult = try {
                DebianDnsConfig.prepare(this, rootfs)
            } catch (error: Exception) {
                runOnUiThread {
                    appendOutput("ERROR: no se pudo reparar DNS de Debian: ${error.message}\\n")
                    startButton.isEnabled = true
                }
                return@Thread
            }
            runOnUiThread {
                appendOutput("DNS de Debian preparado: ${dnsResult.nameservers.joinToString(", ")}\\n")
            }
            val fd = try {
                nativeStartSession(proot.absolutePath, loader.absolutePath, rootfs.absolutePath, temp.absolutePath)
            } catch (error: Exception) { -10 }
            runOnUiThread {
                if (fd < 0) {
                    appendOutput("No se pudo abrir la sesión PTY (código $fd).\n")
                    startButton.isEnabled = true
                } else {
                    sessionFd = fd
                    sendButton.isEnabled = true
                    startButton.text = "DEBIAN EN EJECUCIÓN"
                    appendOutput("PTY iniciado. Esperando el intérprete de comandos…\n")
                    startReader(fd)
                }
            }
        }.start()
    }

    private fun startReader(fd: Int) {
        Thread {
            while (!closing && sessionFd == fd) {
                val chunk = try { nativeReadSession(fd, 250) } catch (_: Exception) { "" }
                if (chunk.isNotEmpty()) runOnUiThread { if (sessionFd == fd) appendOutput(chunk) }
                if (chunk.isEmpty() && closing) break
            }
        }.start()
    }

    private fun sendCommand() {
        val command = commandInput.text?.toString()?.trim().orEmpty()
        if (command.isBlank()) return
        if (command.length > 12000 || command.indexOf('\u0000') >= 0) {
            appendOutput("\nComando demasiado largo o con caracteres no válidos.\n")
            return
        }
        sendText(command + "\n")
        commandInput.text.clear()
    }

    private fun sendText(value: String) {
        val fd = sessionFd
        if (fd < 0) {
            appendOutput("Primero inicia Debian.\n")
            return
        }
        Thread {
            val result = try { nativeWriteSession(fd, value) } catch (_: Exception) { -1 }
            if (result < 0) runOnUiThread { appendOutput("\nNo se pudo enviar el comando (código $result).\n") }
        }.start()
    }

    private fun closeSession(message: String) {
        val fd = sessionFd
        sessionFd = -1
        if (fd >= 0) Thread { try { nativeCloseSession(fd) } catch (_: Exception) { } }.start()
        sendButton.isEnabled = false
        startButton.isEnabled = true
        startButton.text = "INICIAR DEBIAN"
        appendOutput("\n$message")
    }

    private fun appendOutput(value: String) {
        val combined = output.text.toString() + value
        output.text = if (combined.length > 90000) combined.takeLast(70000) else combined
    }

    override fun onDestroy() {
        closing = true
        val fd = sessionFd
        sessionFd = -1
        if (fd >= 0) {
            try { nativeCloseSession(fd) } catch (_: Exception) { }
        }
        super.onDestroy()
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
