package com.ezequiel.porterstudio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Transactional local package installer foundation.
 *
 * This class does not download packages or execute engine binaries. A future
 * downloader/extractor must place files in the private staging directory and
 * provide the trusted SHA-256 manifest before calling installVerifiedPackage.
 */
internal object LocalEngineInstaller {
    private const val ROOT_DIRECTORY = "engines"
    private const val STAGING_DIRECTORY = "staging"
    private const val MANIFEST_FILE = "installed.json"

    data class InstallReport(
        val engineId: String,
        val version: String,
        val installedDirectory: String,
        val filesVerified: Int,
        val totalBytes: Long
    )

    /**
     * Returns the private staging directory for a package. Creating this
     * directory does not mark an engine as installed.
     */
    fun createStagingDirectory(context: Context, engineId: String, version: String): File {
        validateIdentifier(engineId, "engineId")
        validateIdentifier(version, "version")
        val stagingRoot = File(engineRoot(context), STAGING_DIRECTORY)
        if (!stagingRoot.exists() && !stagingRoot.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio temporal.")
        }
        val staging = File(stagingRoot, "$engineId-$version")
        if (staging.exists()) {
            throw IllegalStateException("Ya existe una preparación para este motor y versión.")
        }
        if (!staging.mkdirs()) {
            throw IllegalStateException("No se pudo crear el espacio de preparación.")
        }
        return staging
    }

    /**
     * Installs only a staged package whose complete file list matches the
     * trusted SHA-256 map. Existing versions are never overwritten.
     */
    fun installVerifiedPackage(
        context: Context,
        engineId: String,
        version: String,
        stagingDirectory: File,
        expectedSha256: Map<String, String>
    ): InstallReport {
        validateIdentifier(engineId, "engineId")
        validateIdentifier(version, "version")
        require(expectedSha256.isNotEmpty()) { "El manifiesto no contiene archivos." }

        val root = engineRoot(context)
        val stagingRoot = File(root, STAGING_DIRECTORY).canonicalFile
        val staging = stagingDirectory.canonicalFile
        require(staging.path.startsWith(stagingRoot.path + File.separator) && staging.isDirectory) {
            "El paquete debe estar dentro del área privada de preparación de Porter Studio."
        }

        val normalizedExpected = expectedSha256.toSortedMap()
        normalizedExpected.forEach { (relativePath, hash) ->
            validateRelativePath(relativePath)
            require(hash.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                "SHA-256 inválido para: $relativePath"
            }
        }

        val actualFiles = collectFiles(staging)
        val actualPaths = actualFiles.map { staging.toPath().relativize(it.toPath()).toString().replace(File.separatorChar, '/') }.toSet()
        require(actualPaths == normalizedExpected.keys) {
            "Los archivos del paquete no coinciden con el manifiesto esperado."
        }

        var totalBytes = 0L
        actualFiles.forEach { file ->
            val relative = staging.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/')
            val actualHash = sha256(file)
            require(actualHash.equals(normalizedExpected.getValue(relative), ignoreCase = true)) {
                "Falló la verificación SHA-256 de $relative."
            }
            totalBytes += file.length()
        }

        val engineDirectory = File(root, engineId)
        if (!engineDirectory.exists() && !engineDirectory.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio del motor.")
        }
        val target = File(engineDirectory, version)
        require(!target.exists()) { "Esta versión ya está instalada; no se sobrescribirá." }

        val temporaryInstall = File(engineDirectory, ".$version.installing")
        require(!temporaryInstall.exists()) { "Hay una instalación temporal previa que requiere revisión." }
        if (!temporaryInstall.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio temporal de instalación.")
        }

        try {
            actualFiles.forEach { source ->
                val relative = staging.toPath().relativize(source.toPath()).toString()
                val destination = File(temporaryInstall, relative)
                val canonicalDestination = destination.canonicalFile
                require(canonicalDestination.path.startsWith(temporaryInstall.canonicalPath + File.separator)) {
                    "Ruta de archivo no permitida."
                }
                destination.parentFile?.let {
                    if (!it.exists() && !it.mkdirs()) throw IllegalStateException("No se pudo crear una carpeta del motor.")
                }
                source.inputStream().use { input ->
                    FileOutputStream(destination).use { output -> input.copyTo(output) }
                }
                val expected = normalizedExpected[relative.replace(File.separatorChar, '/')]!!
                require(sha256(destination).equals(expected, ignoreCase = true)) {
                    "La copia no superó la verificación SHA-256."
                }
            }

            val filesJson = JSONArray()
            normalizedExpected.forEach { (path, hash) ->
                filesJson.put(JSONObject().put("path", path).put("sha256", hash.lowercase()))
            }
            val manifest = JSONObject()
                .put("schemaVersion", 1)
                .put("engineId", engineId)
                .put("version", version)
                .put("installedAt", System.currentTimeMillis())
                .put("fileCount", normalizedExpected.size)
                .put("totalBytes", totalBytes)
                .put("files", filesJson)

            val manifestFile = File(temporaryInstall, MANIFEST_FILE)
            manifestFile.writeText(manifest.toString(2), Charsets.UTF_8)
            JSONObject(manifestFile.readText(Charsets.UTF_8))
                .getJSONArray("files")
                .also { require(it.length() == normalizedExpected.size) { "Manifiesto de instalación inválido." } }

            require(temporaryInstall.renameTo(target)) {
                "No se pudo finalizar la instalación. La versión anterior permanece intacta."
            }

            return InstallReport(
                engineId = engineId,
                version = version,
                installedDirectory = target.absolutePath,
                filesVerified = normalizedExpected.size,
                totalBytes = totalBytes
            )
        } catch (error: Exception) {
            deleteRecursivelySafely(temporaryInstall)
            throw error
        }
    }

    data class SelfTestReport(
        val installedAndVerified: Boolean,
        val tamperingDetected: Boolean,
        val temporaryDataCleaned: Boolean,
        val diagnostic: String
    )

    /**
     * Exercises installation, integrity verification and tamper detection
     * using a tiny disposable text file. All test data is removed afterwards.
     */
    fun runSelfTest(context: Context): SelfTestReport {
        val engineId = "porter-self-test"
        val version = "test-" + System.currentTimeMillis().toString()
        var staging: File? = null
        var installed: File? = null
        var validInstall = false
        var tamperingDetected = false
        var diagnostic = "La prueba no llegó a completar la instalación."
        try {
            staging = createStagingDirectory(context, engineId, version)
            val probe = File(staging, "probe.txt")
            val sample = "PORTER_INSTALLER_SELF_TEST_OK".toByteArray(Charsets.UTF_8)
            probe.writeBytes(sample)
            val expectedHash = MessageDigest.getInstance("SHA-256")
                .digest(sample)
                .joinToString("") { "%02x".format(it) }

            val report = installVerifiedPackage(
                context = context,
                engineId = engineId,
                version = version,
                stagingDirectory = staging,
                expectedSha256 = mapOf("probe.txt" to expectedHash)
            )
            installed = File(report.installedDirectory)
            val manifestVerification = verifyInstalledPackage(installed)
            val fileCountOk = report.filesVerified == 1
            val byteCountOk = report.totalBytes == sample.size.toLong()
            validInstall = fileCountOk && byteCountOk && manifestVerification
            diagnostic = "archivos=${report.filesVerified}/1; bytes=${report.totalBytes}/${sample.size}; manifiesto=${if (manifestVerification) "válido" else "no válido"}"

            val installedProbe = File(installed, "probe.txt")
            installedProbe.appendText("_ALTERED", Charsets.UTF_8)
            tamperingDetected = !verifyInstalledPackage(installed)
        } catch (error: Exception) {
            diagnostic = "${error.javaClass.simpleName}: ${error.message ?: "sin detalle"}"
        } finally {
            staging?.let(::deleteRecursivelySafely)
            installed?.let { directory ->
                deleteRecursivelySafely(directory)
                directory.parentFile?.let { parent ->
                    if (parent.exists() && parent.listFiles()?.isEmpty() == true) parent.delete()
                }
            }
            val root = engineRoot(context)
            val stagingRoot = File(root, STAGING_DIRECTORY)
            if (stagingRoot.exists() && stagingRoot.listFiles()?.isEmpty() == true) stagingRoot.delete()
        }

        val stagingClean = staging?.exists() != true
        val installedClean = installed?.exists() != true
        val engineParent = File(engineRoot(context), engineId)
        val parentClean = !engineParent.exists() || engineParent.listFiles()?.isEmpty() == true
        val stagingRootClean = !File(engineRoot(context), STAGING_DIRECTORY).exists()
        val cleaned = stagingClean && installedClean && parentClean && stagingRootClean

        return SelfTestReport(
            installedAndVerified = validInstall,
            tamperingDetected = tamperingDetected,
            temporaryDataCleaned = cleaned,
            diagnostic = diagnostic
        )
    }

    fun verifyInstalledPackage(directory: File): Boolean {
        return try {
            val manifestFile = File(directory, MANIFEST_FILE)
            if (!directory.isDirectory || !manifestFile.isFile) return false
            val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
            val entries = manifest.getJSONArray("files")
            val expected = linkedMapOf<String, String>()
            for (index in 0 until entries.length()) {
                val item = entries.getJSONObject(index)
                val path = item.getString("path")
                validateRelativePath(path)
                expected[path] = item.getString("sha256")
            }
            val actualFiles = collectFiles(directory).filter { it.name != MANIFEST_FILE }
            val actualPaths = actualFiles.map {
                directory.toPath().relativize(it.toPath()).toString().replace(File.separatorChar, '/')
            }.toSet()
            if (actualPaths != expected.keys) return false
            actualFiles.all { file ->
                val relative = directory.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/')
                sha256(file).equals(expected[relative], ignoreCase = true)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun engineRoot(context: Context): File {
        val root = File(context.filesDir, ROOT_DIRECTORY)
        if (!root.exists() && !root.mkdirs()) {
            throw IllegalStateException("No se pudo crear el almacenamiento privado de motores.")
        }
        require(root.isDirectory) { "La ruta privada de motores no es un directorio." }
        return root
    }

    private fun collectFiles(directory: File): List<File> {
        val rootPath = directory.canonicalPath
        val result = mutableListOf<File>()
        fun visit(current: File) {
            val canonical = current.canonicalFile
            require(canonical.path == rootPath || canonical.path.startsWith(rootPath + File.separator)) {
                "El paquete contiene una ruta fuera del directorio permitido."
            }
            require(!FilesCompat.isSymbolicLink(current)) { "No se permiten enlaces simbólicos en paquetes de motores." }
            if (current.isDirectory) {
                current.listFiles()?.sortedBy { it.name }?.forEach(::visit)
                    ?: throw IllegalStateException("No se pudo leer el contenido del paquete.")
            } else if (current.isFile) {
                result.add(current)
            }
        }
        visit(directory)
        return result
    }

    private fun validateIdentifier(value: String, field: String) {
        require(value.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$"))) {
            "$field contiene caracteres no permitidos."
        }
    }

    private fun validateRelativePath(path: String) {
        require(path.isNotBlank() && !path.startsWith('/') && !path.contains('\\')) {
            "Ruta relativa inválida."
        }
        val parts = path.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) {
            "La ruta contiene componentes no permitidos."
        }
        require(parts.last() != MANIFEST_FILE) {
            "El paquete no puede proporcionar su propio manifiesto de instalación."
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deleteRecursivelySafely(file: File) {
        if (!file.exists()) return
        file.listFiles()?.forEach(::deleteRecursivelySafely)
        file.delete()
    }

    /** Android-compatible symbolic-link check without following the target. */
    private object FilesCompat {
        fun isSymbolicLink(file: File): Boolean {
            return try {
                val canonical = file.canonicalFile
                val absolute = file.absoluteFile
                canonical.path != absolute.path
            } catch (_: Exception) {
                true
            }
        }
    }
}
