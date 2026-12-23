package dev.jotnar.materialisland.core

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro para adjuntar a un issue. Solo vive en el teléfono y solo sale si el usuario lo copia.
 * Nunca guarda el contenido de notificaciones: de un error quedan el tipo y dónde ocurrió, no su mensaje.
 */
object Diagnostics {
    private const val MAX = 200
    private const val CRASH_FILE = "last_crash.txt"
    private val events = ArrayDeque<String>()

    fun record(event: String) = synchronized(events) {
        events.addLast(SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) + "  " + event)
        while (events.size > MAX) events.removeFirst()
    }

    fun error(where: String, t: Throwable) = record("$where: ${summary(t, frames = 5)}")

    /** Tipo y pila, sin mensajes: un mensaje de excepción puede llevar texto de una notificación. */
    internal fun summary(t: Throwable, frames: Int): String = generateSequence(t) { it.cause }.take(4).joinToString("\ncaused by ") { e ->
        e.javaClass.name + e.stackTrace.take(frames).joinToString("") { "\n    at $it" }
    }

    internal fun snapshot(): List<String> = synchronized(events) { events.toList() }

    /** Guarda el último cierre inesperado para que esté en el informe al volver a abrir. */
    fun install(ctx: Context) {
        // noBackupFilesDir: describe a este teléfono y no viaja en la copia de seguridad.
        val file = File(ctx.noBackupFilesDir, CRASH_FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            runCatching { file.writeText(Date().toString() + "\n" + summary(t, frames = 30)) }
            previous?.uncaughtException(thread, t)
        }
    }

    fun report(ctx: Context, flags: Map<String, Boolean>): String {
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        val crash = runCatching { File(ctx.noBackupFilesDir, CRASH_FILE).takeIf { it.exists() }?.readText() }.getOrNull()
        return buildString {
            appendLine("Material Island $version (${dev.jotnar.materialisland.BuildConfig.FLAVOR})")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            flags.forEach { (k, v) -> appendLine("$k: ${if (v) "yes" else "no"}") }
            appendLine()
            appendLine("Last crash:")
            appendLine(crash ?: "none")
            appendLine()
            appendLine("Recent events:")
            snapshot().ifEmpty { listOf("none") }.forEach { appendLine(it) }
        }
    }
}
