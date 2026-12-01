package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.io.File
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlin.concurrent.thread

class DebianRootfsDownloadActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: Button
    @Volatile private var cancelled = false
    @Volatile private var connection: HttpURLConnection? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(0xFF101820.toInt())
        }
        val title = TextView(this).apply {
            text = "DEBIAN ARM64 · DESCARGA"
            textSize = 22f
            setTextColor(-1)
        }
        status = TextView(this).apply {
            text = "Paquete oficial de sistema Debian 13 (Trixie), ARM64.\n\nTamaño aproximado: 90 MB.\nSe descargará a almacenamiento privado y se comprobará SHA-256 antes de aceptarlo. Aún no se extrae ni se instala."
            textSize = 15f
            setTextColor(0xFFB7C7D3.toInt())
            setPadding(0, 28, 0, 24)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        startButton = Button(this).apply {
            text = "DESCARGAR DEBIAN ARM64"
            setOnClickListener { beginDownload() }
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(progress, LinearLayout.LayoutParams(-1, 18).apply { topMargin = 12 })
        layout.addView(startButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 })
        setContentView(layout)
        val finalFile = File(filesDir, "porter-linux/downloads/debian-trixie-arm64-rootfs.tar.xz")
        if (finalFile.exists() && verifySha(finalFile)) {
            status.text = "PAQUETE YA DESCARGADO Y VERIFICADO\n\nArchivo: ${finalFile.name}\nTamaño: ${formatBytes(finalFile.length())}\nSHA-256 correcto. Próxima etapa: extracción segura."
            progress.progress = 100
            startButton.text = "VERIFICADO"
            startButton.isEnabled = false
        }
    }

    private fun beginDownload() {
        cancelled = false
        startButton.isEnabled = false
        startButton.text = "DESCARGANDO…"
        progress.progress = 0
        status.text = "Conectando al mirror de imágenes Debian…"
        thread(name = "Porter-Debian-download") {
            val dir = File(filesDir, "porter-linux/downloads")
            if (!dir.exists() && !dir.mkdirs()) {
                finishUi("No se pudo crear el directorio privado de descargas.", false)
                return@thread
            }
            val part = File(dir, "debian-trixie-arm64-rootfs.tar.xz.part")
            val target = File(dir, "debian-trixie-arm64-rootfs.tar.xz")
            var success = false
            try {
                part.delete()
                val url = URL(ROOTFS_URL)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "PorterStudio/0.1 Android")
                }
                connection = conn
                conn.connect()
                val code = conn.responseCode
                require(code in 200..299) { "Servidor respondió HTTP $code" }
                val total = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                BufferedInputStream(conn.inputStream).use { input ->
                    BufferedOutputStream(part.outputStream()).use { output ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            if (cancelled) throw InterruptedException("Descarga cancelada.")
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            copied += n
                            val pct = if (total > 0) ((copied * 100) / total).toInt().coerceIn(0, 100) else 0
                            runOnUiThread {
                                progress.progress = pct
                                status.text = "Descargando Debian ARM64…\n\n${formatBytes(copied)} de ${if (total > 0) formatBytes(total) else "tamaño desconocido"}\n${pct}%"
                            }
                        }
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                require(actualHash.equals(EXPECTED_SHA256, true)) { "SHA-256 no coincide. Archivo rechazado." }
                require(copied > 10_000_000L) { "El archivo descargado parece incompleto." }
                if (target.exists()) target.delete()
                require(part.renameTo(target)) { "No se pudo finalizar el archivo descargado." }
                success = true
                finishUi("DESCARGA COMPLETADA · SHA-256 CORRECTO\n\nDebian 13 Trixie ARM64\nArchivo: ${target.name}\nTamaño: ${formatBytes(copied)}\n\nEl paquete está guardado y verificado. Todavía no está extraído ni Linux ejecutándose.", true)
            } catch (e: Exception) {
                part.delete()
                finishUi(if (cancelled) "Descarga cancelada. El archivo parcial fue eliminado." else "DESCARGA FALLIDA\n\n${e.message ?: "Error de red"}\n\nNo se conserva el archivo incompleto.", false)
            } finally {
                connection?.disconnect()
                connection = null
            }
        }
    }

    private fun finishUi(message: String, ok: Boolean) = runOnUiThread {
        status.text = message
        progress.progress = if (ok) 100 else 0
        startButton.isEnabled = !ok
        startButton.text = if (ok) "PAQUETE VERIFICADO" else "REINTENTAR DESCARGA"
    }

    override fun onBackPressed() {
        if (connection != null) {
            cancelled = true
            connection?.disconnect()
        }
        super.onBackPressed()
    }

    private fun verifySha(file: File): Boolean = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.equals(EXPECTED_SHA256, true)
    } catch (_: Exception) { false }

    private fun formatBytes(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / 1048576.0)

    companion object {
        private const val ROOTFS_URL = "https://images.linuxcontainers.org/images/debian/trixie/arm64/default/20261118_05%3A24/rootfs.tar.xz"
        private const val EXPECTED_SHA256 = "a9ae0ee8503cfa8787d21d35892ec3f74f1c457f570367d92ba090e8f263628c"
    }
}