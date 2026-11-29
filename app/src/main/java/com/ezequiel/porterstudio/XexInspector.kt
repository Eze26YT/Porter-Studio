package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale

/** Lee metadatos XEX2 sin descifrar, desempaquetar ni ejecutar el título. */
internal object XexInspector {
    private const val MAX_HEADER_BYTES = 65536
    private const val MAX_OPTIONAL_HEADERS = 512

    fun inspect(uri: Uri, resolver: ContentResolver): String {
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: return "XEX INSPECTOR\nNo se pudo abrir el archivo."
        descriptor.use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { input ->
                val channel = input.channel
                return inspectAt(channel, 0L, channel.size())
            }
        }
    }

    fun inspectAt(channel: FileChannel, position: Long, fileSize: Long): String {
        if (position < 0 || fileSize < 24)
            return "XEX INSPECTOR\\nEl archivo XEX es demasiado pequeño o la posición no es válida."
        val bytesToRead = minOf(MAX_HEADER_BYTES.toLong(), fileSize).toInt()
        val header = readAt(channel, position, bytesToRead)
            ?: return "XEX INSPECTOR\\nNo se pudo leer la cabecera en la posición indicada."
        return inspectHeader(header, fileSize)
    }

    private fun inspectHeader(data: ByteArray, fileSize: Long): String {
        if (data.size < 24 || ascii(data, 0, 4) != "XEX2")
            return "XEX INSPECTOR\nNo se encontró una cabecera XEX2 válida."

        val moduleFlags = u32(data, 4)
        val peOffset = u32(data, 8)
        val reserved = u32(data, 12)
        val securityOffset = u32(data, 16)
        val count = u32(data, 20).coerceAtMost(MAX_OPTIONAL_HEADERS.toLong()).toInt()
        val tableEnd = 24L + count.toLong() * 8L
        if (tableEnd > data.size)
            return "XEX INSPECTOR\nLa tabla de cabeceras opcionales está incompleta o supera el límite de lectura."

        val optional = mutableMapOf<Long, Long>()
        val keys = mutableListOf<Long>()
        for (i in 0 until count) {
            val pos = 24 + i * 8
            val key = u32(data, pos)
            optional[key] = u32(data, pos + 4)
            keys.add(key)
        }

        val entryPoint = optional[0x00010100L]
        val imageBase = optional[0x00010201L]
        val executionInfo = optional[0x00040006L]
        val importInfo = optional[0x000103FFL]
        val securityValid = securityOffset > 0 && securityOffset + 8 <= fileSize

        return buildString {
            appendLine("XEX INSPECTOR")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("Formato: Xbox Executable (XEX2)")
            appendLine("Plataforma identificada: Xbox 360")
            appendLine("Tamaño del archivo: " + formatBytes(fileSize))
            appendLine("Firma: XEX2 (válida)")
            appendLine()
            appendLine("CABECERA PRINCIPAL")
            appendLine("Module flags: 0x" + hex(moduleFlags))
            appendLine("Desplazamiento de imagen PE: 0x" + hex(peOffset))
            appendLine("Campo reservado: 0x" + hex(reserved))
            appendLine("Desplazamiento de Security Info: 0x" + hex(securityOffset))
            appendLine("Cabeceras opcionales declaradas: " + count)
            appendLine()
            appendLine("METADATOS OPCIONALES")
            appendLine("Punto de entrada: " + (entryPoint?.let { "0x" + hex(it) } ?: "No presente en la tabla"))
            appendLine("Base de imagen: " + (imageBase?.let { "0x" + hex(it) } ?: "No presente en la tabla"))
            appendLine("Execution Info: " + (executionInfo?.let { "presente (valor 0x" + hex(it) + ")" } ?: "No presente"))
            appendLine("Import Libraries: " + (importInfo?.let { "presente (referencia 0x" + hex(it) + ")" } ?: "No presente"))
            appendLine("Claves opcionales: " + if (keys.isEmpty()) "ninguna" else keys.joinToString { "0x" + hex(it) })
            appendLine()
            appendLine("EVALUACIÓN")
            appendLine("Es un ejecutable de Xbox 360, no un EXE de Windows ni un APK.")
            appendLine("El XEX puede contener datos comprimidos o protegidos; esta cabecera no demuestra por sí sola que el código pueda ejecutarse fuera de la consola.")
            appendLine()
            appendLine("COMPATIBILIDAD ANDROID")
            appendLine("Arquitectura de destino: PowerPC personalizado de Xbox 360; no coincide con ARM64 del teléfono.")
            appendLine("Ruta técnica: investigar emulación de Xbox 360 o recompilación desde código fuente. No existe conversión directa de XEX a APK.")
            appendLine()
            appendLine("LÍMITES DEL ANÁLISIS")
            appendLine("Se leyó la cabecera y la tabla de metadatos. No se descifró, descomprimió ni ejecutó el contenido.")
            if (securityOffset > 0 && !securityValid)
                appendLine("Aviso: Security Info apunta fuera del tamaño del archivo o no pudo validarse.")
        }
    }

    private fun readAt(channel: FileChannel, position: Long, length: Int): ByteArray? {
        if (position < 0 || length < 0) return null
        return try {
            val buffer = ByteBuffer.allocate(length)
            var cursor = position
            while (buffer.hasRemaining()) {
                val read = channel.read(buffer, cursor)
                if (read <= 0) return null
                cursor += read
            }
            buffer.array()
        } catch (_: Exception) { null }
    }

    private fun ascii(data: ByteArray, offset: Int, count: Int): String =
        if (offset >= 0 && offset + count <= data.size) String(data, offset, count, Charsets.US_ASCII) else ""

    private fun u32(data: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL

    private fun hex(value: Long): String = value.toString(16).uppercase(Locale.ROOT).padStart(8, '0')

    private fun formatBytes(bytes: Long): String =
        if (bytes < 0) "No disponible" else String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}
