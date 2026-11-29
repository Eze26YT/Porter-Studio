package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** ELF header + program-header + dynamic-section inspector. Reads ranges only, not the whole large file. */
object ElfInspector {
    fun inspect(uri: Uri, resolver: ContentResolver): String {
        val afd = resolver.openAssetFileDescriptor(uri, "r")
            ?: throw IllegalStateException("No se pudo abrir el archivo para lectura aleatoria.")
        afd.use { asset ->
            FileInputStream(asset.fileDescriptor).use { input ->
                val channel = input.channel
                val base = asset.startOffset
                val header = read(channel, base, 64)
                if (header.size < 16 || header[0] != 0x7F.toByte() ||
                    header[1] != 'E'.code.toByte() || header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()
                ) throw IllegalArgumentException("No tiene una cabecera ELF válida.")
                val elfClass = header[4].toInt() and 0xFF
                val encoding = header[5].toInt() and 0xFF
                val order = when (encoding) {
                    1 -> ByteOrder.LITTLE_ENDIAN
                    2 -> ByteOrder.BIG_ENDIAN
                    else -> throw IllegalArgumentException("Codificación ELF desconocida.")
                }
                val is64 = elfClass == 2
                if (elfClass != 1 && elfClass != 2) throw IllegalArgumentException("Clase ELF no válida.")
                val b = ByteBuffer.wrap(header).order(order)
                val type = u16(b, 16)
                val machine = u16(b, 18)
                val version = u32(b, 20)
                val entry = if (is64) u64(b, 24) else u32(b, 24)
                val phoff = if (is64) u64(b, 32) else u32(b, 28)
                val flags = if (is64) u32(b, 48) else u32(b, 36)
                val ehsize = u16(b, if (is64) 52 else 40)
                val phentsize = u16(b, if (is64) 54 else 42)
                val phnum = u16(b, if (is64) 56 else 44)
                val shentsize = u16(b, if (is64) 58 else 46)
                val shnum = u16(b, if (is64) 60 else 48)
                val osabi = header[7].toInt() and 0xFF
                val machineName = when (machine) {
                    3 -> "Intel x86"; 40 -> "ARM"; 62 -> "AMD64 / x86-64"; 183 -> "AArch64 / ARM64"
                    8 -> "MIPS"; 20, 21 -> "PowerPC"; 243 -> "RISC-V"; else -> "Machine $machine"
                }
                val typeName = when (type) {
                    1 -> "Relocatable (ET_REL)"; 2 -> "Ejecutable (ET_EXEC)"; 3 -> "Biblioteca compartida / PIE (ET_DYN)"
                    4 -> "Core dump (ET_CORE)"; else -> "Tipo ELF $type"
                }
                val osName = when (osabi) {
                    0 -> "System V / ABI sin especificar"; 3 -> "Linux"; 6 -> "Solaris"; 9 -> "FreeBSD"; 12 -> "OpenBSD"
                    else -> "OS ABI $osabi"
                }
                data class Segment(val type: Long, val offset: Long, val vaddr: Long, val filesz: Long)
                val segments = mutableListOf<Segment>()
                for (i in 0 until minOf(phnum, 4096)) {
                    val off = phoff + i.toLong() * phentsize
                    if (off < 0 || off > asset.length - phentsize) break
                    val raw = read(channel, base + off, phentsize)
                    if (raw.size < phentsize) break
                    val p = ByteBuffer.wrap(raw).order(order)
                    val pType = u32(p, 0)
                    val pOffset: Long
                    val vaddr: Long
                    val filesz: Long
                    if (is64) { pOffset = u64(p, 8); vaddr = u64(p, 16); filesz = u64(p, 32) }
                    else { pOffset = u32(p, 4); vaddr = u32(p, 8); filesz = u32(p, 16) }
                    segments.add(Segment(pType, pOffset, vaddr, filesz))
                }
                val interp = segments.firstOrNull { it.type == 3L }?.let {
                    safeString(read(channel, base + it.offset, minOf(it.filesz, 4096).toInt()))
                }
                val dyn = segments.firstOrNull { it.type == 2L }
                val needed = mutableListOf<String>()
                var rpath: String? = null
                var runpath: String? = null
                if (dyn != null && dyn.filesz in 1..(4L * 1024 * 1024)) {
                    val raw = read(channel, base + dyn.offset, dyn.filesz.toInt())
                    val db = ByteBuffer.wrap(raw).order(order)
                    val entrySize = if (is64) 16 else 8
                    var strVaddr = -1L
                    var strSize = -1L
                    val needOffsets = mutableListOf<Long>()
                    var rpathIdx: Long? = null
                    var runpathIdx: Long? = null
                    var pos = 0
                    while (pos + entrySize <= raw.size) {
                        val tag = if (is64) u64(db, pos) else u32(db, pos)
                        val value = if (is64) u64(db, pos + 8) else u32(db, pos + 4)
                        if (tag == 0L) break
                        when (tag) {
                            1L -> needOffsets.add(value); 5L -> strVaddr = value; 10L -> strSize = value
                            15L -> rpathIdx = value; 29L -> runpathIdx = value
                        }
                        pos += entrySize
                    }
                    val stringOffset = segments.firstOrNull { it.type == 1L && strVaddr >= it.vaddr && strVaddr - it.vaddr < it.filesz }
                        ?.let { it.offset + (strVaddr - it.vaddr) }
                    if (stringOffset != null && strSize in 1..(8L * 1024 * 1024)) {
                        val table = read(channel, base + stringOffset, strSize.toInt())
                        fun stringAt(idx: Long): String? {
                            if (idx < 0 || idx >= table.size) return null
                            var end = idx.toInt()
                            while (end < table.size && table[end] != 0.toByte()) end++
                            return String(table, idx.toInt(), end - idx.toInt(), Charsets.UTF_8)
                        }
                        needOffsets.forEach { stringAt(it)?.takeIf { s -> s.isNotBlank() }?.let(needed::add) }
                        rpath = rpathIdx?.let(::stringAt); runpath = runpathIdx?.let(::stringAt)
                    }
                }
                return buildString {
                    appendLine("INSPECTOR ELF / LINUX")
                    appendLine("━━━━━━━━━━━━━━━━━━━━")
                    appendLine("Formato: ELF ${if (is64) "64 bits" else "32 bits"}")
                    appendLine("CPU / arquitectura: $machineName")
                    appendLine("Tipo: $typeName")
                    appendLine("ABI declarada: $osName")
                    appendLine("Endian: ${if (order == ByteOrder.LITTLE_ENDIAN) "Little-endian" else "Big-endian"}")
                    appendLine("Versión ELF: $version")
                    appendLine("Entry point: 0x${entry.toString(16)}")
                    appendLine("Flags: 0x${flags.toString(16)}")
                    appendLine("Cabecera: $ehsize bytes")
                    appendLine("Program headers: $phnum (entrada $phentsize bytes)")
                    appendLine("Section headers: $shnum (entrada $shentsize bytes)")
                    appendLine()
                    appendLine("CARGADOR (PT_INTERP)")
                    appendLine(interp ?: "No declarado (posible binario estático)")
                    appendLine()
                    appendLine("DEPENDENCIAS (DT_NEEDED)")
                    if (needed.isEmpty()) appendLine("No detectadas / tabla dinámica no disponible.")
                    else needed.distinct().forEach { appendLine("• $it") }
                    if (!rpath.isNullOrBlank()) appendLine("RPATH: $rpath")
                    if (!runpath.isNullOrBlank()) appendLine("RUNPATH: $runpath")
                    appendLine()
                    appendLine("EVALUACIÓN PARA ANDROID")
                    when (machine) {
                        62 -> appendLine("x86-64: Android ARM64 no lo ejecuta directamente; requiere traducción/emulación y entorno Linux.")
                        183 -> appendLine("ARM64: arquitectura compatible en CPU, pero ELF Linux no es automáticamente compatible con Android; revisar libc, loader y APIs.")
                        3 -> appendLine("x86 32-bit: requiere entorno y traducción compatibles.")
                        40 -> appendLine("ARM 32-bit: confirmar ABI, loader y bibliotecas; no equivale a ARM64 Android.")
                        else -> appendLine("La arquitectura detectada no coincide directamente con la ABI Android habitual del teléfono.")
                    }
                    if (interp?.contains("ld-linux") == true || needed.any { it == "libc.so.6" })
                        appendLine("Detecta indicios de GNU glibc. Android usa Bionic; se necesita un entorno Linux compatible.")
                    appendLine()
                    appendLine("La inspección de cabeceras no garantiza que el programa pueda ejecutarse.")
                }
            }
        }
    }

    private fun read(channel: FileChannel, position: Long, size: Int): ByteArray {
        if (size <= 0) return ByteArray(0)
        val buffer = ByteBuffer.allocate(size)
        var pos = position
        while (buffer.hasRemaining()) {
            val count = channel.read(buffer, pos)
            if (count <= 0) break
            pos += count
        }
        return buffer.array().copyOf(buffer.position())
    }
    private fun u16(b: ByteBuffer, o: Int) = b.getShort(o).toInt() and 0xFFFF
    private fun u32(b: ByteBuffer, o: Int) = b.getInt(o).toLong() and 0xFFFFFFFFL
    private fun u64(b: ByteBuffer, o: Int) = b.getLong(o)
    private fun safeString(bytes: ByteArray) = String(bytes.takeWhile { it != 0.toByte() }.toByteArray(), Charsets.UTF_8)
}
