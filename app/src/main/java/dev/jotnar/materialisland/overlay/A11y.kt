package dev.jotnar.materialisland.overlay

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.jotnar.materialisland.i18n.Tr
import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.Kind

// Lo que oye quien usa TalkBack. Los gestos propios (pointerInput) no le llegan: cada cosa que se toca
// necesita además nombre y acción aquí.

/** Algo que se pulsa. Sin [label] se leen los textos que lleve dentro. */
internal fun Modifier.a11yButton(label: String? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) =
    semantics(mergeDescendants = true) {
        role = Role.Button
        if (label != null) contentDescription = Tr.tr(label)
        onClick { onClick(); true }
        if (onLongClick != null) onLongClick { onLongClick(); true }
    }

/** Acciones extra del menú de TalkBack, en lugar de los gestos de deslizar. */
internal fun a11yActions(vararg actions: Pair<String, (() -> Unit)?>): List<CustomAccessibilityAction> =
    actions.mapNotNull { (label, run) -> run?.let { CustomAccessibilityAction(Tr.tr(label)) { it(); true } } }

/** La isla plegada o en píldora: un solo elemento que se anuncia solo cuando es un aviso que llega. */
internal fun Modifier.a11yPill(
    label: String,
    announce: Boolean,
    actions: List<CustomAccessibilityAction>,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) = semantics(mergeDescendants = true) {
    role = Role.Button
    contentDescription = label
    if (announce) liveRegion = LiveRegionMode.Polite
    customActions = actions
    onClick { onClick(); true }
    onLongClick { onLongClick(); true }
}

/** Resumen hablado de una actividad: app, quién o qué, y el detalle. */
internal fun describe(item: IslandItem?): String {
    if (item == null) return Tr.tr("Shortcuts")
    val detail = when {
        item.kind == Kind.CALL && item.incoming -> "Incoming call"
        item.kind == Kind.MEDIA -> item.media?.artist ?: item.text
        else -> item.text ?: item.value ?: item.compactText
    }
    return listOfNotNull(item.appLabel, item.media?.title ?: item.title, detail)
        .filter { it.isNotBlank() }.distinct().joinToString(", ") { Tr.tr(it) }
}
