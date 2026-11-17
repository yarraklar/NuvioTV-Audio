package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarThemeTest {

    @Test
    fun `fromStorageValue resolves known themes and defaults safely`() {
        assertEquals(SidebarTheme.DEFAULT, SidebarTheme.fromStorageValue(null))
        assertEquals(SidebarTheme.DEFAULT, SidebarTheme.fromStorageValue(""))
        assertEquals(SidebarTheme.DEFAULT, SidebarTheme.fromStorageValue("UNKNOWN_THEME"))
        assertEquals(SidebarTheme.DEFAULT, SidebarTheme.fromStorageValue("DEFAULT"))
        assertEquals(SidebarTheme.THEME_1, SidebarTheme.fromStorageValue("THEME_1"))
    }
}
