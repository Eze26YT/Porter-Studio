package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.system.Os
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Imports the pinned GitHub Actions ARM64 artifact from Android's document picker.
 * The outer archive digest authenticates the complete artifact before extraction.
 * Files are installed into the Debian rootfs, not into Android's Bionic runtime.
 */
internal object RizinGhidraPackageImporter {
    private const val EXPECTED_SHA256 = "6c381343753f4784b7044f3a00e3f7d40a6362c0b1063ce3306172401ac2d1de"
    private const val MAX_ARCHIVE_BYTES = 128L * 1024L * 1024L
    private const val MAX_EXTRACTED_BYTES = 1024L * 1024L * 1024L
    private const val MAX_ENTRIES = 100_000
    private const val ENGINE_VERSION = "0.9.1-ghidra-0.9.0-arm64-clean1"

    data class ImportReport(
        val archivePath: String,
        val installedPath: String,
        val extractedFiles: Int,
        val extractedBytes: Long,
        val archiveSha256: String
    )

    fun import(
        resolver: ContentResolver,
        source: Uri,
        appFilesDirectory: File
    ): ImportReport {
        val linuxBase = File(appFilesDirectory, "porter-linux")
        val rootfs = File(linuxBase, "rootfs")
        require(File(rootfs, "etc/os-release").isFile) {
            "Debian no está instalado en Porter Studio. Instala Debian antes de importar el motor."
        }

        val downloads = File(linuxBase, "downloads")
        require(downloads.isDirectory || downloads.mkdirs()) {
            "No se pudo preparar el almacenamiento privado de descargas."
        }
        val archive = uniqueFile(downloads, "rz-ghidra-linux-aarch64-rizin-0.9.1.zip")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            val input = resolver.openInputStream(source)
                ?: error("Android no permitió abrir el ZIP seleccionado.")
            input.use { sourceStream ->
                FileOutputStream(archive).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = sourceStream.read(buffer)
                        if (count < 0) break
                        copied += count
                        require(copied <= MAX_ARCHIVE_BYTES) {
                            "El ZIP supera el límite permitido de 128 MiB."
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }

            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualHash.equals(EXPECTED_SHA256, ignoreCase = true)) {
                "El SHA-256 del ZIP no coincide con el artefacto oficial. No se extrajo ni instaló nada.\nEsperado: $EXPECTED_SHA256\nRecibido: $actualHash"
            }

            val engineRoot = File(rootfs, "opt/porter-engines/rizin-ghidra")
            require(engineRoot.isDirectory || engineRoot.mkdirs()) {
                "No se pudo crear /opt/porter-engines dentro de Debian."
            }
            val target = File(engineRoot, ENGINE_VERSION)
            require(!target.exists()) {
                "Esta versión ya existe en Debian. No se sobrescribió ningún archivo."
            }

            val staging = File(engineRoot, ".$ENGINE_VERSION.importing")
            require(!staging.exists()) {
                "Existe una carpeta temporal de importación anterior. Revisa: ${staging.absolutePath}"
            }
            require(staging.mkdirs()) { "No se pudo crear el directorio temporal de importación." }

            try {
                val extracted = extractVerifiedArchive(archive, staging)
                validatePackage(staging)
                require(staging.renameTo(target)) {
                    "No se pudo finalizar la instalación. El paquete original permanece guardado."
                }
                return ImportReport(
                    archivePath = archive.absolutePath,
                    installedPath = target.absolutePath,
                    extractedFiles = extracted.first,
                    extractedBytes = extracted.second,
                    archiveSha256 = actualHash
                )
            } catch (error: Exception) {
                staging.deleteRecursively()
                throw error
            }
        } catch (error: Exception) {
            // Keep the downloaded ZIP for diagnosis/retry; never delete user data.
            throw error
        }
    }

    /** Installs the signed-APK bundled engine without asking the user to import a ZIP. */
    fun importBundled(context: Context): ImportReport {
        val appFilesDirectory = context.filesDir
        val rootfs = File(appFilesDirectory, "porter-linux/rootfs")
        require(File(rootfs, "etc/os-release").isFile) {
            "Debian no está preparado; no se instalará Rizin/Ghidra fuera de su entorno."
        }
        val downloads = File(appFilesDirectory, "porter-linux/downloads")
        require(downloads.isDirectory || downloads.mkdirs()) {
            "No se pudo preparar el almacenamiento privado."
        }
        val archive = File(downloads, "bundled-rizin-ghidra-linux-arm64-clean1.zip")
        val expectedHash = context.assets.open("porter-bundled/rizin-ghidra-linux-arm64.sha256")
            .bufferedReader(Charsets.UTF_8).use { it.readText().trim().lowercase() }
        require(expectedHash.matches(Regex("^[a-f0-9]{64}$"))) {
            "El manifiesto SHA-256 del motor integrado no es válido."
        }
        if (!archive.isFile) {
            val temporary = File(downloads, "bundled-rizin-ghidra-linux-arm64.zip.part")
            require(!temporary.exists()) {
                "Existe una copia temporal anterior del motor; se conserva para diagnóstico."
            }
            context.assets.open("porter-bundled/rizin-ghidra-linux-arm64.zip").use { input ->
                FileOutputStream(temporary).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            require(temporary.renameTo(archive)) {
                "No se pudo guardar el motor integrado en el almacenamiento privado."
            }
        }
        require(archive.length() in 1..MAX_ARCHIVE_BYTES) {
            "El paquete integrado Rizin/Ghidra tiene un tamaño inesperado."
        }
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(archive).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        require(actualHash == expectedHash) {
            "El motor integrado no superó la comprobación SHA-256. No se modificó Debian."
        }

        val engineRoot = File(rootfs, "opt/porter-engines/rizin-ghidra")
        require(engineRoot.isDirectory || engineRoot.mkdirs()) {
            "No se pudo preparar /opt/porter-engines dentro de Debian."
        }
        val target = File(engineRoot, ENGINE_VERSION)
        if (target.exists()) {
            validatePackage(target)
            return ImportReport(archive.absolutePath, target.absolutePath, 0, 0L, actualHash)
        }
        val staging = File(engineRoot, ".$ENGINE_VERSION.bundled-installing")
        require(!staging.exists()) {
            "Hay una instalación temporal previa del motor; se conserva intacta."
        }
        require(staging.mkdirs()) { "No se pudo crear el área temporal del motor." }
        try {
            val extracted = extractVerifiedArchive(archive, staging)
            validatePackage(staging)
            require(staging.renameTo(target)) {
                "No se pudo activar Rizin/Ghidra. Debian y cualquier versión previa permanecen intactos."
            }
            return ImportReport(archive.absolutePath, target.absolutePath, extracted.first, extracted.second, actualHash)
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    private fun extractVerifiedArchive(archive: File, destination: File): Pair<Int, Long> {
        val root = destination.canonicalFile
        val seen = HashSet<String>()
        var files = 0
        var total = 0L
        var entries = 0

        FileInputStream(archive).use { fileInput ->
            ZipArchiveInputStream(fileInput, "UTF-8", true, true).use { zip ->
                while (true) {
                    val entry = zip.nextZipEntry ?: break
                    entries++
                    require(entries <= MAX_ENTRIES) { "El ZIP contiene demasiadas entradas." }
                    require(zip.canReadEntryData(entry)) { "No se puede leer una entrada del ZIP: ${entry.name}" }

                    val rawName = entry.name
                    require(rawName.isNotBlank() && !rawName.startsWith("/") &&
                        !rawName.startsWith("\\") && !rawName.contains('\\') &&
                        !rawName.contains(':')) {
                        "Ruta no permitida dentro del ZIP: $rawName"
                    }
                    val normalized = rawName.trimEnd('/')
                    val parts = normalized.split('/')
                    require(parts.isNotEmpty() && parts.none { it.isBlank() || it == "." || it == ".." }) {
                        "Ruta insegura dentro del ZIP: $rawName"
                    }
                    val relative = parts.joinToString("/")
                    require(seen.add(relative)) { "Entrada duplicada dentro del ZIP: $relative" }

                    val output = File(destination, relative)
                    val canonical = output.canonicalFile
                    require(canonical.path.startsWith(root.path + File.separator)) {
                        "Una entrada intenta salir del directorio de instalación: $relative"
                    }

                    if (entry.isDirectory) {
                        require(output.isDirectory || output.mkdirs()) {
                            "No se pudo crear el directorio $relative"
                        }
                    } else {
                        val parent = output.parentFile ?: error("Ruta de archivo inválida: $relative")
                        require(parent.isDirectory || parent.mkdirs()) {
                            "No se pudo crear la carpeta de $relative"
                        }

                        if (entry.isUnixSymlink) {
                            val linkTarget = zip.readBytesLimited(4096).toString(Charsets.UTF_8)
                            require(linkTarget.isNotBlank() && !linkTarget.startsWith("/") &&
                                !linkTarget.startsWith("\\") && !linkTarget.contains('\\')) {
                                "Enlace simbólico no permitido: $relative"
                            }
                            val resolved = File(parent, linkTarget).canonicalFile
                            require(resolved.path == root.path || resolved.path.startsWith(root.path + File.separator)) {
                                "El enlace simbólico intenta salir del paquete: $relative"
                            }
                            Os.symlink(linkTarget, output.absolutePath)
                        } else {
                            FileOutputStream(output).use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count < 0) break
                                    if (count == 0) continue
                                    total += count
                                    require(total <= MAX_EXTRACTED_BYTES) {
                                        "El contenido descomprimido supera 1 GiB."
                                    }
                                    out.write(buffer, 0, count)
                                }
                                out.fd.sync()
                            }
                            val executableBits = entry.unixMode and 0x49
                            if (executableBits != 0) {
                                Os.chmod(output.absolutePath, (entry.unixMode and 0x1FF) or 0x40)
                            }
                            files++
                        }
                    }
                }
            }
        }
        return files to total
    }

    private fun validatePackage(directory: File) {
        val info = File(directory, "BUILD-INFO.txt")
        require(info.isFile) { "El paquete no contiene BUILD-INFO.txt." }
        val metadata = info.readText(Charsets.UTF_8)
        require(metadata.contains("target=linux-aarch64") &&
            metadata.contains("rizin=v0.9.1") &&
            metadata.contains("rz-ghidra=v0.9.0") &&
            metadata.contains("android_bionic_binary=false")) {
            "La información del paquete no corresponde al motor Linux ARM64 esperado."
        }

        val launcher = File(directory, "run-rizin.sh")
        val binary = File(directory, "rizin/bin/rizin")
        val plugin = File(directory, "lib/rizin/plugins/core_ghidra.so")
        val sleigh = File(directory, "lib/rizin/plugins/rz_ghidra_sleigh/Ghidra/Processors")
        require(launcher.isFile && binary.isFile && plugin.isFile && sleigh.isDirectory) {
            "El paquete está incompleto: faltan Rizin, el complemento Ghidra o los archivos Sleigh."
        }

        FileInputStream(binary).use { input ->
            val header = ByteArray(20)
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                if (count < 0) break
                offset += count
            }
            require(offset == 20 && header[0] == 0x7f.toByte() &&
                header[1] == 'E'.code.toByte() && header[2] == 'L'.code.toByte() &&
                header[3] == 'F'.code.toByte() &&
                (header[18].toInt() and 0xff) == 183 && (header[19].toInt() and 0xff) == 0) {
                "El ejecutable Rizin no es ELF AArch64 little-endian."
            }
        }
        Os.chmod(launcher.absolutePath, 0x1ED)
        Os.chmod(binary.absolutePath, 0x1ED)
    }

    private fun FileInputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "Destino de enlace simbólico demasiado largo." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "Destino de enlace simbólico demasiado largo." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun uniqueFile(directory: File, baseName: String): File {
        val first = File(directory, baseName)
        if (!first.exists()) return first
        val stem = baseName.removeSuffix(".zip")
        var index = 1
        while (true) {
            val candidate = File(directory, "$stem-$index.zip")
            if (!candidate.exists()) return candidate
            index++
        }
    }
}
