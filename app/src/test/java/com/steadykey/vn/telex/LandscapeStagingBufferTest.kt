package com.steadykey.vn.telex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeStagingBufferTest {

    @Test
    fun testComposeSentenceAndConsumeOnEnter() {
        val buffer = LandscapeStagingBuffer()
        "Xin chaof ".forEach { buffer.inputChar(it) }
        assertEquals("Xin chào ", buffer.committedText())
        assertEquals("", buffer.composingText())

        "thuongwf".forEach { buffer.inputChar(it) }
        assertEquals("Xin chào ", buffer.committedText())
        assertEquals("thường", buffer.composingText())
        assertEquals("Xin chào thường", buffer.fullText())
        assertTrue(buffer.hasText())

        val committed = buffer.consumeAllForCommit()
        assertEquals("Xin chào thường", committed)
        assertFalse(buffer.hasText())
        assertEquals("", buffer.fullText())
    }

    @Test
    fun testBackspaceAcrossComposingAndCommitted() {
        val buffer = LandscapeStagingBuffer()
        "ab cd".forEach { buffer.inputChar(it) }
        assertEquals("ab ", buffer.committedText())
        assertEquals("cd", buffer.composingText())

        buffer.backspace()
        assertEquals("ab c", buffer.fullText())
        buffer.backspace()
        assertEquals("ab ", buffer.fullText())
        buffer.backspace()
        assertEquals("ab", buffer.fullText())
        buffer.backspace()
        assertEquals("a", buffer.fullText())
        buffer.backspace()
        assertEquals("", buffer.fullText())
        assertFalse(buffer.hasText())
    }

    @Test
    fun testDeletePreviousWordClearsComposingFirstThenWords() {
        val buffer = LandscapeStagingBuffer()
        "Tooi uoongs thuoocs ".forEach { buffer.inputChar(it) }
        "sangs".forEach { buffer.inputChar(it) }
        assertEquals("Tôi uống thuốc sáng", buffer.fullText())

        buffer.deletePreviousWord()
        assertEquals("Tôi uống thuốc ", buffer.fullText())

        buffer.deletePreviousWord()
        assertEquals("Tôi uống ", buffer.fullText())

        buffer.deletePreviousWord()
        assertEquals("Tôi ", buffer.fullText())

        buffer.deletePreviousWord()
        assertEquals("", buffer.fullText())
        assertFalse(buffer.hasText())
    }

    @Test
    fun testUndoAndToneStyleSwitching() {
        val buffer = LandscapeStagingBuffer()
        buffer.configure(telexEnabled = true, toneStyle = TelexToneStyle.MODERN)
        "hoaf ".forEach { buffer.inputChar(it) }
        assertEquals("hoà ", buffer.fullText())

        buffer.configure(telexEnabled = true, toneStyle = TelexToneStyle.CLASSIC)
        "hoaf ".forEach { buffer.inputChar(it) }
        assertEquals("hoà hòa ", buffer.fullText())

        "ddd ".forEach { buffer.inputChar(it) }
        "ass".forEach { buffer.inputChar(it) }
        assertEquals("hoà hòa dd as", buffer.fullText())
    }

    @Test
    fun testDirectTextAndClear() {
        val buffer = LandscapeStagingBuffer()
        "Chaof".forEach { buffer.inputChar(it) }
        buffer.appendDirectText(" đâ")
        assertEquals("Chào đâ", buffer.fullText())

        buffer.clear()
        assertFalse(buffer.hasText())
        assertEquals("", buffer.fullText())
    }

    @Test
    fun testMidSentenceCursorInsertDeleteAndTelexEdit() {
        val buffer = LandscapeStagingBuffer()
        "Tooi di hocj".forEach { buffer.inputChar(it) }
        assertEquals("Tôi di học", buffer.fullText())

        // Đặt con trỏ vào sau chữ "di" (index 6) để sửa "di" -> "đi" bằng xóa và gõ Telex.
        buffer.setCursorPosition(6)
        assertEquals("Tôi di", buffer.beforeCursorText())
        assertEquals(" học", buffer.afterCursorText())
        assertEquals(6, buffer.cursorIndex())

        buffer.backspace()
        buffer.backspace()
        assertEquals("Tôi ", buffer.beforeCursorText())
        assertEquals("Tôi  học", buffer.fullText())

        "ddi".forEach { buffer.inputChar(it) }
        assertEquals("Tôi đi học", buffer.fullText())
        assertEquals("Tôi ", buffer.beforeCursorText())
        assertEquals("đi", buffer.composingText())
        assertEquals(" học", buffer.afterCursorText())

        // Bấm Enter (consumeAllForCommit) khi con trỏ vẫn nằm giữa câu phải xuất ĐỦ toàn bộ câu!
        val committed = buffer.consumeAllForCommit()
        assertEquals("Tôi đi học", committed)
        assertFalse(buffer.hasText())
    }

    @Test
    fun testMoveCursorStepAndSurrogatePairSafety() {
        val buffer = LandscapeStagingBuffer()
        buffer.appendDirectText("A😀B")
        assertEquals(4, buffer.cursorIndex()) // 'A' (1) + '😀' (2) + 'B' (1)

        // Dịch trái 1 bước qua 'B', rồi 1 bước qua cả emoji '😀' (2 UTF-16 code units).
        buffer.moveCursorBy(-1)
        assertEquals("A😀", buffer.beforeCursorText())
        assertEquals("B", buffer.afterCursorText())

        buffer.moveCursorBy(-1)
        assertEquals("A", buffer.beforeCursorText())
        assertEquals("😀B", buffer.afterCursorText())

        // Chèn giữa 'A' và '😀B'.
        buffer.appendDirectText(" ")
        assertEquals("A 😀B", buffer.fullText())

        // Đặt con trỏ vào giữa cặp surrogate không được làm vỡ emoji.
        buffer.setCursorPosition(3)
        assertEquals("A 😀", buffer.beforeCursorText())
        assertEquals("B", buffer.afterCursorText())

        // Xóa 1 từ bên trái con trỏ giữ nguyên phần sau con trỏ.
        buffer.deletePreviousWord()
        assertEquals("A ", buffer.beforeCursorText())
        assertEquals("B", buffer.afterCursorText())
        assertEquals("A B", buffer.fullText())
    }
}
