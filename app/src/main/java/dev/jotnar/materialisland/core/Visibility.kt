package dev.jotnar.materialisland.core

import dev.jotnar.materialisland.data.AppRule
import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.LockVisibility

/** Todo lo que decide qué se ve: el bloqueo, los auriculares y las reglas de cada app. */
data class Visibility(
    val locked: Boolean = false,
    /** Bloqueado con PIN, patrón o huella. */
    val secure: Boolean = false,
    val headphones: Boolean = false,
    val showContentOnLockscreen: Boolean = false,
    val rules: Map<String, AppRule> = emptyMap(),
) {
    /** El elemento tal como debe verse ahora, o null si no toca enseñarlo. */
    fun apply(item: IslandItem): IslandItem? {
        when (item.pkg?.let { rules[it] }) {
            AppRule.UNLOCKED -> if (locked) return null
            AppRule.HEADPHONES -> if (!headphones) return null
            AppRule.PRIVATE -> if (secure) {
                // La tarjeta de música lee el título de la sesión: en privado no sale.
                if (item.media != null) return null
                val lock = if (item.lock == LockVisibility.SECRET) item.lock else LockVisibility.PRIVATE
                return LockScreen.filter(item.copy(lock = lock), showContent = false)
            }
            null -> Unit
        }
        return if (secure) LockScreen.filter(item, showContentOnLockscreen) else item
    }
}
