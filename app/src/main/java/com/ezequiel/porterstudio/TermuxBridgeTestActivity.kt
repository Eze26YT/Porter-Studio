package com.ezequiel.porterstudio

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView

class TermuxBridgeTestActivity : Activity() {
    private lateinit var output: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        output = TextView(this).apply {
            textSize = 16f
            setPadding(32, 48, 32, 32)
            text = "PORTER STUDIO · PRUEBA DE TERMUX\n\nPreparando conexión…"
        }
        setContentView(output)
        requestPermissionAndRun()
        handleResult(intent)
    }

    private fun requestPermissionAndRun() {
        if (checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            output.text = "AUTORIZACIÓN NECESARIA\n\nConcedé a Porter Studio el permiso «Ejecutar comandos en Termux» cuando Android lo solicite."
            requestPermissions(arrayOf(PERMISSION), REQUEST_PERMISSION)
        } else {
            runEchoTest()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSION) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            runEchoTest()
        } else {
            output.text = "PERMISO NO CONCEDIDO\n\nAbrí Ajustes > Aplicaciones > Porter Studio > Permisos adicionales y habilitá el acceso a Termux, si aparece."
        }
    }

    private fun runEchoTest() {
        output.text = "CONECTANDO…\n\nEnviando echo PUENTE_TERMUX_OK a Termux."
        try {
            val callback = Intent(this, TermuxBridgeTestActivity::class.java).apply {
                action = ACTION_RESULT
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pending = PendingIntent.getActivity(
                this,
                REQUEST_RESULT,
                callback,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE
            )
            val command = Intent(ACTION_RUN_COMMAND).apply {
                setClassName(TERMUX_PACKAGE, TERMUX_SERVICE)
                putExtra(EXTRA_PATH, ECHO_PATH)
                putExtra(EXTRA_ARGUMENTS, arrayOf("PUENTE_TERMUX_OK"))
                putExtra(EXTRA_WORKDIR, TERMUX_HOME)
                putExtra(EXTRA_BACKGROUND, true)
                putExtra(EXTRA_PENDING_INTENT, pending)
                putExtra(EXTRA_LABEL, "Porter Studio - prueba de conexión")
            }
            startService(command)
        } catch (e: Exception) {
            output.text = "NO SE PUDO INICIAR EL SERVICIO\n\n" + (e.message ?: e.javaClass.simpleName)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleResult(intent)
    }

    private fun handleResult(intent: Intent?) {
        if (intent?.action != ACTION_RESULT) return
        val bundle = intent.getBundleExtra(EXTRA_RESULT)
        if (bundle == null) {
            output.text = "RESPUESTA INCOMPLETA\n\nTermux no devolvió el bloque de resultados esperado."
            return
        }
        val stdout = bundle.getString(EXTRA_STDOUT).orEmpty().trim()
        val stderr = bundle.getString(EXTRA_STDERR).orEmpty().trim()
        val exitCode = bundle.getInt(EXTRA_EXIT_CODE, -999)
        val errorCode = bundle.getInt(EXTRA_ERROR, 0)
        val errorMessage = bundle.getString(EXTRA_ERROR_MESSAGE).orEmpty()
        output.text = if (errorCode == -1 && exitCode == 0 && stdout.contains("PUENTE_TERMUX_OK")) {
            "CONEXIÓN CONFIRMADA\n\nRespuesta de Termux: " + stdout + "\nCódigo de salida: " + exitCode + "\n\nPorter Studio pudo ejecutar un comando y recibir el resultado. Ya podemos avanzar a conectar Ubuntu y Ghidra."
        } else {
            "LA PRUEBA NO SE COMPLETÓ\n\nCódigo de salida: " + exitCode +
                "\nError interno: " + errorCode +
                "\nSalida: " + stdout +
                "\nError: " + stderr +
                "\nDetalle: " + errorMessage
        }
    }

    companion object {
        private const val PERMISSION = "com.termux.permission.RUN_COMMAND"
        private const val TERMUX_PACKAGE = "com.termux"
        private const val TERMUX_SERVICE = "com.termux.app.RunCommandService"
        private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        private const val ACTION_RESULT = "com.ezequiel.porterstudio.TERMUX_RESULT"
        private const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
        private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
        private const val EXTRA_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_STDOUT = "stdout"
        private const val EXTRA_STDERR = "stderr"
        private const val EXTRA_EXIT_CODE = "exitCode"
        private const val EXTRA_ERROR = "err"
        private const val EXTRA_ERROR_MESSAGE = "errmsg"
        private const val ECHO_PATH = "/data/data/com.termux/files/usr/bin/echo"
        private const val TERMUX_HOME = "/data/data/com.termux/files/home"
        private const val REQUEST_PERMISSION = 7012
        private const val REQUEST_RESULT = 7011
    }
}
