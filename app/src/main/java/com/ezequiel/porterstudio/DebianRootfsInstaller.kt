package com.ezequiel.porterstudio

import android.content.Context
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

internal object DebianRootfsInstaller {
    data class Report(val rootfs: File, val files: Int, val bytes: Long)

    fun install(context: Context, expectedSha256: String, progress: (String) -> Unit = {}): Report {
        require(expectedSha256.matches(Regex("^[a-fA-F0-9]{64}$"))) { "SHA-256 esperado inválido." }
        val base = File(context.filesDir, "porter-linux")
        val archive = File(base, "downloads/debian-trixie-arm64-rootfs.tar.xz")
        require(archive.isFile && archive.length() > 10_000_000L) { "No se encontró el paquete Debian descargado." }
        progress("Comprobando SHA-256…")
        val actualHash = sha256(archive)
        require(actualHash.equals(expectedSha256, true)) { "El SHA-256 no coincide. No se instalará." }

        val rootfs = File(base, "rootfs")
        val staging = File(base, "rootfs.installing")
        require(!staging.exists()) { "Existe una extracción temporal anterior. Se conserva para diagnóstico." }
        if (rootfs.exists()) {
            require(rootfs.isDirectory && rootfs.list()?.isEmpty() == true) {
                "Ya existe contenido en rootfs. Se conserva intacto; no se sobrescribirá."
            }
            require(rootfs.delete()) { "No se pudo preparar la carpeta rootfs vacía." }
        }
        require(staging.mkdirs()) { "No se pudo crear el directorio temporal." }

        var extractedFiles = 0
        var totalBytes = 0L
        val deferredHardLinks = mutableListOf<Pair<File, String>>()
        val deferredSymbolicLinks = mutableListOf<Pair<File, String>>()
        val directoryModes = mutableListOf<Pair<File, Int>>()
        try {
            progress("Extrayendo Debian ARM64…")
            TarArchiveInputStream(XZInputStream(BufferedInputStream(FileInputStream(archive)))).use { tar ->
                var entry = tar.nextTarEntry
                while (entry != null) {
                    val relative = normalizeEntry(entry.name)
                    if (relative.isNotEmpty() && relative != "metadata.yaml") {
                        val target = safeTarget(staging, relative)
                        when {
                            entry.isDirectory -> {
                                if (!target.exists()) require(target.mkdirs()) { "No se pudo crear $relative" }
                                directoryModes.add(target to (entry.mode and 0x1FF))
                            }
                            entry.isSymbolicLink -> {
                                deferredSymbolicLinks.add(target to entry.linkName)
                            }
                            entry.isLink -> deferredHardLinks.add(target to normalizeEntry(entry.linkName))
                            entry.isFile -> {
                                target.parentFile?.let { if (!it.exists()) require(it.mkdirs()) }
                                require(!target.exists()) { "Archivo duplicado: $relative" }
                                FileOutputStream(target).use { output ->
                                    val buffer = ByteArray(65536)
                                    while (true) {
                                        val n = tar.read(buffer)
                                        if (n < 0) break
                                        if (n == 0) continue
                                        output.write(buffer, 0, n)
                                        totalBytes += n
                                    }
                                }
                                Os.chmod(target.absolutePath, entry.mode and 0x1FF)
                                extractedFiles++
                                if (extractedFiles % 500 == 0) progress("Extrayendo… $extractedFiles archivos")
                            }
                        }
                    }
                    entry = tar.nextTarEntry
                }
            }

            for ((destination, linkName) in deferredHardLinks) {
                val source = safeTarget(staging, linkName)
                require(source.isFile) { "No se encontró el destino de enlace duro: $linkName" }
                destination.parentFile?.let { if (!it.exists()) require(it.mkdirs()) }
                FileInputStream(source).use { input ->
                    FileOutputStream(destination).use { output -> input.copyTo(output) }
                }
                extractedFiles++
            }

            // Create symlinks last: an archive symlink must never redirect extraction
            // of later entries outside the private rootfs staging directory.
            for ((destination, linkName) in deferredSymbolicLinks) {
                destination.parentFile?.let { if (!it.exists()) require(it.mkdirs()) }
                require(!destination.exists() && !destination.lexists()) { "Destino duplicado: $destination" }
                require(linkName.isNotBlank() && !linkName.contains('\u0000')) { "Enlace simbólico inválido: $destination" }
                Os.symlink(linkName, destination.absolutePath)
                extractedFiles++
            }

            directoryModes.sortedByDescending { it.first.absolutePath.length }.forEach { (dir, mode) ->
                Os.chmod(dir.absolutePath, if (mode == 0) 0x1ED else mode)
            }

            val osRelease = File(staging, "etc/os-release")
            val shell = listOf(File(staging, "bin/sh"), File(staging, "usr/bin/sh")).firstOrNull { it.exists() }
            require(osRelease.isFile && shell != null) { "Faltan /etc/os-release o el shell Linux. El rootfs no se activó." }
            val release = osRelease.readText(Charsets.UTF_8)
            require(release.contains("ID=debian") || release.contains("ID=\"debian\"")) {
                "El rootfs extraído no se identifica como Debian."
            }

            progress("Validando y activando Debian…")
            require(staging.renameTo(rootfs)) { "No se pudo activar el rootfs. La extracción temporal se conserva." }
            File(base, "rootfs-installed.txt").writeText(
                "PORTER_DEBIAN_ROOTFS_INSTALLED\narchitecture=arm64\nfiles=$extractedFiles\nbytes=$totalBytes\nsha256=$actualHash\n"
            )
            return Report(rootfs, extractedFiles, totalBytes)
        } catch (error: Exception) {
            throw IllegalStateException(
                (error.message ?: error.javaClass.simpleName) +
                    "\nLa descarga original se conservó. Extracción temporal: $staging",
                error
            )
        }
    }

    private fun normalizeEntry(raw: String): String {
        val normalized = raw.trim()
        require(!normalized.startsWith("/") && !normalized.contains('\u0000')) {
            "Ruta absoluta o inválida: $raw"
        }
        val parts = normalized.split('/').filter { it.isNotBlank() && it != "." }
        require(parts.none { it == ".." }) { "Ruta insegura: $raw" }
        val stripped = if (parts.firstOrNull() == "rootfs") parts.drop(1) else parts
        return stripped.joinToString("/")
    }

    private fun safeTarget(root: File, relative: String): File {
        val rootPath = root.absoluteFile.normalizePath()
        val target = File(root, relative).absoluteFile
        val targetPath = target.normalizePath()
        require(targetPath == rootPath || targetPath.startsWith(rootPath + File.separator)) {
            "Ruta fuera del rootfs: $relative"
        }
        return target
    }

    private fun File.normalizePath(): String {
        val parts = absolutePath.split(File.separatorChar)
        val normalized = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (normalized.isNotEmpty()) normalized.removeLast()
                else -> normalized.addLast(part)
            }
        }
        return File.separator + normalized.joinToString(File.separator)
    }

    private fun File.lexists(): Boolean = try {
        Os.lstat(absolutePath)
        true
    } catch (_: Exception) {
        false
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
