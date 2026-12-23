package dev.jotnar.materialisland

import dev.jotnar.materialisland.core.Glance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoUrlTest {
    @Test fun onlyHttpsFromEspn() {
        assertTrue(Glance.isLogoUrl("https://a.espncdn.com/i/teamlogos/nba/500/bos.png"))
        assertFalse(Glance.isLogoUrl("http://a.espncdn.com/logo.png"))
        assertFalse(Glance.isLogoUrl("https://espncdn.com.example.org/logo.png"))
        assertFalse(Glance.isLogoUrl("https://evilespn.com/logo.png"))
        assertFalse(Glance.isLogoUrl("file:///sdcard/logo.png"))
    }
}
