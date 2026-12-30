package com.steadykey.vn.telex

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class InputConnectionBridgeTest {

    private class FakeEditor(
        initialText: String = "",
        var returnNullForSelectedText: Boolean = false
    ) {
        val text = StringBuilder(initialText)
        var selStart: Int = initialText.length
        var selEnd: Int = initialText.length
        var composingStart: Int = -1
        var composingEnd: Int = -1
        var sentKeyEvents: Int = 0

        fun select(start: Int, end: Int) {
            selStart = start.coerceIn(0, text.length)
            selEnd = end.coerceIn(0, text.length)
        }

        fun selectAll() {
            selStart = 0
            selEnd = text.length
        }

        fun asInputConnection(): InputConnection {
            return Proxy.newProxyInstance(
                InputConnection::class.java.classLoader,
                arrayOf(InputConnection::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "getSelectedText" -> {
                        if (returnNullForSelectedText) {
                            null
                        } else {
                            val a = minOf(selStart, selEnd)
                            val b = maxOf(selStart, selEnd)
                            if (a == b) null else text.substring(a, b)
                        }
                    }

                    "getTextBeforeCursor" -> {
                        val n = (args?.get(0) as? Int) ?: 0
                        val start = minOf(selStart, selEnd)
                        val from = (start - n).coerceAtLeast(0)
                        text.substring(from, start)
                    }

                    "finishComposingText" -> {
                        composingStart = -1
                        composingEnd = -1
                        true
                    }

                    "commitText" -> {
                        val replacement = (args?.get(0) as? CharSequence)?.toString() ?: ""
                        replaceActiveRange(replacement, setComposing = false)
                        true
                    }

                    "setComposingText" -> {
                        val replacement = (args?.get(0) as? CharSequence)?.toString() ?: ""
                        replaceActiveRange(replacement, setComposing = true)
                        true
                    }

                    "deleteSurroundingText" -> {
                        val beforeLen = (args?.get(0) as? Int) ?: 0
                        val afterLen = (args?.get(1) as? Int) ?: 0
                        // Theo chuẩn AOSP BaseInputConnection: deleteSurroundingText CHỈ xóa quanh selection,
                        // KHÔNG xóa vùng văn bản đang được chọn.
                        var a = minOf(selStart, selEnd)
                        var b = maxOf(selStart, selEnd)
                        if (afterLen > 0) {
                            val delEnd = (b + afterLen).coerceAtMost(text.length)
                            text.delete(b, delEnd)
                        }
                        if (beforeLen > 0) {
                            val delStart = (a - beforeLen).coerceAtLeast(0)
                            val removed = a - delStart
                            text.delete(delStart, a)
                            a -= removed
                            b -= removed
                        }
                        selStart = a
                        selEnd = b
                        true
                    }

                    "sendKeyEvent" -> {
                        sentKeyEvents++
                        // Mô phỏng Android xử lý KEYCODE_DEL khi nhận cặp key event (xóa khi action đầu tiên / UP).
                        if (sentKeyEvents % 2 == 1) {
                            val a = minOf(selStart, selEnd)
                            val b = maxOf(selStart, selEnd)
                            if (a != b) {
                                text.delete(a, b)
                                selStart = a
                                selEnd = a
                            } else if (a > 0) {
                                text.delete(a - 1, a)
                                selStart = a - 1
                                selEnd = a - 1
                            }
                        }
                        true
                    }

                    "beginBatchEdit", "endBatchEdit" -> true
                    else -> when (method.returnType) {
                        Boolean::class.javaPrimitiveType -> false
                        Int::class.javaPrimitiveType -> 0
                        else -> null
                    }
                }
            } as InputConnection
        }

        private fun replaceActiveRange(replacement: String, setComposing: Boolean) {
            // Mô phỏng chính xác BaseInputConnection.replaceText:
            // nếu composing span còn tồn tại thì thay composing span; ngược lại thay vùng selection.
            val a: Int
            val b: Int
            if (composingStart >= 0 && composingEnd >= 0) {
                a = minOf(composingStart, composingEnd)
                b = maxOf(composingStart, composingEnd)
            } else {
                a = minOf(selStart, selEnd)
                b = maxOf(selStart, selEnd)
            }
            text.replace(a, b, replacement)
            val newEnd = a + replacement.length
            selStart = newEnd
            selEnd = newEnd
            if (setComposing && replacement.isNotEmpty()) {
                composingStart = a
                composingEnd = newEnd
            } else {
                composingStart = -1
                composingEnd = -1
            }
        }
    }

    @Test
    fun backspaceDeletesEntireSelectAllText() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Xin chào tất cả mọi người")
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        editor.selectAll()
        bridge.onSelectionChanged(ic, 0, editor.text.length, -1, -1)

        bridge.backspace(ic)
        assertEquals("", editor.text.toString())
        assertEquals(0, editor.selStart)
        assertEquals(0, editor.selEnd)
    }

    @Test
    fun backspaceDeletesSelectAllEvenWhileComposingSingleWord() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor()
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        for (ch in "xin") {
            bridge.commitCharacter(ic, ch)
        }
        assertEquals("xin", editor.text.toString())
        assertTrue(engine.hasComposing())

        // Người dùng bấm "Chọn tất cả" đúng trên từ đang composing (0..3 nằm trùng candidates 0..3).
        editor.selectAll()
        bridge.onSelectionChanged(ic, 0, 3, 0, 3)

        assertFalse(engine.hasComposing())
        bridge.backspace(ic)
        assertEquals("", editor.text.toString())
    }

    @Test
    fun backspaceDeletesSelectAllEvenIfAppMissedOnSelectionChangedWhileComposing() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Xin chào ")
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        for (ch in "banj") {
            bridge.commitCharacter(ic, ch)
        }
        assertEquals("Xin chào bạn", editor.text.toString())
        assertTrue(engine.hasComposing())

        // Giả lập app bôi đen tất cả nhưng không gửi onUpdateSelection trước khi user nhấn Xóa.
        editor.selectAll()
        bridge.backspace(ic)

        assertEquals("", editor.text.toString())
        assertFalse(engine.hasComposing())
    }

    @Test
    fun backspaceDeletesSelectedMiddleRangeOnly() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Tôi đang gõ thử")
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        // Bôi đen chữ "đang " (index 4..9).
        editor.select(4, 9)
        bridge.onSelectionChanged(ic, 4, 9, -1, -1)

        bridge.backspace(ic)
        assertEquals("Tôi gõ thử", editor.text.toString())
    }

    @Test
    fun backspaceDeletesPreSelectedTextFromEditorInfo() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("https://example.com")
        editor.selectAll()
        val ic = editor.asInputConnection()

        bridge.onEditorStarted(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            telexEnabled = true,
            toneStyle = TelexToneStyle.MODERN,
            initialSelStart = 0,
            initialSelEnd = editor.text.length
        )

        bridge.backspace(ic)
        assertEquals("", editor.text.toString())
    }

    @Test
    fun backspaceFallsBackToKeyEventDelWhenGetSelectedTextReturnsNull() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Văn bản trong WebView", returnNullForSelectedText = true)
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        editor.selectAll()
        bridge.onSelectionChanged(ic, 0, editor.text.length, -1, -1)

        bridge.backspace(ic)
        assertEquals("", editor.text.toString())
        assertEquals(2, editor.sentKeyEvents)
    }

    @Test
    fun deletePreviousWordDeletesSelectedTextFirst() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Một hai ba bốn")
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        editor.selectAll()
        bridge.onSelectionChanged(ic, 0, editor.text.length, -1, -1)

        bridge.deletePreviousWord(ic)
        assertEquals("", editor.text.toString())
    }

    @Test
    fun backspaceStillDeletesSingleCharOrSurrogatePairWhenNothingSelected() {
        val engine = VietnameseTelexEngine()
        val bridge = InputConnectionBridge(engine)
        val editor = FakeEditor("Hi 😀")
        val ic = editor.asInputConnection()
        bridge.onEditorStarted(InputType.TYPE_CLASS_TEXT, telexEnabled = true, toneStyle = TelexToneStyle.MODERN)

        bridge.backspace(ic)
        assertEquals("Hi ", editor.text.toString())

        bridge.backspace(ic)
        assertEquals("Hi", editor.text.toString())
    }
}
