package com.ezequiel.porterstudio

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class NativeRuntimeProbeActivity : Activity() {
    private external fun nativeProbe(): String
    private external fun nativeProbePtrace(): String
    private external fun nativeProbePtraceAdvanced(): String
    private external fun nativeProbeExec(): String
    private external fun nativeProbePrivateExec(executablePath: String): String
    private external fun nativeProbeProot(executablePath: String, loaderPath: String): String
    private external fun nativeProbeProotCommand(executablePath: String, loaderPath: String, rootfsPath: String, tempPath: String, commandPath: String, commandArg: String?, bindSystem: Boolean): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val output = TextView(this).apply {
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(32, 40, 32, 32)
            text = "PORTER STUDIO · MOTOR NATIVO ARM64\n\nEjecutando pruebas del entorno…"
        }
        setContentView(ScrollView(this).apply {
            addView(LinearLayout(this@NativeRuntimeProbeActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(output)
            })
        })

        Thread {
            val result = runProbe()
            runOnUiThread { output.text = result }
        }.start()
    }

    private fun runProbe(): String {
        return try {
            // Android loads packaged .so libraries through its supported linker.
            System.loadLibrary("porter_native_probe")
            val nativeOutput = nativeProbe()
            val ptraceOutput = nativeProbePtrace()
            val ptraceAdvancedOutput = nativeProbePtraceAdvanced()
            val execOutput = nativeProbeExec()
            val privateExecOutput = runPrivateExecProbe()
            val prootOutput = runProotProbe()
            val prootCommandOutput = runProotCommandProbe()
            val prootGuestOutput = runProotGuestProbe()
            val prootDynamicGuestOutput = runProotDynamicGuestProbe()
            val prootDirectLinkerOutput = runProotDirectLinkerProbe()
            val prootFilesystemOutput = runProotFilesystemProbe()
            val prootProcessOutput = runProotProcessProbe()
            val prootSignalOutput = runProotSignalProbe()
            val prootPipeOutput = runProotPipeProbe()
            val prootSocketpairOutput = runProotSocketpairProbe()
            val prootPollOutput = runProotPollProbe()
            val prootEpollOutput = runProotEpollProbe()
            val nativeSection = if (nativeOutput.contains("PORTER_NATIVE_PROBE_OK")) {
                "BIBLIOTECA NATIVA JNI CONFIRMADA\n\n$nativeOutput"
            } else {
                "PRUEBA JNI FALLIDA\n\n$nativeOutput"
            }
            val ptraceSection = when {
                ptraceOutput.contains("PORTER_PTRACE_OK") ->
                    "PRUEBA PTRACE: DISPONIBLE\n$ptraceOutput"
                ptraceOutput.contains("PORTER_PTRACE_BLOCKED") ->
                    "PRUEBA PTRACE: BLOQUEADA\n$ptraceOutput"
                else ->
                    "PRUEBA PTRACE: INCONCLUSA\n$ptraceOutput"
            }
            val ptraceAdvancedSection = when {
                ptraceAdvancedOutput.contains("PORTER_PTRACE_ADVANCED_OK") ->
                    "PRUEBA PTRACE AVANZADA: CORRECTA\n$ptraceAdvancedOutput"
                else ->
                    "PRUEBA PTRACE AVANZADA: FALLÓ O NO CONCLUYENTE\n$ptraceAdvancedOutput"
            }
            val execSection = when {
                execOutput.contains("PORTER_EXEC_OK") ->
                    "PRUEBA FORK / EXEC: CORRECTA\n$execOutput"
                execOutput.contains("PORTER_EXEC_BLOCKED") ||
                    execOutput.contains("PORTER_EXEC_UNAVAILABLE") ||
                    execOutput.contains("PORTER_EXEC_FAILED") ->
                    "PRUEBA FORK / EXEC: FALLÓ\n$execOutput"
                else ->
                    "PRUEBA FORK / EXEC: INCONCLUSA\n$execOutput"
            }
            val packagedExecSection = when {
                privateExecOutput.contains("PORTER_PRIVATE_EXEC_OK") ->
                    "PRUEBA ELF DESDE nativeLibraryDir: CORRECTA\n$privateExecOutput"
                privateExecOutput.contains("PORTER_PRIVATE_EXEC_BLOCKED") ||
                    privateExecOutput.contains("PORTER_PRIVATE_EXEC_FAILED") ||
                    privateExecOutput.contains("PORTER_PRIVATE_EXEC_UNAVAILABLE") ->
                    "PRUEBA ELF DESDE nativeLibraryDir: FALLÓ\n$privateExecOutput"
                else ->
                    "PRUEBA ELF DESDE nativeLibraryDir: INCONCLUSA\n$privateExecOutput"
            }
            val prootSection = when {
                prootOutput.contains("PORTER_PROOT_START_OK") ->
                    "PRUEBA PROOT ANDROID/ARM64: ARRANQUE CORRECTO\n$prootOutput"
                prootOutput.contains("PORTER_PROOT_EXEC_BLOCKED") ||
                    prootOutput.contains("PORTER_PROOT_START_FAILED") ||
                    prootOutput.contains("PORTER_PROOT_UNAVAILABLE") ->
                    "PRUEBA PROOT ANDROID/ARM64: FALLÓ\n$prootOutput"
                else ->
                    "PRUEBA PROOT ANDROID/ARM64: INCONCLUSA\n$prootOutput"
            }
            val prootCommandSection = when {
                prootCommandOutput.contains("PORTER_PROOT_COMMAND_OK") ->
                    "PRUEBA DE COMANDO DENTRO DE PROOT: CORRECTA\n$prootCommandOutput"
                prootCommandOutput.contains("PORTER_PROOT_COMMAND_FAILED") ||
                    prootCommandOutput.contains("PORTER_PROOT_COMMAND_EXEC_BLOCKED") ||
                    prootCommandOutput.contains("PORTER_PROOT_COMMAND_UNAVAILABLE") ->
                    "PRUEBA DE COMANDO DENTRO DE PROOT: FALLÓ\n$prootCommandOutput"
                else ->
                    "PRUEBA DE COMANDO DENTRO DE PROOT: INCONCLUSA\n$prootCommandOutput"
            }
            nativeSection + "\n\n" + ptraceSection + "\n\n" + ptraceAdvancedSection + "\n\n" + execSection +
                "\n\n" + packagedExecSection + "\n\n" + prootSection +
                "\n\n" + prootCommandSection +
                "\n\n" + prootGuestOutput +
                "\n\n" + prootDynamicGuestOutput +
                "\n\n" + prootDirectLinkerOutput +
                "\n\n" + prootFilesystemOutput +
                "\n\n" + prootProcessOutput +
                "\n\n" + prootSignalOutput +
                "\n\n" + prootPipeOutput +
                "\n\n" + prootSocketpairOutput +
                "\n\n" + prootPollOutput +
                "\n\n" + prootEpollOutput +
                "\n\nLas pruebas usan un rootfs de laboratorio. Todavía no validan una distribución Linux/glibc ni Ghidra."
        } catch (e: UnsatisfiedLinkError) {
            "NO SE PUDO CARGAR LA BIBLIOTECA NATIVA\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle") +
                "\n\nComprobaremos la compilación y el empaquetado de libporter_native_probe.so."
        } catch (e: Exception) {
            "FALLÓ LA PRUEBA NATIVA\n\n" +
                "Tipo: " + e.javaClass.simpleName +
                "\nDetalle: " + (e.message ?: "sin detalle")
        }
    }


    private fun runPrivateExecProbe(): String {
        return try {
            val executable = File(applicationInfo.nativeLibraryDir, "libporter_exec_probe.so")
            if (!executable.isFile) {
                return "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nNo se encontró el ELF empaquetado en nativeLibraryDir: ${executable.absolutePath}"
            }
            if (!executable.canExecute()) {
                return "PORTER_PRIVATE_EXEC_BLOCKED\nEl archivo está instalado, pero Android no lo marca como ejecutable: ${executable.absolutePath}"
            }
            nativeProbePrivateExec(executable.absolutePath)
        } catch (e: Exception) {
            "PORTER_PRIVATE_EXEC_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

    private fun runProotProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val executable = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            if (!executable.isFile || !loader.isFile) {
                return "PORTER_PROOT_INCONCLUSIVE\nNo se encontraron los binarios PRoot empaquetados en nativeLibraryDir."
            }
            if (!executable.canExecute() || !loader.canExecute()) {
                return "PORTER_PROOT_EXEC_BLOCKED\nAndroid no marca PRoot o su loader como ejecutable."
            }
            nativeProbeProot(executable.absolutePath, loader.absolutePath)
        } catch (e: Exception) {
            "PORTER_PROOT_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }


    private fun runProotCommandProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val executable = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            if (!executable.isFile || !loader.isFile) {
                return "PORTER_PROOT_COMMAND_INCONCLUSIVE\nNo se encontraron PRoot o su loader."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val systemBin = File(rootfs, "system/bin")
            val apexDir = File(rootfs, "apex")
            val tempDir = File(filesDir, "proot-tmp")
            if (!systemBin.mkdirs() && !systemBin.isDirectory) {
                return "PORTER_PROOT_COMMAND_INCONCLUSIVE\nNo se pudo preparar el rootfs de laboratorio."
            }
            if (!apexDir.mkdirs() && !apexDir.isDirectory) {
                return "PORTER_PROOT_COMMAND_INCONCLUSIVE\nNo se pudo preparar el punto de montaje /apex."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_COMMAND_INCONCLUSIVE\nNo se pudo preparar el directorio temporal privado."
            }
            nativeProbeProotCommand(
                executable.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/system/bin/toybox",
                "true",
                true
            )
        } catch (e: Exception) {
            "PORTER_PROOT_COMMAND_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }


    private fun runProotDirectLinkerProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val executable = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val guestPayload = File(nativeDir, "libporter_proot_dynamic_guest_probe.so")
            if (!executable.isFile || !loader.isFile || !guestPayload.isFile) {
                return "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\nNo se encontró PRoot o el ELF dinámico invitado."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val apexDir = File(rootfs, "apex")
            val tempDir = File(filesDir, "proot-tmp")
            if (!apexDir.mkdirs() && !apexDir.isDirectory) {
                return "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\nNo se pudo preparar el punto de montaje /apex."
            }
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\nNo se pudo preparar /bin."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-dynamic-guest-probe")
            guestPayload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                executable.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                File("/system/bin/linker64").canonicalPath,
                "/bin/porter-dynamic-guest-probe",
                true
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_DYNAMIC_ELF_OK")) {
                "PRUEBA LINKER64 INVOCADO DIRECTAMENTE DENTRO DE PROOT: CORRECTA\n$result"
            } else {
                "PRUEBA LINKER64 INVOCADO DIRECTAMENTE DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_DIRECT_LINKER_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

    private fun runProotDynamicGuestProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val executable = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val guestPayload = File(nativeDir, "libporter_proot_dynamic_guest_probe.so")
            if (!executable.isFile || !loader.isFile || !guestPayload.isFile) {
                return "PORTER_PROOT_DYNAMIC_GUEST_INCONCLUSIVE\nNo se encontró PRoot o el ELF dinámico invitado empaquetado."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_DYNAMIC_GUEST_INCONCLUSIVE\nNo se pudo preparar /bin en el rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_DYNAMIC_GUEST_INCONCLUSIVE\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-dynamic-guest-probe")
            guestPayload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_DYNAMIC_GUEST_INCONCLUSIVE\nNo se pudo marcar el ELF dinámico como ejecutable."
            }
            val result = nativeProbeProotCommand(
                executable.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-dynamic-guest-probe",
                null,
                true
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_DYNAMIC_ELF_OK")) {
                "PRUEBA ELF DINÁMICO ANDROID DENTRO DE PROOT: CORRECTA\n$result"
            } else {
                "PRUEBA ELF DINÁMICO ANDROID DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_DYNAMIC_GUEST_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

    private fun runProotGuestProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val executable = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val guestPayload = File(nativeDir, "libporter_proot_guest_probe.so")
            if (!executable.isFile || !loader.isFile || !guestPayload.isFile) {
                return "PORTER_PROOT_GUEST_INCONCLUSIVE\nNo se encontró PRoot o el ELF invitado empaquetado."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_GUEST_INCONCLUSIVE\nNo se pudo preparar /bin en el rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_GUEST_INCONCLUSIVE\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-guest-probe")
            guestPayload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_GUEST_INCONCLUSIVE\nNo se pudo marcar el ELF invitado como ejecutable."
            }
            val result = nativeProbeProotCommand(
                executable.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-guest-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_GUEST_ELF_OK")) {
                "PRUEBA ELF ESTÁTICO DENTRO DE PROOT: CORRECTA\n$result"
            } else {
                "PRUEBA ELF ESTÁTICO DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_GUEST_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

    private fun runProotFilesystemProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_filesystem_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_FILESYSTEM_INCONCLUSIVE\nNo se encontró PRoot o el ELF de prueba de filesystem."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_FILESYSTEM_INCONCLUSIVE\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_FILESYSTEM_INCONCLUSIVE\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-filesystem-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_FILESYSTEM_INCONCLUSIVE\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-filesystem-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_FILESYSTEM_IO_OK") &&
                result.contains("PORTER_PROOT_FILESYSTEM_DIRS_OK") &&
                result.contains("PORTER_PROOT_FILESYSTEM_LIST_OK")) {
                "PRUEBA FILESYSTEM ELF DENTRO DE PROOT: CORRECTA\n$result"
            } else {
                "PRUEBA FILESYSTEM ELF DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_FILESYSTEM_INCONCLUSIVE\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }


    private fun runProotProcessProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_process_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_PROCESS_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba de procesos."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_PROCESS_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_PROCESS_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-process-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_PROCESS_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-process-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_PROCESS_OK")) {
                "PRUEBA PROCESOS HIJOS DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA PROCESOS HIJOS DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_PROCESS_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }



    private fun runProotSignalProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_signal_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_SIGNAL_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba de señales."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_SIGNAL_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_SIGNAL_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-signal-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_SIGNAL_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-signal-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_SIGNAL_OK")) {
                "PRUEBA DE SEÑALES DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA DE SEÑALES DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_SIGNAL_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }



    private fun runProotPipeProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_pipe_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_PIPE_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba de pipes."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_PIPE_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_PIPE_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-pipe-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_PIPE_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-pipe-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_PIPE_OK")) {
                "PRUEBA DE PIPES DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA DE PIPES DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_PIPE_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

    private fun runProotSocketpairProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_socketpair_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_SOCKETPAIR_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba socketpair."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_SOCKETPAIR_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_SOCKETPAIR_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-socketpair-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_SOCKETPAIR_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-socketpair-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_SOCKETPAIR_OK")) {
                "PRUEBA SOCKETPAIR BIDIRECCIONAL DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA SOCKETPAIR BIDIRECCIONAL DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_SOCKETPAIR_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }


    private fun runProotPollProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_poll_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_POLL_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba poll."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_POLL_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_POLL_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-poll-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_POLL_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-poll-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_POLL_OK")) {
                "PRUEBA POLL DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA POLL DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_POLL_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }


    private fun runProotEpollProbe(): String {
        return try {
            val nativeDir = File(applicationInfo.nativeLibraryDir)
            val proot = File(nativeDir, "libporter_proot.so")
            val loader = File(nativeDir, "libporter_proot_loader.so")
            val payload = File(nativeDir, "libporter_proot_epoll_probe.so")
            if (!proot.isFile || !loader.isFile || !payload.isFile) {
                return "PORTER_PROOT_EPOLL_INCONCLUSIVE\\nNo se encontró PRoot o el ELF de prueba epoll."
            }
            val rootfs = File(filesDir, "proot-lab-rootfs")
            val binDir = File(rootfs, "bin")
            val tempDir = File(filesDir, "proot-tmp")
            if (!binDir.mkdirs() && !binDir.isDirectory) {
                return "PORTER_PROOT_EPOLL_INCONCLUSIVE\\nNo se pudo preparar /bin del rootfs."
            }
            if (!tempDir.mkdirs() && !tempDir.isDirectory) {
                return "PORTER_PROOT_EPOLL_INCONCLUSIVE\\nNo se pudo preparar el directorio temporal."
            }
            val guest = File(binDir, "porter-epoll-probe")
            payload.copyTo(guest, overwrite = true)
            if (!guest.setExecutable(true, true)) {
                return "PORTER_PROOT_EPOLL_INCONCLUSIVE\\nNo se pudo marcar el ELF como ejecutable."
            }
            val result = nativeProbeProotCommand(
                proot.absolutePath,
                loader.absolutePath,
                rootfs.absolutePath,
                tempDir.absolutePath,
                "/bin/porter-epoll-probe",
                null,
                false
            )
            if (result.contains("PORTER_PROOT_COMMAND_OK") &&
                result.contains("PORTER_PROOT_EPOLL_OK")) {
                "PRUEBA EPOLL DENTRO DE PROOT: CORRECTA\\n$result"
            } else {
                "PRUEBA EPOLL DENTRO DE PROOT: FALLÓ O NO CONCLUYENTE\\n$result"
            }
        } catch (e: Exception) {
            "PORTER_PROOT_EPOLL_INCONCLUSIVE\\n${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
        }
    }

}
