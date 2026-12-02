package com.ezequiel.porterstudio

import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * First-run bootstrap for components shipped inside the APK.
 * It only extracts into app-private storage and never replaces an existing rootfs or engine version.
 */
internal object BundledRuntimeBootstrap {
    private const val ROOTFS_SHA256 = "a9ae0ee8503cfa8787d21d35892ec3f74f1c457f570367d92ba090e8f263628c"
    private const val ROOTFS_ASSET = "porter-bundled/debian-trixie-arm64-rootfs.tar.xz"
    private const val ROOTFS_ARCHIVE = "debian-trixie-arm64-rootfs.tar.xz"
    private const val MIN_FREE_BYTES = 900L * 1024L * 1024L

    fun install(context: Context, progress: (String) -> Unit): String {
        val base = File(context.filesDir, "porter-linux")
        val rootfs = File(base, "rootfs")
        val marker = File(base, "rootfs-installed.txt")
        require(base.isDirectory || base.mkdirs()) { "No se pudo preparar el almacenamiento privado de Linux." }

        val freeBytes = StatFs(context.filesDir.absolutePath).availableBytes
        require(freeBytes >= MIN_FREE_BYTES) {
            "Se necesitan al menos 900 MB libres para preparar Debian y sus motores. Libres: ${freeBytes / 1048576L} MB."
        }

        val debianReady = marker.isFile && File(rootfs, "etc/os-release").isFile
        if (!debianReady) {
            progress("Preparando Debian 13 ARM64 integrado en Porter Studio…")
            val downloads = File(base, "downloads")
            require(downloads.isDirectory || downloads.mkdirs()) { "No se pudo crear el almacenamiento de componentes." }
            val archive = File(downloads, ROOTFS_ARCHIVE)
            if (!archive.isFile) {
                val temporary = File(downloads, "$ROOTFS_ARCHIVE.bundled-part")
                require(!temporary.exists()) {
                    "Hay una copia temporal anterior de Debian. Se conserva para diagnóstico: $temporary"
                }
                context.assets.open(ROOTFS_ASSET).use { input ->
                    FileOutputStream(temporary).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
                require(temporary.renameTo(archive)) { "No se pudo preparar el paquete Debian integrado." }
            }
            require(sha256(archive).equals(ROOTFS_SHA256, true)) {
                "El paquete Debian integrado no superó SHA-256. No se modificó el entorno Linux."
            }
            val report = DebianRootfsInstaller.install(context, ROOTFS_SHA256) { progress(it) }
            progress("Debian ARM64 preparado: ${report.files} archivos.")
        } else {
            progress("Debian 13 ARM64 ya está preparado; se conserva sin reinstalar.")
        }

        progress("Comprobando Rizin 0.9.1 + Ghidra 12.2 integrados…")
        val engine = RizinGhidraPackageImporter.importBundled(context)
        val engineReady = File(engine.installedPath, "run-rizin.sh").isFile
        require(engineReady) { "Rizin/Ghidra no superó la validación final." }

        val osRelease = File(rootfs, "etc/os-release").readText(Charsets.UTF_8)
        val version = osRelease.lineSequence().firstOrNull { it.startsWith("PRETTY_NAME=") } ?: "Debian ARM64"
        return buildString {
            appendLine("PORTER STUDIO · ENTORNO INTEGRADO LISTO")
            appendLine()
            appendLine(version)
            appendLine("PRoot ARM64: integrado en la aplicación")
            appendLine("Rizin: 0.9.1")
            appendLine("rz-ghidra: 0.9.0")
            appendLine("Ghidra: 12.2 · Sleigh ARM64 y arquitecturas adicionales")
            appendLine()
            appendLine("Los componentes quedan guardados en el almacenamiento privado de Porter Studio.")
            append("Los proyectos nuevos reutilizarán este mismo entorno; no hay que volver a descargar ni importar los motores.")
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
