package com.steadykey.vn.keyboard

import android.graphics.Color
import com.steadykey.vn.storage.KeyboardThemeMode
import com.steadykey.vn.storage.PressHighlightColor

/**
 * Bảng màu cho [KeyboardCanvasView] và [LandscapeComposePanelView].
 * Hỗ trợ chỉnh độ trong suốt riêng cho **mặt phím** (0–90%) và **nền bàn phím** (0–100%)
 * trên TẤT CẢ các giao diện, cùng tùy chọn bật/tắt & đổi màu khi nhấn phím.
 */
data class KeyboardPalette(
    val background: Int,
    val toolbarBg: Int,
    val toolbarDivider: Int,
    val keyBg: Int,
    val keyBorder: Int,
    val keyLip: Int,
    val keyPressedBg: Int,
    val keyPressedLip: Int,
    val keyPressedBorder: Int,
    val keyText: Int,
    val keyPressedText: Int,
    val hintDotColor: Int,
    val actionKeyBg: Int,
    val actionKeyLip: Int,
    val actionKeyActiveBg: Int,
    val actionKeyText: Int,
    val actionKeyActiveText: Int,
    val backspaceBg: Int,
    val backspaceBorder: Int,
    val backspaceLip: Int,
    val backspaceText: Int,
    val enterBg: Int,
    val enterLip: Int,
    val enterText: Int,
    val popupBg: Int,
    val popupBorder: Int,
    val popupText: Int,
    val popupAltSelectedBg: Int,
    val popupAltSelectedText: Int,
    val progressRingTrack: Int,
    val progressRingActive: Int,
    val borderStrokeDp: Float,
    val pressHighlightEnabled: Boolean,
    val isPixelStyle: Boolean = false,
    val isPebbleStyle: Boolean = false,
    val subLabelColor: Int = Color.parseColor("#9AA0A6"),
    val frostedFallbackBlurPercent: Int = 0
) {
    companion object {
        internal fun computeEffectiveBackgroundAlpha(
            bgTransparencyPercent: Int,
            frostedFallbackBlurPercent: Int
        ): Int {
            val bgT = bgTransparencyPercent.coerceIn(0, 100)
            val frostedBlur = frostedFallbackBlurPercent.coerceIn(0, 100)
            val rawBgAlpha = (255f * (100 - bgT) / 100f).toInt().coerceIn(0, 255)
            // Khi người dùng bật Blur nhưng hệ thống (ví dụ MIUI/HyperOS trên Mi Pad 5, Tiết kiệm pin,
            // hoặc Android < 12) tắt cross-window blur phần cứng: tự động nâng nền sang lớp kính mờ
            // (frosted glass ~57%–85% theo thanh Làm mờ nền) để không bị trong suốt thô.
            val frostedMinAlpha = if (frostedBlur > 0) {
                (145f + (frostedBlur / 100f) * 73f).toInt().coerceIn(145, 218)
            } else {
                0
            }
            return maxOf(rawBgAlpha, frostedMinAlpha)
        }

        fun from(
            mode: KeyboardThemeMode,
            keyTransparencyPercent: Int = 0,
            bgTransparencyPercent: Int = 0,
            pressHighlightEnabled: Boolean = true,
            pressHighlightColor: PressHighlightColor = PressHighlightColor.THEME_DEFAULT,
            isPixelMode: Boolean = false,
            frostedFallbackBlurPercent: Int = 0
        ): KeyboardPalette {
            val base = if (isPixelMode) pixelBasePaletteFor(mode) else basePaletteFor(mode)
            val keyT = keyTransparencyPercent.coerceIn(0, 90)
            val bgT = bgTransparencyPercent.coerceIn(0, 100)
            val frostedBlur = frostedFallbackBlurPercent.coerceIn(0, 100)
            val isPebble = base.isPebbleStyle

            val bgAlpha = computeEffectiveBackgroundAlpha(bgT, frostedBlur)
            val rawToolbarAlpha = (255f * (100 - bgT) / 100f).toInt().coerceIn(if (isPixelMode) 0 else 55, 255)
            val toolbarAlpha = maxOf(rawToolbarAlpha, bgAlpha)
            val dividerAlpha = if (isPixelMode || isPebble) 0 else (255f * (100 - bgT * 0.55f) / 100f).toInt().coerceIn(90, 255)

            val keyAlpha = (255f * (100 - keyT) / 100f).toInt().coerceIn(24, 255)
            val borderAlpha = if (isPixelMode) {
                Color.alpha(base.keyBorder)
            } else {
                (255f * (100 - keyT * 0.45f) / 100f).toInt().coerceIn(115, 255)
            }
            val lipAlpha = when {
                isPixelMode && !isPebble -> 0
                keyT == 0 -> 255
                keyT >= 60 -> 0
                else -> (255f * (100 - keyT) / 100f * 0.55f).toInt().coerceIn(0, 255)
            }

            // Màu khi nhấn phím: cho phép chọn màu riêng và luôn đủ độ đậm để nhìn rõ phản hồi.
            val pressedAlpha = if (keyT == 0) 255 else keyAlpha.coerceAtLeast(190)
            val customBg = pressHighlightColor.bgColorOrNull()
            val customLip = pressHighlightColor.lipColorOrNull()
            val customBorder = pressHighlightColor.borderColorOrNull()
            val customText = pressHighlightColor.textColorOrNull()

            val resolvedPressedBg = withAlpha(customBg ?: base.keyPressedBg, pressedAlpha)
            val resolvedPressedLip = if (isPixelMode && !isPebble) {
                Color.TRANSPARENT
            } else {
                withAlpha(customLip ?: base.keyPressedLip, lipAlpha.coerceAtLeast(if (keyT >= 60) 0 else 90))
            }
            val resolvedPressedBorder = if (isPixelMode && !isPebble && customBorder == null) {
                Color.TRANSPARENT
            } else {
                customBorder ?: base.keyPressedBorder
            }
            val resolvedPressedText = customText ?: base.keyPressedText

            return base.copy(
                background = withAlpha(base.background, bgAlpha),
                toolbarBg = withAlpha(base.toolbarBg, toolbarAlpha),
                toolbarDivider = withAlpha(base.toolbarDivider, dividerAlpha),
                keyBg = withAlpha(base.keyBg, keyAlpha),
                keyBorder = withAlpha(base.keyBorder, borderAlpha),
                keyLip = withAlpha(base.keyLip, lipAlpha),
                keyPressedBg = resolvedPressedBg,
                keyPressedLip = resolvedPressedLip,
                keyPressedBorder = resolvedPressedBorder,
                keyPressedText = resolvedPressedText,
                actionKeyBg = withAlpha(base.actionKeyBg, keyAlpha),
                actionKeyLip = withAlpha(base.actionKeyLip, lipAlpha),
                actionKeyActiveBg = withAlpha(base.actionKeyActiveBg, keyAlpha.coerceAtLeast(140)),
                backspaceBg = withAlpha(base.backspaceBg, keyAlpha.coerceAtLeast(if (keyT == 0) 255 else 48)),
                backspaceBorder = withAlpha(base.backspaceBorder, if (isPixelMode && !isPebble) Color.alpha(base.backspaceBorder) else borderAlpha),
                backspaceLip = withAlpha(base.backspaceLip, lipAlpha),
                enterBg = withAlpha(base.enterBg, keyAlpha.coerceAtLeast(if (keyT == 0) 255 else 160)),
                enterLip = withAlpha(base.enterLip, lipAlpha),
                popupBg = withAlpha(base.popupBg, (255f * (100 - keyT * 0.25f) / 100f).toInt().coerceIn(195, 255)),
                pressHighlightEnabled = pressHighlightEnabled,
                isPixelStyle = isPixelMode,
                isPebbleStyle = isPebble,
                frostedFallbackBlurPercent = frostedBlur
            )
        }

        private fun pixelBasePaletteFor(mode: KeyboardThemeMode): KeyboardPalette {
            return when (mode) {
                KeyboardThemeMode.HIGH_CONTRAST_DARK -> KeyboardPalette(
                    background = Color.parseColor("#1B1C20"),
                    toolbarBg = Color.parseColor("#1B1C20"),
                    toolbarDivider = Color.TRANSPARENT,
                    keyBg = Color.parseColor("#32343A"),
                    keyBorder = Color.TRANSPARENT,
                    keyLip = Color.TRANSPARENT,
                    keyPressedBg = Color.parseColor("#4D5059"),
                    keyPressedLip = Color.TRANSPARENT,
                    keyPressedBorder = Color.TRANSPARENT,
                    keyText = Color.parseColor("#E3E3E3"),
                    keyPressedText = Color.parseColor("#FFFFFF"),
                    hintDotColor = Color.parseColor("#9AA0A6"),
                    actionKeyBg = Color.parseColor("#2A2D34"),
                    actionKeyLip = Color.TRANSPARENT,
                    actionKeyActiveBg = Color.parseColor("#A8C7FA"),
                    actionKeyText = Color.parseColor("#E3E3E3"),
                    actionKeyActiveText = Color.parseColor("#062E6F"),
                    backspaceBg = Color.parseColor("#2A2D34"),
                    backspaceBorder = Color.TRANSPARENT,
                    backspaceLip = Color.TRANSPARENT,
                    backspaceText = Color.parseColor("#E3E3E3"),
                    enterBg = Color.parseColor("#A8C7FA"),
                    enterLip = Color.TRANSPARENT,
                    enterText = Color.parseColor("#062E6F"),
                    popupBg = Color.parseColor("#3E4047"),
                    popupBorder = Color.parseColor("#545761"),
                    popupText = Color.parseColor("#FFFFFF"),
                    popupAltSelectedBg = Color.parseColor("#A8C7FA"),
                    popupAltSelectedText = Color.parseColor("#062E6F"),
                    progressRingTrack = Color.parseColor("#4A4D57"),
                    progressRingActive = Color.parseColor("#A8C7FA"),
                    borderStrokeDp = 0.75f,
                    pressHighlightEnabled = true,
                    isPixelStyle = true,
                    subLabelColor = Color.parseColor("#9AA0A6")
                )

                KeyboardThemeMode.OCEAN_TEAL -> KeyboardPalette(
                    background = Color.parseColor("#0D1922"),
                    toolbarBg = Color.parseColor("#0D1922"),
                    toolbarDivider = Color.TRANSPARENT,
                    keyBg = Color.parseColor("#1D3342"),
                    keyBorder = Color.TRANSPARENT,
                    keyLip = Color.TRANSPARENT,
                    keyPressedBg = Color.parseColor("#2E556B"),
                    keyPressedLip = Color.TRANSPARENT,
                    keyPressedBorder = Color.TRANSPARENT,
                    keyText = Color.parseColor("#E6F4FA"),
                    keyPressedText = Color.parseColor("#FFFFFF"),
                    hintDotColor = Color.parseColor("#7DD3E8"),
                    actionKeyBg = Color.parseColor("#142633"),
                    actionKeyLip = Color.TRANSPARENT,
                    actionKeyActiveBg = Color.parseColor("#7DD3E8"),
                    actionKeyText = Color.parseColor("#D8F1FA"),
                    actionKeyActiveText = Color.parseColor("#062733"),
                    backspaceBg = Color.parseColor("#142633"),
                    backspaceBorder = Color.TRANSPARENT,
                    backspaceLip = Color.TRANSPARENT,
                    backspaceText = Color.parseColor("#D8F1FA"),
                    enterBg = Color.parseColor("#7DD3E8"),
                    enterLip = Color.TRANSPARENT,
                    enterText = Color.parseColor("#062733"),
                    popupBg = Color.parseColor("#244254"),
                    popupBorder = Color.parseColor("#4D939E"),
                    popupText = Color.parseColor("#FFFFFF"),
                    popupAltSelectedBg = Color.parseColor("#7DD3E8"),
                    popupAltSelectedText = Color.parseColor("#062733"),
                    progressRingTrack = Color.parseColor("#2E556B"),
                    progressRingActive = Color.parseColor("#7DD3E8"),
                    borderStrokeDp = 0.75f,
                    pressHighlightEnabled = true,
                    isPixelStyle = true,
                    subLabelColor = Color.parseColor("#8AC2D4")
                )

                KeyboardThemeMode.PEBBLE_SLATE -> pebbleBasePalette(isPixelStyle = true)

                KeyboardThemeMode.HIGH_CONTRAST_LIGHT -> KeyboardPalette(
                    background = Color.parseColor("#EEF2F8"),
                    toolbarBg = Color.parseColor("#EEF2F8"),
                    toolbarDivider = Color.TRANSPARENT,
                    keyBg = Color.parseColor("#FFFFFF"),
                    keyBorder = Color.parseColor("#18000000"),
                    keyLip = Color.TRANSPARENT,
                    keyPressedBg = Color.parseColor("#DCE3EE"),
                    keyPressedLip = Color.TRANSPARENT,
                    keyPressedBorder = Color.TRANSPARENT,
                    keyText = Color.parseColor("#1F1F1F"),
                    keyPressedText = Color.parseColor("#111111"),
                    hintDotColor = Color.parseColor("#5F6368"),
                    actionKeyBg = Color.parseColor("#DCE3EE"),
                    actionKeyLip = Color.TRANSPARENT,
                    actionKeyActiveBg = Color.parseColor("#1A73E8"),
                    actionKeyText = Color.parseColor("#1F1F1F"),
                    actionKeyActiveText = Color.parseColor("#FFFFFF"),
                    backspaceBg = Color.parseColor("#DCE3EE"),
                    backspaceBorder = Color.TRANSPARENT,
                    backspaceLip = Color.TRANSPARENT,
                    backspaceText = Color.parseColor("#1F1F1F"),
                    enterBg = Color.parseColor("#0B57D0"),
                    enterLip = Color.TRANSPARENT,
                    enterText = Color.parseColor("#FFFFFF"),
                    popupBg = Color.parseColor("#FFFFFF"),
                    popupBorder = Color.parseColor("#CBD5E1"),
                    popupText = Color.parseColor("#1F1F1F"),
                    popupAltSelectedBg = Color.parseColor("#0B57D0"),
                    popupAltSelectedText = Color.parseColor("#FFFFFF"),
                    progressRingTrack = Color.parseColor("#CBD5E1"),
                    progressRingActive = Color.parseColor("#0B57D0"),
                    borderStrokeDp = 0.75f,
                    pressHighlightEnabled = true,
                    isPixelStyle = true,
                    subLabelColor = Color.parseColor("#5F6368")
                )

                KeyboardThemeMode.HIGH_CONTRAST_YELLOW_BLACK -> KeyboardPalette(
                    background = Color.parseColor("#000000"),
                    toolbarBg = Color.parseColor("#000000"),
                    toolbarDivider = Color.TRANSPARENT,
                    keyBg = Color.parseColor("#1A1A1A"),
                    keyBorder = Color.parseColor("#FFE600"),
                    keyLip = Color.TRANSPARENT,
                    keyPressedBg = Color.parseColor("#FFE600"),
                    keyPressedLip = Color.TRANSPARENT,
                    keyPressedBorder = Color.parseColor("#FFE600"),
                    keyText = Color.parseColor("#FFE600"),
                    keyPressedText = Color.parseColor("#000000"),
                    hintDotColor = Color.parseColor("#FFFFFF"),
                    actionKeyBg = Color.parseColor("#242400"),
                    actionKeyLip = Color.TRANSPARENT,
                    actionKeyActiveBg = Color.parseColor("#FFE600"),
                    actionKeyText = Color.parseColor("#FFE600"),
                    actionKeyActiveText = Color.parseColor("#000000"),
                    backspaceBg = Color.parseColor("#242400"),
                    backspaceBorder = Color.parseColor("#FFE600"),
                    backspaceLip = Color.TRANSPARENT,
                    backspaceText = Color.parseColor("#FFE600"),
                    enterBg = Color.parseColor("#FFE600"),
                    enterLip = Color.TRANSPARENT,
                    enterText = Color.parseColor("#000000"),
                    popupBg = Color.parseColor("#111111"),
                    popupBorder = Color.parseColor("#FFE600"),
                    popupText = Color.parseColor("#FFE600"),
                    popupAltSelectedBg = Color.parseColor("#FFE600"),
                    popupAltSelectedText = Color.parseColor("#000000"),
                    progressRingTrack = Color.parseColor("#4D4300"),
                    progressRingActive = Color.parseColor("#FFE600"),
                    borderStrokeDp = 1.25f,
                    pressHighlightEnabled = true,
                    isPixelStyle = true,
                    subLabelColor = Color.parseColor("#D4C200")
                )
            }
        }

        private fun basePaletteFor(mode: KeyboardThemeMode): KeyboardPalette {
            return when (mode) {
                KeyboardThemeMode.HIGH_CONTRAST_DARK -> KeyboardPalette(
                    background = Color.parseColor("#151824"),
                    toolbarBg = Color.parseColor("#151824"),
                    toolbarDivider = Color.parseColor("#282E42"),
                    keyBg = Color.parseColor("#222738"),
                    keyBorder = Color.parseColor("#32394F"),
                    keyLip = Color.parseColor("#2D3348"),
                    keyPressedBg = Color.parseColor("#5B606E"),
                    keyPressedLip = Color.parseColor("#7B8190"),
                    keyPressedBorder = Color.parseColor("#8D93A5"),
                    keyText = Color.parseColor("#FFFFFF"),
                    keyPressedText = Color.parseColor("#FFFFFF"),
                    hintDotColor = Color.parseColor("#94A3B8"),
                    actionKeyBg = Color.parseColor("#1D2232"),
                    actionKeyLip = Color.parseColor("#272D40"),
                    actionKeyActiveBg = Color.parseColor("#5B606E"),
                    actionKeyText = Color.parseColor("#E2E8F0"),
                    actionKeyActiveText = Color.parseColor("#FFFFFF"),
                    backspaceBg = Color.parseColor("#3B2029"),
                    backspaceBorder = Color.parseColor("#7F394A"),
                    backspaceLip = Color.parseColor("#522935"),
                    backspaceText = Color.parseColor("#FECDD3"),
                    enterBg = Color.parseColor("#1E3A2F"),
                    enterLip = Color.parseColor("#2A5243"),
                    enterText = Color.parseColor("#BBF7D0"),
                    popupBg = Color.parseColor("#2A3044"),
                    popupBorder = Color.parseColor("#8D93A5"),
                    popupText = Color.parseColor("#FFFFFF"),
                    popupAltSelectedBg = Color.parseColor("#5B606E"),
                    popupAltSelectedText = Color.parseColor("#FFFFFF"),
                    progressRingTrack = Color.parseColor("#3B4258"),
                    progressRingActive = Color.parseColor("#93C5FD"),
                    borderStrokeDp = 1.25f,
                    pressHighlightEnabled = true
                )

                KeyboardThemeMode.OCEAN_TEAL -> KeyboardPalette(
                    background = Color.parseColor("#08131E"),
                    toolbarBg = Color.parseColor("#08131E"),
                    toolbarDivider = Color.parseColor("#214552"),
                    keyBg = Color.parseColor("#172B3A"),
                    keyBorder = Color.parseColor("#4D939E"),
                    keyLip = Color.parseColor("#0F1E2A"),
                    keyPressedBg = Color.parseColor("#2B5E6E"),
                    keyPressedLip = Color.parseColor("#1C3E4A"),
                    keyPressedBorder = Color.parseColor("#7DD3E8"),
                    keyText = Color.parseColor("#F8FAFC"),
                    keyPressedText = Color.parseColor("#FFFFFF"),
                    hintDotColor = Color.parseColor("#7DD3E8"),
                    actionKeyBg = Color.parseColor("#11212E"),
                    actionKeyLip = Color.parseColor("#0B1721"),
                    actionKeyActiveBg = Color.parseColor("#2B5E6E"),
                    actionKeyText = Color.parseColor("#E0F2FE"),
                    actionKeyActiveText = Color.parseColor("#FFFFFF"),
                    backspaceBg = Color.parseColor("#2E1B24"),
                    backspaceBorder = Color.parseColor("#9A4A5E"),
                    backspaceLip = Color.parseColor("#1D1017"),
                    backspaceText = Color.parseColor("#FECDD3"),
                    enterBg = Color.parseColor("#134648"),
                    enterLip = Color.parseColor("#0C2F31"),
                    enterText = Color.parseColor("#CCFBF1"),
                    popupBg = Color.parseColor("#142B3A"),
                    popupBorder = Color.parseColor("#7DD3E8"),
                    popupText = Color.parseColor("#FFFFFF"),
                    popupAltSelectedBg = Color.parseColor("#2B5E6E"),
                    popupAltSelectedText = Color.parseColor("#FFFFFF"),
                    progressRingTrack = Color.parseColor("#1E3A4A"),
                    progressRingActive = Color.parseColor("#67E8F9"),
                    borderStrokeDp = 1.4f,
                    pressHighlightEnabled = true
                )

                KeyboardThemeMode.PEBBLE_SLATE -> pebbleBasePalette(isPixelStyle = false)

                KeyboardThemeMode.HIGH_CONTRAST_LIGHT -> KeyboardPalette(
                    background = Color.parseColor("#E2E8F0"),
                    toolbarBg = Color.parseColor("#E2E8F0"),
                    toolbarDivider = Color.parseColor("#94A3B8"),
                    keyBg = Color.parseColor("#FFFFFF"),
                    keyBorder = Color.parseColor("#94A3B8"),
                    keyLip = Color.parseColor("#CBD5E1"),
                    keyPressedBg = Color.parseColor("#1D4ED8"),
                    keyPressedLip = Color.parseColor("#1E3A8A"),
                    keyPressedBorder = Color.parseColor("#1D4ED8"),
                    keyText = Color.parseColor("#0F172A"),
                    keyPressedText = Color.parseColor("#FFFFFF"),
                    hintDotColor = Color.parseColor("#1D4ED8"),
                    actionKeyBg = Color.parseColor("#CBD5E1"),
                    actionKeyLip = Color.parseColor("#94A3B8"),
                    actionKeyActiveBg = Color.parseColor("#1D4ED8"),
                    actionKeyText = Color.parseColor("#0F172A"),
                    actionKeyActiveText = Color.parseColor("#FFFFFF"),
                    backspaceBg = Color.parseColor("#FEE2E2"),
                    backspaceBorder = Color.parseColor("#B91C1C"),
                    backspaceLip = Color.parseColor("#FCA5A5"),
                    backspaceText = Color.parseColor("#7F1D1D"),
                    enterBg = Color.parseColor("#166534"),
                    enterLip = Color.parseColor("#14532D"),
                    enterText = Color.parseColor("#FFFFFF"),
                    popupBg = Color.parseColor("#FFFFFF"),
                    popupBorder = Color.parseColor("#1D4ED8"),
                    popupText = Color.parseColor("#0F172A"),
                    popupAltSelectedBg = Color.parseColor("#1D4ED8"),
                    popupAltSelectedText = Color.parseColor("#FFFFFF"),
                    progressRingTrack = Color.parseColor("#CBD5E1"),
                    progressRingActive = Color.parseColor("#1D4ED8"),
                    borderStrokeDp = 1.5f,
                    pressHighlightEnabled = true
                )

                KeyboardThemeMode.HIGH_CONTRAST_YELLOW_BLACK -> KeyboardPalette(
                    background = Color.parseColor("#000000"),
                    toolbarBg = Color.parseColor("#000000"),
                    toolbarDivider = Color.parseColor("#FFE600"),
                    keyBg = Color.parseColor("#0A0A0A"),
                    keyBorder = Color.parseColor("#FFE600"),
                    keyLip = Color.parseColor("#7A6E00"),
                    keyPressedBg = Color.parseColor("#FFE600"),
                    keyPressedLip = Color.parseColor("#FFFFFF"),
                    keyPressedBorder = Color.parseColor("#FFE600"),
                    keyText = Color.parseColor("#FFE600"),
                    keyPressedText = Color.parseColor("#000000"),
                    hintDotColor = Color.parseColor("#FFFFFF"),
                    actionKeyBg = Color.parseColor("#1A1A00"),
                    actionKeyLip = Color.parseColor("#7A6E00"),
                    actionKeyActiveBg = Color.parseColor("#FFE600"),
                    actionKeyText = Color.parseColor("#FFE600"),
                    actionKeyActiveText = Color.parseColor("#000000"),
                    backspaceBg = Color.parseColor("#2A0000"),
                    backspaceBorder = Color.parseColor("#FF5252"),
                    backspaceLip = Color.parseColor("#991B1B"),
                    backspaceText = Color.parseColor("#FF8A80"),
                    enterBg = Color.parseColor("#FFE600"),
                    enterLip = Color.parseColor("#B3A100"),
                    enterText = Color.parseColor("#000000"),
                    popupBg = Color.parseColor("#000000"),
                    popupBorder = Color.parseColor("#FFE600"),
                    popupText = Color.parseColor("#FFE600"),
                    popupAltSelectedBg = Color.parseColor("#FFE600"),
                    popupAltSelectedText = Color.parseColor("#000000"),
                    progressRingTrack = Color.parseColor("#4D4300"),
                    progressRingActive = Color.parseColor("#FFE600"),
                    borderStrokeDp = 2.5f,
                    pressHighlightEnabled = true
                )
            }
        }

        private fun pebbleBasePalette(isPixelStyle: Boolean): KeyboardPalette {
            return KeyboardPalette(
                background = Color.parseColor("#223446"),
                toolbarBg = Color.parseColor("#223446"),
                toolbarDivider = Color.TRANSPARENT,
                keyBg = Color.parseColor("#2C2E33"),
                keyBorder = Color.parseColor("#474A52"),
                keyLip = Color.parseColor("#11161D"),
                keyPressedBg = Color.parseColor("#4E525C"),
                keyPressedLip = Color.parseColor("#11161D"),
                keyPressedBorder = Color.parseColor("#7B8291"),
                keyText = Color.parseColor("#F5F7FA"),
                keyPressedText = Color.parseColor("#FFFFFF"),
                hintDotColor = Color.parseColor("#9CA3AF"),
                actionKeyBg = Color.parseColor("#26282D"),
                actionKeyLip = Color.parseColor("#11161D"),
                actionKeyActiveBg = Color.parseColor("#4E525C"),
                actionKeyText = Color.parseColor("#F1F5F9"),
                actionKeyActiveText = Color.WHITE,
                backspaceBg = Color.parseColor("#26282D"),
                backspaceBorder = Color.parseColor("#474A52"),
                backspaceLip = Color.parseColor("#11161D"),
                backspaceText = Color.parseColor("#F1F5F9"),
                enterBg = Color.parseColor("#354759"),
                enterLip = Color.parseColor("#11161D"),
                enterText = Color.WHITE,
                popupBg = Color.parseColor("#363940"),
                popupBorder = Color.parseColor("#6B7280"),
                popupText = Color.WHITE,
                popupAltSelectedBg = Color.parseColor("#4E525C"),
                popupAltSelectedText = Color.WHITE,
                progressRingTrack = Color.parseColor("#3F444E"),
                progressRingActive = Color.parseColor("#CBD5E1"),
                borderStrokeDp = 1.15f,
                pressHighlightEnabled = true,
                isPixelStyle = isPixelStyle,
                isPebbleStyle = true,
                subLabelColor = Color.parseColor("#9AA4B2")
            )
        }

        private fun withAlpha(color: Int, alpha: Int): Int {
            return Color.argb(
                alpha.coerceIn(0, 255),
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
        }
    }
}
