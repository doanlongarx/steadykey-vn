package com.steadykey.vn.telex

/**
 * Quy tắc đặt dấu thanh cho âm tiết mở có vần oa, oe, uy.
 */
enum class TelexToneStyle(val prefValue: String, val displayLabel: String) {
    /** Kiểu mới (hoà, hoè, thuý, khoẻ). */
    MODERN("modern", "Kiểu mới (hoà, thuý)"),

    /** Kiểu cũ (hòa, hòe, thúy, khỏe). */
    CLASSIC("classic", "Kiểu cũ (hòa, thúy)");

    companion object {
        fun fromPrefValue(value: String?): TelexToneStyle {
            return entries.firstOrNull { it.prefValue == value } ?: MODERN
        }
    }
}
