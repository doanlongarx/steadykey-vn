package com.steadykey.vn.telex

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import kotlin.math.min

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

    private var lastSelStart: Int = -1
    private var lastSelEnd: Int = -1

    fun onEditorStarted(
        inputType: Int,
        telexEnabled: Boolean,
        toneStyle: TelexToneStyle,
        initialSelStart: Int = -1,
        initialSelEnd: Int = -1
    ) {
        this.isPasswordField = isPasswordInputType(inputType)
        this.telexEnabled = telexEnabled
        this.lastSelStart = initialSelStart
        this.lastSelEnd = initialSelEnd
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
            if (hasTrackedSelection()) {
                clearTrackedSelection()
            }
            ic.commitText(ch.toString(), 1)
            return
        }

        if (hasTrackedSelection()) {
            engine.reset()
            clearTrackedSelection()
            ic.finishComposingText()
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
        if (hasTrackedSelection() || !readSelectedText(ic).isNullOrEmpty()) {
            engine.reset()
            clearTrackedSelection()
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText(text, 1)
            ic.endBatchEdit()
            return
        }
        if (engine.hasComposing()) {
            ic.commitText(engine.commit(), 1)
        }
        ic.commitText(text, 1)
    }

    fun backspace(ic: InputConnection?) {
        if (ic == null) return

        // 1. Ưu tiên xóa sạch toàn bộ vùng văn bản đang được bôi đen (Chọn tất cả hoặc chọn 1 đoạn).
        if (deleteSelectedTextIfAny(ic)) {
            return
        }

        // 2. Đang gõ dở từ Tiếng Việt (composing) và không có vùng chọn -> xóa 1 ký tự trong từ đó.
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

        // 3. Không bôi đen, không composing -> xóa 1 ký tự (hoặc 1 emoji surrogate pair) trước con trỏ.
        val before = runCatching { ic.getTextBeforeCursor(2, 0) }.getOrNull()
        if (before != null && before.length >= 2 && Character.isLowSurrogate(before[before.length - 1])) {
            ic.deleteSurroundingText(2, 0)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    /**
     * Xóa từng từ khi nhấn giữ nút Backspace để tránh lỡ tay xóa mất cả câu.
     * Nếu đang có vùng bôi đen thì xóa sạch toàn bộ vùng đang bôi đen trước.
     */
    fun deletePreviousWord(ic: InputConnection?) {
        if (ic == null) return
        if (deleteSelectedTextIfAny(ic)) {
            return
        }
        if (engine.hasComposing()) {
            engine.reset()
            ic.setComposingText("", 1)
            ic.finishComposingText()
            return
        }

        val before = runCatching { ic.getTextBeforeCursor(64, 0) }.getOrNull() ?: return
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
        candidatesEnd: Int,
        finishComposingOnSelection: Boolean = true
    ) {
        lastSelStart = newSelStart
        lastSelEnd = newSelEnd

        if (!engine.hasComposing()) return
        val hasRangeSelection = newSelStart >= 0 && newSelEnd >= 0 && newSelStart != newSelEnd
        val cursorOutsideComposing = (candidatesStart >= 0 && candidatesEnd >= 0) &&
            (newSelStart < candidatesStart || newSelStart > candidatesEnd ||
                newSelEnd < candidatesStart || newSelEnd > candidatesEnd)
        if (hasRangeSelection || cursorOutsideComposing) {
            engine.reset()
            if (finishComposingOnSelection) {
                ic?.finishComposingText()
            }
        }
    }

    private fun hasTrackedSelection(): Boolean {
        return lastSelStart >= 0 && lastSelEnd >= 0 && lastSelStart != lastSelEnd
    }

    private fun clearTrackedSelection() {
        if (lastSelStart >= 0 && lastSelEnd >= 0) {
            val collapsed = min(lastSelStart, lastSelEnd)
            lastSelStart = collapsed
            lastSelEnd = collapsed
        } else {
            lastSelStart = -1
            lastSelEnd = -1
        }
    }

    private fun readSelectedText(ic: InputConnection): CharSequence? {
        return runCatching { ic.getSelectedText(0) }.getOrNull()
    }

    private fun deleteSelectedTextIfAny(ic: InputConnection): Boolean {
        val selected = readSelectedText(ic)
        if (!selected.isNullOrEmpty()) {
            engine.reset()
            clearTrackedSelection()
            // PHẢI gọi finishComposingText() trước commitText("", 1): theo AOSP BaseInputConnection,
            // nếu vẫn còn composing span thì commitText() chỉ thay composing span thay vì xóa toàn bộ vùng chọn.
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText("", 1)
            ic.endBatchEdit()
            return true
        }
        if (hasTrackedSelection()) {
            engine.reset()
            clearTrackedSelection()
            // Fallback cho trình duyệt/WebView hoặc văn bản rất dài (>500KB) nơi getSelectedText(0) trả null:
            // gửi KEYCODE_DEL giúp xóa sạch vùng chọn (và nếu vùng chọn đã tự hủy thì vẫn xóa 1 ký tự bình thường).
            ic.finishComposingText()
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            return true
        }
        return false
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
