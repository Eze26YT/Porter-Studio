package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream

object ArchiveExtractor {
 fun extract(source: Uri, fileName: String, tree: Uri, resolver: ContentResolver): String {
  val lower = fileName.lowercase(Locale.ROOT)
  val rootId = DocumentsContract.getTreeDocumentId(tree)
  val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
  var count = 0; var totalBytes = 0L; var skipped = 0
  val input = resolver.openInputStream(source) ?: error("No se pudo abrir el archivo comprimido.")
  fun extractTar(stream: InputStream) {
   TarArchiveInputStream(BufferedInputStream(stream)).use { tar ->
    var entry = tar.nextTarEntry
    while (entry != null) {
     val parts = safeParts(entry.name)
     if (parts.isEmpty()) { skipped++; entry = tar.nextTarEntry; continue }
     var parent = root
     for (part in parts.dropLast(if (entry.isDirectory) 0 else 1)) parent = getOrCreate(parent, part, "vnd.android.document/directory", resolver)
     if (entry.isDirectory) getOrCreate(parent, parts.last(), "vnd.android.document/directory", resolver)
     else if (entry.isFile) {
      val target = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", parts.last()) ?: error("No se pudo crear ${parts.last()}")
      resolver.openOutputStream(target, "w")?.use { out ->
       val buffer = ByteArray(32768)
       while (true) { val n = tar.read(buffer); if (n < 0) break; if (n == 0) continue; out.write(buffer, 0, n); totalBytes += n }
      } ?: error("No se pudo escribir ${parts.last()}")
      count++
     } else skipped++
     entry = tar.nextTarEntry
    }
   }
  }
  when {
   lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> extractTar(XZInputStream(BufferedInputStream(input)))
   lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> extractTar(GZIPInputStream(BufferedInputStream(input)))
   lower.endsWith(".tar") -> extractTar(BufferedInputStream(input))
   lower.endsWith(".xz") -> {
    val outName = fileName.dropLast(3).ifBlank { "decompressed_file" }
    val target = DocumentsContract.createDocument(resolver, root, "application/octet-stream", outName) ?: error("No se pudo crear $outName")
    XZInputStream(BufferedInputStream(input)).use { xz -> resolver.openOutputStream(target, "w")?.use { out ->
     val buffer = ByteArray(32768); while (true) { val n = xz.read(buffer); if (n < 0) break; if (n == 0) continue; out.write(buffer, 0, n); totalBytes += n }
    } ?: error("No se pudo guardar el archivo descomprimido.") }
    count = 1
   }
   lower.endsWith(".zip") -> { input.close(); return ZipExtractor.extract(source, tree, resolver) }
   else -> error("Formato no admitido. Acepta ZIP, TAR, TAR.XZ, TXZ, TAR.GZ, TGZ y XZ.")
  }
  return "EXTRACCIÓN COMPLETADA\n\nArchivos extraídos: $count\nDatos escritos: ${String.format(Locale.US, "%.2f MB", totalBytes / 1048576.0)}\nEntradas omitidas: $skipped\n\nSe bloquean rutas absolutas o con '..'. Usá una carpeta destino dedicada."
 }
 private fun safeParts(path: String): List<String> {
  val normalized = path.replace('\\\\', '/').trim()
  require(!normalized.startsWith("/") && !normalized.contains(':') && normalized.split('/').none { it == ".." }) { "Ruta insegura: $path" }
  return normalized.split('/').filter { it.isNotBlank() && it != "." }
 }
 private fun getOrCreate(parent: Uri, name: String, mime: String, resolver: ContentResolver): Uri {
  val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
  resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
   while (c.moveToNext()) if (c.getString(1) == name && c.getString(2) == mime) return DocumentsContract.buildDocumentUriUsingTree(parent, c.getString(0))
  }
  return DocumentsContract.createDocument(resolver, parent, mime, name) ?: error("No se pudo crear carpeta $name")
 }
}
