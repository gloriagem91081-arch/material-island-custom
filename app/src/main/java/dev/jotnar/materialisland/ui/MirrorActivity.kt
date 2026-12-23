package dev.jotnar.materialisland.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import dev.jotnar.materialisland.core.Haptics
import dev.jotnar.materialisland.i18n.Text
import dev.jotnar.materialisland.i18n.tr
import kotlinx.coroutines.delay

/**
 * Espejo: la cámara delantera en una tarjeta que sale de la cámara, como la isla.
 *
 * Es una actividad (transparente) y no una ventana del servicio porque Android solo deja usar la cámara a la
 * app que está en primer plano. Nada se graba ni se guarda: solo hay una vista previa, que se suelta en
 * cuanto la tarjeta se cierra o la pantalla se apaga.
 *
 * El aro de luz pone el borde de la tarjeta en blanco cálido y la pantalla al brillo máximo, para que la
 * cara se vea con poca luz (los Pixel no tienen flash delantero).
 */
class MirrorActivity : ComponentActivity() {

    @Deprecated("Permiso de cámara: API de la plataforma, sin depender de Fragment (lo exige la versión de Play)")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CAMERA) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) show() else {
            Toast.makeText(this, tr("The mirror needs the camera. Nothing is recorded or saved."), Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) show()
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
    }

    private fun show() {
        open = true
        setContent { Mirror(onClose = ::close, onRing = ::applyRing) }
    }

    private fun applyRing(on: Boolean) {
        window.attributes = window.attributes.apply {
            screenBrightness = if (on) 1f else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RING, on).apply()
    }

    private fun close() {
        if (isFinishing) return
        finish()
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    // Al salir (inicio, otra app, pantalla apagada) se cierra: la cámara no se queda abierta por detrás.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        open = false
    }

    @Composable
    private fun Mirror(onClose: () -> Unit, onRing: (Boolean) -> Unit) {
        val prefs = remember { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
        var ring by remember { mutableStateOf(prefs.getBoolean(KEY_RING, false)) }
        var touched by remember { mutableIntStateOf(0) }
        val grow = remember { Animatable(0.15f) }

        LaunchedEffect(Unit) { onRing(ring); Haptics.expand(); grow.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f)) }
        // Se cierra sola si nadie la toca en un minuto.
        LaunchedEffect(touched) { delay(AUTO_CLOSE_MS); onClose() }

        val warm = Color(0xFFFFF1DC)
        val frame by animateColorAsState(if (ring) warm else Color(0xFF111318), label = "frame")
        val inset by animateDpAsState(if (ring) 28.dp else 8.dp, spring(dampingRatio = 0.8f, stiffness = 500f), label = "ring")
        val ink = if (ring) Color(0xFF3A2E1F) else Color(0xFFE2E2E9)

        Box(
            Modifier
                .fillMaxSize()
                // Tocar fuera de la tarjeta la cierra.
                .clickable(remember { MutableInteractionSource() }, indication = null) { onClose() },
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = grow.value; scaleY = grow.value
                        alpha = (grow.value * 1.6f).coerceAtMost(1f)
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    .clip(RoundedCornerShape(OUTER))
                    .background(frame)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { touched++ }
                    // Deslizar hacia arriba la devuelve a la cámara.
                    .pointerInput(Unit) {
                        var dy = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dy = 0f },
                            onDragEnd = { if (dy < -48.dp.toPx()) onClose() },
                        ) { c, d -> c.consume(); dy += d }
                    }
                    .padding(inset),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        // Esquinas concéntricas con la tarjeta, sea cual sea el grosor del aro.
                        .clip(RoundedCornerShape((OUTER - inset).coerceAtLeast(20.dp)))
                        .background(Color.Black),
                ) { CameraPreview() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Pill(
                        if (ring) "Ring light on" else "Ring light", Icons.Rounded.LightMode,
                        bg = if (ring) Color(0xFFFFC56B) else Color(0xFF2B2F36), fg = if (ring) Color(0xFF3A2400) else ink,
                        modifier = Modifier.weight(1f),
                    ) {
                        ring = !ring; touched++; Haptics.tick(); onRing(ring)
                    }
                    Box(
                        Modifier.size(52.dp).clip(CircleShape)
                            .background(if (ring) Color(0x223A2E1F) else Color(0xFF2B2F36))
                            .clickable { onClose() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Close, tr("Close"), tint = ink) }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }

    @Composable
    private fun Pill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
        Row(
            modifier.height(52.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(text, color = fg, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
        }
    }

    /** Vista previa de la cámara delantera (CameraX ya la muestra en espejo). Sin captura ni análisis. */
    @Composable
    private fun CameraPreview() {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    // TextureView para que se recorte con las esquinas redondeadas de la tarjeta.
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    val future = ProcessCameraProvider.getInstance(ctx)
                    future.addListener({
                        runCatching {
                            val provider = future.get()
                            val preview = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
                            provider.unbindAll()
                            provider.bindToLifecycle(this@MirrorActivity, CameraSelector.DEFAULT_FRONT_CAMERA, preview)
                        }.onFailure {
                            Toast.makeText(ctx, tr("The camera is busy"), Toast.LENGTH_SHORT).show()
                            close()
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                }
            },
        )
    }

    companion object {
        private const val REQ_CAMERA = 7
        private const val PREFS = "mirror"
        private const val KEY_RING = "ring"
        private const val AUTO_CLOSE_MS = 60_000L
        private val OUTER = 48.dp

        /** El espejo está abierto: el aviso de «Cámara en uso» no debe salir por la propia app. */
        @Volatile var open = false
            private set
    }
}
