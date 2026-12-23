package dev.jotnar.materialisland.ads

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.jotnar.materialisland.i18n.Text
import dev.jotnar.materialisland.ui.Group
import dev.jotnar.materialisland.ui.GroupTitle
import dev.jotnar.materialisland.ui.NavRow

/** Días de uso antes de sugerir la compra, y cuánto tiempo se calla si el usuario dice «Ahora no». */
private const val NUDGE_AFTER_MS = 3 * 24 * 60 * 60 * 1000L
private const val NUDGE_SNOOZE_MS = 30 * 24 * 60 * 60 * 1000L

/**
 * Tarjeta en la pantalla principal que sugiere quitar los anuncios. Sale tras 3 días de uso, solo si Play
 * ya dio el precio, y se oculta 30 días con «Ahora no». Nunca interrumpe: es una tarjeta más de la lista.
 */
@Composable
fun RemoveAdsCard(modifier: Modifier = Modifier) {
    val removed by Billing.removed.collectAsState()
    val price by Billing.price.collectAsState()
    val ctx = LocalContext.current
    var hidden by remember {
        val p = Billing.prefs()
        val now = System.currentTimeMillis()
        mutableStateOf(
            now - p.getLong("firstSeen", now) < NUDGE_AFTER_MS ||
                now - p.getLong("nudgeDismissed", 0L) < NUDGE_SNOOZE_MS,
        )
    }
    val amount = price
    if (removed || hidden || amount == null) return
    Surface(
        shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Enjoying the island?", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(6.dp))
            Text(
                "Remove the ads from the settings screens with a single purchase. The island itself never shows ads.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
                TextButton({
                    Billing.prefs().edit().putLong("nudgeDismissed", System.currentTimeMillis()).apply()
                    hidden = true
                }) { Text("Not now") }
                Button({ (ctx as? Activity)?.let(Billing::buy) }) { Text("Remove ads · $amount") }
            }
        }
    }
}

/** Apartado de About: comprar, restaurar o, si ya se compró, dar las gracias. */
@Composable
fun RemoveAdsSection() {
    val removed by Billing.removed.collectAsState()
    val price by Billing.price.collectAsState()
    val pending by Billing.pending.collectAsState()
    val ctx = LocalContext.current
    GroupTitle("Ads")
    when {
        removed -> Group({ NavRow("Ads removed", "Thank you for supporting Material Island", Icons.Rounded.Favorite) {} })
        pending -> Group({ NavRow("Purchase pending", "The ads go away as soon as Google Play confirms the payment", Icons.Rounded.Restore) { Billing.refresh() } })
        else -> Group(
            {
                NavRow(
                    "Remove ads",
                    price?.let { "One-time purchase · $it" } ?: "Not available right now",
                    Icons.Rounded.Block,
                ) { (ctx as? Activity)?.let(Billing::buy) }
            },
            { NavRow("Restore purchase", "Already bought it on another phone?", Icons.Rounded.Restore) { Billing.refresh() } },
        )
    }
}
