package com.steadykey.vn.telex

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCapitalizerTest {

    private fun check(
        textBefore: CharSequence?,
        enabled: Boolean = true,
        allowed: Boolean = true,
        capWords: Boolean = false,
        capChars: Boolean = false
    ): Boolean {
        return AutoCapitalizer.shouldCapitalize(
            textBeforeCursor = textBefore,
            autoCapEnabled = enabled,
            isCapAllowedForEditor = allowed,
            isCapWords = capWords,
            isCapCharacters = capChars
        )
    }

    @Test
    fun testStartOfFieldAndWhitespaceOnly() {
        assertTrue(check(null))
        assertTrue(check(""))
        assertTrue(check("   "))
        assertTrue(check("\t  "))
        assertTrue(check("\u00A0"))
    }

    @Test
    fun testStartOfNewLine() {
        assertTrue(check("Xin chào\n"))
        assertTrue(check("Xin chào\r"))
        assertTrue(check("Xin chào\n   "))
        assertTrue(check("Dòng 1.\n\t"))
        assertFalse(check("Dòng 1\nd"))
        assertFalse(check("Dòng 1\nxin "))
    }

    @Test
    fun testAfterSentenceEndersWithSpace() {
        assertTrue(check("Xin chào. "))
        assertTrue(check("Xin chào.   "))
        assertTrue(check("Bạn khỏe không? "))
        assertTrue(check("Tuyệt vời! "))
        assertTrue(check("Chờ chút… "))
        assertTrue(check("Hmm... "))
        assertTrue(check("Xong.\t"))
    }

    @Test
    fun testAfterSentenceEndersWithClosingQuotesOrBrackets() {
        assertTrue(check("Anh ấy nói: \"Chào.\" "))
        assertTrue(check("Cô ấy hỏi 'Thật không?' "))
        assertTrue(check("(Đúng rồi!) "))
        assertTrue(check("“Tuyệt vời.” "))
        assertTrue(check("«Kết thúc!» "))
        assertTrue(check("[Ghi chú.] "))
        assertFalse(check("(a) "))
        assertFalse(check("\"xin\" "))
    }

    @Test
    fun testNoAutoCapWithoutSpaceAfterPunctuation() {
        // Giữ nguyên URL, số thập phân, phiên bản, chữ viết tắt chưa cách.
        assertFalse(check("google."))
        assertFalse(check("google.com"))
        assertFalse(check("3."))
        assertFalse(check("3.14"))
        assertFalse(check("v0.2."))
        assertFalse(check("Xin chào."))
        assertFalse(check("Thật không?"))
        assertFalse(check("Tuyệt!"))
        assertFalse(check("a."))
    }

    @Test
    fun testMidSentenceAndRegularWords() {
        assertFalse(check("Xin"))
        assertFalse(check("Xin "))
        assertFalse(check("Hôm nay trời "))
        assertFalse(check("Chào, "))
        assertFalse(check("Một; "))
        assertFalse(check("Ví dụ: "))
    }

    @Test
    fun testCapWordsAndCapCharactersFlags() {
        assertTrue(check("nguyễn ", capWords = true))
        assertTrue(check("nguyễn-", capWords = true))
        assertTrue(check("a/b/", capWords = true))
        assertFalse(check("nguyễn", capWords = true))
        assertFalse(check("an", capWords = true))

        assertTrue(check("ABC", capChars = true))
        assertTrue(check("a", capChars = true))
        assertTrue(check("hello ", capChars = true))
    }

    @Test
    fun testDisabledOrDisallowedEditor() {
        assertFalse(check("", enabled = false))
        assertFalse(check("Xin chào. ", enabled = false))
        assertFalse(check("\n", enabled = false))
        assertFalse(check("abc", enabled = false, capChars = true))

        assertFalse(check("", allowed = false))
        assertFalse(check("Xin chào. ", allowed = false))
        assertFalse(check("\n", allowed = false))
        assertFalse(check("abc", allowed = false, capChars = true))
        assertFalse(check("nguyễn ", allowed = false, capWords = true))
    }
}
