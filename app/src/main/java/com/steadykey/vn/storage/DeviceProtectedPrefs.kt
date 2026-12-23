package com.steadykey.vn.storage

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import com.steadykey.vn.airplane.AirplaneScheduleCalculator
import com.steadykey.vn.telex.TelexToneStyle
import com.steadykey.vn.touch.AntiTremorTouchProcessor
import com.steadykey.vn.touch.TouchRegistrationMode

/**
 * Lưu trữ cấu hình thiết yếu trong Device Protected Storage để bàn phím hoạt động
 * ngay sau khi khởi động lại máy trước khi mở khóa màn hình (Direct Boot).
 */
class DeviceProtectedPrefs(context: Context) {

    private val dpContext: Context = context.createDeviceProtectedStorageContext()
    private val prefs: SharedPreferences = dpContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var toneStyle: TelexToneStyle
        get() = TelexToneStyle.fromPrefValue(prefs.getString(KEY_TONE_STYLE, TelexToneStyle.MODERN.prefValue))
        set(value) {
            prefs.edit().putString(KEY_TONE_STYLE, value.prefValue).apply()
        }

    var themeMode: KeyboardThemeMode
        get() = KeyboardThemeMode.fromPrefValue(prefs.getString(KEY_THEME_MODE, KeyboardThemeMode.HIGH_CONTRAST_DARK.prefValue))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.prefValue).apply()
        }

    var keyboardHeightMode: KeyboardHeightMode
        get() = KeyboardHeightMode.fromPrefValue(
            prefs.getString(KEY_KEYBOARD_HEIGHT_MODE, KeyboardHeightMode.LARGE.prefValue)
        )
        set(value) {
            prefs.edit().putString(KEY_KEYBOARD_HEIGHT_MODE, value.prefValue).apply()
        }

    var keyTransparencyPercent: Int
        get() = prefs.getInt(KEY_KEY_TRANSPARENCY, DEFAULT_KEY_TRANSPARENCY)
            .coerceIn(MIN_KEY_TRANSPARENCY, MAX_KEY_TRANSPARENCY)
        set(value) {
            prefs.edit()
                .putInt(KEY_KEY_TRANSPARENCY, value.coerceIn(MIN_KEY_TRANSPARENCY, MAX_KEY_TRANSPARENCY))
                .apply()
        }

    var bgTransparencyPercent: Int
        get() = prefs.getInt(KEY_BG_TRANSPARENCY, DEFAULT_BG_TRANSPARENCY)
            .coerceIn(MIN_BG_TRANSPARENCY, MAX_BG_TRANSPARENCY)
        set(value) {
            prefs.edit()
                .putInt(KEY_BG_TRANSPARENCY, value.coerceIn(MIN_BG_TRANSPARENCY, MAX_BG_TRANSPARENCY))
                .apply()
        }

    var bgBlurEnabled: Boolean
        get() = prefs.getBoolean(KEY_BG_BLUR_ENABLED, DEFAULT_BG_BLUR_ENABLED)
        set(value) {
            prefs.edit().putBoolean(KEY_BG_BLUR_ENABLED, value).apply()
        }

    var bgBlurPercent: Int
        get() = prefs.getInt(KEY_BG_BLUR_PERCENT, DEFAULT_BG_BLUR)
            .coerceIn(MIN_BG_BLUR, MAX_BG_BLUR)
        set(value) {
            prefs.edit()
                .putInt(KEY_BG_BLUR_PERCENT, value.coerceIn(MIN_BG_BLUR, MAX_BG_BLUR))
                .apply()
        }

    var glassOverlayMode: GlassOverlayMode
        get() = GlassOverlayMode.fromPrefValue(
            prefs.getString(KEY_GLASS_OVERLAY_MODE, GlassOverlayMode.SMART.prefValue)
        )
        set(value) {
            prefs.edit().putString(KEY_GLASS_OVERLAY_MODE, value.prefValue).apply()
        }

    var pressHighlightEnabled: Boolean
        get() = prefs.getBoolean(KEY_PRESS_HIGHLIGHT_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PRESS_HIGHLIGHT_ENABLED, value).apply()
        }

    var pressHighlightColor: PressHighlightColor
        get() = PressHighlightColor.fromPrefValue(
            prefs.getString(KEY_PRESS_HIGHLIGHT_COLOR, PressHighlightColor.THEME_DEFAULT.prefValue)
        )
        set(value) {
            prefs.edit().putString(KEY_PRESS_HIGHLIGHT_COLOR, value.prefValue).apply()
        }

    /**
     * Xoay nhanh các mức trong suốt áp dụng chung cho mọi giao diện (phím + nền).
     */
    fun cycleTransparencyPreset(): Int {
        val currentKey = keyTransparencyPercent
        val nextPreset = TRANSPARENCY_PRESETS.firstOrNull { it.first > currentKey }
            ?: TRANSPARENCY_PRESETS.first()
        prefs.edit()
            .putInt(KEY_KEY_TRANSPARENCY, nextPreset.first)
            .putInt(KEY_BG_TRANSPARENCY, nextPreset.second)
            .apply()
        return nextPreset.first
    }

    var hapticEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HAPTIC_ENABLED, value).apply()
        }

    var hapticStrengthPercent: Int
        get() = prefs.getInt(KEY_HAPTIC_STRENGTH, DEFAULT_HAPTIC_STRENGTH)
            .coerceIn(MIN_HAPTIC_STRENGTH, MAX_HAPTIC_STRENGTH)
        set(value) {
            prefs.edit()
                .putInt(KEY_HAPTIC_STRENGTH, value.coerceIn(MIN_HAPTIC_STRENGTH, MAX_HAPTIC_STRENGTH))
                .apply()
        }

    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SOUND_ENABLED, value).apply()
        }

    var telexEnabled: Boolean
        get() = prefs.getBoolean(KEY_TELEX_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_TELEX_ENABLED, value).apply()
        }

    var vietnameseRowVisible: Boolean
        get() = prefs.getBoolean(KEY_VIET_ROW_VISIBLE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_VIET_ROW_VISIBLE, value).apply()
        }

    var autoCapitalizeEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CAPITALIZE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CAPITALIZE_ENABLED, value).apply()
        }

    var parkinsonRegistrationMode: TouchRegistrationMode
        get() = TouchRegistrationMode.fromPrefValue(
            prefs.getString(KEY_PARKINSON_REG_MODE, TouchRegistrationMode.RELEASE_TO_REGISTER.prefValue)
        )
        set(value) {
            prefs.edit().putString(KEY_PARKINSON_REG_MODE, value.prefValue).apply()
        }

    var parkinsonDwellTimeMs: Int
        get() = prefs.getInt(KEY_PARKINSON_DWELL_MS, AntiTremorTouchProcessor.DEFAULT_DWELL_MS)
            .coerceIn(AntiTremorTouchProcessor.MIN_DWELL_MS, AntiTremorTouchProcessor.MAX_DWELL_MS)
        set(value) {
            val snapped = snapStep(
                value,
                AntiTremorTouchProcessor.MIN_DWELL_MS,
                AntiTremorTouchProcessor.MAX_DWELL_MS,
                AntiTremorTouchProcessor.DWELL_STEP_MS
            )
            prefs.edit().putInt(KEY_PARKINSON_DWELL_MS, snapped).apply()
        }

    var parkinsonDebounceMs: Int
        get() = prefs.getInt(KEY_PARKINSON_DEBOUNCE_MS, AntiTremorTouchProcessor.DEFAULT_DEBOUNCE_MS)
            .coerceIn(AntiTremorTouchProcessor.MIN_DEBOUNCE_MS, AntiTremorTouchProcessor.MAX_DEBOUNCE_MS)
        set(value) {
            val snapped = snapStep(
                value,
                AntiTremorTouchProcessor.MIN_DEBOUNCE_MS,
                AntiTremorTouchProcessor.MAX_DEBOUNCE_MS,
                AntiTremorTouchProcessor.DEBOUNCE_STEP_MS
            )
            prefs.edit().putInt(KEY_PARKINSON_DEBOUNCE_MS, snapped).apply()
        }

    var parkinsonMinTouchDurationMs: Int
        get() = prefs.getInt(
            KEY_PARKINSON_MIN_TOUCH_MS,
            AntiTremorTouchProcessor.DEFAULT_MIN_TOUCH_DURATION_MS
        ).coerceIn(
            AntiTremorTouchProcessor.MIN_TOUCH_DURATION_MS,
            AntiTremorTouchProcessor.MAX_TOUCH_DURATION_MS
        )
        set(value) {
            val snapped = snapStep(
                value,
                AntiTremorTouchProcessor.MIN_TOUCH_DURATION_MS,
                AntiTremorTouchProcessor.MAX_TOUCH_DURATION_MS,
                AntiTremorTouchProcessor.TOUCH_DURATION_STEP_MS
            )
            prefs.edit().putInt(KEY_PARKINSON_MIN_TOUCH_MS, snapped).apply()
        }

    var parkinsonAutoSwitchHalf: Boolean
        get() = prefs.getBoolean(KEY_PARKINSON_AUTO_SWITCH_HALF, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PARKINSON_AUTO_SWITCH_HALF, value).apply()
        }

    var parkinsonDynamicHitTargets: Boolean
        get() = prefs.getBoolean(KEY_PARKINSON_DYNAMIC_HIT_TARGETS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PARKINSON_DYNAMIC_HIT_TARGETS, value).apply()
        }

    var parkinsonBackspaceRepeatEnabled: Boolean
        get() = prefs.getBoolean(KEY_PARKINSON_BS_REPEAT_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PARKINSON_BS_REPEAT_ENABLED, value).apply()
        }

    var parkinsonBackspaceHoldDelayMs: Int
        get() = prefs.getInt(KEY_PARKINSON_BS_HOLD_DELAY_MS, DEFAULT_PARKINSON_BS_HOLD_DELAY_MS)
            .coerceIn(MIN_PARKINSON_BS_HOLD_DELAY_MS, MAX_PARKINSON_BS_HOLD_DELAY_MS)
        set(value) {
            val snapped = snapStep(
                value,
                MIN_PARKINSON_BS_HOLD_DELAY_MS,
                MAX_PARKINSON_BS_HOLD_DELAY_MS,
                STEP_PARKINSON_BS_HOLD_DELAY_MS
            )
            prefs.edit().putInt(KEY_PARKINSON_BS_HOLD_DELAY_MS, snapped).apply()
        }

    var parkinsonBackspaceRepeatIntervalMs: Int
        get() = prefs.getInt(KEY_PARKINSON_BS_REPEAT_INTERVAL_MS, DEFAULT_PARKINSON_BS_REPEAT_INTERVAL_MS)
            .coerceIn(MIN_PARKINSON_BS_REPEAT_INTERVAL_MS, MAX_PARKINSON_BS_REPEAT_INTERVAL_MS)
        set(value) {
            val snapped = snapStep(
                value,
                MIN_PARKINSON_BS_REPEAT_INTERVAL_MS,
                MAX_PARKINSON_BS_REPEAT_INTERVAL_MS,
                STEP_PARKINSON_BS_REPEAT_INTERVAL_MS
            )
            prefs.edit().putInt(KEY_PARKINSON_BS_REPEAT_INTERVAL_MS, snapped).apply()
        }

    var airplaneScheduleEnabled: Boolean
        get() = prefs.getBoolean(KEY_AIRPLANE_SCHEDULE_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_AIRPLANE_SCHEDULE_ENABLED, value).apply()
        }

    var airplaneOnHour: Int
        get() = prefs.getInt(KEY_AIRPLANE_ON_HOUR, DEFAULT_AIRPLANE_ON_HOUR).coerceIn(0, 23)
        set(value) {
            prefs.edit().putInt(KEY_AIRPLANE_ON_HOUR, value.coerceIn(0, 23)).apply()
        }

    var airplaneOnMinute: Int
        get() = prefs.getInt(KEY_AIRPLANE_ON_MINUTE, DEFAULT_AIRPLANE_ON_MINUTE).coerceIn(0, 59)
        set(value) {
            prefs.edit().putInt(KEY_AIRPLANE_ON_MINUTE, value.coerceIn(0, 59)).apply()
        }

    var airplaneOffHour: Int
        get() = prefs.getInt(KEY_AIRPLANE_OFF_HOUR, DEFAULT_AIRPLANE_OFF_HOUR).coerceIn(0, 23)
        set(value) {
            prefs.edit().putInt(KEY_AIRPLANE_OFF_HOUR, value.coerceIn(0, 23)).apply()
        }

    var airplaneOffMinute: Int
        get() = prefs.getInt(KEY_AIRPLANE_OFF_MINUTE, DEFAULT_AIRPLANE_OFF_MINUTE).coerceIn(0, 59)
        set(value) {
            prefs.edit().putInt(KEY_AIRPLANE_OFF_MINUTE, value.coerceIn(0, 59)).apply()
        }

    var airplaneDaysMask: Int
        get() = prefs.getInt(KEY_AIRPLANE_DAYS_MASK, AirplaneScheduleCalculator.ALL_DAYS_MASK) and
            AirplaneScheduleCalculator.ALL_DAYS_MASK
        set(value) {
            prefs.edit().putInt(KEY_AIRPLANE_DAYS_MASK, value and AirplaneScheduleCalculator.ALL_DAYS_MASK).apply()
        }

    var airplaneLastStatus: String
        get() = prefs.getString(KEY_AIRPLANE_LAST_STATUS, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_AIRPLANE_LAST_STATUS, value).apply()
        }

    private fun snapStep(value: Int, min: Int, max: Int, step: Int): Int {
        val clamped = value.coerceIn(min, max)
        val steps = Math.round((clamped - min).toFloat() / step.toFloat())
        return (min + steps * step).coerceIn(min, max)
    }

    fun getRecentEmojis(): List<String> {
        val raw = prefs.getString(KEY_RECENT_EMOJIS, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(RECENT_SEPARATOR).filter { it.isNotEmpty() }
    }

    fun recordRecentEmoji(emoji: String) {
        if (emoji.isEmpty()) return
        val updated = buildList {
            add(emoji)
            for (item in getRecentEmojis()) {
                if (item != emoji && size < MAX_RECENT_EMOJIS) {
                    add(item)
                }
            }
        }
        prefs.edit().putString(KEY_RECENT_EMOJIS, updated.joinToString(RECENT_SEPARATOR)).apply()
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "steadykey_dp_prefs"
        const val KEY_TONE_STYLE = "tone_style"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_KEYBOARD_HEIGHT_MODE = "keyboard_height_mode"
        const val KEY_KEY_TRANSPARENCY = "key_transparency_percent"
        const val KEY_BG_TRANSPARENCY = "bg_transparency_percent"
        const val KEY_BG_BLUR_ENABLED = "bg_blur_enabled"
        const val KEY_BG_BLUR_PERCENT = "bg_blur_percent"
        const val KEY_GLASS_OVERLAY_MODE = "glass_overlay_mode"
        const val KEY_PRESS_HIGHLIGHT_ENABLED = "press_highlight_enabled"
        const val KEY_PRESS_HIGHLIGHT_COLOR = "press_highlight_color"

        const val MIN_KEY_TRANSPARENCY = 0
        const val MAX_KEY_TRANSPARENCY = 90
        const val DEFAULT_KEY_TRANSPARENCY = 10

        const val MIN_BG_TRANSPARENCY = 0
        const val MAX_BG_TRANSPARENCY = 100
        const val DEFAULT_BG_TRANSPARENCY = 80

        const val DEFAULT_BG_BLUR_ENABLED = true
        const val MIN_BG_BLUR = 10
        const val MAX_BG_BLUR = 100
        const val DEFAULT_BG_BLUR = 40

        private val TRANSPARENCY_PRESETS = listOf(
            0 to 0,
            25 to 40,
            50 to 70,
            75 to 90,
            90 to 100
        )
        const val KEY_HAPTIC_ENABLED = "haptic_enabled"
        const val KEY_HAPTIC_STRENGTH = "haptic_strength_percent"
        const val KEY_SOUND_ENABLED = "sound_enabled"

        const val MIN_HAPTIC_STRENGTH = 10
        const val MAX_HAPTIC_STRENGTH = 100
        const val DEFAULT_HAPTIC_STRENGTH = 55
        const val KEY_TELEX_ENABLED = "telex_enabled"
        const val KEY_VIET_ROW_VISIBLE = "viet_row_visible"
        const val KEY_AUTO_CAPITALIZE_ENABLED = "auto_capitalize_enabled"
        const val KEY_PARKINSON_REG_MODE = "parkinson_registration_mode"
        const val KEY_PARKINSON_DWELL_MS = "parkinson_dwell_time_ms"
        const val KEY_PARKINSON_DEBOUNCE_MS = "parkinson_debounce_ms"
        const val KEY_PARKINSON_MIN_TOUCH_MS = "parkinson_min_touch_duration_ms"
        const val KEY_PARKINSON_AUTO_SWITCH_HALF = "parkinson_auto_switch_half"
        const val KEY_PARKINSON_DYNAMIC_HIT_TARGETS = "parkinson_dynamic_hit_targets"
        const val KEY_PARKINSON_BS_REPEAT_ENABLED = "parkinson_backspace_repeat_enabled"
        const val KEY_PARKINSON_BS_HOLD_DELAY_MS = "parkinson_backspace_hold_delay_ms"
        const val KEY_PARKINSON_BS_REPEAT_INTERVAL_MS = "parkinson_backspace_repeat_interval_ms"

        const val MIN_PARKINSON_BS_HOLD_DELAY_MS = 300
        const val MAX_PARKINSON_BS_HOLD_DELAY_MS = 1500
        const val STEP_PARKINSON_BS_HOLD_DELAY_MS = 50
        const val DEFAULT_PARKINSON_BS_HOLD_DELAY_MS = 600

        const val MIN_PARKINSON_BS_REPEAT_INTERVAL_MS = 120
        const val MAX_PARKINSON_BS_REPEAT_INTERVAL_MS = 1000
        const val STEP_PARKINSON_BS_REPEAT_INTERVAL_MS = 20
        const val DEFAULT_PARKINSON_BS_REPEAT_INTERVAL_MS = 360

        const val KEY_AIRPLANE_SCHEDULE_ENABLED = "airplane_schedule_enabled"
        const val KEY_AIRPLANE_ON_HOUR = "airplane_on_hour"
        const val KEY_AIRPLANE_ON_MINUTE = "airplane_on_minute"
        const val KEY_AIRPLANE_OFF_HOUR = "airplane_off_hour"
        const val KEY_AIRPLANE_OFF_MINUTE = "airplane_off_minute"
        const val KEY_AIRPLANE_DAYS_MASK = "airplane_days_mask"
        const val KEY_AIRPLANE_LAST_STATUS = "airplane_last_status"

        const val DEFAULT_AIRPLANE_ON_HOUR = 23
        const val DEFAULT_AIRPLANE_ON_MINUTE = 0
        const val DEFAULT_AIRPLANE_OFF_HOUR = 6
        const val DEFAULT_AIRPLANE_OFF_MINUTE = 30
        const val KEY_RECENT_EMOJIS = "recent_emojis"
        private const val RECENT_SEPARATOR = "\u001F"
        private const val MAX_RECENT_EMOJIS = 28

        /**
         * Kiểm tra xem Credential Protected Storage (dành cho Room/từ điển cá nhân ở GĐ4)
         * đã sẵn sàng hay chưa.
         */
        fun isCredentialStorageUnlocked(context: Context): Boolean {
            val userManager = context.getSystemService(UserManager::class.java)
            return userManager?.isUserUnlocked ?: true
        }
    }
}
