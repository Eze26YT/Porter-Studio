package com.ezequiel.porterstudio

import java.io.File

/**
 * Creates a private, predictable layout for a future Linux rootfs.
 * This does NOT install a distribution or extract untrusted archives.
 */
data class LinuxRootfsStatus(
    val rootDirectory: File,
    val summary: String,
    val directoriesReady: Boolean
)

object LinuxRootfsLayout {
    private val requiredDirectories = listOf(
        "rootfs", "downloads", "cache", "tools", "projects", "logs"
    )

    fun prepare(appFilesDirectory: File): LinuxRootfsStatus {
        val base = File(appFilesDirectory, "porter-linux")
        val root = File(base, "rootfs")
        val allReady = requiredDirectories.all { name ->
            val dir = File(base, name)
            (dir.exists() && dir.isDirectory) || dir.mkdirs()
        }
        val summary = if (allReady) {
            "Estructura privada preparada. Directorios creados/verificados: " +
                requiredDirectories.joinToString(", ") + "."
        } else {
            "No se pudieron preparar todos los directorios. Revisar permisos y almacenamiento."
        }
        return LinuxRootfsStatus(root, summary, allReady)
    }
}
