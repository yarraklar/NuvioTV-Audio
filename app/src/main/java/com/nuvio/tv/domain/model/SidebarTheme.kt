package com.nuvio.tv.domain.model

enum class SidebarTheme {
    DEFAULT,
    THEME_1;

    companion object {
        val default: SidebarTheme = THEME_1

        fun fromStorageValue(raw: String?): SidebarTheme =
            entries.firstOrNull { it.name == raw } ?: default
    }
}
