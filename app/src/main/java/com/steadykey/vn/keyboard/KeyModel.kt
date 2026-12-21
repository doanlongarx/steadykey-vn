package com.steadykey.vn.keyboard

import android.graphics.RectF

enum class KeyType {
    CHARACTER,
    SHIFT,
    BACKSPACE,
    SPACE,
    ENTER,
    MODE_SYMBOLS,
    MODE_SYMBOLS_PAGE2,
    MODE_NUMPAD,
    MODE_LETTERS,
    GLOBE_COMMA,
    EMOJI,
    HALF_SWITCH,
    TOOLBAR_VN_EN,
    TOOLBAR_VIET_ROW,
    TOOLBAR_THEME,
    TOOLBAR_TRANSPARENCY,
    TOOLBAR_SETTINGS
}

enum class ShiftState {
    LOWER,
    SHIFTED,
    CAPS_LOCK
}

enum class KeyboardMode {
    LETTERS,
    SYMBOLS,
    SYMBOLS_PAGE2,
    NUMPAD
}

data class KeyItem(
    val id: Int,
    val code: String,
    val label: String,
    val output: String,
    val type: KeyType,
    val weight: Float = 1f,
    val alternates: List<String> = emptyList(),
    val bounds: RectF = RectF(),
    val contentDescription: String = "",
    val isActive: Boolean = false,
    val subLabel: String = ""
)

interface KeyboardActionListener {
    fun onCharKey(char: Char)
    fun onDirectText(text: String)
    fun onBackspace()
    fun onBackspaceWord()
    fun onSpace()
    fun onEnter()
    fun onToggleTelex()
    fun onToggleVietRow()
    fun onCycleTheme()
    fun onCycleTransparency()
    fun onOpenSettings()
    fun onOpenEmojiPicker() {}
    fun onShowInputMethodPicker() {}
    fun onCursorMove(steps: Int) {}
    fun onDoubleSpacePeriod() {}
}
