package dev.jotnar.materialisland.core

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.jotnar.materialisland.data.SettingsStore
import dev.jotnar.materialisland.model.IslandAction
import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.Kind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Indicador de linterna: mientras está encendida (desde la isla, los ajustes rápidos o cualquier app),
 * la isla lo muestra y deja apagarla con un toque. Android avisa de cada cambio con un TorchCallback.
 *
 * Intensidad: en los teléfonos que la permiten (Android 13+ y un flash con más de un nivel, como los Pixel),
 * deslizar de lado sobre la píldora la sube o la baja. El nivel va en [IslandItem.progress] (0..1);
 * si el teléfono no la permite, progress queda en -1 y la píldora se comporta como siempre.
 */
class TorchMonitor(private val ctx: Context) {
    private val cm = ctx.getSystemService(CameraManager::class.java)
    private val on = HashSet<String>()
    private var job: Job? = null

    /** Cámara con flash y su nivel máximo de intensidad (1 = sin regulación). */
    private val flashId: String? = runCatching {
        cm?.cameraIdList?.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()
    private val maxLevel: Int = flashId?.let { id ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@let 1
        runCatching { cm!!.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) }.getOrNull() ?: 1
    } ?: 1
    private var level = 0

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (enabled) on += cameraId else on -= cameraId
            if (enabled && cameraId == flashId) level = readLevel()
            update()
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            // La cámara está en uso (la app de cámara la tomó): la linterna se apaga.
            on -= cameraId
            update()
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            if (cameraId != flashId) return
            level = newStrengthLevel
            update()
        }
    }

    private fun readLevel(): Int {
        val id = flashId ?: return maxLevel
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || maxLevel <= 1) return maxLevel
        return runCatching { cm!!.getTorchStrengthLevel(id) }.getOrDefault(maxLevel)
    }

    fun start() {
        instance = this
        cm?.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        job = CoroutineScope(Dispatchers.Main).launch {
            SettingsStore.flow.map { it.torchIndicator }.distinctUntilChanged().collect { update() }
        }
    }

    fun stop() {
        if (instance === this) instance = null
        runCatching { cm?.unregisterTorchCallback(callback) }
        job?.cancel(); job = null
        IslandStore.remove(ID)
    }

    /** Cambia la intensidad (0..1). Solo si la linterna está encendida y el teléfono lo permite. */
    fun setStrength(fraction: Float) {
        val id = flashId ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || maxLevel <= 1 || id !in on) return
        val target = (1 + fraction.coerceIn(0f, 1f) * (maxLevel - 1)).toInt().coerceIn(1, maxLevel)
        if (target == level) return
        level = target
        runCatching { cm!!.turnOnTorchWithStrengthLevel(id, target) }
        update()
    }

    private fun update() {
        val lit = on.isNotEmpty()
        Actions.torchOn = lit
        if (!lit || !SettingsStore.current.torchIndicator) { IslandStore.remove(ID); return }
        val adjustable = maxLevel > 1 && flashId in on
        val fraction = if (adjustable) ((level - 1).toFloat() / (maxLevel - 1)).coerceIn(0f, 1f) else -1f
        val pct = if (adjustable) "${(fraction * 100).toInt().coerceAtLeast(1)}%" else "On"
        IslandStore.upsert(
            IslandItem(
                id = ID, kind = Kind.TORCH, title = "Flashlight",
                text = if (adjustable) "Swipe sideways on the island to change the brightness" else "On",
                compactText = pct, progress = fraction,
                actions = listOf(IslandAction("Turn off", null, onClick = { Actions.setTorch(ctx, false) })),
            ),
        )
    }

    companion object {
        const val ID = "sys:TORCH"
        /** El monitor vivo (lo crea el servicio de la isla), para cambiar la intensidad desde la píldora. */
        @Volatile var instance: TorchMonitor? = null
            private set
    }
}
