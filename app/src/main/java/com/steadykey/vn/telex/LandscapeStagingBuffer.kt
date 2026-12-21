package com.steadykey.vn.telex

/**
 * Bộ đệm soạn thảo tiếng Việt (Telex) dành cho bảng nội dung gõ ở chế độ xoay ngang.
 * Người dùng nhìn rõ nội dung đang soạn phía trên bàn phím, và chỉ chèn vào ô nhập
 * khi bấm phím Enter ("Nhập ↵").
 */
class LandscapeStagingBuffer(
    private val engine: VietnameseTelexEngine = VietnameseTelexEngine()
) {
    private val committedPrefix = StringBuilder()

    fun configure(telexEnabled: Boolean, toneStyle: TelexToneStyle) {
        engine.toneStyle = toneStyle
        if (engine.enabled != telexEnabled) {
            if (engine.hasComposing()) {
                committedPrefix.append(engine.commit())
            }
            engine.enabled = telexEnabled
        }
    }

    fun inputChar(ch: Char) {
        val result = engine.inputChar(ch)
        if (result.committedText.isNotEmpty()) {
            committedPrefix.append(result.committedText)
        }
    }

    fun appendDirectText(text: String) {
        if (text.isEmpty()) return
        if (engine.hasComposing()) {
            committedPrefix.append(engine.commit())
        }
        committedPrefix.append(text)
    }

    fun backspace() {
        if (engine.hasComposing()) {
            engine.backspace()
            return
        }
        if (committedPrefix.isEmpty()) return
        val len = committedPrefix.length
        if (len >= 2 && Character.isLowSurrogate(committedPrefix[len - 1]) &&
            Character.isHighSurrogate(committedPrefix[len - 2])
        ) {
            committedPrefix.delete(len - 2, len)
        } else {
            committedPrefix.deleteCharAt(len - 1)
        }
    }

    fun deletePreviousWord() {
        if (engine.hasComposing()) {
            engine.reset()
            return
        }
        if (committedPrefix.isEmpty()) return
        var index = committedPrefix.length
        while (index > 0 && committedPrefix[index - 1].isWhitespace()) {
            index--
        }
        while (index > 0 && !committedPrefix[index - 1].isWhitespace()) {
            index--
        }
        committedPrefix.delete(index, committedPrefix.length)
    }

    fun committedText(): String = committedPrefix.toString()

    fun composingText(): String = engine.currentText()

    fun fullText(): String {
        val composing = engine.currentText()
        if (composing.isEmpty()) return committedPrefix.toString()
        return committedPrefix.toString() + composing
    }

    fun hasText(): Boolean = committedPrefix.isNotEmpty() || engine.hasComposing()

    fun consumeAllForCommit(): String {
        if (engine.hasComposing()) {
            committedPrefix.append(engine.commit())
        }
        val result = committedPrefix.toString()
        committedPrefix.clear()
        engine.reset()
        return result
    }

    fun clear() {
        committedPrefix.clear()
        engine.reset()
    }
}
