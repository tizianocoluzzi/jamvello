package com.jamvello.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val THEME = "theme"

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** The colours chosen for this phone. A missing or unknown stored value follows the system. */
class ThemeSetting(private val store: KeyValueStore) {
    private val _mode = MutableStateFlow(
        ThemeMode.entries.find { it.name == store.get(THEME) } ?: ThemeMode.SYSTEM,
    )
    val mode = _mode.asStateFlow()

    fun set(mode: ThemeMode) {
        store.set(THEME, mode.name)
        _mode.value = mode
    }
}
