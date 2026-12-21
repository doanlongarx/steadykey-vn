package com.steadykey.vn.telex

/**
 * Bộ gõ Tiếng Việt Telex thuần Kotlin, không phụ thuộc Android SDK.
 *
 * Hỗ trợ đầy đủ:
 * - Dấu kép: aa -> â, ee -> ê, oo -> ô, dd -> đ, aw -> ă, ow -> ơ, uw -> ư, uow -> ươ, w -> ư.
 * - Dấu thanh: s (sắc), f (huyền), r (hỏi), x (ngã), j (nặng), z (xóa dấu thanh).
 * - Tùy chọn kiểu đặt dấu thanh: [TelexToneStyle.MODERN] (hòa, thúy) và [TelexToneStyle.CLASSIC] (hoà, thuý).
 * - Hoàn tác dấu khi gõ lặp: ddd -> dd, aaa -> aa, eee -> ee, ooo -> oo, aww -> aw, ww -> w, ass -> as...
 * - Nhận trực tiếp ký tự tiếng Việt có dấu (đ, â, ê, ô, ă, ơ, ư) từ hàng phím phụ hoặc nhấn giữ.
 */
class VietnameseTelexEngine(
    var toneStyle: TelexToneStyle = TelexToneStyle.MODERN,
    var enabled: Boolean = true
) {

    private data class SyllableChar(
        val base: Char,
        var vowelMod: VowelModifier = VowelModifier.NONE,
        var tone: ToneMark = ToneMark.NONE,
        var isDStroke: Boolean = false,
        val isUpper: Boolean = false,
        var fromStandaloneW: Boolean = false
    ) {
        fun isVowel(): Boolean = base in BASE_VOWELS
        fun isLiteralChar(ch: Char): Boolean = base == ch && vowelMod == VowelModifier.NONE && !isDStroke
    }

    private data class SyllableParts(
        val vowelStart: Int,
        val vowelEndExclusive: Int,
        val onset: String,
        val coda: String,
        val isValidForTelex: Boolean
    )

    private val buffer = mutableListOf<SyllableChar>()
    private var undoneDStroke = false
    private val undoneVowelModKeys = mutableSetOf<Char>()
    private var undoneToneKey: Char? = null

    fun hasComposing(): Boolean = buffer.isNotEmpty()

    fun currentText(): String {
        if (buffer.isEmpty()) return ""
        val sb = StringBuilder(buffer.size)
        for (item in buffer) {
            sb.append(renderChar(item))
        }
        return sb.toString()
    }

    fun reset() {
        buffer.clear()
        undoneDStroke = false
        undoneVowelModKeys.clear()
        undoneToneKey = null
    }

    fun commit(): String {
        val text = currentText()
        reset()
        return text
    }

    fun backspace(): String {
        if (buffer.isEmpty()) return ""
        buffer.removeAt(buffer.lastIndex)
        if (buffer.isEmpty()) {
            reset()
            return ""
        }
        val parts = analyzeSyllable()
        if (parts.isValidForTelex && parts.vowelStart >= 0) {
            val existingTone = currentSyllableTone()
            if (existingTone != ToneMark.NONE) {
                reapplyTone(parts, existingTone)
            }
        }
        return currentText()
    }

    fun inputChar(ch: Char): TelexResult {
        if (!enabled) {
            val existing = commit()
            return TelexResult(composingText = "", committedText = existing + ch)
        }

        val decomposedDirect = DECOMPOSE_MAP[ch]
        if (decomposedDirect != null) {
            val isUpper = ch.isUpperCase()
            if (decomposedDirect.isDStroke) {
                // Nếu đã có nguyên âm hoặc phụ âm trước đó, ký tự đ bắt đầu từ mới.
                if (buffer.isNotEmpty() && analyzeSyllable().vowelStart >= 0) {
                    val committed = commit()
                    buffer.add(
                        SyllableChar(
                            base = 'd',
                            isDStroke = true,
                            isUpper = isUpper
                        )
                    )
                    return TelexResult(composingText = currentText(), committedText = committed)
                }
            }
            buffer.add(
                SyllableChar(
                    base = decomposedDirect.base,
                    vowelMod = decomposedDirect.vowelMod,
                    tone = decomposedDirect.tone,
                    isDStroke = decomposedDirect.isDStroke,
                    isUpper = isUpper
                )
            )
            val parts = analyzeSyllable()
            if (parts.isValidForTelex && parts.vowelStart >= 0) {
                val toneToKeep = if (decomposedDirect.tone != ToneMark.NONE) {
                    decomposedDirect.tone
                } else {
                    currentSyllableTone()
                }
                if (toneToKeep != ToneMark.NONE) {
                    reapplyTone(parts, toneToKeep)
                }
            }
            return TelexResult(composingText = currentText(), consumedAsModifier = false)
        }

        if (ch !in 'a'..'z' && ch !in 'A'..'Z') {
            val committed = commit() + ch
            return TelexResult(composingText = "", committedText = committed)
        }

        val lower = ch.lowercaseChar()
        val isUpper = ch.isUpperCase()

        if (lower == 'd' && tryApplyOrUndoDStroke(ch)) {
            return TelexResult(composingText = currentText(), consumedAsModifier = true)
        }

        if ((lower == 'a' || lower == 'e' || lower == 'o') && tryApplyOrUndoCircumflex(lower, isUpper)) {
            return TelexResult(composingText = currentText(), consumedAsModifier = true)
        }

        if (lower == 'w' && tryApplyOrUndoW(ch, isUpper)) {
            return TelexResult(composingText = currentText(), consumedAsModifier = true)
        }

        val toneKey = TONE_KEY_MAP[lower]
        if (toneKey != null && tryApplyOrUndoTone(lower, toneKey, isUpper)) {
            return TelexResult(composingText = currentText(), consumedAsModifier = true)
        }

        if (lower == 'z' && tryRemoveTone()) {
            return TelexResult(composingText = currentText(), consumedAsModifier = true)
        }

        // Thêm ký tự thường vào buffer.
        buffer.add(SyllableChar(base = lower, isUpper = isUpper))

        // Nếu đang là "huơ" / "thuơ" và người dùng gõ thêm âm cuối (hoặc nguyên âm cuối), tự nâng u -> ư.
        upgradeHuoToUowIfNeeded()

        // Nếu âm tiết vẫn hợp lệ và đang có dấu thanh, đặt lại vị trí dấu thanh đúng quy tắc.
        val parts = analyzeSyllable()
        if (parts.isValidForTelex && parts.vowelStart >= 0) {
            val tone = currentSyllableTone()
            if (tone != ToneMark.NONE) {
                reapplyTone(parts, tone)
            }
        }

        return TelexResult(composingText = currentText(), consumedAsModifier = false)
    }

    private fun tryApplyOrUndoDStroke(inputChar: Char): Boolean {
        if (undoneDStroke || buffer.isEmpty()) return false
        val first = buffer[0]
        if (first.base != 'd') return false

        val parts = analyzeSyllable()
        val isBareD = buffer.size == 1
        val isValidSyllable = parts.isValidForTelex && parts.vowelStart > 0 && parts.coda in VALID_CODAS
        if (!isBareD && !isValidSyllable) return false

        if (!first.isDStroke) {
            first.isDStroke = true
        } else {
            first.isDStroke = false
            undoneDStroke = true
            buffer.add(SyllableChar(base = inputChar.lowercaseChar(), isUpper = inputChar.isUpperCase()))
            val updatedParts = analyzeSyllable()
            val tone = currentSyllableTone()
            if (updatedParts.isValidForTelex && updatedParts.vowelStart >= 0 && tone != ToneMark.NONE) {
                reapplyTone(updatedParts, tone)
            }
        }
        return true
    }

    private fun tryApplyOrUndoCircumflex(targetBase: Char, isUpper: Boolean): Boolean {
        if (targetBase in undoneVowelModKeys || buffer.isEmpty()) return false
        val parts = analyzeSyllable()
        if (!parts.isValidForTelex || parts.vowelStart < 0) return false
        if (parts.coda.isNotEmpty() && parts.coda !in VALID_CODAS) return false

        val activeIndices = activeVowelIndices(parts)
        var targetIdx = -1
        for (i in activeIndices.lastIndex downTo 0) {
            val idx = activeIndices[i]
            if (buffer[idx].base == targetBase) {
                targetIdx = idx
                break
            }
        }
        if (targetIdx == -1) return false

        val target = buffer[targetIdx]
        when (target.vowelMod) {
            VowelModifier.NONE -> {
                target.vowelMod = VowelModifier.CIRCUMFLEX
                val tone = currentSyllableTone()
                if (tone != ToneMark.NONE) {
                    reapplyTone(parts, tone)
                }
                return true
            }
            VowelModifier.CIRCUMFLEX -> {
                target.vowelMod = VowelModifier.NONE
                undoneVowelModKeys.add(targetBase)
                buffer.add(SyllableChar(base = targetBase, isUpper = isUpper))
                val updatedParts = analyzeSyllable()
                val tone = currentSyllableTone()
                if (updatedParts.isValidForTelex && updatedParts.vowelStart >= 0 && tone != ToneMark.NONE) {
                    reapplyTone(updatedParts, tone)
                }
                return true
            }
            else -> return false
        }
    }

    private fun tryApplyOrUndoW(inputChar: Char, isUpper: Boolean): Boolean {
        if ('w' in undoneVowelModKeys) return false

        if (buffer.isEmpty()) {
            buffer.add(
                SyllableChar(
                    base = 'u',
                    vowelMod = VowelModifier.HORN,
                    isUpper = isUpper,
                    fromStandaloneW = true
                )
            )
            return true
        }

        val parts = analyzeSyllable()
        if (!parts.isValidForTelex) return false

        // Chưa có nguyên âm (chỉ có phụ âm đầu: t + w -> tư).
        if (parts.vowelStart < 0) {
            if (!isValidOnset(parts.onset)) return false
            buffer.add(
                SyllableChar(
                    base = 'u',
                    vowelMod = VowelModifier.HORN,
                    isUpper = isUpper,
                    fromStandaloneW = true
                )
            )
            return true
        }

        if (parts.coda.isNotEmpty() && parts.coda !in VALID_CODAS) return false

        val activeIndices = activeVowelIndices(parts)
        if (activeIndices.isEmpty()) return false

        // Trường hợp đặc biệt: cặp nguyên âm "uo" (không phải sau phụ âm đầu "qu").
        val uoIndex = findUoPairStart(activeIndices)
        if (uoIndex != -1) {
            val uChar = buffer[uoIndex]
            val oChar = buffer[uoIndex + 1]
            if (uChar.vowelMod == VowelModifier.HORN || oChar.vowelMod == VowelModifier.HORN) {
                uChar.vowelMod = VowelModifier.NONE
                oChar.vowelMod = VowelModifier.NONE
                undoneVowelModKeys.add('w')
                buffer.add(SyllableChar(base = 'w', isUpper = isUpper))
                val updatedParts = analyzeSyllable()
                val tone = currentSyllableTone()
                if (updatedParts.isValidForTelex && updatedParts.vowelStart >= 0 && tone != ToneMark.NONE) {
                    reapplyTone(updatedParts, tone)
                }
                return true
            }

            val isOpenHuoOrThuo = (parts.onset == "h" || parts.onset == "th") &&
                parts.coda.isEmpty() &&
                uoIndex + 2 == buffer.size
            if (isOpenHuoOrThuo) {
                oChar.vowelMod = VowelModifier.HORN
            } else {
                uChar.vowelMod = VowelModifier.HORN
                oChar.vowelMod = VowelModifier.HORN
            }
            val tone = currentSyllableTone()
            if (tone != ToneMark.NONE) {
                reapplyTone(parts, tone)
            }
            return true
        }

        // Trường hợp có một nguyên âm từ w đứng một mình trước đó (w -> ư, tw -> tư): gõ w lần nữa -> hoàn tác.
        val standaloneWIndex = activeIndices.firstOrNull {
            buffer[it].fromStandaloneW && buffer[it].vowelMod == VowelModifier.HORN
        }
        if (standaloneWIndex != null && activeIndices.size == 1 && parts.coda.isEmpty()) {
            val original = buffer[standaloneWIndex]
            buffer[standaloneWIndex] = SyllableChar(base = 'w', isUpper = original.isUpper)
            undoneVowelModKeys.add('w')
            return true
        }

        // Tìm nguyên âm đích trong oa, u, o, a.
        val targetIdx = selectWTargetVowel(activeIndices) ?: return false
        val target = buffer[targetIdx]

        return when (target.base) {
            'a' -> when (target.vowelMod) {
                VowelModifier.NONE -> {
                    target.vowelMod = VowelModifier.BREVE
                    reapplyExistingTone(parts)
                    true
                }
                VowelModifier.BREVE -> {
                    target.vowelMod = VowelModifier.NONE
                    undoneVowelModKeys.add('w')
                    buffer.add(SyllableChar(base = 'w', isUpper = isUpper))
                    true
                }
                else -> false
            }
            'o', 'u' -> when (target.vowelMod) {
                VowelModifier.NONE -> {
                    target.vowelMod = VowelModifier.HORN
                    reapplyExistingTone(parts)
                    true
                }
                VowelModifier.HORN -> {
                    if (target.fromStandaloneW) {
                        buffer[targetIdx] = SyllableChar(base = 'w', isUpper = target.isUpper)
                    } else {
                        target.vowelMod = VowelModifier.NONE
                        buffer.add(SyllableChar(base = 'w', isUpper = isUpper))
                    }
                    undoneVowelModKeys.add('w')
                    true
                }
                else -> false
            }
            else -> false
        }
    }

    private fun tryApplyOrUndoTone(lowerKey: Char, tone: ToneMark, isUpper: Boolean): Boolean {
        if (undoneToneKey == lowerKey || buffer.isEmpty()) return false
        val parts = analyzeSyllable()
        if (!parts.isValidForTelex || parts.vowelStart < 0) return false
        if (parts.coda.isNotEmpty() && parts.coda !in VALID_CODAS) return false

        val currentTone = currentSyllableTone()
        if (currentTone == tone) {
            clearTones()
            undoneToneKey = lowerKey
            buffer.add(SyllableChar(base = lowerKey, isUpper = isUpper))
            return true
        }

        reapplyTone(parts, tone)
        return true
    }

    private fun tryRemoveTone(): Boolean {
        if (buffer.isEmpty()) return false
        val currentTone = currentSyllableTone()
        if (currentTone == ToneMark.NONE) return false
        clearTones()
        return true
    }

    private fun upgradeHuoToUowIfNeeded() {
        val parts = analyzeSyllable()
        if (!parts.isValidForTelex || parts.vowelStart < 0) return
        if (parts.onset != "h" && parts.onset != "th") return
        val activeIndices = activeVowelIndices(parts)
        val uoIndex = findUoPairStart(activeIndices)
        if (uoIndex == -1) return
        val uChar = buffer[uoIndex]
        val oChar = buffer[uoIndex + 1]
        if (uChar.vowelMod == VowelModifier.NONE &&
            oChar.vowelMod == VowelModifier.HORN &&
            (parts.coda.isNotEmpty() || uoIndex + 2 < buffer.size)
        ) {
            uChar.vowelMod = VowelModifier.HORN
        }
    }

    private fun findUoPairStart(activeIndices: List<Int>): Int {
        for (i in 0 until activeIndices.size - 1) {
            val firstIdx = activeIndices[i]
            val secondIdx = activeIndices[i + 1]
            if (secondIdx == firstIdx + 1 &&
                buffer[firstIdx].base == 'u' &&
                buffer[secondIdx].base == 'o'
            ) {
                return firstIdx
            }
        }
        return -1
    }

    private fun selectWTargetVowel(activeIndices: List<Int>): Int? {
        // Trong "oa" (ví dụ: hoặc, xoắn, hoắt) ưu tiên biến 'a' -> 'ă'.
        for (i in 0 until activeIndices.size - 1) {
            val first = buffer[activeIndices[i]]
            val second = buffer[activeIndices[i + 1]]
            if (first.base == 'o' && second.base == 'a' && first.vowelMod == VowelModifier.NONE) {
                return activeIndices[i + 1]
            }
        }

        // Nếu có nguyên âm đã mang móc/trăng (để hỗ trợ hoàn tác aww/oww/uww), ưu tiên chính nó.
        for (idx in activeIndices) {
            val c = buffer[idx]
            if ((c.base == 'u' || c.base == 'o') && c.vowelMod == VowelModifier.HORN) return idx
            if (c.base == 'a' && c.vowelMod == VowelModifier.BREVE) return idx
        }

        // Ưu tiên u (mưa, cưa, gửi, cứu), sau đó o (chơi, mới), cuối cùng a (trăng, năm).
        for (idx in activeIndices) {
            if (buffer[idx].base == 'u' && buffer[idx].vowelMod == VowelModifier.NONE) return idx
        }
        for (idx in activeIndices) {
            if (buffer[idx].base == 'o' && buffer[idx].vowelMod == VowelModifier.NONE) return idx
        }
        for (idx in activeIndices) {
            if (buffer[idx].base == 'a' && buffer[idx].vowelMod == VowelModifier.NONE) return idx
        }
        return null
    }

    private fun activeVowelIndices(parts: SyllableParts): List<Int> {
        if (parts.vowelStart < 0) return emptyList()
        var start = parts.vowelStart
        val end = parts.vowelEndExclusive
        val count = end - start
        if (count >= 2) {
            // Loại 'u' trong phụ âm đầu "qu" và 'i' trong phụ âm đầu "gi" khi còn nguyên âm sau.
            if (parts.onset == "q" && buffer[start].base == 'u') {
                start += 1
            } else if (parts.onset == "g" && buffer[start].base == 'i' && buffer[start].vowelMod == VowelModifier.NONE) {
                start += 1
            }
        }
        return (start until end).toList()
    }

    private fun resolveToneTargetIndex(parts: SyllableParts): Int {
        val indices = activeVowelIndices(parts)
        if (indices.isEmpty()) return -1
        if (indices.size == 1) return indices[0]

        // Ưu tiên ê và ơ.
        for (idx in indices) {
            val c = buffer[idx]
            if ((c.base == 'e' && c.vowelMod == VowelModifier.CIRCUMFLEX) ||
                (c.base == 'o' && c.vowelMod == VowelModifier.HORN)
            ) {
                return idx
            }
        }

        // Sau đó ưu tiên â, ă, ô.
        for (idx in indices) {
            val c = buffer[idx]
            if ((c.base == 'a' && (c.vowelMod == VowelModifier.CIRCUMFLEX || c.vowelMod == VowelModifier.BREVE)) ||
                (c.base == 'o' && c.vowelMod == VowelModifier.CIRCUMFLEX)
            ) {
                return idx
            }
        }

        // Cụm 3 nguyên âm (ngoài, xoáy, khuấy) -> nguyên âm giữa.
        if (indices.size >= 3) {
            return indices[1]
        }

        // Cụm 2 nguyên âm.
        val first = buffer[indices[0]]
        val second = buffer[indices[1]]

        // Có phụ âm cuối (hoàn, toán, hoàng,uyến) -> nguyên âm thứ 2.
        if (parts.coda.isNotEmpty()) {
            return indices[1]
        }

        // Âm tiết mở với oa, oe, uy: phụ thuộc kiểu đặt dấu mới/cũ.
        val isOaOeUy = (first.base == 'o' && second.base == 'a') ||
            (first.base == 'o' && second.base == 'e') ||
            (first.base == 'u' && second.base == 'y')
        if (isOaOeUy) {
            return if (toneStyle == TelexToneStyle.MODERN) indices[1] else indices[0]
        }

        // Các vần đôi mở khác (ai, ao, eo, ia, ua, ưa, ui, ưu...) -> nguyên âm đầu.
        return indices[0]
    }

    private fun reapplyExistingTone(parts: SyllableParts) {
        val tone = currentSyllableTone()
        if (tone != ToneMark.NONE) {
            reapplyTone(parts, tone)
        }
    }

    private fun reapplyTone(parts: SyllableParts, tone: ToneMark) {
        clearTones()
        val targetIdx = resolveToneTargetIndex(parts)
        if (targetIdx in buffer.indices) {
            buffer[targetIdx].tone = tone
        }
    }

    private fun clearTones() {
        for (item in buffer) {
            item.tone = ToneMark.NONE
        }
    }

    private fun currentSyllableTone(): ToneMark {
        for (item in buffer) {
            if (item.tone != ToneMark.NONE) return item.tone
        }
        return ToneMark.NONE
    }

    private fun analyzeSyllable(): SyllableParts {
        var vowelStart = -1
        var vowelEnd = -1
        var vowelGroupCount = 0
        var inVowelGroup = false

        for (i in buffer.indices) {
            val isV = buffer[i].isVowel()
            if (isV) {
                if (!inVowelGroup) {
                    vowelGroupCount++
                    if (vowelGroupCount == 1) {
                        vowelStart = i
                    }
                    inVowelGroup = true
                }
                if (vowelGroupCount == 1) {
                    vowelEnd = i + 1
                }
            } else {
                inVowelGroup = false
            }
        }

        if (vowelGroupCount > 1) {
            return SyllableParts(
                vowelStart = vowelStart,
                vowelEndExclusive = vowelEnd,
                onset = "",
                coda = "",
                isValidForTelex = false
            )
        }

        if (vowelStart < 0) {
            val onset = buildString {
                for (c in buffer) append(c.base)
            }
            return SyllableParts(
                vowelStart = -1,
                vowelEndExclusive = -1,
                onset = onset,
                coda = "",
                isValidForTelex = isValidOnset(onset)
            )
        }

        val onset = buildString {
            for (i in 0 until vowelStart) append(buffer[i].base)
        }
        val coda = buildString {
            for (i in vowelEnd until buffer.size) append(buffer[i].base)
        }

        val valid = isValidOnset(onset) && (coda.isEmpty() || coda in VALID_CODAS)
        return SyllableParts(
            vowelStart = vowelStart,
            vowelEndExclusive = vowelEnd,
            onset = onset,
            coda = coda,
            isValidForTelex = valid
        )
    }

    private fun isValidOnset(onset: String): Boolean {
        return onset.isEmpty() || onset in VALID_ONSETS
    }

    private fun renderChar(item: SyllableChar): Char {
        if (item.isDStroke) {
            return if (item.isUpper) 'Đ' else 'đ'
        }
        val composed = COMPOSE_MAP[Triple(item.base, item.vowelMod, item.tone)]
            ?: item.base
        return if (item.isUpper) composed.uppercaseChar() else composed
    }

    companion object {
        private val BASE_VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')

        private val VALID_ONSETS = setOf(
            "b", "c", "ch", "d", "g", "gh", "gi", "h", "k", "kh", "l", "m",
            "n", "ng", "ngh", "nh", "p", "ph", "q", "qu", "r", "s", "t", "th",
            "tr", "v", "x"
        )

        private val VALID_CODAS = setOf(
            "c", "ch", "m", "n", "ng", "nh", "p", "t"
        )

        private val TONE_KEY_MAP = mapOf(
            's' to ToneMark.ACUTE,
            'f' to ToneMark.GRAVE,
            'r' to ToneMark.HOOK,
            'x' to ToneMark.TILDE,
            'j' to ToneMark.DOT
        )

        private data class DecomposedChar(
            val base: Char,
            val vowelMod: VowelModifier = VowelModifier.NONE,
            val tone: ToneMark = ToneMark.NONE,
            val isDStroke: Boolean = false
        )

        private val VOWEL_ROWS: List<Triple<Char, VowelModifier, String>> = listOf(
            // (base, mod, [NONE, ACUTE, GRAVE, HOOK, TILDE, DOT])
            Triple('a', VowelModifier.NONE, "aáàảãạ"),
            Triple('a', VowelModifier.BREVE, "ăắằẳẵặ"),
            Triple('a', VowelModifier.CIRCUMFLEX, "âấầẩẫậ"),
            Triple('e', VowelModifier.NONE, "eéèẻẽẹ"),
            Triple('e', VowelModifier.CIRCUMFLEX, "êếềểễệ"),
            Triple('i', VowelModifier.NONE, "iíìỉĩị"),
            Triple('o', VowelModifier.NONE, "oóòỏõọ"),
            Triple('o', VowelModifier.CIRCUMFLEX, "ôốồổỗộ"),
            Triple('o', VowelModifier.HORN, "ơớờởỡợ"),
            Triple('u', VowelModifier.NONE, "uúùủũụ"),
            Triple('u', VowelModifier.HORN, "ưứừửữự"),
            Triple('y', VowelModifier.NONE, "yýỳỷỹỵ")
        )

        private val TONE_ORDER = arrayOf(
            ToneMark.NONE,
            ToneMark.ACUTE,
            ToneMark.GRAVE,
            ToneMark.HOOK,
            ToneMark.TILDE,
            ToneMark.DOT
        )

        private val COMPOSE_MAP: Map<Triple<Char, VowelModifier, ToneMark>, Char> = buildMap {
            for ((base, mod, chars) in VOWEL_ROWS) {
                for (i in TONE_ORDER.indices) {
                    put(Triple(base, mod, TONE_ORDER[i]), chars[i])
                }
            }
        }

        private val DECOMPOSE_MAP: Map<Char, DecomposedChar> = buildMap {
            put('đ', DecomposedChar(base = 'd', isDStroke = true))
            put('Đ', DecomposedChar(base = 'd', isDStroke = true))
            for ((base, mod, chars) in VOWEL_ROWS) {
                for (i in TONE_ORDER.indices) {
                    val lower = chars[i]
                    // Chỉ map ký tự có dấu (bỏ a, e, i, o, u, y trơn để đi qua nhánh Telex thường).
                    if (mod != VowelModifier.NONE || TONE_ORDER[i] != ToneMark.NONE) {
                        val decomposed = DecomposedChar(base = base, vowelMod = mod, tone = TONE_ORDER[i])
                        put(lower, decomposed)
                        put(lower.uppercaseChar(), decomposed)
                    }
                }
            }
        }
    }
}
