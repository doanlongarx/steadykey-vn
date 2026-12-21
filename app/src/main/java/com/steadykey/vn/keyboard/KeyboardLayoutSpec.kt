package com.steadykey.vn.keyboard

import android.graphics.RectF
import com.steadykey.vn.storage.KeyboardThemeMode
import com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf

/**
 * Xây dựng bố cục phím lớn (QWERTY mở rộng, khoảng cách thoáng, nút Backspace tách biệt)
 * và tính toán tọa độ RectF chính xác theo kích thước thực của View.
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

    private val SYM_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val SYM_ROW_2 = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")")
    private val SYM_ROW_3 = listOf("*", "\"", "'", ":", ";", "!", "?")

    // Bố cục nửa bàn phím (Half-QWERTY kiểu Swoosh) cho người Parkinson rung mạnh / thất điều MSA:
    // Mỗi hàng chỉ 5 phím -> phím rộng gần gấp đôi, dễ bấm trúng hơn rõ rệt.
    private val HALF_VIET_LEFT = listOf("đ", "â", "ă", "ê")
    private val HALF_VIET_RIGHT = listOf("ô", "ơ", "ư", "đ")
    private val HALF_ROW_1_LEFT = listOf("q", "w", "e", "r", "t")
    private val HALF_ROW_1_RIGHT = listOf("y", "u", "i", "o", "p")
    private val HALF_ROW_2_LEFT = listOf("a", "s", "d", "f", "g")
    private val HALF_ROW_2_RIGHT = listOf("h", "j", "k", "l", ",")
    private val HALF_ROW_3_LEFT = listOf("z", "x", "c", "v")
    private val HALF_ROW_3_RIGHT = listOf("b", "n", "m", ".")
    private val HALF_SYM_1_LEFT = listOf("1", "2", "3", "4", "5")
    private val HALF_SYM_1_RIGHT = listOf("6", "7", "8", "9", "0")
    private val HALF_SYM_2_LEFT = listOf("@", "#", "$", "%", "&")
    private val HALF_SYM_2_RIGHT = listOf("-", "+", "(", ")", "/")
    private val HALF_SYM_3_LEFT = listOf("*", "\"", "'", ":")
    private val HALF_SYM_3_RIGHT = listOf(";", "!", "?", ".")

    private val PIXEL_TOP_DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val ALTERNATES_MAP = mapOf(
        "d" to listOf("đ"),
        "a" to listOf("â", "ă"),
        "e" to listOf("ê"),
        "o" to listOf("ô", "ơ"),
        "u" to listOf("ư")
    )

    private val PIXEL_ALTERNATES_MAP = mapOf(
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
        // 4 hàng phím chính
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
        activeHalf: KeyboardHalf? = null
    ): BuiltLayout {
        var nextId = 1
        val upper = shiftState != ShiftState.LOWER
        val showToolbar = isPixelMode || quickSettingsVisible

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
                        contentDescription = if (telexEnabled) "Chế độ Tiếng Việt Telex đang bật. Chạm để chuyển sang tiếng Anh" else "Chế độ tiếng Anh đang bật. Chạm để chuyển sang Tiếng Việt Telex"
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
                        contentDescription = if (vietnameseRowVisible) "Ẩn hàng phím phụ đ â ê ô ă ơ ư" else "Hiện hàng phím phụ đ â ê ô ă ơ ư"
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
                        contentDescription = "Đổi màu giao diện. Hiện tại: ${themeMode.displayLabel}"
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
                        contentDescription = "Độ trong suốt ${transparencyPercent} phần trăm. Chạm để thay đổi"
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

        if (activeHalf != null) {
            // Bố cục Half-QWERTY (5 phím/hàng, siêu to) dành riêng cho chế độ Parkinson.
            val isLeft = activeHalf == KeyboardHalf.LEFT
            if (vietnameseRowVisible && mode == KeyboardMode.LETTERS) {
                val vietKeys = if (isLeft) HALF_VIET_LEFT else HALF_VIET_RIGHT
                rows.add(
                    vietKeys.map { base ->
                        val display = if (upper) base.uppercase() else base
                        val descName = ALTERNATE_NAMES[base] ?: base
                        KeyItem(
                            id = nextId++,
                            code = display,
                            label = display,
                            output = display,
                            type = KeyType.CHARACTER,
                            weight = 1f,
                            contentDescription = if (upper) "$descName hoa" else descName
                        )
                    }
                )
            }

            if (mode == KeyboardMode.LETTERS) {
                val r1 = if (isLeft) HALF_ROW_1_LEFT else HALF_ROW_1_RIGHT
                val r2 = if (isLeft) HALF_ROW_2_LEFT else HALF_ROW_2_RIGHT
                val r3 = if (isLeft) HALF_ROW_3_LEFT else HALF_ROW_3_RIGHT
                rows.add(
                    r1.map { ch ->
                        val display = if (upper) ch.uppercase() else ch
                        val alts = ALTERNATES_MAP[ch]?.map { if (upper) it.uppercase() else it }.orEmpty()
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
                rows.add(
                    r2.map { ch ->
                        val display = if (upper) ch.uppercase() else ch
                        val alts = ALTERNATES_MAP[ch]?.map { if (upper) it.uppercase() else it }.orEmpty()
                        KeyItem(
                            id = nextId++,
                            code = display,
                            label = display,
                            output = display,
                            type = KeyType.CHARACTER,
                            weight = 1f,
                            alternates = alts,
                            contentDescription = if (ch == ",") "dấu phẩy" else describeLetter(display, alts)
                        )
                    }
                )
                val halfRow3 = mutableListOf<KeyItem>()
                val shiftLabel = when (shiftState) {
                    ShiftState.LOWER -> "⇧"
                    ShiftState.SHIFTED -> "⬆"
                    ShiftState.CAPS_LOCK -> "⇪"
                }
                halfRow3.add(
                    KeyItem(
                        id = nextId++,
                        code = "shift",
                        label = shiftLabel,
                        output = "",
                        type = KeyType.SHIFT,
                        weight = 1.05f,
                        isActive = shiftState != ShiftState.LOWER,
                        contentDescription = "Chữ hoa"
                    )
                )
                for (ch in r3) {
                    val isLetter = ch[0].isLetter()
                    val display = if (upper && isLetter) ch.uppercase() else ch
                    halfRow3.add(
                        KeyItem(
                            id = nextId++,
                            code = display,
                            label = display,
                            output = display,
                            type = KeyType.CHARACTER,
                            weight = 1f,
                            contentDescription = if (ch == ".") "dấu chấm" else if (upper) "chữ $display hoa" else display
                        )
                    )
                }
                rows.add(halfRow3)
            } else {
                val s1 = if (isLeft) HALF_SYM_1_LEFT else HALF_SYM_1_RIGHT
                val s2 = if (isLeft) HALF_SYM_2_LEFT else HALF_SYM_2_RIGHT
                val s3 = if (isLeft) HALF_SYM_3_LEFT else HALF_SYM_3_RIGHT
                rows.add(s1.map { sym ->
                    KeyItem(id = nextId++, code = sym, label = sym, output = sym, type = KeyType.CHARACTER, weight = 1f, contentDescription = sym)
                })
                rows.add(s2.map { sym ->
                    KeyItem(id = nextId++, code = sym, label = sym, output = sym, type = KeyType.CHARACTER, weight = 1f, contentDescription = sym)
                })
                val symR3 = mutableListOf<KeyItem>()
                symR3.add(
                    KeyItem(
                        id = nextId++,
                        code = "half_switch_sym",
                        label = if (isLeft) "▶" else "◀",
                        output = "",
                        type = KeyType.HALF_SWITCH,
                        weight = 1.05f,
                        isActive = true,
                        contentDescription = if (isLeft) "Chuyển sang nửa phải" else "Chuyển sang nửa trái"
                    )
                )
                for (sym in s3) {
                    symR3.add(KeyItem(id = nextId++, code = sym, label = sym, output = sym, type = KeyType.CHARACTER, weight = 1f, contentDescription = sym))
                }
                rows.add(symR3)
            }

            // Hàng đáy giống hệt nhau trên cả 2 nửa để giữ trí nhớ cơ bắp (muscle memory).
            rows.add(
                listOf(
                    KeyItem(
                        id = nextId++,
                        code = if (mode == KeyboardMode.LETTERS) "mode_sym" else "mode_abc",
                        label = if (mode == KeyboardMode.LETTERS) "?123" else "ABC",
                        output = "",
                        type = if (mode == KeyboardMode.LETTERS) KeyType.MODE_SYMBOLS else KeyType.MODE_LETTERS,
                        weight = 1.05f,
                        contentDescription = if (mode == KeyboardMode.LETTERS) "Chuyển sang số và ký tự. Nhấn giữ để mở cài đặt nhanh" else "Quay lại bàn phím chữ"
                    ),
                    KeyItem(
                        id = nextId++,
                        code = "half_switch",
                        label = if (isLeft) "▶ Phải" else "◀ Trái",
                        output = "",
                        type = KeyType.HALF_SWITCH,
                        weight = 1.35f,
                        isActive = true,
                        contentDescription = if (isLeft) "Đang ở nửa trái. Chạm để chuyển sang nửa phải" else "Đang ở nửa phải. Chạm để chuyển sang nửa trái"
                    ),
                    KeyItem(
                        id = nextId++,
                        code = "space",
                        label = if (telexEnabled) "Cách" else "Space",
                        output = " ",
                        type = KeyType.SPACE,
                        weight = 1.65f,
                        contentDescription = "Phím cách"
                    ),
                    KeyItem(
                        id = nextId++,
                        code = "backspace",
                        label = "⌫",
                        output = "",
                        type = KeyType.BACKSPACE,
                        weight = 1.15f,
                        contentDescription = "Xóa lùi 1 ký tự"
                    ),
                    KeyItem(
                        id = nextId++,
                        code = "enter",
                        label = enterLabel,
                        output = "\n",
                        type = KeyType.ENTER,
                        weight = 1.15f,
                        contentDescription = if (enterLabel == "↵") "Xuống dòng" else enterLabel
                    )
                )
            )
        } else {
            if (vietnameseRowVisible && mode == KeyboardMode.LETTERS) {
                rows.add(
                    VIET_ROW_LOWER.map { base ->
                        val display = if (upper) base.uppercase() else base
                        val descName = ALTERNATE_NAMES[base] ?: base
                        KeyItem(
                            id = nextId++,
                            code = display,
                            label = display,
                            output = display,
                            type = KeyType.CHARACTER,
                            weight = 1f,
                            contentDescription = if (upper) "$descName hoa" else descName
                        )
                    }
                )
            }
            if (mode == KeyboardMode.LETTERS) {
            rows.add(
                ROW_1.mapIndexed { idx, ch ->
                    val display = if (upper) ch.uppercase() else ch
                    val altMap = if (isPixelMode) PIXEL_ALTERNATES_MAP else ALTERNATES_MAP
                    val alts = altMap[ch]?.map { if (upper && it[0].isLetter()) it.uppercase() else it }.orEmpty()
                    val sub = if (isPixelMode) PIXEL_TOP_DIGITS[idx] else ""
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
                    val altMap = if (isPixelMode) PIXEL_ALTERNATES_MAP else ALTERNATES_MAP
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
            val shiftLabel = when (shiftState) {
                ShiftState.LOWER -> "⇧"
                ShiftState.SHIFTED -> "⬆"
                ShiftState.CAPS_LOCK -> "⇪"
            }
            val shiftDesc = when (shiftState) {
                ShiftState.LOWER -> "Chữ hoa"
                ShiftState.SHIFTED -> "Đang bật viết hoa 1 chữ, chạm để khóa viết hoa"
                ShiftState.CAPS_LOCK -> "Đang khóa viết hoa, chạm để tắt"
            }
            row3.add(
                KeyItem(
                    id = nextId++,
                    code = "shift",
                    label = shiftLabel,
                    output = "",
                    type = KeyType.SHIFT,
                    weight = if (isPixelMode) 1.5f else 1.45f,
                    isActive = shiftState != ShiftState.LOWER,
                    contentDescription = shiftDesc
                )
            )
            for (ch in ROW_3) {
                val display = if (upper) ch.uppercase() else ch
                row3.add(
                    KeyItem(
                        id = nextId++,
                        code = display,
                        label = display,
                        output = display,
                        type = KeyType.CHARACTER,
                        weight = 1f,
                        contentDescription = if (upper) "chữ $display hoa" else display
                    )
                )
            }
            row3.add(
                KeyItem(
                    id = nextId++,
                    code = "backspace",
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = if (isPixelMode) 1.5f else 1.75f,
                    contentDescription = "Xóa lùi. Nhấn giữ để xóa liên tục"
                )
            )
            rows.add(row3)

            rows.add(
                buildList {
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "mode_sym",
                            label = "?123",
                            output = "",
                            type = KeyType.MODE_SYMBOLS,
                            weight = if (showEmojiKey) 1.35f else if (isPixelMode) 1.5f else 1.55f,
                            contentDescription = if (isPixelMode) {
                                "Chuyển sang số và ký tự đặc biệt"
                            } else {
                                "Chuyển sang số và ký tự đặc biệt. Nhấn giữ để bật hoặc ẩn cài đặt nhanh"
                            }
                        )
                    )
                    if (showEmojiKey) {
                        add(
                            KeyItem(
                                id = nextId++,
                                code = "emoji",
                                label = "☺",
                                output = "",
                                type = KeyType.EMOJI,
                                weight = 1.12f,
                                contentDescription = "Mở bảng biểu tượng cảm xúc và mặt cười"
                            )
                        )
                    }
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "comma",
                            label = ",",
                            output = ",",
                            type = KeyType.CHARACTER,
                            weight = if (showEmojiKey) 0.85f else 1.0f,
                            contentDescription = "dấu phẩy"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "space",
                            label = if (telexEnabled) "Tiếng Việt" else if (isPixelMode) "English" else "Khoảng trắng",
                            output = " ",
                            type = KeyType.SPACE,
                            weight = if (showEmojiKey) 3.73f else if (isPixelMode) 4.5f else 4.2f,
                            contentDescription = if (isPixelMode) "Phím cách, vuốt ngang để di chuyển con trỏ" else "Phím cách"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "period",
                            label = ".",
                            output = ".",
                            type = KeyType.CHARACTER,
                            weight = if (showEmojiKey) 0.85f else 1.0f,
                            contentDescription = "dấu chấm"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "enter",
                            label = enterLabel,
                            output = "\n",
                            type = KeyType.ENTER,
                            weight = if (showEmojiKey) 1.45f else if (isPixelMode) 1.5f else 1.95f,
                            contentDescription = if (enterLabel == "↵") "Xuống dòng" else enterLabel
                        )
                    )
                }
            )
        } else {
            rows.add(
                SYM_ROW_1.map { sym ->
                    KeyItem(
                        id = nextId++,
                        code = sym,
                        label = sym,
                        output = sym,
                        type = KeyType.CHARACTER,
                        weight = 1f,
                        contentDescription = sym
                    )
                }
            )
            rows.add(
                SYM_ROW_2.map { sym ->
                    KeyItem(
                        id = nextId++,
                        code = sym,
                        label = sym,
                        output = sym,
                        type = KeyType.CHARACTER,
                        weight = 1f,
                        contentDescription = sym
                    )
                }
            )
            val symRow3 = mutableListOf<KeyItem>()
            for (sym in SYM_ROW_3) {
                symRow3.add(
                    KeyItem(
                        id = nextId++,
                        code = sym,
                        label = sym,
                        output = sym,
                        type = KeyType.CHARACTER,
                        weight = 1f,
                        contentDescription = sym
                    )
                )
            }
            symRow3.add(
                KeyItem(
                    id = nextId++,
                    code = "backspace",
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = 1.85f,
                    contentDescription = "Xóa lùi. Nhấn giữ để xóa từng từ"
                )
            )
            rows.add(symRow3)
            rows.add(
                buildList {
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "mode_abc",
                            label = "ABC",
                            output = "",
                            type = KeyType.MODE_LETTERS,
                            weight = if (showEmojiKey) 1.4f else 1.6f,
                            contentDescription = "Quay lại bàn phím chữ. Nhấn giữ để bật hoặc ẩn cài đặt nhanh"
                        )
                    )
                    if (showEmojiKey) {
                        add(
                            KeyItem(
                                id = nextId++,
                                code = "emoji",
                                label = "☺",
                                output = "",
                                type = KeyType.EMOJI,
                                weight = 1.12f,
                                contentDescription = "Mở bảng biểu tượng cảm xúc và mặt cười"
                            )
                        )
                    }
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "comma",
                            label = ",",
                            output = ",",
                            type = KeyType.CHARACTER,
                            weight = if (showEmojiKey) 0.85f else 1.0f,
                            contentDescription = "dấu phẩy"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "space",
                            label = "Khoảng trắng",
                            output = " ",
                            type = KeyType.SPACE,
                            weight = if (showEmojiKey) 3.68f else 4.1f,
                            contentDescription = "Phím cách"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "period",
                            label = ".",
                            output = ".",
                            type = KeyType.CHARACTER,
                            weight = if (showEmojiKey) 0.85f else 1.0f,
                            contentDescription = "dấu chấm"
                        )
                    )
                    add(
                        KeyItem(
                            id = nextId++,
                            code = "enter",
                            label = enterLabel,
                            output = "\n",
                            type = KeyType.ENTER,
                            weight = if (showEmojiKey) 1.45f else 1.95f,
                            contentDescription = if (enterLabel == "↵") "Xuống dòng" else enterLabel
                        )
                    )
                }
            )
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
                metrics.sidePaddingPx + usableWidth * if (isPixelMode) 0.05f else 0.032f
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
                backspaceExtraGap = if (activeHalf == null) metrics.backspaceExtraGapPx else 0f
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
