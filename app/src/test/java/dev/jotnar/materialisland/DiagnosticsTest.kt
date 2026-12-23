package dev.jotnar.materialisland

import dev.jotnar.materialisland.core.Diagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    @Test fun errorsKeepTypeButNeverTheMessage() {
        Diagnostics.error("test", IllegalStateException("secret text", RuntimeException("more secrets")))
        val last = Diagnostics.snapshot().last()
        assertTrue("IllegalStateException" in last)
        assertTrue("RuntimeException" in last)
        assertFalse("secret" in last)
    }

    @Test fun onlyTheLatestEventsAreKept() {
        repeat(300) { Diagnostics.record("event $it") }
        assertEquals(200, Diagnostics.snapshot().size)
        assertTrue(Diagnostics.snapshot().last().endsWith("event 299"))
    }
}
