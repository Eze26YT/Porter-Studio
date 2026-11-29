package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.database.Cursor
import java.util.zip.ZipInputStream
import java.io.BufferedInputStream

object ZipExtractor {
    fun extract(source: Uri, tree: Uri, resolver: ContentResolver): String {
        var count = 0
        var totalBytes = 0L
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        val input = resolver.openInputStream(source) ?: error("No se pudo abrir el archivo ZIP.")
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val safeName = entry.name.replace(92.toChar(), '/')
                require(!safeName.startsWith("/") && safeName.split('/').none { it == ".." }) { "Ruta insegura dentro del ZIP: ${entry.name}" }
                val parts = safeName.split('/').filter { it.isNotBlank() }
                if (parts.isNotEmpty()) {
                    var parent = root
                    for (part in parts.dropLast(if (entry.isDirectory) 0 else 1)) parent = getOrCreate(parent, part, "vnd.android.document/directory", resolver)
                    if (!entry.isDirectory) {
                        val target = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", parts.last()) ?: error("No se pudo crear ${parts.last()}")
                        resolver.openOutputStream(target, "w")?.use { out ->
                            val buf = ByteArray(8192)
                            while (true) { val n = zip.read(buf); if (n <= 0) break; out.write(buf, 0, n); totalBytes += n }
                        } ?: error("No se pudo escribir ${parts.last()}")
                        count++
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return "EXTRACCIÓN COMPLETADA\n\nArchivos extraídos: $count\nDatos escritos: ${String.format(java.util.Locale.US, "%.2f MB", totalBytes / 1048576.0)}\n\nSe evitó extraer rutas que intentaran salir de la carpeta seleccionada.\n\nNOTA: Este módulo extrae ZIP estándar. Instaladores EXE autoextraíbles, RAR y 7Z todavía requieren un motor específico."
    }

    private fun getOrCreate(parent: Uri, name: String, mime: String, resolver: ContentResolver): Uri {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name && c.getString(2) == mime) {
                return DocumentsContract.buildDocumentUriUsingTree(parent, c.getString(0))
            }
        }
        return DocumentsContract.createDocument(resolver, parent, mime, name) ?: error("No se pudo crear carpeta $name")
    }
}
