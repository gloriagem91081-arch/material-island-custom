package dev.jotnar.materialisland.ui

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jotnar.materialisland.core.ShizukuBridge
import dev.jotnar.materialisland.core.ShizukuBridge.State
import dev.jotnar.materialisland.i18n.tr
import kotlinx.coroutines.launch

/** Estado de Shizuku, releído cada vez que se vuelve a la app (por si el usuario lo instaló o lo arrancó). */
@Composable
fun shizukuState(): State {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuBridge.refresh() }
    val st by ShizukuBridge.state.collectAsStateWithLifecycle()
    return st
}

/** Texto del botón para el paso que falta en Shizuku, o null si ya está listo. */
fun shizukuStepLabel(st: State): String? = when (st) {
    State.NOT_INSTALLED -> "Get Shizuku"
    State.NOT_RUNNING -> "Open Shizuku"
    State.NO_PERMISSION -> "Allow in Shizuku"
    State.READY -> null
}

/** Da el paso que falta: abrir la web o la app de Shizuku, o pedirle permiso. */
fun shizukuNextStep(ctx: android.content.Context, st: State) {
    when (st) {
        State.NOT_INSTALLED, State.NOT_RUNNING -> ShizukuBridge.openShizuku(ctx)
        State.NO_PERMISSION -> ShizukuBridge.requestPermission()
        State.READY -> Unit
    }
}

/**
 * Fila que hace con Shizuku lo que antes pedía un comando ADB. Si Shizuku aún no está listo, la fila
 * explica el paso que falta; cuando lo está, ejecuta [action] y avisa si salió mal.
 */
@Composable
fun ShizukuRow(title: String, subtitle: String, action: suspend () -> Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = shizukuState()
    val (rowTitle, rowSubtitle) = when (st) {
        State.NOT_INSTALLED -> "Use Shizuku" to "No computer needed: install Shizuku, start it, then come back here"
        State.NOT_RUNNING -> "Start Shizuku" to "Shizuku is installed but not running. Open it and tap Start"
        State.NO_PERMISSION -> "Allow in Shizuku" to "Let Material Island use Shizuku"
        State.READY -> title to subtitle
    }
    NavRow(rowTitle, rowSubtitle, Icons.Rounded.AdminPanelSettings) {
        if (st != State.READY) shizukuNextStep(ctx, st)
        else scope.launch {
            if (!action()) Toast.makeText(ctx, tr("Shizuku couldn't do it. Try again, or use the ADB command."), Toast.LENGTH_LONG).show()
        }
    }
}
