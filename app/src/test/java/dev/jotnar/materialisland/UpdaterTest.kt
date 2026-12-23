package dev.jotnar.materialisland

import dev.jotnar.materialisland.core.Updater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun versionsCompareByNumber() {
        assertTrue(Updater.isNewer("1.10.0", "1.9.2"))
        assertTrue(Updater.isNewer("v1.8.2", "1.8.1"))
        assertFalse(Updater.isNewer("1.8.1", "1.8.1"))
        assertFalse(Updater.isNewer("1.8", "1.8.1"))
    }
}
