package com.steadykey.vn.telex

/**
 * Dự đoán ký tự tiếng Việt kế tiếp (100% offline, thuần Kotlin, không phụ thuộc Android SDK)
 * để hỗ trợ riêng cho chế độ Parkinson:
 * 1. Dynamic Hit-Target (mở rộng biên chạm mềm ~20% theo xác suất ký tự kế tiếp kiểu Venn/Swoosh).
 * 2. Tự động chuyển nửa bàn phím Left / Right trên bố cục Half-QWERTY.
 *
 * Nguồn luật: cấu trúc âm tiết tiếng Việt chuẩn (phụ âm đầu, nguyên âm/vần, phụ âm cuối) và
 * quy tắc bỏ dấu Telex (s/f/r/x/j/w/d/a/e/o).
 */
object VietnameseNextCharPredictor {

    enum class KeyboardHalf {
        LEFT,
        RIGHT
    }

    val LEFT_HALF_LETTERS = setOf('q', 'w', 'e', 'r', 't', 'a', 's', 'd', 'f', 'g', 'z', 'x', 'c', 'v')
    val RIGHT_HALF_LETTERS = setOf('y', 'u', 'i', 'o', 'p', 'h', 'j', 'k', 'l', 'b', 'n', 'm')

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')
    private val TONED_OR_BASE_VOWELS = setOf(
        'a', 'ă', 'â', 'e', 'ê', 'i', 'o', 'ô', 'ơ', 'u', 'ư', 'y',
        'à', 'á', 'ả', 'ã', 'ạ', 'ằ', 'ắ', 'ẳ', 'ẵ', 'ặ', 'ầ', 'ấ', 'ẩ', 'ẫ', 'ậ',
        'è', 'é', 'ẻ', 'ẽ', 'ẹ', 'ề', 'ế', 'ể', 'ễ', 'ệ',
        'ì', 'í', 'ỉ', 'ĩ', 'ị',
        'ò', 'ó', 'ỏ', 'õ', 'ọ', 'ồ', 'ố', 'ổ', 'ỗ', 'ộ', 'ờ', 'ớ', 'ở', 'ỡ', 'ợ',
        'ù', 'ú', 'ủ', 'ũ', 'ụ', 'ừ', 'ứ', 'ử', 'ữ', 'ự',
        'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ'
    )

    // Tần suất chữ cái đầu từ phổ biến trong tiếng Việt.
    private val WORD_START_WEIGHTS: Map<Char, Float> = mapOf(
        'c' to 0.92f, 't' to 1.00f, 'n' to 0.88f, 'm' to 0.80f, 'h' to 0.78f,
        'k' to 0.72f, 'b' to 0.76f, 'd' to 0.86f, 'l' to 0.74f, 'v' to 0.68f,
        'g' to 0.64f, 's' to 0.62f, 'p' to 0.56f, 'r' to 0.45f, 'x' to 0.44f,
        'a' to 0.52f, 'e' to 0.42f, 'o' to 0.45f, 'u' to 0.40f, 'i' to 0.35f, 'y' to 0.25f
    )

    // Xác suất sau phụ âm đầu / cụm phụ âm đầu tiếng Việt.
    private val ONSET_FOLLOW_MAP: Map<String, Map<Char, Float>> = mapOf(
        "ngh" to vowelMap(i = 1.0f, e = 0.92f, a = 0.1f),
        "ng" to vowelMap(u = 0.95f, o = 0.95f, a = 0.90f, h = 0.75f, i = 0.65f, e = 0.55f),
        "nh" to vowelMap(a = 1.0f, i = 0.92f, u = 0.85f, o = 0.80f, e = 0.75f),
        "ch" to vowelMap(o = 0.95f, a = 0.95f, i = 0.90f, u = 0.85f, e = 0.78f),
        "kh" to vowelMap(o = 1.0f, a = 0.92f, i = 0.88f, u = 0.82f, e = 0.75f),
        "ph" to vowelMap(a = 0.95f, o = 0.92f, u = 0.90f, i = 0.85f, e = 0.70f),
        "th" to vowelMap(a = 1.0f, i = 0.95f, u = 0.90f, o = 0.88f, e = 0.85f),
        "tr" to vowelMap(a = 0.96f, o = 0.95f, u = 0.92f, i = 0.88f, e = 0.80f),
        "gh" to vowelMap(i = 1.0f, e = 0.95f),
        "gi" to vowelMap(a = 1.0f, o = 0.90f, u = 0.88f, e = 0.80f),
        "qu" to vowelMap(a = 1.0f, y = 0.88f, o = 0.82f, e = 0.80f, i = 0.65f),
        "c" to mapOf('h' to 0.95f, 'a' to 0.96f, 'o' to 0.92f, 'u' to 0.88f),
        "g" to mapOf('i' to 0.90f, 'h' to 0.72f, 'a' to 0.85f, 'o' to 0.82f, 'u' to 0.78f),
        "k" to mapOf('h' to 0.95f, 'i' to 0.92f, 'e' to 0.88f, 'y' to 0.50f),
        "n" to mapOf('g' to 0.95f, 'h' to 0.95f, 'a' to 0.90f, 'o' to 0.86f, 'u' to 0.86f, 'e' to 0.76f, 'i' to 0.72f),
        "p" to mapOf('h' to 0.98f, 'a' to 0.45f, 'o' to 0.40f),
        "t" to mapOf('h' to 0.96f, 'r' to 0.92f, 'a' to 0.92f, 'o' to 0.88f, 'u' to 0.85f, 'i' to 0.84f, 'e' to 0.75f),
        "d" to mapOf('d' to 0.82f, 'a' to 0.92f, 'u' to 0.88f, 'o' to 0.85f, 'i' to 0.82f, 'e' to 0.78f),
        "đ" to vowelMap(a = 0.95f, u = 0.92f, o = 0.90f, i = 0.88f, e = 0.82f),
        "b" to vowelMap(a = 1.0f, o = 0.92f, u = 0.88f, i = 0.86f, e = 0.82f),
        "m" to vowelMap(a = 1.0f, o = 0.92f, u = 0.88f, i = 0.85f, e = 0.80f),
        "l" to vowelMap(a = 1.0f, o = 0.90f, u = 0.86f, i = 0.84f, e = 0.82f),
        "v" to vowelMap(a = 0.95f, i = 0.96f, o = 0.86f, u = 0.80f, e = 0.80f),
        "h" to vowelMap(a = 0.96f, o = 0.96f, u = 0.85f, i = 0.82f, e = 0.78f),
        "r" to vowelMap(a = 0.96f, o = 0.90f, u = 0.85f, i = 0.80f, e = 0.75f),
        "s" to vowelMap(a = 0.96f, o = 0.92f, u = 0.85f, i = 0.80f, e = 0.75f),
        "x" to vowelMap(a = 0.95f, i = 0.94f, u = 0.88f, o = 0.84f, e = 0.80f),
        "q" to mapOf('u' to 1.0f)
    )

    // Phụ âm cuối phổ biến sau nguyên âm tiếng Việt.
    private val CODA_WEIGHTS: Map<Char, Float> = mapOf(
        'n' to 0.96f, 'g' to 0.80f, 'c' to 0.78f, 't' to 0.82f,
        'm' to 0.74f, 'p' to 0.56f, 'h' to 0.72f
    )

    private val TELEX_TONE_WEIGHTS: Map<Char, Float> = mapOf(
        's' to 0.62f, 'f' to 0.58f, 'r' to 0.44f, 'j' to 0.50f, 'x' to 0.34f
    )

    private fun vowelMap(
        a: Float = 0f,
        e: Float = 0f,
        i: Float = 0f,
        o: Float = 0f,
        u: Float = 0f,
        y: Float = 0f,
        h: Float = 0f
    ): Map<Char, Float> = buildMap {
        if (a > 0f) put('a', a)
        if (e > 0f) put('e', e)
        if (i > 0f) put('i', i)
        if (o > 0f) put('o', o)
        if (u > 0f) put('u', u)
        if (y > 0f) put('y', y)
        if (h > 0f) put('h', h)
    }

    /**
     * Trả về bản đồ trọng số [0f..1f] cho các ký tự chữ cái có khả năng được gõ tiếp theo.
     */
    fun predictCharWeights(
        currentSyllable: String,
        telexEnabled: Boolean = true
    ): Map<Char, Float> {
        val raw = currentSyllable.lowercase().trim()
        if (raw.isEmpty()) return WORD_START_WEIGHTS

        val scores = mutableMapOf<Char, Float>()
        fun boost(ch: Char, w: Float) {
            val prev = scores[ch] ?: 0f
            if (w > prev) scores[ch] = w.coerceIn(0f, 1f)
        }

        val lastChar = raw.last()
        val hasVowel = raw.any { it in TONED_OR_BASE_VOWELS }

        // 1. Đang ở phụ âm đầu (chưa có nguyên âm).
        if (!hasVowel) {
            val key3 = if (raw.length >= 3) raw.takeLast(3) else ""
            val key2 = if (raw.length >= 2) raw.takeLast(2) else ""
            val onsetMap = ONSET_FOLLOW_MAP[key3]
                ?: ONSET_FOLLOW_MAP[key2]
                ?: ONSET_FOLLOW_MAP[lastChar.toString()]
            if (onsetMap != null) {
                for ((ch, w) in onsetMap) {
                    if (!telexEnabled && ch == 'd' && lastChar == 'd') continue
                    boost(ch, w)
                }
            } else {
                for ((ch, w) in vowelMap(a = 0.9f, e = 0.8f, i = 0.8f, o = 0.85f, u = 0.82f)) {
                    boost(ch, w)
                }
            }
            return scores
        }

        // 2. Đã có nguyên âm: gợi ý phụ âm cuối, nguyên âm đôi/ba, hoặc phím dấu Telex.
        val endsWithVowel = lastChar in TONED_OR_BASE_VOWELS
        val endsWithCodaStart = lastChar == 'n' || lastChar == 'c'
        if (endsWithVowel) {
            for ((ch, w) in CODA_WEIGHTS) boost(ch, w)
            when (lastChar) {
                'a', 'ă', 'â' -> { boost('i', 0.72f); boost('o', 0.68f); boost('u', 0.72f); boost('y', 0.60f) }
                'o', 'ô', 'ơ' -> { boost('i', 0.78f); boost('a', 0.72f); boost('e', 0.60f); boost('o', 0.48f) }
                'u', 'ư' -> { boost('o', 0.82f); boost('a', 0.76f); boost('i', 0.68f); boost('y', 0.64f) }
                'i' -> { boost('e', 0.80f); boost('a', 0.66f); boost('u', 0.56f) }
                'e', 'ê' -> { boost('o', 0.62f); boost('u', 0.68f) }
            }
            if (telexEnabled) {
                when (lastChar) {
                    'a' -> { boost('a', 0.62f); boost('w', 0.60f) }
                    'e' -> boost('e', 0.62f)
                    'o' -> { boost('o', 0.62f); boost('w', 0.64f) }
                    'u' -> boost('w', 0.68f)
                }
            }
        } else if (endsWithCodaStart) {
            boost('g', 0.88f)
            boost('h', 0.88f)
        }

        // Bổ sung xác suất phím dấu thanh Telex nếu âm tiết chưa có dấu thanh.
        if (telexEnabled && !hasVietnameseTone(raw)) {
            for ((ch, w) in TELEX_TONE_WEIGHTS) {
                boost(ch, w)
            }
        }

        return scores
    }

    /**
     * Dự đoán nửa bàn phím (LEFT / RIGHT) có xác suất cao nhất cho chữ cái kế tiếp.
     * Chỉ trả về nửa thắng cuộc khi có độ chênh lệch rõ ràng; trả về `null` nếu quá cân bằng
     * để tránh bàn phím tự nhảy qua lại gây rối mắt cho người Parkinson.
     */
    fun predictPreferredHalf(
        currentSyllable: String,
        telexEnabled: Boolean = true,
        minConfidenceRatio: Float = 0.57f
    ): KeyboardHalf? {
        val weights = predictCharWeights(currentSyllable, telexEnabled)
        if (weights.isEmpty()) return null

        var leftScore = 0f
        var rightScore = 0f
        for ((ch, w) in weights) {
            if (ch in LEFT_HALF_LETTERS) leftScore += w
            if (ch in RIGHT_HALF_LETTERS) rightScore += w
        }
        val total = leftScore + rightScore
        if (total <= 0.001f) return null

        val leftRatio = leftScore / total
        val rightRatio = rightScore / total
        return when {
            leftRatio >= minConfidenceRatio -> KeyboardHalf.LEFT
            rightRatio >= minConfidenceRatio -> KeyboardHalf.RIGHT
            else -> null
        }
    }

    /**
     * Trích xuất âm tiết hiện tại (từ sau khoảng trắng/dấu câu gần nhất) để dự đoán.
     */
    fun extractCurrentSyllable(text: CharSequence?): String {
        if (text.isNullOrEmpty()) return ""
        var end = text.length
        var start = end
        while (start > 0) {
            val ch = text[start - 1]
            if (ch.isLetter()) {
                start--
            } else {
                break
            }
        }
        return if (start < end) text.subSequence(start, end).toString() else ""
    }

    private fun hasVietnameseTone(syllable: String): Boolean {
        for (ch in syllable) {
            if (ch in TONE_BEARING_CHARS) return true
        }
        return false
    }

    private val TONE_BEARING_CHARS = setOf(
        'à', 'á', 'ả', 'ã', 'ạ',
        'ằ', 'ắ', 'ẳ', 'ẵ', 'ặ',
        'ầ', 'ấ', 'ẩ', 'ẫ', 'ậ',
        'è', 'é', 'ẻ', 'ẽ', 'ẹ',
        'ề', 'ế', 'ể', 'ễ', 'ệ',
        'ì', 'í', 'ỉ', 'ĩ', 'ị',
        'ò', 'ó', 'ỏ', 'õ', 'ọ',
        'ồ', 'ố', 'ổ', 'ỗ', 'ộ',
        'ờ', 'ớ', 'ở', 'ỡ', 'ợ',
        'ù', 'ú', 'ủ', 'ũ', 'ụ',
        'ừ', 'ứ', 'ử', 'ữ', 'ự',
        'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ'
    )
}
