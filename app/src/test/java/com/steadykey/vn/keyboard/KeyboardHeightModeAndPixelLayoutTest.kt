package com.steadykey.vn.keyboard

import com.steadykey.vn.storage.KeyboardHeightMode
import com.steadykey.vn.storage.KeyboardThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardHeightModeAndPixelLayoutTest {

    @Test
    fun testHeightModeBehaviorFlags() {
        assertFalse(KeyboardHeightMode.LARGE.isFastNormalMode)
        assertFalse(KeyboardHeightMode.LARGE.isPixelMode)

        assertTrue(KeyboardHeightMode.STANDARD.isFastNormalMode)
        assertFalse(KeyboardHeightMode.STANDARD.isPixelMode)

        assertTrue(KeyboardHeightMode.PIXEL.isFastNormalMode)
        assertTrue(KeyboardHeightMode.PIXEL.isPixelMode)

        assertEquals(KeyboardHeightMode.PIXEL, KeyboardHeightMode.fromPrefValue("pixel"))
        assertEquals(KeyboardHeightMode.STANDARD, KeyboardHeightMode.fromPrefValue("standard"))
        assertEquals(KeyboardHeightMode.HALF_QWERTY, KeyboardHeightMode.fromPrefValue("half_qwerty"))
        assertEquals(KeyboardHeightMode.LARGE, KeyboardHeightMode.fromPrefValue("unknown"))

        assertFalse(KeyboardHeightMode.HALF_QWERTY.isFastNormalMode)
        assertTrue(KeyboardHeightMode.HALF_QWERTY.isHalfQwertyMode)
        assertFalse(KeyboardHeightMode.LARGE.isHalfQwertyMode)
    }

    @Test
    fun testHalfQwertySwooshLayoutBothHalves() {
        val metrics = KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = 140f,
            topPaddingPx = 15f,
            vietRowHeightPx = 120f,
            keyRowHeightPx = 150f,
            gapPx = 15f,
            sidePaddingPx = 12f,
            bottomPaddingPx = 18f,
            backspaceExtraGapPx = 0f
        )

        val left = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = true,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            activeHalf = com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf.LEFT
        )
        assertEquals(listOf("đ", "â", "ă", "ê"), left.keyRows[0].map { it.label })
        assertEquals(listOf("q", "w", "e", "r", "t"), left.keyRows[1].map { it.label })
        assertEquals(listOf("a", "s", "d", "f", "g"), left.keyRows[2].map { it.label })
        assertTrue(left.keyRows[4].any { it.type == KeyType.HALF_SWITCH })
        assertTrue(left.keyRows[4].any { it.type == KeyType.BACKSPACE })

        val right = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = true,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            activeHalf = com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf.RIGHT
        )
        assertEquals(listOf("ô", "ơ", "ư", "đ"), right.keyRows[0].map { it.label })
        assertEquals(listOf("y", "u", "i", "o", "p"), right.keyRows[1].map { it.label })
        assertEquals(listOf("h", "j", "k", "l", ","), right.keyRows[2].map { it.label })
        // Hàng đáy giữ nguyên thứ tự nút trên cả 2 nửa để giữ trí nhớ cơ bắp.
        assertEquals(left.keyRows[4].map { it.type }, right.keyRows[4].map { it.type })
    }

    @Test
    fun testPixelLayoutHasToolbarDigitsAndSymmetricKeys() {
        val metrics = KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = 120f,
            topPaddingPx = 12f,
            vietRowHeightPx = 120f,
            keyRowHeightPx = 138f,
            gapPx = 16.5f,
            sidePaddingPx = 12f,
            bottomPaddingPx = 30f,
            backspaceExtraGapPx = 0f
        )

        val built = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            quickSettingsVisible = false,
            transparencyPercent = 10,
            isPixelMode = true
        )

        // Pixel toolbar is always visible even when quickSettingsVisible = false
        assertEquals(5, built.toolbarItems.size)
        assertEquals(KeyType.TOOLBAR_SETTINGS, built.toolbarItems.last().type)

        // Top row carries subtle 1..0 hints and alternates
        val row1 = built.keyRows[0]
        assertEquals(10, row1.size)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), row1.map { it.subLabel })
        assertEquals(listOf("3", "ê"), row1[2].alternates)
        assertEquals(listOf("9", "ô", "ơ"), row1[8].alternates)

        // Row 3 Shift and Backspace are symmetric
        val row3 = built.keyRows[2]
        assertEquals(row3.first().weight, row3.last().weight, 0.001f)

        // Row 4 Spacebar has compact language label ("Vi") and Enter is symmetric with ?123
        val row4 = built.keyRows[3]
        assertEquals("Vi", row4[2].label)
        assertEquals(row4.first().weight, row4.last().weight, 0.001f)
    }

    @Test
    fun testEmojiKeyEnabledOnlyInNormalAndPixelModes() {
        val metrics = KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = 120f,
            topPaddingPx = 12f,
            vietRowHeightPx = 120f,
            keyRowHeightPx = 138f,
            gapPx = 16.5f,
            sidePaddingPx = 12f,
            bottomPaddingPx = 30f,
            backspaceExtraGapPx = 0f
        )

        val fastBuilt = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.PEBBLE_SLATE,
            enterLabel = "↵",
            metrics = metrics,
            quickSettingsVisible = false,
            transparencyPercent = 10,
            isPixelMode = true,
            showEmojiKey = true
        )
        assertEquals(6, fastBuilt.keyRows[3].size)
        assertEquals(KeyType.EMOJI, fastBuilt.keyRows[3][1].type)

        val parkinsonBuilt = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.PEBBLE_SLATE,
            enterLabel = "↵",
            metrics = metrics,
            quickSettingsVisible = false,
            transparencyPercent = 10,
            isPixelMode = false,
            showEmojiKey = false
        )
        assertEquals(5, parkinsonBuilt.keyRows[3].size)
        assertTrue(parkinsonBuilt.keyRows[3].none { it.type == KeyType.EMOJI })

        // Verify Pebble theme and EmojiData catalog
        assertEquals(KeyboardThemeMode.PEBBLE_SLATE, KeyboardThemeMode.fromPrefValue("pebble_slate"))
        assertTrue(EmojiData.Category.SMILEYS.items.isNotEmpty())
        assertTrue(EmojiData.Category.KAOMOJI.isWideText)
        assertTrue(EmojiData.Category.KAOMOJI.items.contains(":))"))
    }

    @Test
    fun testStandardAndLargeHideToolbarByDefault() {
        val metrics = KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = 140f,
            topPaddingPx = 15f,
            vietRowHeightPx = 120f,
            keyRowHeightPx = 141f,
            gapPx = 15f,
            sidePaddingPx = 12f,
            bottomPaddingPx = 18f,
            backspaceExtraGapPx = 18f
        )

        val built = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            quickSettingsVisible = false,
            transparencyPercent = 10,
            isPixelMode = false
        )

        assertTrue(built.toolbarItems.isEmpty())
        assertTrue(built.keyRows[0].all { it.subLabel.isEmpty() })
    }

    @Test
    fun testFullSymbolsPagesNumpadAndLabanStandardLayout() {
        val metrics = KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = 126f,
            topPaddingPx = 18f,
            vietRowHeightPx = 108f,
            keyRowHeightPx = 120f,
            gapPx = 16.5f,
            sidePaddingPx = 9f,
            bottomPaddingPx = 18f,
            backspaceExtraGapPx = 0f
        )

        val laban = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.LETTERS,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "Tìm",
            metrics = metrics,
            isStandardLabanMode = true
        )
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), laban.keyRows[0].map { it.subLabel })
        assertEquals(KeyType.CHARACTER, laban.keyRows[3][1].type)
        assertEquals(",", laban.keyRows[3][1].label)
        assertEquals("Vi", laban.keyRows[3][2].label)
        assertEquals("☺", laban.keyRows[3].last().subLabel)

        val sym1 = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.SYMBOLS,
            shiftState = ShiftState.LOWER,
            telexEnabled = false,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            isStandardLabanMode = true
        )
        assertEquals(10, sym1.keyRows[1].size)
        assertEquals("/", sym1.keyRows[1].last().label)
        assertEquals(KeyType.MODE_SYMBOLS_PAGE2, sym1.keyRows[2].first().type)
        assertTrue(sym1.keyRows[3].any { it.type == KeyType.MODE_NUMPAD })
        assertEquals("En", sym1.keyRows[3][3].label)

        val sym2 = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.SYMBOLS_PAGE2,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            isStandardLabanMode = true
        )
        assertEquals(listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△"), sym2.keyRows[0].map { it.label })
        assertEquals(listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "…"), sym2.keyRows[1].map { it.label })
        assertEquals(KeyType.MODE_SYMBOLS, sym2.keyRows[2].first().type)

        val numpad = KeyboardLayoutSpec.build(
            widthPx = 1080,
            mode = KeyboardMode.NUMPAD,
            shiftState = ShiftState.LOWER,
            telexEnabled = true,
            vietnameseRowVisible = false,
            themeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            enterLabel = "↵",
            metrics = metrics,
            isStandardLabanMode = true
        )
        assertEquals(listOf("1", "2", "3", "-"), numpad.keyRows[0].map { it.label })
        assertEquals(listOf("4", "5", "6", "+"), numpad.keyRows[1].map { it.label })
        assertEquals(listOf("7", "8", "9", "⌫"), numpad.keyRows[2].map { it.label })
    }

    @Test
    fun testFrostedFallbackRaisesBackgroundAlphaWhenHardwareBlurUnavailable() {
        val rawAlpha = KeyboardPalette.computeEffectiveBackgroundAlpha(
            bgTransparencyPercent = 80,
            frostedFallbackBlurPercent = 0
        )
        assertTrue("Raw 80% transparency should keep low alpha (~51), was $rawAlpha", rawAlpha in 45..58)

        val frosted40Alpha = KeyboardPalette.computeEffectiveBackgroundAlpha(
            bgTransparencyPercent = 80,
            frostedFallbackBlurPercent = 40
        )
        assertTrue("Frosted fallback at 40% should raise alpha into frosted glass range, was $frosted40Alpha", frosted40Alpha in 165..185)

        val frosted100Alpha = KeyboardPalette.computeEffectiveBackgroundAlpha(
            bgTransparencyPercent = 80,
            frostedFallbackBlurPercent = 100
        )
        assertTrue("Frosted fallback at 100% should be denser than 40%, was $frosted100Alpha vs $frosted40Alpha", frosted100Alpha > frosted40Alpha)
        assertTrue("Frosted fallback at 100% should stay translucent (<=220), was $frosted100Alpha", frosted100Alpha <= 220)

        val solidOpaqueAlpha = KeyboardPalette.computeEffectiveBackgroundAlpha(
            bgTransparencyPercent = 0,
            frostedFallbackBlurPercent = 40
        )
        assertEquals(255, solidOpaqueAlpha)

        val palette = KeyboardPalette.from(
            mode = KeyboardThemeMode.HIGH_CONTRAST_DARK,
            keyTransparencyPercent = 10,
            bgTransparencyPercent = 80,
            frostedFallbackBlurPercent = 40
        )
        assertEquals(40, palette.frostedFallbackBlurPercent)
    }
}
