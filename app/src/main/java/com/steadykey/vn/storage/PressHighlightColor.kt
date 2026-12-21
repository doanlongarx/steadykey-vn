package com.steadykey.vn.storage

import android.graphics.Color

/**
 * Màu nổi khi nhấn phím trên SteadyKey VN.
 */
enum class PressHighlightColor(
    val prefValue: String,
    val displayLabel: String,
    private val bgHex: String?,
    private val lipHex: String?,
    private val borderHex: String?,
    private val textHex: String?
) {
    THEME_DEFAULT("default", "Mặc định giao diện", null, null, null, null),
    SLATE_GRAY("slate", "Xám sáng", "#5B606E", "#7B8190", "#9CA3AF", "#FFFFFF"),
    OCEAN_CYAN("cyan", "Xanh ngọc", "#0EA5E9", "#0284C7", "#7DD3FC", "#FFFFFF"),
    EMERALD_GREEN("emerald", "Xanh lá", "#16A34A", "#15803D", "#86EFAC", "#FFFFFF"),
    AMBER_GOLD("amber", "Vàng nổi", "#FACC15", "#CA8A04", "#FEF08A", "#000000"),
    CORAL_ORANGE("orange", "Cam sáng", "#F97316", "#C2410C", "#FDBA74", "#FFFFFF"),
    CRIMSON_RED("red", "Đỏ tươi", "#EF4444", "#B91C1C", "#FCA5A5", "#FFFFFF"),
    VIOLET_PURPLE("violet", "Tím sáng", "#8B5CF6", "#6D28D9", "#C4B5FD", "#FFFFFF");

    fun bgColorOrNull(): Int? = bgHex?.let(Color::parseColor)
    fun lipColorOrNull(): Int? = lipHex?.let(Color::parseColor)
    fun borderColorOrNull(): Int? = borderHex?.let(Color::parseColor)
    fun textColorOrNull(): Int? = textHex?.let(Color::parseColor)

    companion object {
        fun fromPrefValue(value: String?): PressHighlightColor {
            return entries.firstOrNull { it.prefValue == value } ?: THEME_DEFAULT
        }
    }
}
