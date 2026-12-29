package com.steadykey.vn.telex

/**
 * Bộ đệm soạn thảo tiếng Việt (Telex) dành cho bảng nội dung gõ ở chế độ xoay ngang.
 * Hỗ trợ đặt và di chuyển con trỏ vào bất kỳ vị trí nào bên trong câu để thêm, sửa, xóa
 * trực tiếp giữa câu; bấm phím Enter ("Nhập ↵") sẽ chèn toàn bộ câu vào ô đang chọn.
 */
class LandscapeStagingBuffer(
    private val engine: VietnameseTelexEngine = VietnameseTelexEngine()
) {
    private val beforeCursor = StringBuilder()
    private val afterCursor = StringBuilder()

    fun configure(telexEnabled: Boolean, toneStyle: TelexToneStyle) {
        engine.toneStyle = toneStyle
        if (engine.enabled != telexEnabled) {
            flushComposingIntoBefore()
            engine.enabled = telexEnabled
        }
    }

    fun inputChar(ch: Char) {
        val result = engine.inputChar(ch)
        if (result.committedText.isNotEmpty()) {
            beforeCursor.append(result.committedText)
        }
    }

    fun appendDirectText(text: String) {
        if (text.isEmpty()) return
        flushComposingIntoBefore()
        beforeCursor.append(text)
    }

    fun backspace() {
        if (engine.hasComposing()) {
            engine.backspace()
            return
        }
        if (beforeCursor.isEmpty()) return
        val len = beforeCursor.length
        if (len >= 2 && Character.isLowSurrogate(beforeCursor[len - 1]) &&
            Character.isHighSurrogate(beforeCursor[len - 2])
        ) {
            beforeCursor.delete(len - 2, len)
        } else {
            beforeCursor.deleteCharAt(len - 1)
        }
    }

    fun deletePreviousWord() {
        if (engine.hasComposing()) {
            engine.reset()
            return
        }
        if (beforeCursor.isEmpty()) return
        var index = beforeCursor.length
        while (index > 0 && beforeCursor[index - 1].isWhitespace()) {
            index--
        }
        while (index > 0 && !beforeCursor[index - 1].isWhitespace()) {
            index--
        }
        beforeCursor.delete(index, beforeCursor.length)
    }

    /**
     * Đặt con trỏ vào vị trí ký tự [index] trong toàn bộ câu (0..fullText.length).
     * Tự chốt phần đang gõ Telex trước khi đổi vị trí và tránh cắt đôi cặp surrogate (emoji).
     */
    fun setCursorPosition(index: Int) {
        flushComposingIntoBefore()
        val combined = beforeCursor.toString() + afterCursor.toString()
        var safeIndex = index.coerceIn(0, combined.length)
        if (safeIndex in 1 until combined.length &&
            Character.isLowSurrogate(combined[safeIndex]) &&
            Character.isHighSurrogate(combined[safeIndex - 1])
        ) {
            safeIndex = (safeIndex + 1).coerceAtMost(combined.length)
        }
        beforeCursor.setLength(0)
        beforeCursor.append(combined, 0, safeIndex)
        afterCursor.setLength(0)
        afterCursor.append(combined, safeIndex, combined.length)
    }

    /**
     * Dịch con trỏ sang trái ([delta] < 0) hoặc sang phải ([delta] > 0) theo từng ký tự/emoji.
     */
    fun moveCursorBy(delta: Int) {
        if (delta == 0) return
        flushComposingIntoBefore()
        val combined = beforeCursor.toString() + afterCursor.toString()
        var pos = beforeCursor.length
        val steps = kotlin.math.abs(delta)
        if (delta < 0) {
            repeat(steps) {
                if (pos > 0) {
                    pos--
                    if (pos > 0 && Character.isLowSurrogate(combined[pos]) && Character.isHighSurrogate(combined[pos - 1])) {
                        pos--
                    }
                }
            }
        } else {
            repeat(steps) {
                if (pos < combined.length) {
                    pos++
                    if (pos < combined.length && Character.isLowSurrogate(combined[pos]) && Character.isHighSurrogate(combined[pos - 1])) {
                        pos++
                    }
                }
            }
        }
        beforeCursor.setLength(0)
        beforeCursor.append(combined, 0, pos)
        afterCursor.setLength(0)
        afterCursor.append(combined, pos, combined.length)
    }

    fun beforeCursorText(): String = beforeCursor.toString()

    fun afterCursorText(): String = afterCursor.toString()

    fun committedText(): String = beforeCursor.toString() + afterCursor.toString()

    fun composingText(): String = engine.currentText()

    fun cursorIndex(): Int = beforeCursor.length + engine.currentText().length

    fun textBeforeCursor(): String {
        val composing = engine.currentText()
        return if (composing.isEmpty()) beforeCursor.toString() else beforeCursor.toString() + composing
    }

    fun fullText(): String {
        val composing = engine.currentText()
        val sb = StringBuilder(beforeCursor.length + composing.length + afterCursor.length)
        sb.append(beforeCursor)
        sb.append(composing)
        sb.append(afterCursor)
        return sb.toString()
    }

    fun hasText(): Boolean = beforeCursor.isNotEmpty() || engine.hasComposing() || afterCursor.isNotEmpty()

    fun consumeAllForCommit(): String {
        flushComposingIntoBefore()
        val result = beforeCursor.toString() + afterCursor.toString()
        beforeCursor.clear()
        afterCursor.clear()
        engine.reset()
        return result
    }

    fun clear() {
        beforeCursor.clear()
        afterCursor.clear()
        engine.reset()
    }

    private fun flushComposingIntoBefore() {
        if (engine.hasComposing()) {
            beforeCursor.append(engine.commit())
        }
    }
}
