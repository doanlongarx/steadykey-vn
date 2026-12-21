package com.steadykey.vn.telex

/**
 * Bộ quyết định tự động viết hoa thuần Kotlin (không phụ thuộc Android SDK để test trực tiếp trên JVM).
 *
 * Quy tắc giống bàn phím thông thường (Gboard / Android IME chuẩn):
 * - Đầu ô nhập (rỗng hoặc chỉ toàn khoảng trắng).
 * - Đầu dòng mới (sau '\n' hoặc '\r').
 * - Sau dấu kết thúc câu ('.', '?', '!', '…') kèm ít nhất 1 khoảng trắng phía sau
 *   (tùy chọn bỏ qua dấu đóng ngoặc/ngoặc kép như `." `, `?) `, `!" `).
 * - Không tự viết hoa ngay sau dấu chấm khi chưa có khoảng trắng để giữ nguyên URL (`google.com`),
 *   số thập phân (`3.14`), số phiên bản (`v0.2.6`).
 * - Hỗ trợ cờ `CAP_WORDS` (viết hoa đầu mỗi từ) và `CAP_CHARACTERS` (viết hoa toàn bộ).
 */
object AutoCapitalizer {

    private val SENTENCE_ENDERS = setOf('.', '?', '!', '…')
    private val CLOSING_PUNCTUATION = setOf('"', '\'', '”', '’', ')', ']', '}', '»')
    private val WORD_START_DELIMITERS = setOf('-', '/', '(', '"', '“', '‘')

    fun shouldCapitalize(
        textBeforeCursor: CharSequence?,
        autoCapEnabled: Boolean,
        isCapAllowedForEditor: Boolean,
        isCapWords: Boolean = false,
        isCapCharacters: Boolean = false
    ): Boolean {
        if (!autoCapEnabled || !isCapAllowedForEditor) return false
        if (isCapCharacters) return true
        if (textBeforeCursor.isNullOrEmpty()) return true

        val lastChar = textBeforeCursor[textBeforeCursor.length - 1]
        if (isCapWords && (lastChar.isWhitespace() || lastChar in WORD_START_DELIMITERS)) {
            return true
        }

        var index = textBeforeCursor.length - 1
        while (index >= 0 && isHorizontalWhitespace(textBeforeCursor[index])) {
            index--
        }

        // Chỉ toàn khoảng trắng từ đầu ô nhập.
        if (index < 0) return true

        val ch = textBeforeCursor[index]
        if (ch == '\n' || ch == '\r') return true

        val hadTrailingSpace = index < textBeforeCursor.length - 1
        if (!hadTrailingSpace) return false

        // Bỏ qua các ký tự đóng ngoặc/ngoặc kép sau dấu kết câu: ."  ?"  !"  .)  ?]
        while (index >= 0 && textBeforeCursor[index] in CLOSING_PUNCTUATION) {
            index--
        }
        return index >= 0 && textBeforeCursor[index] in SENTENCE_ENDERS
    }

    private fun isHorizontalWhitespace(ch: Char): Boolean {
        return ch == ' ' || ch == '\t' || ch == '\u00A0'
    }
}
