package com.nuvio.tv.ui.screens.wuplay

import android.content.Context

enum class WuGridTransitionMode(
    val title: String,
    val subtitle: String
) {
    OVERLAY(
        title = "Hile 2: Kayan 5 Sütun (Varsayılan)",
        subtitle = "Grid 5 sütun sabit kalır. Sol menü açılınca tüm ekran sağa kayar (5. sütun sağda gizlenir), kapanırken geri kayar. Sıfır sıçrama!"
    ),
    FIXED_5_COLUMNS(
        title = "Hile 1: Sabit 5 Sütun (Esnek Genişlik)",
        subtitle = "Grid her zaman 5 sütundur. Menü açılınca kartlar hafif daralır, kapanınca genişler. Satır atlama olmaz."
    ),
    SNAP_TO_TOP(
        title = "Hile 4: Başa Alma (Snap to Top)",
        subtitle = "4 ve 5 sütun geçişi kullanılır, ancak Türler menüsüne dönüldüğünde kartlar en başa döner."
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
