package com.steadykey.vn.storage

/**
 * Chế độ giao diện tương phản cao cho SteadyKey VN.
 */
enum class KeyboardThemeMode(val prefValue: String, val shortLabel: String, val displayLabel: String) {
    HIGH_CONTRAST_DARK("dark", "Tối", "Nền tối tương phản cao"),
    OCEAN_TEAL("ocean_teal", "Xanh", "Xanh lục lam (Teal)"),
    PEBBLE_SLATE("pebble_slate", "Tròn", "Phím tròn Pebble (Xám–Xanh)"),
    HIGH_CONTRAST_LIGHT("light", "Sáng", "Nền sáng tương phản cao"),
    HIGH_CONTRAST_YELLOW_BLACK("yellow_black", "Vàng", "Vàng – Đen (siêu tương phản)");

    fun next(): KeyboardThemeMode {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromPrefValue(value: String?): KeyboardThemeMode {
            return entries.firstOrNull { it.prefValue == value } ?: HIGH_CONTRAST_DARK
        }
    }
}
