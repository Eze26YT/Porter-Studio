package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale

/**
 * Lectura ISO 9660 por posiciones: no extrae la imagen completa ni la carga en memoria.
 * Límites defensivos para imágenes grandes o directorios malformados.
 */
internal object IsoInspector {
    private const val SECTOR = 2048L
    private const val PVD_OFFSET = 16L * SECTOR
    private const val MAX_ENTRIES = 2500
    private const val MAX_DEPTH = 8
    private const val MAX_DIRECTORY_BYTES = 8 * 1024 * 1024

    fun inspect(uri: Uri, resolver: ContentResolver): String {
        val pfd = resolver.openFileDescriptor(uri, "r")
            ?: return "ISO INSPECTOR\nNo se pudo abrir la imagen para lectura aleatoria."
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { input ->
                val channel = input.channel
                val pvd = readAt(channel, PVD_OFFSET, SECTOR.toInt())
                    ?: return "ISO INSPECTOR\nNo se pudo leer el descriptor primario (sector 16). El proveedor quizá no permite acceso aleatorio."
                if (pvd[0].toInt() and 0xFF != 1 ||
                    String(pvd, 1, 5, Charsets.US_ASCII) != "CD001") {
                    return "ISO INSPECTOR\nNo se encontró un descriptor primario ISO 9660 válido en el sector 16. Puede ser otro formato de disco o una imagen con estructura distinta."
                }

                val volumeId = String(pvd, 40, 32, Charsets.US_ASCII).trim().trim('\u0000')
                val rootLength = pvd[156].toInt() and 0xFF
                if (rootLength < 34 || 156 + rootLength > pvd.size) {
                    return "ISO INSPECTOR\nDescriptor ISO válido, pero el registro del directorio raíz está dañado o incompleto."
                }
                val root = parseRecord(pvd, 156, rootLength)
                    ?: return "ISO INSPECTOR\nNo se pudo interpretar el directorio raíz."

                val entries = mutableListOf<Entry>()
                val visited = mutableSetOf<Long>()
                scanDirectory(channel, root.extent, root.size, "", 0, entries, visited)

                val executables = entries.filter { isInterestingExecutable(it.name) }
                val folders = entries.count { it.directory }
                val xex = entries.filter { it.name.endsWith(".xex", true) || it.name.equals("default.xex", true) }
                val windows = entries.filter { it.name.endsWith(".exe", true) || it.name.endsWith(".dll", true) }
                val ps3 = entries.any { it.name.equals("EBOOT.BIN", true) }
                val gameMarkers = entries.filter {
                    val n = it.name.lowercase(Locale.ROOT)
                    n.contains("xbox") || n.contains("ps3") || n.contains("gtaiv") ||
                        n.contains("default.xex") || n.contains("setup.exe")
                }

                return buildString {
                    appendLine("ISO INSPECTOR")
                    appendLine("━━━━━━━━━━━━━━━━━━━━")
                    appendLine("Volumen: " + if (volumeId.isBlank()) "(sin etiqueta)" else volumeId)
                    appendLine("Entradas examinadas: ${entries.size}")
                    appendLine("Directorios: $folders")
                    appendLine("Archivos candidatos: ${executables.size}")
                    appendLine()
                    appendLine("PLATAFORMA / FORMATO")
                    when {
                        xex.isNotEmpty() -> appendLine("Se encontraron archivos XEX de Xbox 360. Indicio fuerte de contenido Xbox 360.")
                        ps3 -> appendLine("Se encontró EBOOT.BIN, posible estructura de PlayStation 3. Requiere confirmar el formato.")
                        windows.isNotEmpty() -> appendLine("Se encontraron EXE/DLL de Windows. Esto no confirma por sí solo que sea la edición de PC.")
                        else -> appendLine("No se detectó un ejecutable de plataforma concluyente en las entradas examinadas.")
                    }
                    appendLine()
                    appendLine("EJECUTABLES Y ARCHIVOS RELEVANTES")
                    if (executables.isEmpty()) appendLine("No se encontraron candidatos con las extensiones conocidas.")
                    else executables.take(80).forEach { entry ->
                        appendLine((if (entry.directory) "[DIR] " else "") + entry.path + sizeLabel(entry.size))
                    }
                    if (executables.size > 80) appendLine("… y ${executables.size - 80} candidatos adicionales.")
                    if (gameMarkers.isNotEmpty()) {
                        appendLine()
                        appendLine("INDICIOS")
                        gameMarkers.take(30).forEach { appendLine(it.path) }
                    }
                    appendLine()
                    appendLine("RESULTADO")
                    appendLine(when {
                        xex.isNotEmpty() -> "La imagen contiene al menos un ejecutable XEX. No es un APK ni un programa Android; un port requeriría una reimplementación o una capa especializada, y no equivale a convertir el XEX."
                        ps3 -> "La estructura parece incluir contenido de PS3. Los ejecutables de consola suelen estar cifrados y no se convierten directamente a Android."
                        windows.isNotEmpty() -> "Hay componentes Windows para analizar individualmente. El siguiente paso es revisar arquitectura, dependencias y motor gráfico."
                        else -> "El listado está disponible, pero hace falta identificar manualmente el ejecutable principal o reconocer el sistema de archivos de esta edición."
                    })
                    appendLine()
                    appendLine("Nota: análisis de metadatos y nombres. No se extrajeron archivos ni se descifró contenido.")
                }
            }
        }
    }

    private data class Entry(val name: String, val path: String, val extent: Long, val size: Long, val directory: Boolean)

    private fun scanDirectory(
        channel: FileChannel,
        extent: Long,
        size: Long,
        parent: String,
        depth: Int,
        output: MutableList<Entry>,
        visited: MutableSet<Long>
    ) {
        if (depth > MAX_DEPTH || output.size >= MAX_ENTRIES || size <= 0 || size > MAX_DIRECTORY_BYTES) return
        if (!visited.add(extent)) return
        val bytesToRead = size.toInt()
        val data = readAt(channel, extent * SECTOR, bytesToRead) ?: return
        var offset = 0
        while (offset < data.size && output.size < MAX_ENTRIES) {
            val recordLength = data[offset].toInt() and 0xFF
            if (recordLength == 0) {
                offset = ((offset / SECTOR.toInt()) + 1) * SECTOR.toInt()
                continue
            }
            if (recordLength < 34 || offset + recordLength > data.size) break
            val record = parseRecord(data, offset, recordLength)
            if (record != null && record.name != "." && record.name != "..") {
                val path = if (parent.isEmpty()) record.name else "$parent/${record.name}"
                output.add(record.copy(path = path))
                if (record.directory) {
                    scanDirectory(channel, record.extent, record.size, path, depth + 1, output, visited)
                }
            }
            offset += recordLength
        }
    }

    private fun parseRecord(data: ByteArray, offset: Int, length: Int): Entry? {
        if (length < 34 || offset < 0 || offset + length > data.size) return null
        val extent = u32(data, offset + 2)
        val size = u32(data, offset + 10)
        val flags = data[offset + 25].toInt() and 0xFF
        val nameLength = data[offset + 32].toInt() and 0xFF
        if (nameLength == 0 || 33 + nameLength > length) return null
        val raw = data.copyOfRange(offset + 33, offset + 33 + nameLength)
        val name = if (nameLength == 1 && raw[0].toInt() == 0) "."
            else if (nameLength == 1 && raw[0].toInt() == 1) ".."
            else String(raw, Charsets.US_ASCII).substringBefore(';').trimEnd('.')
        return Entry(name, name, extent, size, (flags and 0x02) != 0)
    }

    private fun u32(data: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

    private fun readAt(channel: FileChannel, position: Long, length: Int): ByteArray? {
        if (position < 0 || length < 0) return null
        return try {
            val buffer = ByteBuffer.allocate(length)
            var cursor = position
            while (buffer.hasRemaining()) {
                val count = channel.read(buffer, cursor)
                if (count <= 0) return null
                cursor += count
            }
            buffer.array()
        } catch (_: Exception) {
            null
        }
    }

    private fun isInterestingExecutable(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        return n.endsWith(".exe") || n.endsWith(".dll") || n.endsWith(".xex") ||
            n.endsWith(".elf") || n.endsWith(".bin") || n.endsWith(".so") ||
            n.endsWith(".self") || n.endsWith(".app") || n == "default.xex" ||
            n == "eboot.bin" || n == "autorun.inf"
    }

    private fun sizeLabel(size: Long): String =
        if (size > 0) " (${"%.2f".format(Locale.US, size / (1024.0 * 1024.0))} MB)" else ""
}
