package com.steadykey.vn.keyboard

import android.graphics.RectF
import com.steadykey.vn.storage.KeyboardThemeMode
import com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf

/**
 * Xây dựng bố cục bàn phím cho tất cả chế độ:
 * - Chữ cái (QWERTY / Half-QWERTY kiểu Swoosh)
 * - Ký hiệu trang 1 (?123) đầy đủ như video Laban Key
 * - Ký hiệu trang 2 (= \<) đầy đủ như video Laban Key
 * - Bàn phím số (12/34)
 */
object KeyboardLayoutSpec {

    data class LayoutMetrics(
        val toolbarHeightPx: Float,
        val topPaddingPx: Float,
        val vietRowHeightPx: Float,
        val keyRowHeightPx: Float,
        val gapPx: Float,
        val sidePaddingPx: Float,
        val bottomPaddingPx: Float,
        val backspaceExtraGapPx: Float
    )

    data class BuiltLayout(
        val toolbarItems: List<KeyItem>,
        val keyRows: List<List<KeyItem>>,
        val allItems: List<KeyItem>
    )

    private val VIET_ROW_LOWER = listOf("đ", "â", "ê", "ô", "ă", "ơ", "ư")
    private val ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    private val ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    private val ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

    // Trang ký hiệu 1 (?123) đúng theo video tham chiếu.
    private val SYM1_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val SYM1_ROW_2 = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/")
    private val SYM1_ROW_3 = listOf("*", "\"", "'", ":", ";", "!", "?")

    // Trang ký hiệu 2 (= \<) đúng theo video tham chiếu.
    private val SYM2_ROW_1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△")
    private val SYM2_ROW_2 = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "…")
    private val SYM2_ROW_3 = listOf("\\", "©", "®", "™", "%", "[", "]")

    // Bố cục Half-QWERTY (5 phím/hàng, siêu to) dành riêng cho Parkinson.
    private val HALF_VIET_LEFT = listOf("đ", "â", "ă", "ê")
    private val HALF_VIET_RIGHT = listOf("ô", "ơ", "ư", "đ")
    private val HALF_ROW_1_LEFT = listOf("q", "w", "e", "r", "t")
    private val HALF_ROW_1_RIGHT = listOf("y", "u", "i", "o", "p")
    private val HALF_ROW_2_LEFT = listOf("a", "s", "d", "f", "g")
    private val HALF_ROW_2_RIGHT = listOf("h", "j", "k", "l", ",")
    private val HALF_ROW_3_LEFT = listOf("z", "x", "c", "v")
    private val HALF_ROW_3_RIGHT = listOf("b", "n", "m", ".")

    private val HALF_SYM1_1_LEFT = listOf("1", "2", "3", "4", "5")
    private val HALF_SYM1_1_RIGHT = listOf("6", "7", "8", "9", "0")
    private val HALF_SYM1_2_LEFT = listOf("@", "#", "$", "%", "&")
    private val HALF_SYM1_2_RIGHT = listOf("-", "+", "(", ")", "/")
    private val HALF_SYM1_3_LEFT = listOf("*", "\"", "'", ":")
    private val HALF_SYM1_3_RIGHT = listOf(";", "!", "?", "_")

    private val HALF_SYM2_1_LEFT = listOf("~", "`", "|", "•", "√")
    private val HALF_SYM2_1_RIGHT = listOf("π", "÷", "×", "¶", "△")
    private val HALF_SYM2_2_LEFT = listOf("£", "¢", "€", "¥", "^")
    private val HALF_SYM2_2_RIGHT = listOf("°", "=", "{", "}", "…")
    private val HALF_SYM2_3_LEFT = listOf("\\", "©", "®", "™")
    private val HALF_SYM2_3_RIGHT = listOf("%", "[", "]", "<", ">")

    private val TOP_DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val ALTERNATES_MAP = mapOf(
        "d" to listOf("đ"),
        "a" to listOf("â", "ă"),
        "e" to listOf("ê"),
        "o" to listOf("ô", "ơ"),
        "u" to listOf("ư")
    )

    private val FULL_ALTERNATES_MAP = mapOf(
        "q" to listOf("1"),
        "w" to listOf("2"),
        "e" to listOf("3", "ê"),
        "r" to listOf("4"),
        "t" to listOf("5"),
        "y" to listOf("6"),
        "u" to listOf("7", "ư"),
        "i" to listOf("8"),
        "o" to listOf("9", "ô", "ơ"),
        "p" to listOf("0"),
        "a" to listOf("â", "ă"),
        "d" to listOf("đ")
    )

    private val ALTERNATE_NAMES = mapOf(
        "đ" to "đê",
        "â" to "a mũ",
        "ă" to "a trăng",
        "ê" to "e mũ",
        "ô" to "o mũ",
        "ơ" to "o móc",
        "ư" to "u móc"
    )

    fun calculateRequiredHeight(
        vietnameseRowVisible: Boolean,
        quickSettingsVisible: Boolean,
        metrics: LayoutMetrics,
        isPixelMode: Boolean = false
    ): Int {
        val showToolbar = isPixelMode || quickSettingsVisible
        val rowGap = if (isPixelMode) metrics.gapPx * 1.55f else metrics.gapPx
        var total = if (showToolbar) {
            metrics.toolbarHeightPx + if (isPixelMode) metrics.gapPx * 0.8f else metrics.gapPx
        } else {
            metrics.topPaddingPx
        }
        if (vietnameseRowVisible) {
            total += metrics.vietRowHeightPx + rowGap
        }
        total += metrics.keyRowHeightPx * 4f + rowGap * 3f + metrics.bottomPaddingPx
        return total.toInt()
    }

    fun build(
        widthPx: Int,
        mode: KeyboardMode,
        shiftState: ShiftState,
        telexEnabled: Boolean,
        vietnameseRowVisible: Boolean,
        themeMode: KeyboardThemeMode,
        enterLabel: String,
        metrics: LayoutMetrics,
        quickSettingsVisible: Boolean = false,
        transparencyPercent: Int = 50,
        isPixelMode: Boolean = false,
        showEmojiKey: Boolean = false,
        activeHalf: KeyboardHalf? = null,
        isStandardLabanMode: Boolean = false
    ): BuiltLayout {
        var nextId = 1
        val upper = shiftState != ShiftState.LOWER
        val showToolbar = isPixelMode || quickSettingsVisible
        val showTopDigits = isPixelMode || isStandardLabanMode
        val useCompactLangLabel = isPixelMode || isStandardLabanMode
        val showEnterEmojiHint = isStandardLabanMode || isPixelMode

        val toolbarItems = if (showToolbar) {
            buildList {
                add(
                    KeyItem(
                        id = nextId++,
                        code = "toolbar_vn_en",
                        label = if (telexEnabled) "VN" else "EN",
                        output = "",
                        type = KeyType.TOOLBAR_VN_EN,
                        weight = 0.85f,
                        isActive = telexEnabled,
                        contentDescription = if (telexEnabled) "Chế độ Tiếng Việt Telex đang bật" else "Chế độ tiếng Anh đang bật"
                    )
                )
                add(
                    KeyItem(
                        id = nextId++,
                        code = "toolbar_viet_row",
                        label = "Đ/Â",
                        output = "",
                        type = KeyType.TOOLBAR_VIET_ROW,
                        weight = 0.85f,
                        isActive = vietnameseRowVisible,
                        contentDescription = "Bật hoặc tắt hàng phím phụ đ â ê ô ă ơ ư"
                    )
                )
                add(
                    KeyItem(
                        id = nextId++,
                        code = "toolbar_theme",
                        label = themeMode.shortLabel,
                        output = "",
                        type = KeyType.TOOLBAR_THEME,
                        weight = 1.0f,
                        contentDescription = "Đổi màu giao diện"
                    )
                )
                add(
                    KeyItem(
                        id = nextId++,
                        code = "toolbar_transparency",
                        label = "Mờ ${transparencyPercent}%",
                        output = "",
                        type = KeyType.TOOLBAR_TRANSPARENCY,
                        weight = 1.2f,
                        isActive = transparencyPercent > 0,
                        contentDescription = "Độ trong suốt"
                    )
                )
                add(
                    KeyItem(
                        id = nextId++,
                        code = "toolbar_settings",
                        label = if (isPixelMode) "⚙" else "Cài đặt",
                        output = "",
                        type = KeyType.TOOLBAR_SETTINGS,
                        weight = if (isPixelMode) 0.85f else 1.15f,
                        contentDescription = "Mở màn hình cài đặt SteadyKey VN"
                    )
                )
            }
        } else {
            emptyList()
        }

        val rows = mutableListOf<List<KeyItem>>()
        val spaceLabel = when {
            activeHalf != null -> if (telexEnabled) "Vi" else "En"
            useCompactLangLabel -> if (telexEnabled) "Vi" else "En"
            else -> if (telexEnabled) "Tiếng Việt (Vi)" else "English (En)"
        }
        val enterSubLabel = if (showEnterEmojiHint) "☺" else ""

        if (mode == KeyboardMode.NUMPAD) {
            rows.add(
                listOf(
                    KeyItem(nextId++, "1", "1", "1", KeyType.CHARACTER, 1.3f, contentDescription = "1"),
                    KeyItem(nextId++, "2", "2", "2", KeyType.CHARACTER, 1.3f, contentDescription = "2"),
                    KeyItem(nextId++, "3", "3", "3", KeyType.CHARACTER, 1.3f, contentDescription = "3"),
                    KeyItem(nextId++, "-", "-", "-", KeyType.CHARACTER, 1.0f, contentDescription = "trừ")
                )
            )
            rows.add(
                listOf(
                    KeyItem(nextId++, "4", "4", "4", KeyType.CHARACTER, 1.3f, contentDescription = "4"),
                    KeyItem(nextId++, "5", "5", "5", KeyType.CHARACTER, 1.3f, contentDescription = "5"),
                    KeyItem(nextId++, "6", "6", "6", KeyType.CHARACTER, 1.3f, contentDescription = "6"),
                    KeyItem(nextId++, "+", "+", "+", KeyType.CHARACTER, 1.0f, contentDescription = "cộng")
                )
            )
            rows.add(
                listOf(
                    KeyItem(nextId++, "7", "7", "7", KeyType.CHARACTER, 1.3f, contentDescription = "7"),
                    KeyItem(nextId++, "8", "8", "8", KeyType.CHARACTER, 1.3f, contentDescription = "8"),
                    KeyItem(nextId++, "9", "9", "9", KeyType.CHARACTER, 1.3f, contentDescription = "9"),
                    KeyItem(nextId++, "backspace", "⌫", "", KeyType.BACKSPACE, 1.0f, contentDescription = "Xóa lùi")
                )
            )
            rows.add(
                listOf(
                    KeyItem(nextId++, "mode_abc", "ABC", "", KeyType.MODE_LETTERS, 1.15f, contentDescription = "Quay lại bàn phím chữ"),
                    KeyItem(nextId++, "mode_sym", "?123", "", KeyType.MODE_SYMBOLS, 1.0f, contentDescription = "Ký hiệu"),
                    KeyItem(nextId++, "0", "0", "0", KeyType.CHARACTER, 1.3f, contentDescription = "0"),
                    KeyItem(nextId++, ".", ".", ".", KeyType.CHARACTER, 0.85f, contentDescription = "chấm"),
                    KeyItem(nextId++, "enter", enterLabel, "\n", KeyType.ENTER, 1.15f, contentDescription = enterLabel, subLabel = enterSubLabel)
                )
            )
        } else if (activeHalf != null) {
            // Bố cục Half-QWERTY (5 phím/hàng, siêu to) dành riêng cho chế độ Parkinson.
            val isLeft = activeHalf == KeyboardHalf.LEFT
            if (vietnameseRowVisible && mode == KeyboardMode.LETTERS) {
                val vietKeys = if (isLeft) HALF_VIET_LEFT else HALF_VIET_RIGHT
                rows.add(
                    vietKeys.map { base ->
                        val display = if (upper) base.uppercase() else base
                        val descName = ALTERNATE_NAMES[base] ?: base
                        KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, contentDescription = if (upper) "$descName hoa" else descName)
                    }
                )
            }

            when (mode) {
                KeyboardMode.LETTERS -> {
                    val r1 = if (isLeft) HALF_ROW_1_LEFT else HALF_ROW_1_RIGHT
                    val r2 = if (isLeft) HALF_ROW_2_LEFT else HALF_ROW_2_RIGHT
                    val r3 = if (isLeft) HALF_ROW_3_LEFT else HALF_ROW_3_RIGHT
                    rows.add(r1.map { ch ->
                        val display = if (upper) ch.uppercase() else ch
                        val alts = ALTERNATES_MAP[ch]?.map { if (upper) it.uppercase() else it }.orEmpty()
                        KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, alternates = alts, contentDescription = describeLetter(display, alts))
                    })
                    rows.add(r2.map { ch ->
                        val display = if (upper) ch.uppercase() else ch
                        val alts = ALTERNATES_MAP[ch]?.map { if (upper) it.uppercase() else it }.orEmpty()
                        KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, alternates = alts, contentDescription = if (ch == ",") "dấu phẩy" else describeLetter(display, alts))
                    })
                    val halfRow3 = mutableListOf<KeyItem>()
                    halfRow3.add(
                        KeyItem(
                            id = nextId++,
                            code = "shift",
                            label = shiftLabelFor(shiftState),
                            output = "",
                            type = KeyType.SHIFT,
                            weight = 1.05f,
                            isActive = shiftState != ShiftState.LOWER,
                            contentDescription = "Chữ hoa"
                        )
                    )
                    for (ch in r3) {
                        val display = if (upper && ch[0].isLetter()) ch.uppercase() else ch
                        halfRow3.add(KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, contentDescription = if (ch == ".") "dấu chấm" else display))
                    }
                    rows.add(halfRow3)
                }
                KeyboardMode.SYMBOLS -> {
                    val s1 = if (isLeft) HALF_SYM1_1_LEFT else HALF_SYM1_1_RIGHT
                    val s2 = if (isLeft) HALF_SYM1_2_LEFT else HALF_SYM1_2_RIGHT
                    val s3 = if (isLeft) HALF_SYM1_3_LEFT else HALF_SYM1_3_RIGHT
                    rows.add(s1.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    rows.add(s2.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    val symR3 = mutableListOf<KeyItem>()
                    symR3.add(KeyItem(nextId++, "mode_sym2", "=\\<", "", KeyType.MODE_SYMBOLS_PAGE2, 1.15f, contentDescription = "Trang ký hiệu 2"))
                    for (sym in s3) {
                        symR3.add(KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym))
                    }
                    rows.add(symR3)
                }
                KeyboardMode.SYMBOLS_PAGE2 -> {
                    val s1 = if (isLeft) HALF_SYM2_1_LEFT else HALF_SYM2_1_RIGHT
                    val s2 = if (isLeft) HALF_SYM2_2_LEFT else HALF_SYM2_2_RIGHT
                    val s3 = if (isLeft) HALF_SYM2_3_LEFT else HALF_SYM2_3_RIGHT
                    rows.add(s1.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    rows.add(s2.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    val symR3 = mutableListOf<KeyItem>()
                    symR3.add(KeyItem(nextId++, "mode_sym", "?123", "", KeyType.MODE_SYMBOLS, 1.15f, contentDescription = "Trang ký hiệu 1"))
                    for (sym in s3) {
                        symR3.add(KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym))
                    }
                    rows.add(symR3)
                }
                KeyboardMode.NUMPAD -> Unit
            }

            // Hàng đáy đồng nhất trên cả 2 nửa để giữ trí nhớ cơ bắp (có thêm nút 12/34 ở trang ký hiệu).
            rows.add(
                buildList {
                    add(
                        KeyItem(
                            id = nextId++,
                            code = if (mode == KeyboardMode.LETTERS) "mode_sym" else "mode_abc",
                            label = if (mode == KeyboardMode.LETTERS) "?123" else "ABC",
                            output = "",
                            type = if (mode == KeyboardMode.LETTERS) KeyType.MODE_SYMBOLS else KeyType.MODE_LETTERS,
                            weight = 1.0f,
                            contentDescription = if (mode == KeyboardMode.LETTERS) "Ký hiệu" else "Bàn phím chữ"
                        )
                    )
                    if (mode != KeyboardMode.LETTERS) {
                        add(KeyItem(nextId++, "mode_numpad", "12\n34", "", KeyType.MODE_NUMPAD, 0.85f, contentDescription = "Bàn phím số"))
                    }
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "half_switch",
                            label = if (isLeft) "▶ Phải" else "◀ Trái",
                            output = "",
                            type = KeyType.HALF_SWITCH,
                            weight = if (mode != KeyboardMode.LETTERS) 1.1f else 1.35f,
                            isActive = true,
                            contentDescription = if (isLeft) "Chuyển sang nửa phải" else "Chuyển sang nửa trái"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "space",
                            label = spaceLabel,
                            output = " ",
                            type = KeyType.SPACE,
                            weight = if (mode != KeyboardMode.LETTERS) 1.25f else 1.65f,
                            contentDescription = "Phím cách. Ấn giữ vuốt trái hoặc phải để đổi ngôn ngữ Vi/En"
                        )
                    )
                    add(KeyItem(nextId++, "backspace", "⌫", "", KeyType.BACKSPACE, 1.1f, contentDescription = "Xóa lùi"))
                    add(KeyItem(nextId++, "enter", enterLabel, "\n", KeyType.ENTER, 1.1f, contentDescription = enterLabel, subLabel = enterSubLabel))
                }
            )
        } else {
            // Bố cục đầy đủ 10 cột (STANDARD / PIXEL / LARGE).
            if (vietnameseRowVisible && mode == KeyboardMode.LETTERS) {
                rows.add(
                    VIET_ROW_LOWER.map { base ->
                        val display = if (upper) base.uppercase() else base
                        val descName = ALTERNATE_NAMES[base] ?: base
                        KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, contentDescription = if (upper) "$descName hoa" else descName)
                    }
                )
            }

            when (mode) {
                KeyboardMode.LETTERS -> {
                    val altMap = if (showTopDigits) FULL_ALTERNATES_MAP else ALTERNATES_MAP
                    rows.add(
                        ROW_1.mapIndexed { idx, ch ->
                            val display = if (upper) ch.uppercase() else ch
                            val alts = altMap[ch]?.map { if (upper && it[0].isLetter()) it.uppercase() else it }.orEmpty()
                            val sub = if (showTopDigits) TOP_DIGITS[idx] else ""
                            KeyItem(
                                id = nextId++,
                                code = display,
                                label = display,
                                output = display,
                                type = KeyType.CHARACTER,
                                weight = 1f,
                                alternates = alts,
                                contentDescription = describeLetter(display, alts),
                                subLabel = sub
                            )
                        }
                    )
                    rows.add(
                        ROW_2.map { ch ->
                            val display = if (upper) ch.uppercase() else ch
                            val alts = altMap[ch]?.map { if (upper && it[0].isLetter()) it.uppercase() else it }.orEmpty()
                            KeyItem(
                                id = nextId++,
                                code = display,
                                label = display,
                                output = display,
                                type = KeyType.CHARACTER,
                                weight = 1f,
                                alternates = alts,
                                contentDescription = describeLetter(display, alts)
                            )
                        }
                    )
                    val row3 = mutableListOf<KeyItem>()
                    val shiftW = when {
                        isPixelMode || isStandardLabanMode -> 1.5f
                        else -> 1.45f
                    }
                    val bsW = when {
                        isPixelMode || isStandardLabanMode -> 1.5f
                        else -> 1.75f
                    }
                    row3.add(
                        KeyItem(
                            id = nextId++,
                            code = "shift",
                            label = shiftLabelFor(shiftState),
                            output = "",
                            type = KeyType.SHIFT,
                            weight = shiftW,
                            isActive = shiftState != ShiftState.LOWER,
                            contentDescription = "Chữ hoa"
                        )
                    )
                    for (ch in ROW_3) {
                        val display = if (upper) ch.uppercase() else ch
                        row3.add(KeyItem(nextId++, display, display, display, KeyType.CHARACTER, 1f, contentDescription = if (upper) "chữ $display hoa" else display))
                    }
                    row3.add(KeyItem(nextId++, "backspace", "⌫", "", KeyType.BACKSPACE, bsW, contentDescription = "Xóa lùi"))
                    rows.add(row3)

                    rows.add(
                        buildBottomRow(
                            nextIdStart = nextId,
                            isSymbols = false,
                            isPage2 = false,
                            showEmojiKey = showEmojiKey && !isStandardLabanMode,
                            isPixelMode = isPixelMode,
                            isStandardLabanMode = isStandardLabanMode,
                            spaceLabel = spaceLabel,
                            enterLabel = enterLabel,
                            enterSubLabel = enterSubLabel
                        ).also { nextId += it.size }
                    )
                }

                KeyboardMode.SYMBOLS -> {
                    rows.add(SYM1_ROW_1.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    rows.add(SYM1_ROW_2.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    val symRow3 = mutableListOf<KeyItem>()
                    symRow3.add(KeyItem(nextId++, "mode_sym2", "=\\<", "", KeyType.MODE_SYMBOLS_PAGE2, 1.5f, contentDescription = "Xem thêm ký hiệu"))
                    for (sym in SYM1_ROW_3) {
                        symRow3.add(KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym))
                    }
                    symRow3.add(KeyItem(nextId++, "backspace", "⌫", "", KeyType.BACKSPACE, 1.5f, contentDescription = "Xóa lùi"))
                    rows.add(symRow3)

                    rows.add(
                        buildBottomRow(
                            nextIdStart = nextId,
                            isSymbols = true,
                            isPage2 = false,
                            showEmojiKey = showEmojiKey && !isStandardLabanMode,
                            isPixelMode = isPixelMode,
                            isStandardLabanMode = isStandardLabanMode,
                            spaceLabel = spaceLabel,
                            enterLabel = enterLabel,
                            enterSubLabel = enterSubLabel
                        ).also { nextId += it.size }
                    )
                }

                KeyboardMode.SYMBOLS_PAGE2 -> {
                    rows.add(SYM2_ROW_1.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    rows.add(SYM2_ROW_2.map { sym -> KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym) })
                    val symRow3 = mutableListOf<KeyItem>()
                    symRow3.add(KeyItem(nextId++, "mode_sym", "?123", "", KeyType.MODE_SYMBOLS, 1.5f, contentDescription = "Quay lại trang ký hiệu 1"))
                    for (sym in SYM2_ROW_3) {
                        symRow3.add(KeyItem(nextId++, sym, sym, sym, KeyType.CHARACTER, 1f, contentDescription = sym))
                    }
                    symRow3.add(KeyItem(nextId++, "backspace", "⌫", "", KeyType.BACKSPACE, 1.5f, contentDescription = "Xóa lùi"))
                    rows.add(symRow3)

                    rows.add(
                        buildBottomRow(
                            nextIdStart = nextId,
                            isSymbols = true,
                            isPage2 = true,
                            showEmojiKey = showEmojiKey && !isStandardLabanMode,
                            isPixelMode = isPixelMode,
                            isStandardLabanMode = isStandardLabanMode,
                            spaceLabel = spaceLabel,
                            enterLabel = enterLabel,
                            enterSubLabel = enterSubLabel
                        ).also { nextId += it.size }
                    )
                }

                KeyboardMode.NUMPAD -> Unit
            }
        }

        // Gán tọa độ RectF cho thanh công cụ và từng hàng phím.
        val usableWidth = (widthPx - metrics.sidePaddingPx * 2f).coerceAtLeast(1f)
        if (showToolbar && toolbarItems.isNotEmpty()) {
            val toolbarTop = if (isPixelMode) metrics.gapPx * 0.4f else metrics.gapPx * 0.6f
            val toolbarH = if (isPixelMode) metrics.toolbarHeightPx - metrics.gapPx * 0.8f else metrics.toolbarHeightPx - metrics.gapPx * 1.2f
            layoutRow(
                items = toolbarItems,
                left = metrics.sidePaddingPx,
                top = toolbarTop,
                availableWidth = usableWidth,
                height = toolbarH,
                gap = metrics.gapPx,
                backspaceExtraGap = 0f
            )
        }

        val rowGap = if (isPixelMode) metrics.gapPx * 1.55f else metrics.gapPx
        var y = if (showToolbar) {
            metrics.toolbarHeightPx + if (isPixelMode) metrics.gapPx * 0.8f else metrics.gapPx
        } else {
            metrics.topPaddingPx
        }
        val hasVietRow = vietnameseRowVisible && mode == KeyboardMode.LETTERS

        for (rowIndex in rows.indices) {
            val row = rows[rowIndex]
            val rowHeight = if (hasVietRow && rowIndex == 0) {
                metrics.vietRowHeightPx
            } else {
                metrics.keyRowHeightPx
            }
            val isHomeLetterRow = (hasVietRow && rowIndex == 2) || (!hasVietRow && rowIndex == 1)
            val horizontalInset = if (activeHalf == null && mode == KeyboardMode.LETTERS && isHomeLetterRow) {
                metrics.sidePaddingPx + usableWidth * if (isPixelMode || isStandardLabanMode) 0.05f else 0.032f
            } else {
                metrics.sidePaddingPx
            }
            val rowWidth = (widthPx - horizontalInset * 2f).coerceAtLeast(1f)
            layoutRow(
                items = row,
                left = horizontalInset,
                top = y,
                availableWidth = rowWidth,
                height = rowHeight,
                gap = metrics.gapPx,
                backspaceExtraGap = if (activeHalf == null && mode != KeyboardMode.NUMPAD) metrics.backspaceExtraGapPx else 0f
            )
            y += rowHeight + rowGap
        }

        val allItems = ArrayList<KeyItem>(toolbarItems.size + rows.sumOf { it.size })
        allItems.addAll(toolbarItems)
        for (row in rows) {
            allItems.addAll(row)
        }

        return BuiltLayout(
            toolbarItems = toolbarItems,
            keyRows = rows,
            allItems = allItems
        )
    }

    private fun buildBottomRow(
        nextIdStart: Int,
        isSymbols: Boolean,
        isPage2: Boolean,
        showEmojiKey: Boolean,
        isPixelMode: Boolean,
        isStandardLabanMode: Boolean,
        spaceLabel: String,
        enterLabel: String,
        enterSubLabel: String
    ): List<KeyItem> {
        var nextId = nextIdStart
        val useLabanRow = isStandardLabanMode || isSymbols
        return buildList {
            add(
                KeyItem(
                    id = nextId++,
                    code = if (isSymbols) "mode_abc" else "mode_sym",
                    label = if (isSymbols) "ABC" else "?123",
                    output = "",
                    type = if (isSymbols) KeyType.MODE_LETTERS else KeyType.MODE_SYMBOLS,
                    weight = if (isStandardLabanMode) 1.3f else if (showEmojiKey) 1.35f else 1.5f,
                    contentDescription = if (isSymbols) "Quay lại bàn phím chữ" else "Chuyển sang số và ký hiệu"
                )
            )
            if (isStandardLabanMode || isSymbols) {
                add(
                    KeyItem(
                        id = nextId++,
                        code = "globe_comma",
                        label = ",",
                        output = ",",
                        type = KeyType.GLOBE_COMMA,
                        weight = if (isSymbols) 0.9f else 0.95f,
                        alternates = listOf("⌨", "🌐", "⚙"),
                        contentDescription = "Dấu phẩy. Nhấn giữ để đổi bàn phím hoặc ngôn ngữ"
                    )
                )
                if (isSymbols) {
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "mode_numpad",
                            label = "12\n34",
                            output = "",
                            type = KeyType.MODE_NUMPAD,
                            weight = 0.85f,
                            contentDescription = "Mở bàn phím số"
                        )
                    )
                }
            } else {
                if (showEmojiKey) {
                    add(KeyItem(nextId++, "emoji", "☺", "", KeyType.EMOJI, 1.12f, contentDescription = "Mở biểu tượng cảm xúc"))
                }
                add(KeyItem(nextId++, "comma", ",", ",", KeyType.CHARACTER, if (showEmojiKey) 0.85f else 1.0f, contentDescription = "dấu phẩy"))
            }

            add(
                KeyItem(
                    id = nextId++,
                    code = "space",
                    label = spaceLabel,
                    output = " ",
                    type = KeyType.SPACE,
                    weight = when {
                        isSymbols && isStandardLabanMode -> 3.35f
                        isSymbols -> 3.1f
                        isStandardLabanMode -> 4.95f
                        showEmojiKey -> 3.73f
                        isPixelMode -> 4.5f
                        else -> 4.2f
                    },
                    contentDescription = "Phím cách. Ấn giữ vuốt trái hoặc phải để đổi ngôn ngữ Vi/En"
                )
            )

            if (isSymbols) {
                val leftSym = if (isPage2) "<" else "_"
                val rightSym = if (isPage2) ">" else "."
                add(KeyItem(nextId++, leftSym, leftSym, leftSym, KeyType.CHARACTER, 0.85f, contentDescription = leftSym))
                add(KeyItem(nextId++, rightSym, rightSym, rightSym, KeyType.CHARACTER, 0.85f, contentDescription = rightSym))
            } else {
                add(
                    KeyItem(
                        id = nextId++,
                        code = "period",
                        label = ".",
                        output = ".",
                        type = KeyType.CHARACTER,
                        weight = if (isStandardLabanMode) 0.95f else if (showEmojiKey) 0.85f else 1.0f,
                        contentDescription = "dấu chấm"
                    )
                )
            }

            add(
                KeyItem(
                    id = nextId++,
                    code = "enter",
                    label = enterLabel,
                    output = "\n",
                    type = KeyType.ENTER,
                    weight = if (isStandardLabanMode) 1.35f else if (useLabanRow) 1.45f else if (showEmojiKey) 1.45f else if (isPixelMode) 1.5f else 1.95f,
                    contentDescription = if (enterLabel == "↵") "Xuống dòng" else enterLabel,
                    subLabel = enterSubLabel
                )
            )
        }
    }

    private fun shiftLabelFor(shiftState: ShiftState): String = when (shiftState) {
        ShiftState.LOWER -> "⇧"
        ShiftState.SHIFTED -> "⬆"
        ShiftState.CAPS_LOCK -> "⇪"
    }

    private fun layoutRow(
        items: List<KeyItem>,
        left: Float,
        top: Float,
        availableWidth: Float,
        height: Float,
        gap: Float,
        backspaceExtraGap: Float
    ) {
        if (items.isEmpty()) return
        val hasBackspaceExtra = backspaceExtraGap > 0f &&
            items.size >= 2 &&
            items.last().type == KeyType.BACKSPACE
        val totalGaps = gap * (items.size - 1) + if (hasBackspaceExtra) backspaceExtraGap else 0f
        val totalWeight = items.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val unitWidth = (availableWidth - totalGaps).coerceAtLeast(1f) / totalWeight

        var x = left
        for (i in items.indices) {
            val item = items[i]
            if (hasBackspaceExtra && i == items.lastIndex) {
                x += backspaceExtraGap
            }
            val keyW = unitWidth * item.weight
            item.bounds.set(x, top, x + keyW, top + height)
            x += keyW + gap
        }
    }

    private fun describeLetter(display: String, alts: List<String>): String {
        val base = if (display.length == 1 && display[0].isUpperCase()) {
            "chữ $display hoa"
        } else {
            display
        }
        return if (alts.isEmpty()) {
            base
        } else {
            "$base, nhấn giữ để chọn ${alts.joinToString(", ")}"
        }
    }
}
