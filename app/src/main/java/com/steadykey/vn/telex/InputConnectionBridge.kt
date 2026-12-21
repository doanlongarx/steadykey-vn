package com.steadykey.vn.telex

import android.text.InputType
import android.view.inputmethod.InputConnection

/**
 * Cầu nối sạch sẽ giữa [VietnameseTelexEngine] và [InputConnection] của Android
 * (tương thích Zalo, Messenger, SMS, trình duyệt, và đảm bảo an toàn ở ô mật khẩu).
 */
class InputConnectionBridge(
    private val engine: VietnameseTelexEngine
) {
    var isPasswordField: Boolean = false
        private set

    var telexEnabled: Boolean = true
        private set

    fun onEditorStarted(
        inputType: Int,
        telexEnabled: Boolean,
        toneStyle: TelexToneStyle
    ) {
        this.isPasswordField = isPasswordInputType(inputType)
        this.telexEnabled = telexEnabled
        engine.toneStyle = toneStyle
        engine.enabled = telexEnabled && !isPasswordField
        engine.reset()
    }

    fun updateTelexSettings(telexEnabled: Boolean, toneStyle: TelexToneStyle) {
        this.telexEnabled = telexEnabled
        engine.toneStyle = toneStyle
        engine.enabled = telexEnabled && !isPasswordField
        if (!engine.enabled) {
            engine.reset()
        }
    }

    fun commitCharacter(ic: InputConnection?, ch: Char) {
        if (ic == null) return
        if (!engine.enabled || isPasswordField) {
            ic.commitText(ch.toString(), 1)
            return
        }

        val result = engine.inputChar(ch)
        val hasCommitted = result.committedText.isNotEmpty()
        val hasComposing = result.composingText.isNotEmpty()
        if (hasCommitted && hasComposing) {
            ic.beginBatchEdit()
            ic.commitText(result.committedText, 1)
            ic.setComposingText(result.composingText, 1)
            ic.endBatchEdit()
        } else if (hasCommitted) {
            ic.commitText(result.committedText, 1)
        } else if (hasComposing) {
            ic.setComposingText(result.composingText, 1)
        }
    }

    fun commitDirectText(ic: InputConnection?, text: String) {
        if (ic == null || text.isEmpty()) return
        if (engine.hasComposing()) {
            ic.commitText(engine.commit(), 1)
        }
        ic.commitText(text, 1)
    }

    fun backspace(ic: InputConnection?) {
        if (ic == null) return
        if (engine.hasComposing()) {
            val updated = engine.backspace()
            if (updated.isNotEmpty()) {
                ic.setComposingText(updated, 1)
            } else {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            return
        }

        val before = ic.getTextBeforeCursor(2, 0)
        if (before != null && before.length >= 2 && Character.isLowSurrogate(before[before.length - 1])) {
            ic.deleteSurroundingText(2, 0)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    /**
     * Xóa từng từ khi nhấn giữ nút Backspace để tránh lỡ tay xóa mất cả câu.
     */
    fun deletePreviousWord(ic: InputConnection?) {
        if (ic == null) return
        if (engine.hasComposing()) {
            engine.reset()
            ic.setComposingText("", 1)
            ic.finishComposingText()
            return
        }

        val before = ic.getTextBeforeCursor(64, 0) ?: return
        if (before.isEmpty()) return

        var index = before.length
        while (index > 0 && before[index - 1].isWhitespace()) {
            index--
        }
        while (index > 0 && !before[index - 1].isWhitespace()) {
            index--
        }
        val deleteCount = before.length - index
        if (deleteCount > 0) {
            ic.deleteSurroundingText(deleteCount, 0)
        }
    }

    fun finishComposing(ic: InputConnection?) {
        if (ic == null) return
        if (engine.hasComposing()) {
            ic.commitText(engine.commit(), 1)
        } else {
            ic.finishComposingText()
        }
    }

    fun onSelectionChanged(
        ic: InputConnection?,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        if (!engine.hasComposing()) return
        val cursorOutsideComposing = (candidatesStart >= 0 && candidatesEnd >= 0) &&
            (newSelStart < candidatesStart || newSelStart > candidatesEnd ||
                newSelEnd < candidatesStart || newSelEnd > candidatesEnd)
        if (cursorOutsideComposing || (candidatesStart == -1 && candidatesEnd == -1 && newSelStart != newSelEnd)) {
            engine.reset()
            ic?.finishComposingText()
        }
    }

    companion object {
        fun isPasswordInputType(inputType: Int): Boolean {
            val typeClass = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (typeClass == InputType.TYPE_CLASS_TEXT) {
                return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            if (typeClass == InputType.TYPE_CLASS_NUMBER) {
                return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            return false
        }

        /**
         * Chỉ cho phép tự viết hoa ở ô văn bản thông thường; tắt ở mật khẩu, URL, email và bộ lọc.
         */
        fun isAutoCapAllowedForEditor(inputType: Int): Boolean {
            val typeClass = inputType and InputType.TYPE_MASK_CLASS
            if (typeClass != InputType.TYPE_CLASS_TEXT) return false
            if (isPasswordInputType(inputType)) return false
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return variation != InputType.TYPE_TEXT_VARIATION_URI &&
                variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
                variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
                variation != InputType.TYPE_TEXT_VARIATION_FILTER
        }

        fun isCapWordsEditor(inputType: Int): Boolean {
            return isAutoCapAllowedForEditor(inputType) &&
                (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0
        }

        fun isCapCharactersEditor(inputType: Int): Boolean {
            return isAutoCapAllowedForEditor(inputType) &&
                (inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0
        }

        /**
         * Chặn biến đổi 2 dấu cách thành ". " ở ô mật khẩu, URL, email và bộ lọc.
         */
        fun isDoubleSpacePeriodAllowed(inputType: Int): Boolean {
            return isAutoCapAllowedForEditor(inputType)
        }
    }
}
