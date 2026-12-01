package com.ezequiel.porterstudio

import android.app.Activity
import android.app.AlertDialog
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
    private lateinit var installButton: Button
    @Volatile private var cancelled = false
    @Volatile private var connection: HttpURLConnection? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildScreen()
        } catch (error: Throwable) {
            reportStartupFailure(error)
        }
    }

    private fun buildScreen() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(0xFF101820.toInt())
        }
        val title = TextView(this).apply {
            text = "DEBIAN ARM64 · DESCARGA"
            textSize = 22f
            setTextColor(-1)
        }
        status = TextView(this).apply {
            text = "Paquete de sistema Debian 13 (Trixie), ARM64.\n\nSe descargará al almacenamiento privado y se comprobará SHA-256. Aún no se extrae ni se instala."
            textSize = 15f
            setTextColor(0xFFB7C7D3.toInt())
            setPadding(0, dp(28), 0, dp(24))
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            this.progress = 0
        }
        progress = progressBar
        startButton = Button(this).apply {
            text = "DESCARGAR DEBIAN ARM64"
            setOnClickListener { beginDownload() }
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(progressBar, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(12) })
        layout.addView(startButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        installButton = Button(this).apply {
            text = "INSTALAR DEBIAN EN PORTER STUDIO"
            isEnabled = false
            visibility = android.view.View.GONE
            setOnClickListener { installDebian() }
        }
        layout.addView(installButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        setContentView(layout)

        val installedMarker = File(filesDir, "porter-linux/rootfs-installed.txt")
        if (installedMarker.isFile && File(filesDir, "porter-linux/rootfs/etc/os-release").isFile) {
            status.text = "DEBIAN ARM64 YA ESTÁ INSTALADO\n\n" + installedMarker.readText()
            installButton.text = "DEBIAN INSTALADO"
            installButton.isEnabled = false
            installButton.visibility = android.view.View.VISIBLE
            startButton.isEnabled = false
            startButton.text = "PAQUETE INSTALADO"
            progress.progress = 100
            return
        }

        // Keep file hashing off the UI thread to avoid freezing the screen on large files.
        val finalFile = File(filesDir, "porter-linux/downloads/debian-trixie-arm64-rootfs.tar.xz")
        if (finalFile.exists()) {
            startButton.isEnabled = false
            startButton.text = "COMPROBANDO ARCHIVO…"
            thread(name = "Porter-Debian-verify") {
                val verified = verifySha(finalFile)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (verified) {
                        status.text = "PAQUETE YA DESCARGADO Y VERIFICADO\n\nArchivo: ${finalFile.name}\nTamaño: ${formatBytes(finalFile.length())}\nSHA-256 correcto. Próxima etapa: extracción segura."
                        progress.progress = 100
                        startButton.text = "PAQUETE VERIFICADO"
                        installButton.isEnabled = true
                        installButton.visibility = android.view.View.VISIBLE
                    } else {
                        status.text = "Hay un archivo anterior, pero no superó la comprobación SHA-256. Se podrá descargar nuevamente."
                        startButton.isEnabled = true
                        startButton.text = "REINTENTAR DESCARGA"
                    }
                }
            }
        }
    }

    private fun reportStartupFailure(error: Throwable) {
        val details = error.stackTraceToString()
        try {
            File(filesDir, "porter-startup-error.txt").writeText(
                "DebianRootfsDownloadActivity startup error\n" + details
            )
        } catch (_: Exception) { }
        try {
            AlertDialog.Builder(this)
                .setTitle("Error al abrir instalador Debian")
                .setMessage((error.message ?: error.javaClass.simpleName) +
                    "\n\nSe guardó un diagnóstico privado en porter-startup-error.txt.")
                .setPositiveButton("Volver", { _, _ -> finish() })
                .setCancelable(false)
                .show()
        } catch (_: Exception) {
            finish()
        }
    }

    private fun beginDownload() {
        cancelled = false
        startButton.isEnabled = false
        startButton.text = "DESCARGANDO…"
        progress.progress = 0
        status.text = "Conectando al servidor…"
        thread(name = "Porter-Debian-download") {
            val dir = File(filesDir, "porter-linux/downloads")
            if (!dir.exists() && !dir.mkdirs()) {
                finishUi("No se pudo crear el directorio privado de descargas.", false)
                return@thread
            }
            val part = File(dir, "debian-trixie-arm64-rootfs.tar.xz.part")
            val target = File(dir, "debian-trixie-arm64-rootfs.tar.xz")
            try {
                part.delete()
                val conn = (URL(ROOTFS_URL).openConnection() as HttpURLConnection).apply {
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
                                if (!isFinishing && !isDestroyed) {
                                    progress.progress = pct
                                    status.text = "Descargando Debian ARM64…\n\n${formatBytes(copied)} de ${if (total > 0) formatBytes(total) else "tamaño desconocido"}\n${pct}%"
                                }
                            }
                        }
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                require(actualHash.equals(EXPECTED_SHA256, true)) { "SHA-256 no coincide. Archivo rechazado." }
                require(copied > 10_000_000L) { "El archivo descargado parece incompleto." }
                if (target.exists()) target.delete()
                require(part.renameTo(target)) { "No se pudo finalizar el archivo descargado." }
                finishUi("DESCARGA COMPLETADA · SHA-256 CORRECTO\n\nDebian ARM64\nArchivo: ${target.name}\nTamaño: ${formatBytes(copied)}\n\nPaquete guardado y verificado. Todavía no está extraído ni Linux ejecutándose.", true)
            } catch (e: Exception) {
                part.delete()
                finishUi(if (cancelled) "Descarga cancelada. Archivo parcial eliminado." else "DESCARGA FALLIDA\n\n${e.message ?: "Error de red"}\n\nNo se conserva el archivo incompleto.", false)
            } finally {
                connection?.disconnect()
                connection = null
            }
        }
    }

    private fun finishUi(message: String, ok: Boolean) = runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread
        status.text = message
        progress.progress = if (ok) 100 else 0
        startButton.isEnabled = !ok
        startButton.text = if (ok) "PAQUETE VERIFICADO" else "REINTENTAR DESCARGA"
        if (ok) {
            installButton.isEnabled = true
            installButton.visibility = android.view.View.VISIBLE
        }
    }

    private fun installDebian() {
        installButton.isEnabled = false
        startButton.isEnabled = false
        installButton.text = "INSTALANDO… NO CIERRES LA APP"
        progress.progress = 0
        Thread {
            try {
                val report = DebianRootfsInstaller.install(this, EXPECTED_SHA256) { message ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) status.text = message + "\n\nNo cierres Porter Studio."
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progress.progress = 100
                    status.text = "DEBIAN ARM64 INSTALADO\n\nArchivos: ${report.files}\nDatos extraídos: ${formatBytes(report.bytes)}\nUbicación privada:\n${report.rootfs.absolutePath}\n\nLa distribución está instalada. La siguiente etapa será iniciar su shell mediante PRoot."
                    installButton.text = "DEBIAN INSTALADO"
                    installButton.isEnabled = false
                    startButton.text = "INSTALACIÓN COMPLETADA"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    status.text = "NO SE PUDO INSTALAR DEBIAN\n\n${error.message ?: error.javaClass.simpleName}\n\nLa descarga original se conservó."
                    installButton.text = "REINTENTAR INSTALACIÓN"
                    installButton.isEnabled = true
                    startButton.isEnabled = true
                }
            }
        }.start()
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
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val ROOTFS_URL = "https://images.linuxcontainers.org/images/debian/trixie/arm64/default/20261118_05%3A24/rootfs.tar.xz"
        private const val EXPECTED_SHA256 = "a9ae0ee8503cfa8787d21d35892ec3f74f1c457f570367d92ba090e8f263628c"
    }
}
