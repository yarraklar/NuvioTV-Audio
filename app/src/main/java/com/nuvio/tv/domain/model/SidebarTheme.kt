package com.nuvio.tv.domain.model

enum class SidebarTheme {
    DEFAULT,
    THEME_1;

    companion object {
        fun fromStorageValue(raw: String?): SidebarTheme =
            entries.firstOrNull { it.name == raw } ?: DEFAULT
    }
}
