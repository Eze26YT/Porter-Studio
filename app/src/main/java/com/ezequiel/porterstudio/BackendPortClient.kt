package com.ezequiel.porterstudio

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

internal object BackendPortClient {
    val allowedSteps = setOf(
        "deep-inspection", "static-analysis", "windows-debug", "compatibility-runtime",
        "graphics-diagnostics", "android-package", "elf-dependencies", "native-rebuild",
        "box64-runtime", "box86-runtime", "qemu-runtime", "qemu-fallback",
        "xex-analysis", "xenon-recomp", "android-adaptation", "android-build",
        "iso-index", "inner-analysis", "ruffle-runtime", "android-wrapper"
    )

    data class JobResult(val jobId: String, val state: String, val message: String, val report: String?)

    fun health(baseUrl: String): String {
        val response = request(baseUrl.trimEnd('/') + "/health", "GET", null, null)
        return (response as JSONObject).toString(2)
    }

    fun submitAndWait(
        baseUrl: String,
        token: String,
        uri: Uri,
        fileName: String,
        format: String,
        architecture: String,
        routeName: String,
        stepIds: List<String>,
        contentResolver: ContentResolver,
        onStatus: (String) -> Unit
    ): JobResult {
        val base = baseUrl.trimEnd('/')
        val (size, digest) = calculateHash(uri, contentResolver)
        if (size <= 0L) throw IllegalArgumentException("El archivo está vacío o no se pudo leer.")
        if (size > 1024L * 1024L * 1024L) throw IllegalArgumentException("El backend actual limita las cargas a 1 GiB.")
        onStatus("Creando autorización de carga…")
        val slot = request("$base/v1/uploads", "POST", token, JSONObject()
            .put("file_name", fileName)
            .put("content_length", size)
            .put("sha256", digest)) as JSONObject
        val uploadId = slot.getString("upload_id")
        val uploadPath = slot.getString("upload_url")
        val uploadUrl = if (uploadPath.startsWith("http")) uploadPath else "$base$uploadPath"
        onStatus("Subiendo archivo (${size} bytes)…")
        uploadContent(uploadUrl, token, uri, contentResolver, size)
        onStatus("Verificando carga y creando trabajo…")
        val canonicalFormat = when {
            format.contains("PE", true) || format.contains("Windows", true) -> "Windows PE"
            format.contains("ELF", true) || format.contains("Linux", true) -> "Linux ELF"
            else -> format.take(80)
        }
        val safeSteps = (stepIds.filter { it in allowedSteps } + "static-analysis").distinct()
        val payload = JSONObject()
            .put("upload_id", uploadId)
            .put("file_name", fileName)
            .put("sha256", digest)
            .put("detected_format", canonicalFormat)
            .put("architecture", architecture.take(80))
            .put("target", "Android ARM64")
            .put("plan_version", 1)
            .put("plan", JSONObject().put("route_name", routeName).put("step_ids", JSONArray(safeSteps)))
        val created = request("$base/v1/jobs", "POST", token, payload, mapOf("Idempotency-Key" to UUID.randomUUID().toString())) as JSONObject
        val jobId = created.getString("job_id")
        var lastState = created.optString("state", "QUEUED")
        var message = created.optString("message", "Trabajo creado.")
        onStatus("Trabajo $jobId · $lastState")
        val deadline = System.currentTimeMillis() + 30L * 60L * 1000L
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(2500)
            val status = request("$base/v1/jobs/$jobId", "GET", token, null) as JSONObject
            lastState = status.optString("state", lastState)
            message = status.optString("message", message)
            val percent = status.optInt("progress_percent", 0)
            onStatus("ID: $jobId\nEstado: $lastState\nProgreso confirmado: $percent%\n$message")
            if (lastState in setOf("NEEDS_INPUT", "COMPLETED", "FAILED", "CANCELLED", "BLOCKED")) break
        }
        if (lastState !in setOf("NEEDS_INPUT", "COMPLETED", "FAILED", "CANCELLED", "BLOCKED")) {
            throw IllegalStateException("Se agotó el tiempo de espera consultando el trabajo $jobId. El trabajo puede continuar en el servidor.")
        }
        var reportText: String? = null
        if (lastState == "NEEDS_INPUT" || lastState == "COMPLETED") {
            try {
                reportText = (request("$base/v1/jobs/$jobId/report", "GET", token, null) as JSONObject).toString(2)
            } catch (_: Exception) { reportText = "El informe todavía no está disponible desde el endpoint." }
        }
        return JobResult(jobId, lastState, message, reportText)
    }

    private fun calculateHash(uri: Uri, resolver: ContentResolver): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
                total += read
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo para calcular su SHA-256.")
        return total to digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun uploadContent(url: String, token: String, uri: Uri, resolver: ContentResolver, size: Long) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 30000
            readTimeout = 120000
            doOutput = true
            setFixedLengthStreamingMode(size)
            setRequestProperty("Authorization", bearer(token))
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        try {
            connection.connect()
            resolver.openInputStream(uri)?.use { input ->
                connection.outputStream.use { output -> input.copyTo(output, 64 * 1024) }
            } ?: throw IllegalStateException("No se pudo abrir el archivo para subirlo.")
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("Carga rechazada HTTP $code: ${readResponse(connection)}")
        } finally { connection.disconnect() }
    }

    private fun request(
        url: String,
        method: String,
        token: String?,
        body: JSONObject?,
        extraHeaders: Map<String, String> = emptyMap()
    ): Any {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20000
            readTimeout = 30000
            if (token != null) setRequestProperty("Authorization", bearer(token))
            extraHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = readResponse(connection)
            if (code !in 200..299) throw IllegalStateException("HTTP $code: $text")
            if (text.isBlank()) return JSONObject()
            return JSONObject(text)
        } finally { connection.disconnect() }
    }

    private fun readResponse(connection: HttpURLConnection): String {
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        return stream?.use { input -> BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText() } ?: ""
    }

    private fun bearer(value: String): String = if (value.startsWith("Bearer ", true)) value else "Bearer $value"
}
