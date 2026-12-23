package dev.jotnar.materialisland.core

import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.Kind
import dev.jotnar.materialisland.model.LockVisibility

/**
 * Filtro de la pantalla de bloqueo. Se aplica al dibujar y no al leer la notificación, para que también
 * tape lo que llegó con el teléfono desbloqueado y todo vuelva solo al desbloquear.
 */
object LockScreen {
    /** El elemento tal como puede verse bloqueado, o null si no debe aparecer. */
    fun filter(item: IslandItem, showContent: Boolean): IslandItem? = when {
        item.lock == LockVisibility.SECRET -> null
        item.lock == LockVisibility.SHOW || showContent -> item.copy(actions = item.actions.filterNot { it.needsUnlock })
        else -> item.copy(
            title = item.publicTitle ?: item.appLabel.orEmpty(),
            text = item.publicText,
            image = null,
            // El contador de llamadas perdidas y la etapa de un viaje no dicen nada privado.
            compactText = item.compactText.takeIf { item.kind == Kind.MISSED_CALL || item.kind == Kind.TRIP },
            value = if (item.kind == Kind.PAYMENT) "Done" else null,
            otp = null,
            // Una llamada se puede contestar o colgar sin saber de quién es.
            actions = if (item.kind == Kind.CALL) item.actions.filterNot { it.needsUnlock } else emptyList(),
            trip = item.trip?.copy(driver = null, plate = null, vehicle = null),
            concealed = true,
        )
    }
}
