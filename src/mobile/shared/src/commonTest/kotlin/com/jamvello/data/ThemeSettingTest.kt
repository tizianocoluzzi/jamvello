package com.jamvello.data

import kotlin.test.Test
import kotlin.test.assertEquals

class ThemeSettingTest {
    private val store = InMemoryStore()

    @Test
    fun theSystemDecidesUntilTheUserChooses() {
        assertEquals(ThemeMode.SYSTEM, ThemeSetting(store).mode.value)
    }

    @Test
    fun everyChoiceIsAppliedAndRemembered() {
        val setting = ThemeSetting(store)
        for (mode in ThemeMode.entries) {
            setting.set(mode)
            assertEquals(mode, setting.mode.value)
            assertEquals(mode.name, store.get("theme"))
            assertEquals(mode, ThemeSetting(store).mode.value)
        }
    }

    @Test
    fun anUnknownStoredValueMeansSystem() {
        for (value in listOf("", "SEPIA", "dark")) {
            store.set("theme", value)
            assertEquals(ThemeMode.SYSTEM, ThemeSetting(store).mode.value, "\"$value\"")
        }
    }
}
