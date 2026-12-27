package dev.focaryn

import dev.focaryn.data.SettingsMigration
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPureTest {
    @Test
    fun oldThemesMapToLightOrDarkPlusAmoled() {
        assertEquals("DARK" to true, SettingsMigration.theme("FOLLOW"))
        assertEquals("DARK" to true, SettingsMigration.theme("AMOLED"))
        assertEquals("DARK" to false, SettingsMigration.theme("DARK"))
        assertEquals("LIGHT" to false, SettingsMigration.theme("LIGHT"))
    }

    @Test
    fun missingOrGarbageThemeBecomesDarkAmoled() {
        assertEquals("DARK" to true, SettingsMigration.theme(null))
        assertEquals("DARK" to true, SettingsMigration.theme(""))
        assertEquals("DARK" to true, SettingsMigration.theme("purple"))
    }

    @Test
    fun versionIsTwo() {
        assertEquals(2, SettingsMigration.VERSION)
    }
}
