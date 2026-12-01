package com.ezequiel.porterstudio

import android.content.Context
import android.net.ConnectivityManager
import android.system.Os
import java.io.File

/**
 * Repairs Debian's systemd-stub resolv.conf link before every PRoot launch.
 * PRoot does not run systemd-resolved, so the stub target does not exist.
 */
internal object DebianDnsConfig {
    data class Result(val nameservers: List<String>, val file: File)

    fun prepare(context: Context, rootfs: File): Result {
        val base = File(rootfs, "etc")
        check(base.isDirectory || base.mkdirs()) { "No se pudo preparar /etc de Debian." }

        val resolver = File(base, "resolv.conf")
        val discovered = try {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val network = manager?.activeNetwork
            manager?.getLinkProperties(network)?.dnsServers
                ?.map { it.hostAddress?.substringBefore("%") ?: "" }
                ?.filter { it.isNotBlank() && it.matches(Regex("[0-9a-fA-F:.]+")) }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val nameservers = (discovered + listOf("1.1.1.1", "8.8.8.8", "9.9.9.9"))
            .distinct()
            .take(5)
        val body = buildString {
            nameservers.forEach { append("nameserver ").append(it).append('\n') }
            append("options timeout:2 attempts:2\n")
        }

        // File.delete() unlinks a dangling symlink itself rather than following it.
        if (resolver.exists() || resolver.isFile || resolver.isDirectory || isDanglingSymlink(resolver)) {
            check(resolver.delete()) { "No se pudo reemplazar /etc/resolv.conf." }
        }
        resolver.writeText(body, Charsets.US_ASCII)
        Os.chmod(resolver.absolutePath, 0x1A4) // 0644
        return Result(nameservers, resolver)
    }

    private fun isDanglingSymlink(file: File): Boolean = try {
        Os.lstat(file.absolutePath)
        true
    } catch (_: Exception) {
        false
    }
}
