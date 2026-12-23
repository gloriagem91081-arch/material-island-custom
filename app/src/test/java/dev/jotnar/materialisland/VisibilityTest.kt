package dev.jotnar.materialisland

import dev.jotnar.materialisland.core.Visibility
import dev.jotnar.materialisland.data.AppRule
import dev.jotnar.materialisland.model.IslandAction
import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VisibilityTest {
    private val item = IslandItem(id = "n:1", kind = Kind.NOTIFICATION, title = "Ana", text = "hi", pkg = "chat", appLabel = "Chat")
    private fun rules(rule: AppRule) = mapOf("chat" to rule)

    @Test fun onlyWhenUnlocked() {
        assertNotNull(Visibility(rules = rules(AppRule.UNLOCKED)).apply(item))
        assertNull(Visibility(locked = true, rules = rules(AppRule.UNLOCKED)).apply(item))
    }

    @Test fun onlyWithHeadphones() {
        assertNull(Visibility(rules = rules(AppRule.HEADPHONES)).apply(item))
        assertNotNull(Visibility(headphones = true, rules = rules(AppRule.HEADPHONES)).apply(item))
    }

    @Test fun privateAppStaysHiddenEvenIfContentIsAllowed() {
        val v = Visibility(locked = true, secure = true, showContentOnLockscreen = true, rules = rules(AppRule.PRIVATE))
        val shown = v.apply(item)!!
        assertEquals("Chat", shown.title)
        assertEquals(true, shown.concealed)
    }

    @Test fun hiddenCallCanStillBeAnswered() {
        val call = item.copy(kind = Kind.CALL, actions = listOf(IslandAction("Answer", null)))
        val v = Visibility(locked = true, secure = true, rules = rules(AppRule.PRIVATE))
        assertEquals(1, v.apply(call)!!.actions.size)
    }

    @Test fun otherAppsAreNotAffected() {
        assertEquals(item, Visibility(locked = true, rules = mapOf("other" to AppRule.UNLOCKED)).apply(item))
    }
}
