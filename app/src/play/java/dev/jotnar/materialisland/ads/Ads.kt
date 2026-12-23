package dev.jotnar.materialisland.ads

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import java.lang.ref.WeakReference
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import dev.jotnar.materialisland.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Versión de Play: un banner en las pantallas de ajustes y, como mucho cada 4 horas, un anuncio de apertura
 * al arrancar la app (nunca el primer día). Nunca en la isla. Se quitan con la compra única de [Billing].
 * Primero se pide el consentimiento con la plataforma de Google (obligatorio en la UE/RU) y solo
 * después se inicializan los anuncios.
 */
object Ads {
    const val ENABLED = true
    private const val TAG = "Ads"
    private val started = AtomicBoolean(false)
    private val ready = MutableStateFlow(false)
    private var consent: ConsentInformation? = null

    /** Un día: el anuncio de apertura nunca sale el primer día ni en la guía de configuración. */
    private const val GRACE_MS = 24 * 60 * 60 * 1000L
    /** Como mucho un anuncio de apertura cada 4 horas. */
    private const val APP_OPEN_GAP_MS = 4 * 60 * 60 * 1000L
    /** Solo en arranque en frío, y solo si el anuncio llega rápido: si tarda, no se enseña. */
    private const val APP_OPEN_WINDOW_MS = 4_000L

    private var activityRef = WeakReference<Activity>(null)
    private var appOpenEligible = false
    private var appOpenTried = false

    fun init(activity: Activity) {
        Billing.init(activity)
        activityRef = WeakReference(activity)
        val prefs = Billing.prefs()
        val now = System.currentTimeMillis()
        if (!prefs.contains("firstSeen")) prefs.edit().putLong("firstSeen", now).apply()
        // Decidido una vez por proceso (arranque en frío), antes de que la guía marque onboardingDone.
        if (!appOpenTried) {
            appOpenTried = true
            appOpenEligible = dev.jotnar.materialisland.data.SettingsStore.current.onboardingDone &&
                now - prefs.getLong("firstSeen", now) > GRACE_MS &&
                now - prefs.getLong("lastAppOpen", 0L) > APP_OPEN_GAP_MS &&
                !Billing.removed.value
        }
        val info = UserMessagingPlatform.getConsentInformation(activity).also { consent = it }
        info.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { err ->
                    if (err != null) Log.w(TAG, "consent form: ${err.message}")
                    if (info.canRequestAds()) start(activity)
                }
            },
            { err -> Log.w(TAG, "consent update: ${err.message}") },
        )
        // Si ya había consentimiento de otra sesión, no hace falta esperar.
        if (info.canRequestAds()) start(activity)
    }

    private fun start(activity: Activity) {
        if (Billing.removed.value) return // compró «Quitar anuncios»: ni siquiera se inicializa AdMob
        if (!started.compareAndSet(false, true)) return
        val t0 = SystemClock.uptimeMillis()
        MobileAds.initialize(activity.applicationContext) {
            ready.value = true
            if (appOpenEligible) loadAppOpen(activity.applicationContext, t0)
        }
    }

    private fun loadAppOpen(ctx: android.content.Context, started: Long) {
        appOpenEligible = false
        AppOpenAd.load(ctx, BuildConfig.ADMOB_APP_OPEN_ID, AdRequest.Builder().build(), object : AppOpenAd.AppOpenAdLoadCallback() {
            override fun onAdLoaded(ad: AppOpenAd) {
                val act = activityRef.get() ?: return
                val resumed = (act as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
                if (!resumed || act.isFinishing || Billing.removed.value) return
                if (SystemClock.uptimeMillis() - started > APP_OPEN_WINDOW_MS) return
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdShowedFullScreenContent() {
                        Billing.prefs().edit().putLong("lastAppOpen", System.currentTimeMillis()).apply()
                    }
                }
                ad.show(act)
            }

            override fun onAdFailedToLoad(error: LoadAdError) { Log.w(TAG, "app open: ${error.message}") }
        })
    }

    /** Para que el usuario cambie su elección de privacidad (lo exige el RGPD). */
    fun hasPrivacyOptions() =
        consent?.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun privacyOptions(activity: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(activity) { }

    internal val readyFlow get() = ready
}

/**
 * Banner adaptativo dentro de un marco con el estilo de las tarjetas de ajustes y la etiqueta "Sponsored".
 * El anuncio en sí no se recorta ni se tapa (reglas de AdMob): el marco solo lo rodea.
 */
@Composable
fun SettingsAd(modifier: Modifier = Modifier) {
    val ready by Ads.readyFlow.collectAsState()
    val removed by Billing.removed.collectAsState()
    if (!ready || removed) return
    val ctx = LocalContext.current
    val pad = 12
    val width = LocalConfiguration.current.screenWidthDp - 32 - 2 * pad
    Surface(
        shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = pad.dp, end = pad.dp, top = 10.dp, bottom = pad.dp)) {
            Text(
                "Sponsored", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = {
                    AdView(ctx).apply {
                        adUnitId = BuildConfig.ADMOB_BANNER_ID
                        setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, width))
                        loadAd(AdRequest.Builder().build())
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}
