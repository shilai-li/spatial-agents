package com.spatialagents.app.ui

import com.spatialagents.app.backend.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiThemeTest {

    @Test
    fun dayAndNightPalettesHaveDistinctSurfaceAndTextContrast() {
        val day = paletteForMode(UiThemeMode.DAY)
        val night = paletteForMode(UiThemeMode.NIGHT)

        assertFalse(day.isDark)
        assertTrue(night.isDark)
        assertNotEquals(day.panelBg, night.panelBg)
        assertNotEquals(day.cardBg, night.cardBg)
        assertNotEquals(day.textPrimary, night.textPrimary)

        for (status in AgentStatus.entries) {
            assertNotEquals(day.cardBg, day.colorFor(status))
            assertNotEquals(night.cardBg, night.colorFor(status))
        }
    }

    @Test
    fun themeControllerTogglesBetweenDayAndNight() {
        UiThemeController.setMode(UiThemeMode.DAY)
        assertEquals(UiThemeMode.DAY, UiThemeController.mode.value)

        val next = UiThemeController.toggle()
        assertEquals(UiThemeMode.NIGHT, next)
        assertEquals(UiThemeMode.NIGHT, UiThemeController.mode.value)

        val back = UiThemeController.toggle()
        assertEquals(UiThemeMode.DAY, back)
        assertEquals(UiThemeMode.DAY, UiThemeController.mode.value)
    }
}
