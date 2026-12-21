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
}
