package com.steadykey.vn.telex

/**
 * 5 dấu thanh tiếng Việt và trạng thái không dấu.
 */
enum class ToneMark {
    NONE,
    ACUTE, // sắc (s)
    GRAVE, // huyền (f)
    HOOK,  // hỏi (r)
    TILDE, // ngã (x)
    DOT    // nặng (j)
}

/**
 * Dấu phụ nguyên âm tiếng Việt.
 */
enum class VowelModifier {
    NONE,
    CIRCUMFLEX, // mũ: â, ê, ô (aa, ee, oo)
    BREVE,      // trăng: ă (aw)
    HORN        // móc: ơ, ư (ow, uw, w)
}

/**
 * Kết quả sau khi xử lý 1 ký tự qua [VietnameseTelexEngine].
 *
 * @property composingText Chuỗi đang soạn thảo (cần cập nhật qua setComposingText).
 * @property committedText Chuỗi đã chốt (cần gửi qua commitText nếu không rỗng).
 * @property consumedAsModifier True nếu phím vừa gõ được dùng để thêm/bỏ dấu.
 */
data class TelexResult(
    val composingText: String,
    val committedText: String = "",
    val consumedAsModifier: Boolean = false
)
