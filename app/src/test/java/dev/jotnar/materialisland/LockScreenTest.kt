package dev.jotnar.materialisland

import dev.jotnar.materialisland.core.LockScreen
import dev.jotnar.materialisland.model.IslandAction
import dev.jotnar.materialisland.model.IslandItem
import dev.jotnar.materialisland.model.Kind
import dev.jotnar.materialisland.model.LockVisibility
import dev.jotnar.materialisland.model.TripInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LockScreenTest {
    private val reply = IslandAction("Reply", null, needsUnlock = true)
    private val markRead = IslandAction("Mark as read", null)

    private fun message(lock: LockVisibility = LockVisibility.PRIVATE) = IslandItem(
        id = "n:1", kind = Kind.NOTIFICATION, title = "Ana", text = "secret text", appLabel = "Chat",
        actions = listOf(reply, markRead), lock = lock, publicText = "New message",
    )

    @Test fun privateContentIsHidden() {
        val shown = LockScreen.filter(message(), showContent = false)!!
        assertEquals("Chat", shown.title)
        assertEquals("New message", shown.text)
        assertEquals(emptyList<IslandAction>(), shown.actions)
        assertEquals(true, shown.concealed)
    }

    @Test fun showingContentStillRequiresUnlockToReply() {
        val shown = LockScreen.filter(message(), showContent = true)!!
        assertEquals("secret text", shown.text)
        assertEquals(listOf(markRead), shown.actions)
    }

    @Test fun secretNeverAppears() {
        assertNull(LockScreen.filter(message(LockVisibility.SECRET), showContent = true))
    }

    @Test fun codeIsRemoved() {
        val code = message().copy(kind = Kind.OTP, otp = "123456", value = "123456", compactText = "123456")
        val shown = LockScreen.filter(code, showContent = false)!!
        assertNull(shown.otp)
        assertNull(shown.value)
        assertNull(shown.compactText)
    }

    @Test fun tripKeepsStageButNotDriver() {
        val trip = message().copy(kind = Kind.TRIP, trip = TripInfo(TripInfo.Type.RIDE, eta = "3 min", stage = 1, driver = "Luis", plate = "ABC123"))
        val shown = LockScreen.filter(trip, showContent = false)!!
        assertEquals(1, shown.trip!!.stage)
        assertNull(shown.trip!!.driver)
        assertNull(shown.trip!!.plate)
    }
}
