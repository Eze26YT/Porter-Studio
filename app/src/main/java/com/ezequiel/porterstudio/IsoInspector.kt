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
    private const val MAX_ENTRIES = 5000
    private const val MAX_DEPTH = 12
    private const val MAX_DIRECTORY_BYTES = 16 * 1024 * 1024

    fun inspect(uri: Uri, resolver: ContentResolver): String {
        val pfd = resolver.openFileDescriptor(uri, "r") ?: return "ISO INSPECTOR\nNo se pudo abrir la imagen."
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { input ->
                val channel = input.channel
                val layouts = listOf("XISO/reconstruida" to 0L, "XGD2 Xbox 360" to 0x0FD90000L, "XGD3 Xbox 360" to 0x02080000L, "XGD1 Xbox" to 0x18300000L)
                for ((layout, base) in layouts) {
                    val vd = readAt(channel, base + 32L * SECTOR, SECTOR.toInt()) ?: continue
                    if (String(vd, 0, 20, Charsets.US_ASCII) == "MICROSOFT*XBOX*MEDIA" &&
                        String(vd, 0x7EC, 20, Charsets.US_ASCII) == "MICROSOFT*XBOX*MEDIA") {
                        return inspectXdvdfs(channel, vd, base, layout)
                    }
                }
                return inspectIso9660(channel)
            }
        }
    }

    private fun inspectXdvdfs(channel: FileChannel, vd: ByteArray, base: Long, layout: String): String {
        val rootSector = u32(vd, 0x14)
        val rootSize = u32(vd, 0x18)
        if (rootSector == 0L || rootSize <= 0 || rootSize > MAX_DIRECTORY_BYTES)
            return "ISO INSPECTOR\nXDVDFS detectado (${layout}), pero la tabla raíz no es válida."
        val entries = mutableListOf<Entry>()
        scanXdvDirectory(channel, base, rootSector, rootSize, "", 0, entries, mutableSetOf())
        val candidates = entries.filter { isInterestingExecutable(it.name) }
        val xex = entries.filter { it.name.endsWith(".xex", true) }
        val mainXex = entries.firstOrNull { it.name.equals("default.xex", true) && !it.directory }
        val defaultXex = mainXex != null
        return buildString {
            appendLine("ISO INSPECTOR")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("Sistema de archivos: XDVDFS (Xbox Disc File System)")
            appendLine("Diseño: ${layout}")
            appendLine("Desplazamiento de partición: 0x" + base.toString(16).uppercase(Locale.ROOT))
            appendLine("Entradas examinadas: ${entries.size}")
            appendLine("Directorios: ${entries.count { it.directory }}")
            appendLine("Archivos candidatos: ${candidates.size}")
            appendLine()
            appendLine("PLATAFORMA / FORMATO")
            appendLine("Disco de Xbox/Xbox 360 confirmado por la firma XDVDFS.")
            appendLine()
            appendLine("EJECUTABLES Y ARCHIVOS RELEVANTES")
            if (candidates.isEmpty()) appendLine("No se encontraron ejecutables conocidos.")
            else candidates.take(100).forEach { appendLine(it.path + sizeLabel(it.size)) }
            appendLine()
            appendLine("RESULTADO")
            when {
                defaultXex -> appendLine("Se localizó default.xex, probable ejecutable principal de Xbox 360.")
                xex.isNotEmpty() -> appendLine("Se localizaron archivos XEX de Xbox 360.")
                else -> appendLine("XDVDFS fue reconocido y se leyó su árbol, pero no apareció ningún XEX.")
            }
            appendLine("No es un ejecutable Windows ni Android. No se extrajeron archivos ni se descifró contenido.")
            if (mainXex != null && mainXex.size >= 24) {
                appendLine()
                append(XexInspector.inspectAt(channel, base + mainXex.extent * SECTOR, mainXex.size))
            }
        }
    }

    private fun scanXdvDirectory(
        channel: FileChannel, base: Long, sector: Long, size: Long, parent: String, depth: Int,
        output: MutableList<Entry>, visitedDirs: MutableSet<Long>
    ) {
        if (depth > MAX_DEPTH || output.size >= MAX_ENTRIES || size <= 0 || size > MAX_DIRECTORY_BYTES || !visitedDirs.add(sector)) return
        val table = readAt(channel, base + sector * SECTOR, size.toInt()) ?: return
        val visitedNodes = mutableSetOf<Int>()
        fun walk(pos: Int, level: Int) {
            if (level > MAX_ENTRIES || output.size >= MAX_ENTRIES || pos < 0 || pos + 14 > table.size || !visitedNodes.add(pos)) return
            val left = u16(table, pos)
            val right = u16(table, pos + 2)
            val fileSector = u32(table, pos + 4)
            val fileSize = u32(table, pos + 8)
            val attr = table[pos + 12].toInt() and 0xFF
            val nameLen = table[pos + 13].toInt() and 0xFF
            if (nameLen == 0 || pos + 14 + nameLen > table.size) return
            val name = String(table, pos + 14, nameLen, Charsets.US_ASCII).trimEnd('\u0000')
            if (name.isBlank()) return
            if (left != 0) walk(left * 4, level + 1)
            val isDir = (attr and 0x10) != 0
            val path = if (parent.isEmpty()) name else parent + "/" + name
            output.add(Entry(name, path, fileSector, fileSize, isDir))
            if (isDir && fileSector > 0 && fileSize > 0) scanXdvDirectory(channel, base, fileSector, fileSize, path, depth + 1, output, visitedDirs)
            if (right != 0) walk(right * 4, level + 1)
        }
        if (table.isNotEmpty()) walk(0, 0)
    }

    private fun inspectIso9660(channel: FileChannel): String {
        val pvd = readAt(channel, PVD_OFFSET, SECTOR.toInt()) ?: return "ISO INSPECTOR\nNo se pudo leer el descriptor primario ISO 9660."
        if (pvd[0].toInt() and 0xFF != 1 || String(pvd, 1, 5, Charsets.US_ASCII) != "CD001")
            return "ISO INSPECTOR\nNo se reconoció ISO 9660 ni XDVDFS en las ubicaciones conocidas."
        val volumeId = String(pvd, 40, 32, Charsets.US_ASCII).trim().trim('\u0000')
        val len = pvd[156].toInt() and 0xFF
        if (len < 34 || 156 + len > pvd.size) return "ISO INSPECTOR\nDirectorio raíz ISO no válido."
        val root = parseIsoRecord(pvd, 156, len) ?: return "ISO INSPECTOR\nNo se pudo leer el directorio raíz."
        val entries = mutableListOf<Entry>()
        scanIsoDirectory(channel, root.extent, root.size, "", 0, entries, mutableSetOf())
        val candidates = entries.filter { isInterestingExecutable(it.name) }
        return buildString {
            appendLine("ISO INSPECTOR")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("Volumen: " + if (volumeId.isBlank()) "(sin etiqueta)" else volumeId)
            appendLine("Sistema de archivos: ISO 9660")
            appendLine("Entradas examinadas: ${entries.size}")
            appendLine("Archivos candidatos: ${candidates.size}")
            candidates.take(80).forEach { appendLine(it.path + sizeLabel(it.size)) }
            appendLine("No se reconoció XDVDFS en las ubicaciones conocidas.")
        }
    }

    private fun scanIsoDirectory(
        channel: FileChannel, extent: Long, size: Long, parent: String, depth: Int,
        output: MutableList<Entry>, visited: MutableSet<Long>
    ) {
        if (depth > MAX_DEPTH || output.size >= MAX_ENTRIES || size <= 0 || size > MAX_DIRECTORY_BYTES || !visited.add(extent)) return
        val data = readAt(channel, extent * SECTOR, size.toInt()) ?: return
        var offset = 0
        while (offset < data.size && output.size < MAX_ENTRIES) {
            val len = data[offset].toInt() and 0xFF
            if (len == 0) { offset = ((offset / SECTOR.toInt()) + 1) * SECTOR.toInt(); continue }
            if (len < 34 || offset + len > data.size) break
            val entry = parseIsoRecord(data, offset, len)
            if (entry != null && entry.name != "." && entry.name != "..") {
                val path = if (parent.isEmpty()) entry.name else parent + "/" + entry.name
                val item = entry.copy(path = path)
                output.add(item)
                if (item.directory) scanIsoDirectory(channel, item.extent, item.size, path, depth + 1, output, visited)
            }
            offset += len
        }
    }

    private fun parseIsoRecord(data: ByteArray, offset: Int, length: Int): Entry? {
        if (length < 34 || offset < 0 || offset + length > data.size) return null
        val extent = u32(data, offset + 2)
        val size = u32(data, offset + 10)
        val flags = data[offset + 25].toInt() and 0xFF
        val nameLen = data[offset + 32].toInt() and 0xFF
        if (nameLen == 0 || 33 + nameLen > length) return null
        val raw = data.copyOfRange(offset + 33, offset + 33 + nameLen)
        val name = if (nameLen == 1 && raw[0].toInt() == 0) "." else if (nameLen == 1 && raw[0].toInt() == 1) ".." else String(raw, Charsets.US_ASCII).substringBefore(';').trimEnd('.')
        return Entry(name, name, extent, size, (flags and 0x02) != 0)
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

    private fun u16(data: ByteArray, offset: Int): Int = ByteBuffer.wrap(data, offset, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF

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
