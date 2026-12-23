package dev.jotnar.materialisland.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

/**
 * Shizuku (opcional): ejecuta como el usuario `shell` los comandos que antes había que lanzar por ADB
 * desde un ordenador. Sin Shizuku todo sigue funcionando como antes y la app enseña los comandos ADB.
 *
 * Usos:
 *  - conceder WRITE_SECURE_SETTINGS («La isla primero»);
 *  - quitar el bloqueo de «ajustes restringidos» de Android 13+ (apps instaladas desde un APK);
 *  - ocultar los iconos de notificaciones de la barra de estado de Android (se vuelve a aplicar en cada arranque).
 */
object ShizukuBridge {
    private const val TAG = "ShizukuBridge"
    const val PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST = 4247

    enum class State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

    private val _state = MutableStateFlow(State.NOT_INSTALLED)
    val state: StateFlow<State> = _state

    private lateinit var app: Context
    private var started = false

    /** Se llama una vez desde Application: escucha cuándo Shizuku arranca, se cae o responde al permiso. */
    fun init(ctx: Context) {
        if (started) return
        started = true
        app = ctx.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { refresh() }
        Shizuku.addRequestPermissionResultListener { code, _ -> if (code == REQUEST) refresh() }
        refresh()
    }

    fun refresh() {
        if (!started) return
        _state.value = when {
            !installed(app) -> State.NOT_INSTALLED
            !alive() -> State.NOT_RUNNING
            !granted() -> State.NO_PERMISSION
            else -> State.READY
        }
    }

    private fun installed(ctx: Context) = runCatching {
        ctx.packageManager.getPackageInfo(PACKAGE, 0); true
    }.getOrDefault(false)

    private fun alive() = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)

    private fun granted() = runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    /** Pide a Shizuku que deje usar Material Island (sale el diálogo de Shizuku). */
    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST) }.onFailure { Log.w(TAG, "request", it) }
    }

    /** Abre Shizuku para arrancarlo, o su web si no está instalado. */
    fun openShizuku(ctx: Context) {
        val launch = ctx.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
        runCatching { ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Ejecuta un comando como `shell`. Devuelve true si terminó con código 0. Nunca lanza excepciones. */
    suspend fun exec(vararg cmd: String): Boolean = withContext(Dispatchers.IO) {
        if (!alive() || !granted()) return@withContext false
        runCatching {
            val service = IShizukuService.Stub.asInterface(Shizuku.getBinder())
            val p = service.newProcess(arrayOf(*cmd), null, null)
            // Se vacían las salidas para que el proceso no se bloquee al llenar el búfer.
            android.os.ParcelFileDescriptor.AutoCloseInputStream(p.inputStream).use { it.readBytes() }
            val err = android.os.ParcelFileDescriptor.AutoCloseInputStream(p.errorStream).use { it.readBytes() }
            val code = p.waitFor()
            if (code != 0) Log.w(TAG, "${cmd.joinToString(" ")} → $code ${String(err).trim()}")
            code == 0
        }.onFailure { Log.w(TAG, "exec ${cmd.joinToString(" ")}", it) }.getOrDefault(false)
    }

    /** Lo mismo que `adb shell pm grant … WRITE_SECURE_SETTINGS`. */
    suspend fun grantSecureSettings(ctx: Context): Boolean =
        exec("pm", "grant", ctx.packageName, android.Manifest.permission.WRITE_SECURE_SETTINGS) && SystemHeadsUp.canWrite(ctx)

    /** Quita el bloqueo de «ajustes restringidos» (Android 13+), como el menú ⋮ › Permitir ajustes restringidos. */
    suspend fun allowRestrictedSettings(ctx: Context): Boolean {
        val ok = exec("appops", "set", ctx.packageName, "ACCESS_RESTRICTED_SETTINGS", "allow")
        if (ok) ctx.getSharedPreferences("shizuku", Context.MODE_PRIVATE).edit().putBoolean("restrictedAllowed", true).apply()
        return ok
    }

    /** true si ya se quitó el bloqueo con Shizuku (Android no deja a la app leerlo de forma fiable). */
    fun restrictedAllowed(ctx: Context) =
        ctx.getSharedPreferences("shizuku", Context.MODE_PRIVATE).getBoolean("restrictedAllowed", false)

    /**
     * Oculta o vuelve a mostrar los iconos de notificaciones de la barra de estado de Android
     * (`cmd statusbar send-disable-flag`). Dura hasta reiniciar, por eso la isla lo vuelve a aplicar.
     */
    suspend fun setSystemNotificationIcons(hidden: Boolean): Boolean =
        exec("cmd", "statusbar", "send-disable-flag", if (hidden) "notification-icons" else "none")
}
