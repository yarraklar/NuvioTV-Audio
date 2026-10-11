package com.nuvio.tv.ui.screens.wuplay

import android.content.Context

enum class WuGridTransitionMode(
    val title: String,
    val subtitle: String
) {
    OVERLAY(
        title = "Hile 2: Overlay Panel (Varsayılan)",
        subtitle = "Türler menüsü kartların üzerine kayar. Grid 5 sütun sabit kalır, kartlar milim oynamaz."
    ),
    FIXED_5_COLUMNS(
        title = "Hile 1: Sabit 5 Sütun",
        subtitle = "Grid her zaman 5 sütundur. Menü açılınca kartlar hafif daralır, kapanınca genişler. Satır sıçraması olmaz."
    ),
    FADE_THROUGH(
        title = "Hile 3: Çapraz Karartma (Dissolve)",
        subtitle = "4 ve 5 sütun geçişinde kartlar kısa bir dissolve efekti ile eriyip yeni dizilimde belirir."
    ),
    SNAP_TO_TOP(
        title = "Hile 4: Başa Alma (Snap to Top)",
        subtitle = "Türler menüsüne dönüldüğünde kartlar en başa döner, alttaki satır kaymaları hissedilmez."
    ),
    CLASSIC(
        title = "Klasik: 4-5 Sütun Geçişi",
        subtitle = "Orijinal 4'ten 5'e yeniden dizilme modu (karşılaştırma için)."
    )
}

object WuPreferences {
    private const val PREF_NAME = "wu_hub_preferences"
    private const val KEY_TRANSITION_MODE = "grid_transition_mode"

    fun getTransitionMode(context: Context): WuGridTransitionMode {
        val name = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TRANSITION_MODE, WuGridTransitionMode.OVERLAY.name)
        return try {
            WuGridTransitionMode.valueOf(name ?: WuGridTransitionMode.OVERLAY.name)
        } catch (_: Exception) {
            WuGridTransitionMode.OVERLAY
        }
    }

    fun setTransitionMode(context: Context, mode: WuGridTransitionMode) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TRANSITION_MODE, mode.name)
            .apply()
    }
}
