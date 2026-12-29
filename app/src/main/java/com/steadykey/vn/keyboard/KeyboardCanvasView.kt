package com.steadykey.vn.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.PopupWindow
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.steadykey.vn.storage.DeviceProtectedPrefs
import com.steadykey.vn.storage.KeyboardHeightMode
import com.steadykey.vn.storage.KeyboardThemeMode
import com.steadykey.vn.storage.PressHighlightColor
import com.steadykey.vn.telex.VietnameseNextCharPredictor
import com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf
import com.steadykey.vn.touch.AntiTremorTouchProcessor
import com.steadykey.vn.touch.TouchDecision
import com.steadykey.vn.touch.TouchRegistrationMode
import com.steadykey.vn.touch.TouchTarget
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Giao diện bàn phím thuần Custom View / Canvas (không dùng Jetpack Compose)
 * để đảm bảo phản hồi mượt 1–2 khung hình (~16–32ms ở 60Hz).
 *
 * Đặc điểm GĐ1:
 * - Bàn phím QWERTY phím lớn, khoảng cách thoáng, nút Backspace lớn tách biệt.
 * - Vùng thanh công cụ phía trên hàng phím đầu chừa không gian cho popup phóng to không bị cắt.
 * - Popup phóng to nằm phía trên ngón tay; sẵn sàng slot [popupProgress] cho vòng tròn Dwell ở GĐ2.
 * - Theo dõi 1 pointer đầu tiên (bỏ qua chạm đa điểm/lòng bàn tay).
 * - Nhả tay mới nhận phím (Release-to-Register), ACTION_CANCEL không xuất ký tự.
 * - Nhấn giữ d/a/e/o/u mở popup chọn nhanh đ/â/ă/ê/ô/ơ/ư; nhấn giữ Backspace xóa theo từng từ.
 * - Tích hợp TalkBack đầy đủ qua [KeyboardAccessibilityHelper].
 */
class KeyboardCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var actionListener: KeyboardActionListener? = null
    var onQuickSettingsVisibilityChanged: ((Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density

    private var themeMode: KeyboardThemeMode = KeyboardThemeMode.HIGH_CONTRAST_DARK
    private var heightMode: KeyboardHeightMode = KeyboardHeightMode.LARGE
    private var keyTransparencyPercent: Int = DeviceProtectedPrefs.DEFAULT_KEY_TRANSPARENCY
    private var bgTransparencyPercent: Int = DeviceProtectedPrefs.DEFAULT_BG_TRANSPARENCY
    private var pressHighlightEnabled: Boolean = true
    private var bgBlurActive: Boolean = false
    private var pressHighlightColor: PressHighlightColor = PressHighlightColor.THEME_DEFAULT
    private var palette: KeyboardPalette = KeyboardPalette.from(
        mode = themeMode,
        keyTransparencyPercent = keyTransparencyPercent,
        bgTransparencyPercent = bgTransparencyPercent,
        pressHighlightEnabled = pressHighlightEnabled,
        pressHighlightColor = pressHighlightColor,
        isPixelMode = heightMode.isPixelMode
    )
    private var mode: KeyboardMode = KeyboardMode.LETTERS
    private var shiftState: ShiftState = ShiftState.LOWER
    private var isShiftAuto: Boolean = false
    private var telexEnabled: Boolean = true
    private var vietnameseRowVisible: Boolean = false
    private var hapticEnabled: Boolean = true
    private var hapticStrengthPercent: Int = DeviceProtectedPrefs.DEFAULT_HAPTIC_STRENGTH
    private var soundEnabled: Boolean = false
    private var enterLabel: String = "↵"
    private var bottomInsetPx: Int = 0
    private var quickSettingsVisible: Boolean = false
    private var quickSettingsOpenedOnHold: Boolean = false

    private var lastShiftTapTimeMs: Long = 0L

    private var layout: KeyboardLayoutSpec.BuiltLayout = KeyboardLayoutSpec.BuiltLayout(
        toolbarItems = emptyList(),
        keyRows = emptyList(),
        allItems = emptyList()
    )

    // Trạng thái chạm:
    // - Chế độ Parkinson (LARGE): chỉ 1 pointer đầu tiên để chống chạm nhầm / lòng bàn tay.
    // - Chế độ gõ nhanh (STANDARD / PIXEL): hỗ trợ nhấn chồng 2 ngón (rollover), Shift + chữ,
    //   vuốt Space di chuyển con trỏ, phản hồi ngay lúc chạm xuống.
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var shiftChordPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private val antiTremorProcessor = AntiTremorTouchProcessor()
    private var parkinsonDwellLocked: Boolean = false
    private var parkinsonTouchDebounced: Boolean = false
    private var parkinsonActiveHalf: KeyboardHalf = KeyboardHalf.LEFT
    private var parkinsonAutoSwitchHalf: Boolean = true
    private var parkinsonDynamicHitTargets: Boolean = true
    private var parkinsonBackspaceRepeatEnabled: Boolean = true
    private var parkinsonBackspaceHoldDelayMs: Int = DeviceProtectedPrefs.DEFAULT_PARKINSON_BS_HOLD_DELAY_MS
    private var parkinsonBackspaceRepeatIntervalMs: Int = DeviceProtectedPrefs.DEFAULT_PARKINSON_BS_REPEAT_INTERVAL_MS
    private var halfManualLockedUntilNextChar: Boolean = false
    private var halfSwooshStartX: Float = 0f
    private var halfSwooshStartY: Float = 0f
    private var cachedNextCharWeights: Map<Char, Float> = emptyMap()
    private var activeKey: KeyItem? = null
    private var downTouchX: Float = 0f
    private var downTouchY: Float = 0f
    private var feedbackGivenOnDown: Boolean = false
    private var downKeyAlreadyCommitted: Boolean = false
    private var spaceLangPreviewLabel: String? = null
    private var isShowingAlternates: Boolean = false
    private var selectedAlternateIndex: Int = 0
    private var popupProgress: Float = 0f
    private var popupStartMs: Long = 0L
    private var lingeringKey: KeyItem? = null
    private var lastSpaceTapMs: Long = 0L
    private var lastKeyWasWordChar: Boolean = false
    private var spaceDownX: Float = 0f
    private var isSpaceLangSwiping: Boolean = false
    private var spaceLangSwitchedInGesture: Boolean = false
    private var spaceLongPressFired: Boolean = false
    private var enterEmojiOpenedOnHold: Boolean = false
    private var backspaceFastTickCount: Int = 0
    private var useFloatingPopup: Boolean = false
    private var lastPopupWinX: Int = Int.MIN_VALUE
    private var lastPopupWinY: Int = Int.MIN_VALUE
    private var lastPopupWinW: Int = -1
    private var lastPopupWinH: Int = -1
    private val windowLocation = IntArray(2)
    private val popupOverlayView = KeyPopupOverlayView(context)
    private val floatingPopupWindow = PopupWindow(
        popupOverlayView,
        1,
        1,
        false
    ).apply {
        isTouchable = false
        isFocusable = false
        isClippingEnabled = false
        elevation = 0f
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        animationStyle = 0
        enterTransition = null
        exitTransition = null
    }

    // Hiệu ứng vệt sáng mờ dần (after-glow) 90ms kiểu Google Pixel khi nhả phím.
    private val fadingKeyIds = IntArray(FADE_SLOTS) { -1 }
    private val fadingKeyStartMs = LongArray(FADE_SLOTS)
    private var fadeWriteIndex = 0
    private val fadeOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hasActiveFade: Boolean = false

    private val popupLingerRunnable = Runnable {
        lingeringKey = null
        spaceLangPreviewLabel = null
        dismissFloatingPopup()
        invalidate()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val targetResolver: (Float, Float) -> TouchTarget? = { x, y ->
        findParkinsonItemWithVennBias(x, y)?.toTouchTarget()
    }
    private val dwellTickRunnable = object : Runnable {
        override fun run() {
            if (heightMode.isFastNormalMode ||
                antiTremorProcessor.mode != TouchRegistrationMode.DWELL ||
                !antiTremorProcessor.hasActivePointer ||
                parkinsonDwellLocked ||
                parkinsonTouchDebounced
            ) {
                return
            }
            val decision = antiTremorProcessor.onTick(SystemClock.uptimeMillis(), targetResolver)
            applyParkinsonDecision(decision)
            if (!parkinsonDwellLocked && antiTremorProcessor.hasActivePointer) {
                mainHandler.postDelayed(this, DWELL_TICK_INTERVAL_MS)
            }
        }
    }
    private val altPopupRunnable = Runnable {
        val key = activeKey ?: return@Runnable
        if ((key.type == KeyType.CHARACTER || key.type == KeyType.GLOBE_COMMA) && key.alternates.isNotEmpty()) {
            isShowingAlternates = true
            selectedAlternateIndex = if (key.type == KeyType.GLOBE_COMMA && key.alternates.size >= 2) 1 else 0
            triggerHaptic(isLight = true)
            syncPopupOverlay()
            invalidate()
        }
    }
    private val spaceHoldRunnable = Runnable {
        val key = activeKey ?: return@Runnable
        if (key.type == KeyType.SPACE) {
            spaceLongPressFired = true
            triggerHaptic(isLight = true)
            invalidate()
        }
    }
    private val enterEmojiLongPressRunnable = Runnable {
        val key = activeKey ?: return@Runnable
        if (key.type == KeyType.ENTER && heightMode.isFastNormalMode) {
            enterEmojiOpenedOnHold = true
            triggerHaptic(isLight = true)
            actionListener?.onOpenEmojiPicker()
        }
    }

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            val key = activeKey ?: return
            if (key.type != KeyType.BACKSPACE) return
            if (heightMode.isFastNormalMode) {
                backspaceFastTickCount++
                if (backspaceFastTickCount <= FAST_BACKSPACE_CHAR_TICKS) {
                    actionListener?.onBackspace()
                    triggerHaptic(isLight = true)
                    mainHandler.postDelayed(this, FAST_BACKSPACE_CHAR_INTERVAL_MS)
                } else {
                    backspaceWordDeletedOnHold = true
                    actionListener?.onBackspaceWord()
                    triggerHaptic(isLight = true)
                    mainHandler.postDelayed(this, FAST_BACKSPACE_WORD_INTERVAL_MS)
                }
            } else {
                // Chế độ Parkinson: ấn giữ liên tục sẽ xóa lặp từng KÝ TỰ một (không xóa theo từ để tránh mất cả câu)
                // theo đúng độ trễ & tốc độ người dùng cài đặt.
                if (parkinsonBackspaceRepeatEnabled) {
                    backspaceWordDeletedOnHold = true
                    actionListener?.onBackspace()
                    triggerHaptic(isLight = true)
                    mainHandler.postDelayed(
                        this,
                        parkinsonBackspaceRepeatIntervalMs.toLong()
                    )
                }
            }
        }
    }
    private var backspaceWordDeletedOnHold: Boolean = false

    private val quickSettingsLongPressRunnable = Runnable {
        val key = activeKey ?: return@Runnable
        if (key.type == KeyType.MODE_SYMBOLS || key.type == KeyType.MODE_LETTERS) {
            quickSettingsOpenedOnHold = true
            setQuickSettingsVisible(!quickSettingsVisible)
            triggerHaptic(isLight = true)
            announceForAccessibility(
                if (quickSettingsVisible) "Đã mở thanh cài đặt nhanh" else "Đã ẩn thanh cài đặt nhanh"
            )
        }
    }

    private val hapticHelper = HapticFeedbackHelper(context)
    private val accessibilityManager: AccessibilityManager? =
        context.getSystemService(AccessibilityManager::class.java)

    // Pre-allocated Paint/RectF objects: tuyệt đối KHÔNG cấp phát trong onDraw().
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostedSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cachedFrostedWidth: Int = -1
    private var cachedFrostedHeight: Int = -1
    private var cachedFrostedTheme: KeyboardThemeMode? = null
    private var cachedFrostedPercent: Int = -1
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val boldTypeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val normalTypeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = boldTypeface
    }
    private val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = normalTypeface
    }
    private val toolbarTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = boldTypeface
    }
    private val popupTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = boldTypeface
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconPath = Path()
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val gearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val lipRect = RectF()
    private val sheenRect = RectF()
    private val popupRect = RectF()
    private val altCellRect = RectF()
    private val ringRect = RectF()
    private val fontMetrics = Paint.FontMetrics()

    private val accessibilityHelper = KeyboardAccessibilityHelper(
        hostView = this,
        itemsProvider = { layout.allItems },
        onActivateItem = { item -> activateKey(item, fromAccessibility = true) },
        onLongActivateItem = { item ->
            if (item.type == KeyType.MODE_SYMBOLS || item.type == KeyType.MODE_LETTERS) {
                setQuickSettingsVisible(!quickSettingsVisible)
                triggerHaptic(isLight = true)
                announceForAccessibility(
                    if (quickSettingsVisible) "Đã mở thanh cài đặt nhanh" else "Đã ẩn thanh cài đặt nhanh"
                )
                true
            } else {
                false
            }
        }
    )

    init {
        isFocusable = true
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        ViewCompat.setAccessibilityDelegate(this, accessibilityHelper)

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            if (bottomInsetPx != navBars.bottom) {
                bottomInsetPx = navBars.bottom
                requestLayout()
            }
            insets
        }
    }

    fun applyConfig(
        themeMode: KeyboardThemeMode,
        telexEnabled: Boolean,
        vietnameseRowVisible: Boolean,
        hapticEnabled: Boolean,
        soundEnabled: Boolean,
        keyTransparencyPercent: Int = 0,
        bgTransparencyPercent: Int = 0,
        pressHighlightEnabled: Boolean = true,
        pressHighlightColor: PressHighlightColor = PressHighlightColor.THEME_DEFAULT,
        hapticStrengthPercent: Int = DeviceProtectedPrefs.DEFAULT_HAPTIC_STRENGTH,
        heightMode: KeyboardHeightMode = KeyboardHeightMode.LARGE,
        parkinsonRegistrationMode: TouchRegistrationMode = TouchRegistrationMode.RELEASE_TO_REGISTER,
        parkinsonDwellTimeMs: Int = AntiTremorTouchProcessor.DEFAULT_DWELL_MS,
        parkinsonDebounceMs: Int = AntiTremorTouchProcessor.DEFAULT_DEBOUNCE_MS,
        parkinsonMinTouchDurationMs: Int = AntiTremorTouchProcessor.DEFAULT_MIN_TOUCH_DURATION_MS,
        parkinsonAutoSwitchHalf: Boolean = true,
        parkinsonDynamicHitTargets: Boolean = true,
        parkinsonBackspaceRepeatEnabled: Boolean = true,
        parkinsonBackspaceHoldDelayMs: Int = DeviceProtectedPrefs.DEFAULT_PARKINSON_BS_HOLD_DELAY_MS,
        parkinsonBackspaceRepeatIntervalMs: Int = DeviceProtectedPrefs.DEFAULT_PARKINSON_BS_REPEAT_INTERVAL_MS,
        bgBlurActive: Boolean = false,
        frostedFallbackBlurPercent: Int = 0
    ) {
        val sizeChanged = this.vietnameseRowVisible != vietnameseRowVisible || this.heightMode != heightMode
        this.themeMode = themeMode
        this.heightMode = heightMode
        this.antiTremorProcessor.mode = parkinsonRegistrationMode
        this.antiTremorProcessor.dwellTimeMs = parkinsonDwellTimeMs
        this.antiTremorProcessor.debounceMs = parkinsonDebounceMs
        this.antiTremorProcessor.minTouchDurationMs = parkinsonMinTouchDurationMs
        this.parkinsonAutoSwitchHalf = parkinsonAutoSwitchHalf
        this.parkinsonDynamicHitTargets = parkinsonDynamicHitTargets
        this.parkinsonBackspaceRepeatEnabled = parkinsonBackspaceRepeatEnabled
        this.parkinsonBackspaceHoldDelayMs = parkinsonBackspaceHoldDelayMs.coerceIn(
            DeviceProtectedPrefs.MIN_PARKINSON_BS_HOLD_DELAY_MS,
            DeviceProtectedPrefs.MAX_PARKINSON_BS_HOLD_DELAY_MS
        )
        this.parkinsonBackspaceRepeatIntervalMs = parkinsonBackspaceRepeatIntervalMs.coerceIn(
            DeviceProtectedPrefs.MIN_PARKINSON_BS_REPEAT_INTERVAL_MS,
            DeviceProtectedPrefs.MAX_PARKINSON_BS_REPEAT_INTERVAL_MS
        )
        this.keyTransparencyPercent = keyTransparencyPercent.coerceIn(0, 90)
        this.bgTransparencyPercent = bgTransparencyPercent.coerceIn(0, 100)
        this.pressHighlightEnabled = pressHighlightEnabled
        this.bgBlurActive = bgBlurActive
        this.pressHighlightColor = pressHighlightColor
        this.palette = KeyboardPalette.from(
            mode = themeMode,
            keyTransparencyPercent = this.keyTransparencyPercent,
            bgTransparencyPercent = this.bgTransparencyPercent,
            pressHighlightEnabled = this.pressHighlightEnabled,
            pressHighlightColor = this.pressHighlightColor,
            isPixelMode = this.heightMode.isPixelMode,
            frostedFallbackBlurPercent = frostedFallbackBlurPercent
        )
        this.telexEnabled = telexEnabled
        this.vietnameseRowVisible = vietnameseRowVisible
        this.hapticEnabled = hapticEnabled
        this.hapticStrengthPercent = hapticStrengthPercent.coerceIn(
            DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
            DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH
        )
        this.soundEnabled = soundEnabled
        rebuildLayout(width)
        if (sizeChanged) {
            requestLayout()
        }
        invalidate()
    }

    fun setEnterLabel(label: String) {
        if (this.enterLabel != label) {
            this.enterLabel = label
            rebuildLayout(width)
            invalidate()
        }
    }

    fun setKeyboardMode(newMode: KeyboardMode) {
        if (this.mode != newMode) {
            this.mode = newMode
            cancelActiveTouch()
            rebuildLayout(width)
            requestLayout()
            invalidate()
        }
    }

    /**
     * Đồng bộ trạng thái viết hoa tự động từ [SteadyKeyImeService].
     * Không ghi đè CAPS_LOCK hoặc Shift do người dùng bấm thủ công.
     */
    fun setAutoShift(shouldCapitalize: Boolean) {
        if (shiftState == ShiftState.CAPS_LOCK) return
        if (!shouldCapitalize && shiftState == ShiftState.SHIFTED && !isShiftAuto) return
        val targetState = if (shouldCapitalize) ShiftState.SHIFTED else ShiftState.LOWER
        if (shiftState == targetState && isShiftAuto == shouldCapitalize) return
        shiftState = targetState
        isShiftAuto = shouldCapitalize
        if (width > 0) {
            rebuildLayout(width)
        }
        invalidate()
    }

    fun onOrientationChanged() {
        cancelActiveTouch()
        dismissFloatingPopup()
        rebuildLayout(width)
        requestLayout()
        invalidate()
    }

    fun hideQuickSettings() {
        setQuickSettingsVisible(false)
    }

    fun dismissPopup() {
        mainHandler.removeCallbacks(popupLingerRunnable)
        lingeringKey = null
        dismissFloatingPopup()
        invalidate()
    }

    private fun setQuickSettingsVisible(visible: Boolean) {
        if (quickSettingsVisible == visible) return
        quickSettingsVisible = visible
        rebuildLayout(width)
        syncPopupOverlay()
        requestLayout()
        invalidate()
        onQuickSettingsVisibilityChanged?.invoke(visible)
    }

    private fun isLandscape(): Boolean {
        return resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    /**
     * Cập nhật tiến trình vòng tròn trong ô phóng to (sẽ được dùng bởi Dwell mode ở GĐ2).
     */
    fun setPopupProgress(progress: Float) {
        popupProgress = progress.coerceIn(0f, 1f)
        syncPopupOverlay()
        invalidate()
    }

    private fun buildMetrics(): KeyboardLayoutSpec.LayoutMetrics {
        val isStandard = heightMode == KeyboardHeightMode.STANDARD
        val isPixel = heightMode.isPixelMode
        if (isLandscape()) {
            val screenHeightPx = resources.displayMetrics.heightPixels.toFloat()
            val showVietRow = vietnameseRowVisible && mode == KeyboardMode.LETTERS
            val reservedForPanelPx = dp(72f) + bottomInsetPx
            val maxKeyboardPx = (screenHeightPx - reservedForPanelPx).coerceAtLeast(dp(170f))
            val gapPx = dp(if (isPixel) 4.5f else if (isStandard) 3.5f else 4f)
            val toolbarHeightPx = dp(if (isPixel) 32f else if (isStandard) 36f else 40f)
            val topPaddingPx = dp(if (isPixel) 2f else 4f)
            val vietRowHeightPx = if (showVietRow) dp(if (isStandard || isPixel) 30f else 34f) else 0f
            val showToolbar = isPixel || quickSettingsVisible
            val topSectionPx = if (showToolbar) toolbarHeightPx + gapPx else topPaddingPx
            val rowGap = if (isPixel) gapPx * 1.55f else gapPx
            val totalFixed = topSectionPx +
                (if (showVietRow) vietRowHeightPx + rowGap else 0f) +
                rowGap * 3f + dp(4f) + bottomInsetPx
            val availableForRows = (maxKeyboardPx - totalFixed).coerceAtLeast(dp(if (isStandard || isPixel) 116f else 136f))
            val keyRowHeightPx = if (isStandard || isPixel) {
                (availableForRows / 4f).coerceIn(dp(30f), dp(38f))
            } else {
                (availableForRows / 4f).coerceIn(dp(34f), dp(46f))
            }
            return KeyboardLayoutSpec.LayoutMetrics(
                toolbarHeightPx = toolbarHeightPx,
                topPaddingPx = topPaddingPx,
                vietRowHeightPx = vietRowHeightPx,
                keyRowHeightPx = keyRowHeightPx,
                gapPx = gapPx,
                sidePaddingPx = dp(if (isPixel) 4f else if (isStandard) 5f else 6f),
                bottomPaddingPx = dp(4f) + bottomInsetPx,
                backspaceExtraGapPx = dp(if (isPixel) 0f else if (isStandard) 6f else 10f)
            )
        }

        if (isPixel) {
            return KeyboardLayoutSpec.LayoutMetrics(
                toolbarHeightPx = dp(40f),
                topPaddingPx = dp(4f),
                vietRowHeightPx = dp(40f),
                keyRowHeightPx = dp(46f),
                gapPx = dp(5.5f),
                sidePaddingPx = dp(4f),
                bottomPaddingPx = dp(10f) + bottomInsetPx,
                backspaceExtraGapPx = 0f
            )
        }

        if (isStandard) {
            // Kích thước & tỉ lệ chuẩn Laban Key đo trực tiếp từ video tham chiếu trên MNA-AL00 (~188dp).
            return KeyboardLayoutSpec.LayoutMetrics(
                toolbarHeightPx = dp(42f),
                topPaddingPx = dp(6f),
                vietRowHeightPx = dp(36f),
                keyRowHeightPx = dp(40f),
                gapPx = dp(5.5f),
                sidePaddingPx = dp(3f),
                bottomPaddingPx = dp(6f) + bottomInsetPx,
                backspaceExtraGapPx = 0f
            )
        }

        val basePadding = dp(8f) + bottomInsetPx
        return KeyboardLayoutSpec.LayoutMetrics(
            toolbarHeightPx = dp(56f),
            topPaddingPx = dp(6f),
            vietRowHeightPx = dp(50f),
            keyRowHeightPx = dp(58f),
            gapPx = dp(6f),
            sidePaddingPx = dp(5f),
            bottomPaddingPx = basePadding,
            backspaceExtraGapPx = dp(10f)
        )
    }

    fun computeTargetHeightPx(): Int {
        return KeyboardLayoutSpec.calculateRequiredHeight(
            vietnameseRowVisible = vietnameseRowVisible && mode == KeyboardMode.LETTERS,
            quickSettingsVisible = quickSettingsVisible,
            metrics = buildMetrics(),
            isPixelMode = heightMode.isPixelMode
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredWidth = MeasureSpec.getSize(widthMeasureSpec)
        val requiredHeight = computeTargetHeightPx()
        setMeasuredDimension(measuredWidth, resolveSize(requiredHeight, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildLayout(w)
    }

    /**
     * Cập nhật ngữ cảnh âm tiết tiếng Việt hiện tại (chỉ gọi ở chế độ Parkinson)
     * để mở rộng biên chạm động (+20% kiểu Venn/Swoosh) và tự chuyển nửa trên Half-QWERTY.
     */
    fun updateParkinsonPrediction(currentSyllable: String) {
        if (heightMode.isFastNormalMode) return
        cachedNextCharWeights = if (parkinsonDynamicHitTargets) {
            VietnameseNextCharPredictor.predictCharWeights(currentSyllable, telexEnabled)
        } else {
            emptyMap()
        }
        if (heightMode.isHalfQwertyMode &&
            parkinsonAutoSwitchHalf &&
            !halfManualLockedUntilNextChar &&
            !antiTremorProcessor.hasActivePointer
        ) {
            val preferred = VietnameseNextCharPredictor.predictPreferredHalf(currentSyllable, telexEnabled)
            if (preferred != null && preferred != parkinsonActiveHalf) {
                parkinsonActiveHalf = preferred
                rebuildLayout(width)
                invalidate()
            }
        }
    }

    private fun switchParkinsonHalf(targetHalf: KeyboardHalf, isManual: Boolean) {
        if (isManual) {
            halfManualLockedUntilNextChar = true
        }
        if (parkinsonActiveHalf == targetHalf) return
        parkinsonActiveHalf = targetHalf
        rebuildLayout(width)
        invalidate()
    }

    private fun rebuildLayout(w: Int) {
        if (w <= 0) return
        layout = KeyboardLayoutSpec.build(
            widthPx = w,
            mode = mode,
            shiftState = shiftState,
            telexEnabled = telexEnabled,
            vietnameseRowVisible = vietnameseRowVisible,
            themeMode = themeMode,
            enterLabel = enterLabel,
            metrics = buildMetrics(),
            quickSettingsVisible = quickSettingsVisible,
            transparencyPercent = keyTransparencyPercent,
            isPixelMode = heightMode.isPixelMode,
            showEmojiKey = heightMode.isPixelMode,
            activeHalf = if (heightMode.isHalfQwertyMode) parkinsonActiveHalf else null,
            isStandardLabanMode = heightMode == KeyboardHeightMode.STANDARD
        )
        if (accessibilityManager?.isTouchExplorationEnabled == true) {
            accessibilityHelper.invalidateRoot()
        }
    }

    private fun ensureFrostedSheenShader(w: Int, h: Int) {
        val frostedPct = palette.frostedFallbackBlurPercent
        if (w == cachedFrostedWidth &&
            h == cachedFrostedHeight &&
            themeMode == cachedFrostedTheme &&
            frostedPct == cachedFrostedPercent &&
            frostedSheenPaint.shader != null
        ) {
            return
        }
        cachedFrostedWidth = w
        cachedFrostedHeight = h
        cachedFrostedTheme = themeMode
        cachedFrostedPercent = frostedPct
        val ratio = (frostedPct / 100f).coerceIn(0f, 1f)
        if (themeMode == KeyboardThemeMode.HIGH_CONTRAST_LIGHT) {
            val topColor = Color.argb((38 + ratio * 38).toInt(), 255, 255, 255)
            val midColor = Color.argb((14 + ratio * 18).toInt(), 241, 245, 249)
            val bottomColor = Color.argb((16 + ratio * 22).toInt(), 203, 213, 225)
            frostedSheenPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(topColor, midColor, bottomColor),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
            frostedRimPaint.color = Color.argb((95 + ratio * 65).toInt(), 255, 255, 255)
        } else {
            val topColor = Color.argb((22 + ratio * 26).toInt(), 255, 255, 255)
            val midColor = Color.argb((8 + ratio * 10).toInt(), 226, 232, 240)
            val bottomColor = Color.argb((14 + ratio * 20).toInt(), 0, 0, 0)
            frostedSheenPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(topColor, midColor, bottomColor),
                floatArrayOf(0f, 0.28f, 1f),
                Shader.TileMode.CLAMP
            )
            frostedRimPaint.color = Color.argb((36 + ratio * 34).toInt(), 255, 255, 255)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. Nền bàn phím (bỏ vẽ khi alpha = 0 để xuyên nền 100%).
        if (Color.alpha(palette.background) > 0) {
            bgPaint.color = palette.background
            canvas.drawRect(0f, 0f, w, h, bgPaint)
        }
        // Khi hệ thống tắt blur phần cứng (ví dụ MIUI/HyperOS trên Mi Pad 5), phủ thêm ánh kính mờ nhẹ
        // (shader đã cache sẵn, không cấp phát trong onDraw) để giữ cảm giác kính mờ nhất quán.
        if (palette.frostedFallbackBlurPercent > 0 && bgTransparencyPercent > 0) {
            ensureFrostedSheenShader(width, height)
            canvas.drawRect(0f, 0f, w, h, frostedSheenPaint)
            canvas.drawRect(0f, 0f, w, dp(1f), frostedRimPaint)
        }

        // 2. Thanh công cụ phía trên:
        // - Chế độ Pixel/Gboard: luôn hiện thanh công cụ tối giản không viền kiểu Gboard.
        // - Chế độ LARGE / STANDARD: chỉ hiện khi nhấn giữ bánh răng trên phím ?123 / ABC.
        val isStandard = heightMode == KeyboardHeightMode.STANDARD
        val isPixel = heightMode.isPixelMode
        val isLabanStyle = isStandard && !isPixel
        val cornerRadius = dp(
            when {
                isPixel -> if (isLandscape()) 6f else 7f
                isLabanStyle -> if (isLandscape()) 5f else 6f
                isLandscape() -> 10f
                else -> 12.5f
            }
        )
        strokePaint.strokeWidth = dp(palette.borderStrokeDp)
        val showToolbar = (isPixel || quickSettingsVisible) && layout.toolbarItems.isNotEmpty()
        if (showToolbar) {
            val metrics = buildMetrics()
            if (Color.alpha(palette.toolbarBg) > 0 && !isPixel) {
                bgPaint.color = palette.toolbarBg
                canvas.drawRect(0f, 0f, w, metrics.toolbarHeightPx, bgPaint)
            }
            if (Color.alpha(palette.toolbarDivider) > 0) {
                bgPaint.color = palette.toolbarDivider
                canvas.drawRect(0f, metrics.toolbarHeightPx - dp(1f), w, metrics.toolbarHeightPx, bgPaint)
            }

            // 3. Vẽ các nút thanh công cụ.
            toolbarTextPaint.typeface = if (isPixel) normalTypeface else boldTypeface
            toolbarTextPaint.textSize = sp(
                when {
                    isPixel -> if (isLandscape()) 12f else 13f
                    layout.toolbarItems.size >= 5 -> 13.5f
                    else -> 15f
                }
            )
            for (i in layout.toolbarItems.indices) {
                val item = layout.toolbarItems[i]
                val isPressed = activeKey?.id == item.id
                if (isPixel) {
                    drawPixelToolbarItem(canvas, item, isPressed)
                } else {
                    drawKeyBackground(canvas, item, isPressed, cornerRadius)
                    toolbarTextPaint.color = resolveKeyTextColor(item, isPressed)
                    drawCenteredText(canvas, item.label, item.bounds, toolbarTextPaint)
                }
            }
        }

        // 4. Vẽ các hàng phím chính + vệt sáng mờ kiểu Google Pixel sau khi nhả phím.
        val nowMs = SystemClock.uptimeMillis()
        hasActiveFade = false
        val isPebble = palette.isPebbleStyle
        val keyCornerRadius = cornerRadius
        val dotRadius = dp(2.8f)
        textPaint.typeface = if (isPixel || isLabanStyle) normalTypeface else boldTypeface
        for (r in layout.keyRows.indices) {
            val row = layout.keyRows[r]
            for (c in row.indices) {
                val item = row[c]
                val isPressed = activeKey?.id == item.id
                val itemCornerRadius = when {
                    isPebble -> min(item.bounds.width(), item.bounds.height()) / 2f
                    isPixel && (item.type == KeyType.ENTER || item.type == KeyType.MODE_SYMBOLS || item.type == KeyType.MODE_LETTERS || item.type == KeyType.EMOJI) -> {
                        item.bounds.height() / 2f
                    }
                    else -> keyCornerRadius
                }
                drawKeyBackground(canvas, item, isPressed, itemCornerRadius)

                // Vệt mờ sau khi nhả phím (after-glow) giống Google Pixel ở chế độ gõ nhanh.
                if (heightMode.isFastNormalMode && palette.pressHighlightEnabled && !isPressed) {
                    val fadeAlpha = computeKeyFadeAlpha(item.id, nowMs)
                    if (fadeAlpha > 0) {
                        hasActiveFade = true
                        fadeOverlayPaint.color = Color.argb(
                            (Color.alpha(palette.keyPressedBg) * fadeAlpha / 255f).toInt(),
                            Color.red(palette.keyPressedBg),
                            Color.green(palette.keyPressedBg),
                            Color.blue(palette.keyPressedBg)
                        )
                        canvas.drawRoundRect(item.bounds, itemCornerRadius, itemCornerRadius, fadeOverlayPaint)
                    }
                }

                val fgColor = resolveKeyTextColor(item, isPressed)
                if (item.type == KeyType.EMOJI) {
                    drawEmojiKeyIcon(canvas, item, fgColor)
                } else if (item.type == KeyType.GLOBE_COMMA) {
                    drawGlobeCommaKeyIcon(canvas, item, fgColor)
                } else if (item.type == KeyType.MODE_NUMPAD) {
                    drawNumpadKeyIcon(canvas, item, fgColor)
                } else if ((isPixel || isLabanStyle) && drawPixelVectorKeyIcon(canvas, item, fgColor)) {
                    // Đã vẽ icon vector sắc nét (Shift / Backspace / Enter / Search / Send / Done).
                } else {
                    textPaint.textSize = when (item.type) {
                        KeyType.SPACE -> sp(if (isPixel || isLabanStyle) 13f else 15f)
                        KeyType.ENTER, KeyType.MODE_SYMBOLS, KeyType.MODE_SYMBOLS_PAGE2, KeyType.MODE_LETTERS -> sp(if (isPixel || isLabanStyle) 13.5f else 16f)
                        KeyType.BACKSPACE, KeyType.SHIFT -> sp(if (isStandard) 20f else 23f)
                        else -> if (item.label.length > 1) {
                            sp(if (isPixel || isStandard) 15f else 18f)
                        } else {
                            sp(if (isPixel) (if (isLandscape()) 19f else 22.5f) else if (isLabanStyle) (if (isLandscape()) 18.5f else 21.5f) else 24f)
                        }
                    }
                    textPaint.color = fgColor
                    drawCenteredText(canvas, item.label, item.bounds, textPaint)
                }

                // Thanh định vị (homing bar) nhỏ dưới phím F và J trên giao diện phím tròn Pebble như ảnh mẫu.
                if (isPebble && item.type == KeyType.CHARACTER &&
                    (item.code.equals("f", ignoreCase = true) || item.code.equals("j", ignoreCase = true))
                ) {
                    fillPaint.color = Color.argb(175, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
                    val barW = dp(if (isLandscape()) 8f else 11f)
                    val barH = dp(1.8f)
                    val barY = item.bounds.bottom - dp(if (isLandscape()) 5.5f else 8f)
                    sheenRect.set(
                        item.bounds.centerX() - barW / 2f,
                        barY - barH / 2f,
                        item.bounds.centerX() + barW / 2f,
                        barY + barH / 2f
                    )
                    canvas.drawRoundRect(sheenRect, barH / 2f, barH / 2f, fillPaint)
                }

                // Gợi ý nhỏ góc trên phải: số 1..0 trên hàng đầu (Pixel / Laban) hoặc icon ☺ trên Enter.
                if (item.type == KeyType.ENTER && item.subLabel == "☺" && !isPressed) {
                    val iconColor = Color.argb(190, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
                    drawMiniEmojiHint(canvas, item.bounds.right - dp(7.5f), item.bounds.top + dp(7.5f), dp(4.3f), iconColor)
                } else if ((isPixel || isLabanStyle) && item.subLabel.isNotEmpty() && !isPressed) {
                    subLabelPaint.color = palette.subLabelColor
                    subLabelPaint.textSize = sp(if (isLandscape()) 8.5f else 9.5f)
                    canvas.drawText(
                        item.subLabel,
                        item.bounds.right - dp(4.2f),
                        item.bounds.top + dp(10.5f),
                        subLabelPaint
                    )
                } else if (!isPixel && !isLabanStyle && item.alternates.isNotEmpty() && !isPressed && item.type == KeyType.CHARACTER) {
                    // Chấm nhỏ báo phím có ký tự tiếng Việt nhấn giữ (d/a/e/o/u).
                    fillPaint.color = palette.hintDotColor
                    canvas.drawCircle(
                        item.bounds.right - dp(9f),
                        item.bounds.top + dp(9f),
                        dotRadius,
                        fillPaint
                    )
                }

                // Biểu tượng bánh răng màu chìm trên phím ?123 / ABC (chỉ dùng khi không ở chế độ Pixel).
                if (!isPixel && (item.type == KeyType.MODE_SYMBOLS || item.type == KeyType.MODE_LETTERS)) {
                    val mutedColor = Color.argb(
                        120,
                        Color.red(fgColor),
                        Color.green(fgColor),
                        Color.blue(fgColor)
                    )
                    val gearOuterRadius = dp(if (isLandscape()) 4.4f else 5.0f)
                    drawGearIcon(
                        canvas = canvas,
                        cx = item.bounds.right - dp(9f),
                        cy = item.bounds.top + dp(9f),
                        outerRadius = gearOuterRadius,
                        color = mutedColor
                    )
                }
            }
        }

        // 5. Vẽ popup phóng to trực tiếp trên Canvas (trừ khi đang hiển thị bằng dải PopupWindow nổi phía trên hàng đầu).
        val popupKey = activeKey ?: lingeringKey
        var animatingPopup = false
        if (popupKey != null && shouldShowPopup(popupKey) && !useFloatingPopup) {
            if (isShowingAlternates && popupKey.alternates.isNotEmpty() && activeKey != null) {
                drawAlternatesPopup(canvas, popupKey)
            } else {
                val scale = currentPopupScale(nowMs)
                if (scale < 0.999f) animatingPopup = true
                drawPreviewPopup(canvas, popupKey, scale)
            }
        } else if (popupKey != null && shouldShowPopup(popupKey) && useFloatingPopup && !isShowingAlternates) {
            val scale = currentPopupScale(nowMs)
            if (scale < 0.999f) {
                animatingPopup = true
                syncPopupOverlay()
            }
        }

        if (hasActiveFade || animatingPopup) {
            postInvalidateOnAnimation()
        }
    }

    private fun recordFadingKey(keyId: Int) {
        if (!heightMode.isFastNormalMode || !palette.pressHighlightEnabled || bgBlurActive) return
        fadingKeyIds[fadeWriteIndex] = keyId
        fadingKeyStartMs[fadeWriteIndex] = SystemClock.uptimeMillis()
        fadeWriteIndex = (fadeWriteIndex + 1) % FADE_SLOTS
    }

    private fun computeKeyFadeAlpha(keyId: Int, nowMs: Long): Int {
        var maxAlpha = 0
        for (i in 0 until FADE_SLOTS) {
            if (fadingKeyIds[i] == keyId) {
                val elapsed = nowMs - fadingKeyStartMs[i]
                if (elapsed in 0L until KEY_FADE_DURATION_MS) {
                    val alpha = ((1f - elapsed.toFloat() / KEY_FADE_DURATION_MS) * 195f).toInt()
                    if (alpha > maxAlpha) maxAlpha = alpha
                } else {
                    fadingKeyIds[i] = -1
                }
            }
        }
        return maxAlpha
    }

    private fun currentPopupScale(nowMs: Long): Float {
        if (!heightMode.isFastNormalMode || bgBlurActive || useFloatingPopup) return 1f
        val elapsed = nowMs - popupStartMs
        if (elapsed >= POPUP_SCALE_DURATION_MS || elapsed < 0L) return 1f
        val t = elapsed.toFloat() / POPUP_SCALE_DURATION_MS
        // Ease-out nhẹ từ 0.88 -> 1.0 giống Pixel pop-in.
        val eased = 1f - (1f - t) * (1f - t)
        return 0.88f + 0.12f * eased
    }

    private fun drawKeyBackground(
        canvas: Canvas,
        item: KeyItem,
        isPressed: Boolean,
        cornerRadius: Float
    ) {
        val showPressed = isPressed && palette.pressHighlightEnabled
        val isSlimUnified = heightMode == KeyboardHeightMode.STANDARD &&
            (item.type == KeyType.BACKSPACE || item.type == KeyType.ENTER || item.type == KeyType.SHIFT)

        // Đế 3D mảnh phía dưới mặt phím (chỉ vẽ khi alpha > 0 để phím trong suốt sạch và thoáng).
        val lipColor = when {
            showPressed -> palette.keyPressedLip
            isSlimUnified -> palette.keyLip
            item.type == KeyType.BACKSPACE -> palette.backspaceLip
            item.type == KeyType.ENTER -> palette.enterLip
            item.isActive -> palette.keyPressedLip
            item.type != KeyType.CHARACTER && item.type != KeyType.SPACE -> palette.actionKeyLip
            else -> palette.keyLip
        }
        if (Color.alpha(lipColor) > 0) {
            if (palette.isPebbleStyle) {
                // Vành lõm tối bao quanh phím tròn Pebble.
                val rim = dp(1.6f)
                lipRect.set(
                    item.bounds.left - rim * 0.5f,
                    item.bounds.top - rim * 0.25f,
                    item.bounds.right + rim * 0.5f,
                    item.bounds.bottom + rim * 1.15f
                )
            } else {
                val lipOffset = dp(2.2f)
                lipRect.set(
                    item.bounds.left,
                    item.bounds.top + dp(1.5f),
                    item.bounds.right,
                    item.bounds.bottom + lipOffset
                )
            }
            fillPaint.color = lipColor
            canvas.drawRoundRect(lipRect, cornerRadius, cornerRadius, fillPaint)
        }

        // Mặt phím chính.
        val faceColor = when {
            showPressed -> palette.keyPressedBg
            isSlimUnified -> palette.keyBg
            item.type == KeyType.BACKSPACE -> palette.backspaceBg
            item.type == KeyType.ENTER -> palette.enterBg
            item.isActive -> palette.actionKeyActiveBg
            item.type != KeyType.CHARACTER && item.type != KeyType.SPACE -> palette.actionKeyBg
            else -> palette.keyBg
        }
        fillPaint.color = faceColor
        canvas.drawRoundRect(item.bounds, cornerRadius, cornerRadius, fillPaint)

        // Hiệu ứng matte ánh sáng nhẹ nửa trên phím tròn Pebble (chỉ vẽ khi độ trong suốt phím < 60%).
        if (palette.isPebbleStyle && keyTransparencyPercent < 60 && !showPressed) {
            val sheenAlpha = ((1f - keyTransparencyPercent / 60f) * 20f).toInt().coerceIn(0, 22)
            fillPaint.color = Color.argb(sheenAlpha, 255, 255, 255)
            sheenRect.set(
                item.bounds.left + dp(2f),
                item.bounds.top + dp(1.5f),
                item.bounds.right - dp(2f),
                item.bounds.top + item.bounds.height() * 0.52f
            )
            canvas.drawRoundRect(sheenRect, cornerRadius, cornerRadius, fillPaint)
        }

        val borderColor = when {
            showPressed -> palette.keyPressedBorder
            isSlimUnified -> palette.keyBorder
            item.type == KeyType.BACKSPACE -> palette.backspaceBorder
            else -> palette.keyBorder
        }
        if (Color.alpha(borderColor) > 0) {
            strokePaint.color = borderColor
            canvas.drawRoundRect(item.bounds, cornerRadius, cornerRadius, strokePaint)
        }
    }

    private fun drawGlobeCommaKeyIcon(canvas: Canvas, item: KeyItem, color: Int) {
        val cx = item.bounds.centerX()
        val cy = item.bounds.centerY() - dp(3.5f)
        val r = dp(if (isLandscape()) 6.0f else 7.2f)
        iconPaint.color = color
        iconPaint.strokeWidth = dp(1.25f)
        canvas.drawCircle(cx, cy, r, iconPaint)
        canvas.drawLine(cx - r, cy, cx + r, cy, iconPaint)
        canvas.drawLine(cx, cy - r, cx, cy + r, iconPaint)
        sheenRect.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r)
        canvas.drawOval(sheenRect, iconPaint)

        textPaint.color = color
        textPaint.textSize = sp(if (isLandscape()) 10.5f else 12f)
        canvas.drawText(",", cx, item.bounds.bottom - dp(3.5f), textPaint)
    }

    private fun drawNumpadKeyIcon(canvas: Canvas, item: KeyItem, color: Int) {
        textPaint.color = color
        textPaint.textSize = sp(if (isLandscape()) 8.5f else 10f)
        val cx = item.bounds.centerX()
        val cy = item.bounds.centerY()
        canvas.drawText("12", cx, cy - dp(1.5f), textPaint)
        canvas.drawText("34", cx, cy + dp(9.0f), textPaint)
    }

    private fun drawMiniEmojiHint(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        iconPaint.color = color
        iconPaint.strokeWidth = dp(1.05f)
        iconFillPaint.color = color
        canvas.drawCircle(cx, cy, r, iconPaint)
        canvas.drawCircle(cx - r * 0.34f, cy - r * 0.2f, r * 0.14f, iconFillPaint)
        canvas.drawCircle(cx + r * 0.34f, cy - r * 0.2f, r * 0.14f, iconFillPaint)
        sheenRect.set(cx - r * 0.48f, cy - r * 0.28f, cx + r * 0.48f, cy + r * 0.5f)
        canvas.drawArc(sheenRect, 20f, 140f, false, iconPaint)
    }

    private fun drawEmojiKeyIcon(canvas: Canvas, item: KeyItem, color: Int) {
        val cx = item.bounds.centerX()
        val cy = item.bounds.centerY()
        val r = dp(if (isLandscape()) 8.2f else 9.6f)
        iconPaint.color = color
        iconPaint.strokeWidth = dp(if (isLandscape()) 1.55f else 1.75f)
        iconFillPaint.color = color

        canvas.drawCircle(cx, cy, r, iconPaint)
        canvas.drawCircle(cx - r * 0.34f, cy - r * 0.22f, r * 0.13f, iconFillPaint)
        canvas.drawCircle(cx + r * 0.34f, cy - r * 0.22f, r * 0.13f, iconFillPaint)
        sheenRect.set(cx - r * 0.48f, cy - r * 0.28f, cx + r * 0.48f, cy + r * 0.52f)
        canvas.drawArc(sheenRect, 20f, 140f, false, iconPaint)
    }

    private fun drawPixelToolbarItem(canvas: Canvas, item: KeyItem, isPressed: Boolean) {
        val pillRadius = item.bounds.height() / 2f
        if (isPressed && palette.pressHighlightEnabled) {
            fillPaint.color = palette.keyPressedBg
            canvas.drawRoundRect(item.bounds, pillRadius, pillRadius, fillPaint)
        } else if (item.isActive) {
            fillPaint.color = Color.argb(
                42,
                Color.red(palette.enterBg),
                Color.green(palette.enterBg),
                Color.blue(palette.enterBg)
            )
            canvas.drawRoundRect(item.bounds, pillRadius, pillRadius, fillPaint)
        }
        val fgColor = if (isPressed && palette.pressHighlightEnabled) {
            palette.keyPressedText
        } else if (item.isActive) {
            palette.keyText
        } else {
            palette.subLabelColor
        }
        if (item.type == KeyType.TOOLBAR_SETTINGS) {
            drawGearIcon(
                canvas = canvas,
                cx = item.bounds.centerX(),
                cy = item.bounds.centerY(),
                outerRadius = dp(if (isLandscape()) 7.2f else 8.4f),
                color = fgColor
            )
        } else {
            toolbarTextPaint.color = fgColor
            drawCenteredText(canvas, item.label, item.bounds, toolbarTextPaint)
        }
    }

    private fun drawPixelVectorKeyIcon(canvas: Canvas, item: KeyItem, color: Int): Boolean {
        val cx = item.bounds.centerX()
        val cy = item.bounds.centerY()
        val size = dp(if (isLandscape()) 8.2f else 9.6f)
        iconPaint.color = color
        iconPaint.strokeWidth = dp(if (isLandscape()) 1.7f else 1.95f)
        iconFillPaint.color = color

        return when (item.type) {
            KeyType.SHIFT -> {
                iconPath.reset()
                iconPath.moveTo(cx, cy - size)
                iconPath.lineTo(cx + size * 0.95f, cy + size * 0.05f)
                iconPath.lineTo(cx + size * 0.42f, cy + size * 0.05f)
                iconPath.lineTo(cx + size * 0.42f, cy + size * 0.72f)
                iconPath.lineTo(cx - size * 0.42f, cy + size * 0.72f)
                iconPath.lineTo(cx - size * 0.42f, cy + size * 0.05f)
                iconPath.lineTo(cx - size * 0.95f, cy + size * 0.05f)
                iconPath.close()
                if (shiftState == ShiftState.LOWER) {
                    canvas.drawPath(iconPath, iconPaint)
                } else {
                    canvas.drawPath(iconPath, iconFillPaint)
                }
                if (shiftState == ShiftState.CAPS_LOCK) {
                    canvas.drawLine(
                        cx - size * 0.46f,
                        cy + size * 1.05f,
                        cx + size * 0.46f,
                        cy + size * 1.05f,
                        iconPaint
                    )
                }
                true
            }
            KeyType.BACKSPACE -> {
                val left = cx - size * 1.05f
                val tipX = cx - size * 0.48f
                val right = cx + size * 0.98f
                val top = cy - size * 0.68f
                val bottom = cy + size * 0.68f
                iconPath.reset()
                iconPath.moveTo(left, cy)
                iconPath.lineTo(tipX, top)
                iconPath.lineTo(right, top)
                iconPath.lineTo(right, bottom)
                iconPath.lineTo(tipX, bottom)
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)

                val xCenter = (tipX + right) / 2f
                val xr = size * 0.3f
                canvas.drawLine(xCenter - xr, cy - xr, xCenter + xr, cy + xr, iconPaint)
                canvas.drawLine(xCenter + xr, cy - xr, xCenter - xr, cy + xr, iconPaint)
                true
            }
            KeyType.ENTER -> {
                when (item.label) {
                    "↵" -> {
                        val right = cx + size * 0.78f
                        val left = cx - size * 0.75f
                        val top = cy - size * 0.55f
                        val bottom = cy + size * 0.32f
                        iconPath.reset()
                        iconPath.moveTo(right, top)
                        iconPath.lineTo(right, bottom)
                        iconPath.lineTo(left, bottom)
                        canvas.drawPath(iconPath, iconPaint)
                        iconPath.reset()
                        iconPath.moveTo(left + size * 0.42f, bottom - size * 0.42f)
                        iconPath.lineTo(left, bottom)
                        iconPath.lineTo(left + size * 0.42f, bottom + size * 0.42f)
                        canvas.drawPath(iconPath, iconPaint)
                        true
                    }
                    "Tìm" -> {
                        val circleCx = cx - size * 0.16f
                        val circleCy = cy - size * 0.16f
                        val r = size * 0.56f
                        canvas.drawCircle(circleCx, circleCy, r, iconPaint)
                        canvas.drawLine(
                            circleCx + r * 0.72f,
                            circleCy + r * 0.72f,
                            cx + size * 0.85f,
                            cy + size * 0.85f,
                            iconPaint
                        )
                        true
                    }
                    "Gửi" -> {
                        iconPath.reset()
                        iconPath.moveTo(cx - size * 0.82f, cy - size * 0.68f)
                        iconPath.lineTo(cx + size * 0.9f, cy)
                        iconPath.lineTo(cx - size * 0.82f, cy + size * 0.68f)
                        iconPath.lineTo(cx - size * 0.42f, cy)
                        iconPath.close()
                        canvas.drawPath(iconPath, iconFillPaint)
                        true
                    }
                    "Xong" -> {
                        iconPath.reset()
                        iconPath.moveTo(cx - size * 0.75f, cy + size * 0.05f)
                        iconPath.lineTo(cx - size * 0.2f, cy + size * 0.62f)
                        iconPath.lineTo(cx + size * 0.82f, cy - size * 0.55f)
                        canvas.drawPath(iconPath, iconPaint)
                        true
                    }
                    "Đi", "Tiếp" -> {
                        val left = cx - size * 0.75f
                        val right = cx + size * 0.75f
                        canvas.drawLine(left, cy, right, cy, iconPaint)
                        iconPath.reset()
                        iconPath.moveTo(right - size * 0.45f, cy - size * 0.45f)
                        iconPath.lineTo(right, cy)
                        iconPath.lineTo(right - size * 0.45f, cy + size * 0.45f)
                        canvas.drawPath(iconPath, iconPaint)
                        true
                    }
                    else -> false
                }
            }
            else -> false
        }
    }

    private fun resolveKeyTextColor(item: KeyItem, isPressed: Boolean): Int {
        val showPressed = isPressed && palette.pressHighlightEnabled
        val isSlimUnified = heightMode == KeyboardHeightMode.STANDARD &&
            (item.type == KeyType.BACKSPACE || item.type == KeyType.ENTER || item.type == KeyType.SHIFT)
        return when {
            showPressed -> palette.keyPressedText
            isSlimUnified -> palette.keyText
            item.type == KeyType.BACKSPACE -> palette.backspaceText
            item.type == KeyType.ENTER -> palette.enterText
            item.isActive -> palette.actionKeyActiveText
            item.type != KeyType.CHARACTER && item.type != KeyType.SPACE -> palette.actionKeyText
            else -> palette.keyText
        }
    }

    private fun computePopupRect(key: KeyItem, showingAlts: Boolean) {
        val landscape = isLandscape()
        val isLabanStandard = heightMode == KeyboardHeightMode.STANDARD && !landscape
        val popupHeight = when {
            isLabanStandard && !showingAlts -> dp(66f)
            else -> dp(if (landscape) 48f else 62f)
        }
        val popupWidth = when {
            showingAlts && key.alternates.isNotEmpty() -> {
                dp(if (landscape) 48f else 52f) * key.alternates.size + dp(8f)
            }
            key.type != KeyType.CHARACTER && key.type != KeyType.GLOBE_COMMA -> {
                val label = popupDisplayLabel(key)
                when {
                    label.length >= 6 -> dp(if (landscape) 104f else 120f)
                    label.length >= 3 -> dp(if (landscape) 64f else 78f)
                    else -> dp(if (landscape) 50f else 64f)
                }
            }
            isLabanStandard -> {
                max(key.bounds.width() * 1.24f, dp(42f))
            }
            else -> {
                max(key.bounds.width() * 1.32f, dp(if (landscape) 48f else 56f))
            }
        }
        val left = (key.bounds.centerX() - popupWidth / 2f).coerceIn(dp(4f), (width - popupWidth - dp(4f)).coerceAtLeast(dp(4f)))
        // Ở chế độ thường kiểu Laban Key: popup cao gọn, gắn sát mép trên phím (giống frame j/r trong video).
        val bottom = if (isLabanStandard && !showingAlts) {
            key.bounds.top + dp(2f)
        } else {
            key.bounds.top - dp(if (landscape) 4f else 6f)
        }
        val rawTop = bottom - popupHeight
        val top = if (heightMode.isPixelMode && !landscape && bottom >= dp(40f)) {
            max(rawTop, dp(2f))
        } else {
            rawTop
        }
        popupRect.set(left, top, left + popupWidth, bottom)
    }

    private fun syncPopupOverlay() {
        val key = activeKey ?: lingeringKey
        if (key == null || !shouldShowPopup(key) || width <= 0) {
            hideFloatingPopupContent()
            return
        }
        val showingAlts = isShowingAlternates && key.alternates.isNotEmpty() && activeKey != null
        computePopupRect(key, showingAlts)

        // Chỉ mở PopupWindow khi popup thực sự vượt lên trên mép trên View (STANDARD / LARGE khi ẩn thanh công cụ).
        // Cửa sổ được co khít đúng kích thước ô popup (KHÔNG chiếm toàn chiều rộng) và sẽ bị dismiss ngay sau khi nhả phím
        // để tránh Android 12+ InputDispatcher chặn cảm ứng (BLOCK_UNTRUSTED) lên thanh nhập liệu của ứng dụng phía trên.
        if (popupRect.top < dp(2f) && isAttachedToWindow && windowToken != null) {
            val landscape = isLandscape()
            getLocationInWindow(windowLocation)
            val desiredX = windowLocation[0] + popupRect.left.toInt()
            val desiredY = windowLocation[1] + popupRect.top.toInt()
            val desiredW = kotlin.math.ceil(popupRect.width()).toInt().coerceAtLeast(1)
            val desiredH = kotlin.math.ceil(popupRect.height()).toInt().coerceAtLeast(1)

            if (!floatingPopupWindow.isShowing ||
                lastPopupWinX != desiredX ||
                lastPopupWinY != desiredY ||
                lastPopupWinW != desiredW ||
                lastPopupWinH != desiredH
            ) {
                val movedAcrossScreen = floatingPopupWindow.isShowing &&
                    (lastPopupWinX != desiredX || lastPopupWinY != desiredY || lastPopupWinW != desiredW || lastPopupWinH != desiredH)
                lastPopupWinX = desiredX
                lastPopupWinY = desiredY
                lastPopupWinW = desiredW
                lastPopupWinH = desiredH
                if (movedAcrossScreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    // Android 14+ (bao gồm MagicOS 11): di chuyển in-place để tránh hủy/tạo Surface mới gây khựng.
                    runCatching {
                        floatingPopupWindow.update(desiredX, desiredY, desiredW, desiredH)
                    }
                } else {
                    if (movedAcrossScreen) {
                        // Tránh EMUI/Android 12 nội suy trượt/bay chéo cửa sổ PopupWindow khi đổi vị trí.
                        popupOverlayView.clearStrip()
                        runCatching { floatingPopupWindow.dismiss() }
                    }
                    floatingPopupWindow.width = desiredW
                    floatingPopupWindow.height = desiredH
                    runCatching {
                        floatingPopupWindow.showAtLocation(this, Gravity.NO_GRAVITY, desiredX, desiredY)
                    }
                }
            }

            useFloatingPopup = true
            if (showingAlts) {
                popupOverlayView.updateStripAlternates(
                    left = 0f,
                    bottom = popupRect.height(),
                    width = popupRect.width(),
                    height = popupRect.height(),
                    palette = palette,
                    alternates = key.alternates,
                    selectedIndex = selectedAlternateIndex,
                    landscapeCompact = landscape
                )
            } else {
                popupOverlayView.updateStripPreview(
                    left = 0f,
                    bottom = popupRect.height(),
                    width = popupRect.width(),
                    height = popupRect.height(),
                    palette = palette,
                    label = popupDisplayLabel(key),
                    progress = popupProgress,
                    landscapeCompact = landscape,
                    scale = currentPopupScale(SystemClock.uptimeMillis()),
                    labanStyle = heightMode == KeyboardHeightMode.STANDARD && !landscape && themeMode != KeyboardThemeMode.HIGH_CONTRAST_LIGHT
                )
            }
        } else {
            hideFloatingPopupContent()
        }
    }

    private fun hideFloatingPopupContent() {
        dismissFloatingPopup()
    }

    private fun dismissFloatingPopup() {
        useFloatingPopup = false
        lastPopupWinX = Int.MIN_VALUE
        lastPopupWinY = Int.MIN_VALUE
        lastPopupWinW = -1
        lastPopupWinH = -1
        popupOverlayView.clearStrip()
        if (floatingPopupWindow.isShowing) {
            runCatching { floatingPopupWindow.dismiss() }
        }
    }

    private fun drawPreviewPopup(canvas: Canvas, key: KeyItem, scale: Float = 1f) {
        val landscape = isLandscape()
        computePopupRect(key, showingAlts = false)

        val needScale = scale < 0.999f
        if (needScale) {
            canvas.save()
            canvas.scale(scale, scale, popupRect.centerX(), popupRect.bottom)
        }

        val isLabanStandard = heightMode == KeyboardHeightMode.STANDARD && !isLandscape()
        fillPaint.color = palette.popupBg
        val popupCorner = dp(if (isLabanStandard) 8f else if (palette.isPixelStyle) 14f else 12f)
        canvas.drawRoundRect(popupRect, popupCorner, popupCorner, fillPaint)
        if (Color.alpha(palette.popupBorder) > 0) {
            strokePaint.color = palette.popupBorder
            strokePaint.strokeWidth = dp(if (isLabanStandard || palette.isPixelStyle) 1f else 2.2f)
            canvas.drawRoundRect(popupRect, popupCorner, popupCorner, strokePaint)
        }

        // Vòng tròn tiến trình cho chế độ Dwell (sẵn sàng cho GĐ2; mặc định popupProgress = 0).
        if (popupProgress > 0f) {
            val inset = dp(6f)
            val diameter = min(popupRect.width(), popupRect.height()) - inset * 2f
            val rLeft = popupRect.centerX() - diameter / 2f
            val rTop = popupRect.centerY() - diameter / 2f
            ringRect.set(rLeft, rTop, rLeft + diameter, rTop + diameter)
            ringPaint.strokeWidth = dp(4f)
            ringPaint.color = palette.progressRingTrack
            canvas.drawArc(ringRect, -90f, 360f, false, ringPaint)
            ringPaint.color = palette.progressRingActive
            canvas.drawArc(ringRect, -90f, 360f * popupProgress, false, ringPaint)
        }

        val displayLabel = popupDisplayLabel(key)
        val baseSize = if (landscape) 24f else 32f
        val adjustedSize = when {
            displayLabel.length >= 4 -> baseSize * 0.56f
            displayLabel.length >= 2 -> baseSize * 0.66f
            else -> baseSize
        }
        popupTextPaint.typeface = if (palette.isPixelStyle || isLabanStandard) normalTypeface else boldTypeface
        popupTextPaint.textSize = sp(adjustedSize)
        popupTextPaint.color = palette.popupText
        drawCenteredText(canvas, displayLabel, popupRect, popupTextPaint)

        if (needScale) {
            canvas.restore()
        }
    }

    private fun drawAlternatesPopup(canvas: Canvas, key: KeyItem) {
        val landscape = isLandscape()
        val count = key.alternates.size
        val cellWidth = dp(if (landscape) 48f else 56f)
        computePopupRect(key, showingAlts = true)

        val isLabanStandard = heightMode == KeyboardHeightMode.STANDARD && !isLandscape()
        fillPaint.color = palette.popupBg
        val popupCorner = dp(if (isLabanStandard) 8f else if (palette.isPixelStyle) 14f else 12f)
        canvas.drawRoundRect(popupRect, popupCorner, popupCorner, fillPaint)
        if (Color.alpha(palette.popupBorder) > 0) {
            strokePaint.color = palette.popupBorder
            strokePaint.strokeWidth = dp(if (isLabanStandard || palette.isPixelStyle) 1f else 2.2f)
            canvas.drawRoundRect(popupRect, popupCorner, popupCorner, strokePaint)
        }

        popupTextPaint.typeface = if (palette.isPixelStyle) normalTypeface else boldTypeface
        popupTextPaint.textSize = sp(if (landscape) 22f else 28f)
        for (i in 0 until count) {
            val cellLeft = popupRect.left + dp(4f) + i * cellWidth
            altCellRect.set(cellLeft, popupRect.top + dp(4f), cellLeft + cellWidth, popupRect.bottom - dp(4f))
            if (i == selectedAlternateIndex) {
                fillPaint.color = palette.popupAltSelectedBg
                canvas.drawRoundRect(altCellRect, dp(8f), dp(8f), fillPaint)
                popupTextPaint.color = palette.popupAltSelectedText
            } else {
                popupTextPaint.color = palette.popupText
            }
            drawCenteredText(canvas, key.alternates[i], altCellRect, popupTextPaint)
        }
    }

    private fun drawGearIcon(canvas: Canvas, cx: Float, cy: Float, outerRadius: Float, color: Int) {
        gearPaint.color = color
        val ringRadius = outerRadius * 0.58f
        val toothStart = outerRadius * 0.68f
        gearPaint.strokeWidth = (outerRadius * 0.28f).coerceAtLeast(dp(1.2f))
        canvas.drawCircle(cx, cy, ringRadius, gearPaint)

        gearPaint.strokeWidth = (outerRadius * 0.26f).coerceAtLeast(dp(1.1f))
        for (i in 0 until 8) {
            val angle = i * (Math.PI / 4.0)
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            canvas.drawLine(
                cx + toothStart * cosA,
                cy + toothStart * sinA,
                cx + outerRadius * cosA,
                cy + outerRadius * sinA,
                gearPaint
            )
        }
    }

    private fun drawCenteredText(canvas: Canvas, text: String, rect: RectF, paint: Paint) {
        paint.getFontMetrics(fontMetrics)
        val baseline = rect.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(text, rect.centerX(), baseline, paint)
    }

    private fun popupDisplayLabel(key: KeyItem): String {
        return when (key.type) {
            KeyType.SPACE -> spaceLangPreviewLabel ?: "␣"
            KeyType.BACKSPACE -> "⌫"
            KeyType.HALF_SWITCH -> if (parkinsonActiveHalf == KeyboardHalf.LEFT) "▶" else "◀"
            KeyType.ENTER -> key.label.ifEmpty { "↵" }
            KeyType.SHIFT -> when (shiftState) {
                ShiftState.LOWER -> "⇧"
                ShiftState.SHIFTED -> "⬆"
                ShiftState.CAPS_LOCK -> "⇪"
            }
            else -> key.label
        }
    }

    private fun shouldShowPopup(key: KeyItem): Boolean {
        if (key.type == KeyType.CHARACTER) return true
        if (key.type == KeyType.GLOBE_COMMA && isShowingAlternates) return true
        if (key.type == KeyType.SPACE && spaceLangPreviewLabel != null) return true
        // Ở chế độ Parkinson Dwell, hiển thị ô popup + vòng xoay tiến trình trên MỌI phím dùng Dwell
        // (Space, Enter, Shift, Backspace, các nút công cụ...).
        if (!heightMode.isFastNormalMode && antiTremorProcessor.mode == TouchRegistrationMode.DWELL) {
            return key.toTouchTarget().supportsDwell
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!heightMode.isFastNormalMode) {
            return handleParkinsonTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                handlePointerDown(event.getX(0), event.getY(0))
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!heightMode.isFastNormalMode) {
                    // Chế độ Parkinson: bỏ qua mọi ngón tay thứ 2 hoặc lòng bàn tay chạm thêm.
                    return true
                }
                val newIdx = event.actionIndex
                val newId = event.getPointerId(newIdx)
                val newX = event.getX(newIdx)
                val newY = event.getY(newIdx)
                val newHit = findItemForTouch(newX, newY)
                val current = activeKey

                // Hỗ trợ tổ hợp Shift + phím chữ kiểu bàn phím phổ thông/Pixel.
                if (current?.type == KeyType.SHIFT && newHit?.type == KeyType.CHARACTER) {
                    clearPendingRunnables()
                    shiftChordPointerId = activePointerId
                    isShiftAuto = false
                    if (shiftState == ShiftState.LOWER) {
                        shiftState = ShiftState.SHIFTED
                        rebuildLayout(width)
                    }
                    activePointerId = newId
                    handlePointerDown(newX, newY, fromRollover = true)
                    return true
                }

                // Multi-touch rollover: gõ nhanh 2 ngón không bị nuốt chữ (kể cả khi chuyển sang Backspace/Enter/Emoji).
                if (current != null &&
                    (current.type == KeyType.CHARACTER || current.type == KeyType.SPACE || current.type == KeyType.BACKSPACE) &&
                    !isShowingAlternates &&
                    !isSpaceLangSwiping
                ) {
                    clearPendingRunnables()
                    recordFadingKey(current.id)
                    if (!downKeyAlreadyCommitted && !backspaceWordDeletedOnHold && backspaceFastTickCount == 0) {
                        activateKey(current, fromAccessibility = false, playFeedback = !feedbackGivenOnDown)
                    }
                    activePointerId = newId
                    handlePointerDown(newX, newY, fromRollover = true)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = event.findPointerIndex(activePointerId)
                if (pointerIndex < 0) return true
                handlePointerMove(event.getX(pointerIndex), event.getY(pointerIndex))
                return true
            }

            MotionEvent.ACTION_UP -> {
                val pointerIndex = event.findPointerIndex(activePointerId)
                val liftedId = event.getPointerId(event.actionIndex)
                if (pointerIndex >= 0 && event.getPointerId(pointerIndex) == activePointerId) {
                    handlePointerUp(event.getX(pointerIndex), event.getY(pointerIndex))
                }
                if (liftedId == shiftChordPointerId) {
                    shiftChordPointerId = MotionEvent.INVALID_POINTER_ID
                    consumeSingleShiftIfNeeded()
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val liftedIndex = event.actionIndex
                val liftedId = event.getPointerId(liftedIndex)
                if (liftedId == shiftChordPointerId) {
                    shiftChordPointerId = MotionEvent.INVALID_POINTER_ID
                    consumeSingleShiftIfNeeded()
                    return true
                }
                if (liftedId == activePointerId) {
                    handlePointerUp(event.getX(liftedIndex), event.getY(liftedIndex))
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelActiveTouch()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun canCommitImmediatelyOnDown(key: KeyItem): Boolean {
        if (!heightMode.isFastNormalMode) return false
        return when (key.type) {
            // Ở chế độ gõ nhanh (Laban / Pixel): xuất TẤT CẢ ký tự chữ & số ngay ở ACTION_DOWN (0ms độ trễ)!
            // Nếu người dùng giữ lâu chọn ký tự phụ (1..0 / đ â ê ô ă ơ ư), hệ thống sẽ tự thay thế ký tự vừa xuất.
            KeyType.CHARACTER, KeyType.BACKSPACE -> true
            else -> false
        }
    }

    private fun handlePointerDown(x: Float, y: Float, fromRollover: Boolean = false) {
        clearPendingRunnables()
        mainHandler.removeCallbacks(popupLingerRunnable)
        lingeringKey = null
        isShowingAlternates = false
        selectedAlternateIndex = 0
        backspaceWordDeletedOnHold = false
        backspaceFastTickCount = 0
        quickSettingsOpenedOnHold = false
        isSpaceLangSwiping = false
        spaceLangSwitchedInGesture = false
        spaceLongPressFired = false
        enterEmojiOpenedOnHold = false
        feedbackGivenOnDown = false
        downKeyAlreadyCommitted = false
        spaceLangPreviewLabel = null
        popupProgress = 0f
        downTouchX = x
        downTouchY = y
        popupStartMs = SystemClock.uptimeMillis()

        val hit = findItemForTouch(x, y)
        activeKey = hit
        if (hit != null) {
            if (hit.type == KeyType.SPACE) {
                spaceDownX = x
            }
            if (heightMode.isFastNormalMode) {
                triggerFeedback()
                feedbackGivenOnDown = true
            }
            if (canCommitImmediatelyOnDown(hit)) {
                // Xuất ký tự/xóa ngay lập tức ở ACTION_DOWN (độ trễ 0ms giống Laban Key!).
                downKeyAlreadyCommitted = true
                activateKey(hit, fromAccessibility = false, playFeedback = false)
                if (hit.type == KeyType.BACKSPACE || (hit.type == KeyType.CHARACTER && hit.alternates.isNotEmpty())) {
                    scheduleLongPressFor(hit)
                }
            } else {
                scheduleLongPressFor(hit)
            }
        }
        if (fromRollover && activeKey?.type == KeyType.CHARACTER && !downKeyAlreadyCommitted && shiftState == ShiftState.SHIFTED) {
            val upperHit = findItemForTouch(x, y)
            if (upperHit != null) {
                activeKey = upperHit
            }
        }
        syncPopupOverlay()
        invalidate()
    }

    private fun handlePointerMove(x: Float, y: Float) {
        val current = activeKey
        if (isShowingAlternates && current != null && current.alternates.isNotEmpty()) {
            val count = current.alternates.size
            val relative = ((x - popupRect.left) / popupRect.width().coerceAtLeast(1f) * count).toInt()
            val clamped = relative.coerceIn(0, count - 1)
            if (clamped != selectedAlternateIndex) {
                selectedAlternateIndex = clamped
                triggerHaptic(isLight = true)
                syncPopupOverlay()
                invalidate()
            }
            return
        }

        // Ấn giữ & vuốt ngang trái/phải trên phím Space để chuyển đổi ngôn ngữ (Vi ↔ En).
        if (current?.type == KeyType.SPACE) {
            val deltaX = x - spaceDownX
            val thresholdPx = dp(34f)
            if (abs(deltaX) >= thresholdPx) {
                isSpaceLangSwiping = true
                if (!spaceLangSwitchedInGesture) {
                    spaceLangSwitchedInGesture = true
                    spaceDownX = x
                    triggerHaptic(isLight = true)
                    val nextIsVi = !telexEnabled
                    spaceLangPreviewLabel = if (nextIsVi) "Tiếng Việt" else "English"
                    actionListener?.onToggleTelex()
                    syncPopupOverlay()
                    invalidate()
                }
            } else if (abs(deltaX) <= dp(12f)) {
                spaceLangSwitchedInGesture = false
            }
            return
        }

        // Chế độ gõ nhanh: giữ khóa phím khi ngón đã xuất ngay ở ACTION_DOWN hoặc chỉ lắc nhẹ (< 18dp).
        if (heightMode.isFastNormalMode && current != null) {
            if (downKeyAlreadyCommitted) {
                return
            }
            val dx = x - downTouchX
            val dy = y - downTouchY
            if (dx * dx + dy * dy < dp(18f) * dp(18f)) {
                return
            }
        }

        val hit = findItemForTouch(x, y)
        if (hit?.id != current?.id) {
            clearPendingRunnables()
            activeKey = hit
            downTouchX = x
            downTouchY = y
            popupStartMs = SystemClock.uptimeMillis()
            if (hit != null) {
                if (hit.type == KeyType.SPACE) {
                    spaceDownX = x
                    isSpaceLangSwiping = false
                    spaceLangSwitchedInGesture = false
                    spaceLongPressFired = false
                }
                scheduleLongPressFor(hit)
            }
            syncPopupOverlay()
            invalidate()
        }
    }

    private fun handlePointerUp(x: Float, y: Float) {
        clearPendingRunnables()
        val key = activeKey
        val showingAlts = isShowingAlternates
        val altIndex = selectedAlternateIndex
        val wordDeleted = backspaceWordDeletedOnHold
        val fastTicks = backspaceFastTickCount
        val openedSettings = quickSettingsOpenedOnHold
        val wasSpaceDragging = isSpaceLangSwiping || spaceLongPressFired
        val openedEmojiOnEnter = enterEmojiOpenedOnHold
        val needFeedback = !feedbackGivenOnDown
        val alreadyCommitted = downKeyAlreadyCommitted
        val hadSpacePreview = spaceLangPreviewLabel != null

        activePointerId = MotionEvent.INVALID_POINTER_ID
        activeKey = null
        isShowingAlternates = false
        popupProgress = 0f
        backspaceWordDeletedOnHold = false
        backspaceFastTickCount = 0
        quickSettingsOpenedOnHold = false
        isSpaceLangSwiping = false
        spaceLangSwitchedInGesture = false
        spaceLongPressFired = false
        enterEmojiOpenedOnHold = false
        feedbackGivenOnDown = false
        downKeyAlreadyCommitted = false

        if (key != null) {
            recordFadingKey(key.id)
            if (showingAlts && key.alternates.isNotEmpty()) {
                hideFloatingPopupContent()
                spaceLangPreviewLabel = null
                if (key.type == KeyType.GLOBE_COMMA) {
                    if (needFeedback) triggerFeedback()
                    when (altIndex.coerceIn(0, key.alternates.lastIndex)) {
                        0 -> actionListener?.onShowInputMethodPicker()
                        1 -> actionListener?.onToggleTelex()
                        else -> actionListener?.onOpenSettings()
                    }
                    if (!heightMode.isPixelMode) hideQuickSettings()
                } else {
                    // Nếu phím chữ đã được xuất tức thì ở ACTION_DOWN -> xóa 1 ký tự vừa xuất rồi thay bằng ký tự phụ!
                    if (alreadyCommitted) {
                        actionListener?.onBackspace()
                    }
                    val chosen = key.alternates[altIndex.coerceIn(0, key.alternates.lastIndex)]
                    if (needFeedback) triggerFeedback()
                    if (chosen.length == 1) {
                        actionListener?.onCharKey(chosen[0])
                        lastKeyWasWordChar = chosen[0].isLetterOrDigit()
                    } else {
                        actionListener?.onDirectText(chosen)
                        lastKeyWasWordChar = false
                    }
                    consumeSingleShiftIfNeeded()
                    if (!heightMode.isPixelMode) hideQuickSettings()
                }
            } else if (openedSettings || wasSpaceDragging || openedEmojiOnEnter) {
                if (hadSpacePreview) {
                    lingeringKey = key
                    mainHandler.removeCallbacks(popupLingerRunnable)
                    mainHandler.postDelayed(popupLingerRunnable, 360L)
                } else {
                    spaceLangPreviewLabel = null
                    hideFloatingPopupContent()
                }
            } else if (alreadyCommitted) {
                // Đã xuất ngay lúc ACTION_DOWN (0ms), chỉ giữ nhẹ popup thoáng qua rồi tắt.
                if (heightMode.isFastNormalMode && shouldShowPopup(key)) {
                    lingeringKey = key
                    mainHandler.removeCallbacks(popupLingerRunnable)
                    mainHandler.postDelayed(popupLingerRunnable, POPUP_LINGER_MS)
                } else {
                    hideFloatingPopupContent()
                }
            } else if (key.type == KeyType.BACKSPACE && (wordDeleted || fastTicks > 0)) {
                hideFloatingPopupContent()
            } else {
                // Ở chế độ gõ nhanh, ưu tiên phím đã chọn lúc chạm xuống để không bị trượt phím lúc nhả tay.
                val releaseKey = if (heightMode.isFastNormalMode) {
                    key
                } else {
                    findItemForTouch(x, y) ?: key
                }
                activateKey(releaseKey, fromAccessibility = false, playFeedback = needFeedback)

                // Giữ popup thoáng ~35ms kiểu Google Pixel rồi tự tắt (bị hủy ngay nếu gõ tiếp).
                if (heightMode.isFastNormalMode && shouldShowPopup(releaseKey) && !showingAlts) {
                    lingeringKey = releaseKey
                    mainHandler.removeCallbacks(popupLingerRunnable)
                    mainHandler.postDelayed(popupLingerRunnable, POPUP_LINGER_MS)
                } else {
                    hideFloatingPopupContent()
                }
            }
        } else {
            hideFloatingPopupContent()
        }
        invalidate()
    }

    private fun handleParkinsonTouchEvent(event: MotionEvent): Boolean {
        val timeMs = event.eventTime
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pId = event.getPointerId(0)
                clearPendingRunnables()
                mainHandler.removeCallbacks(popupLingerRunnable)
                lingeringKey = null
                isShowingAlternates = false
                selectedAlternateIndex = 0
                backspaceWordDeletedOnHold = false
                backspaceFastTickCount = 0
                quickSettingsOpenedOnHold = false
                isSpaceLangSwiping = false
                spaceLangSwitchedInGesture = false
                spaceLongPressFired = false
                enterEmojiOpenedOnHold = false
                feedbackGivenOnDown = false
                downKeyAlreadyCommitted = false
                parkinsonDwellLocked = false
                parkinsonTouchDebounced = false
                popupProgress = 0f

                val x = event.getX(0)
                val y = event.getY(0)
                downTouchX = x
                downTouchY = y
                halfSwooshStartX = x
                halfSwooshStartY = y
                activePointerId = pId
                val decision = antiTremorProcessor.onPointerDown(pId, x, y, timeMs, targetResolver)
                applyParkinsonDecision(decision)
                if (!parkinsonTouchDebounced &&
                    antiTremorProcessor.mode == TouchRegistrationMode.DWELL &&
                    activeKey?.toTouchTarget()?.supportsDwell == true
                ) {
                    mainHandler.postDelayed(dwellTickRunnable, DWELL_TICK_INTERVAL_MS)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch / Palm rejection: bỏ qua mọi ngón tay thứ 2 hoặc lòng bàn tay.
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val pIdx = event.findPointerIndex(activePointerId)
                if (pIdx < 0) return true
                val x = event.getX(pIdx)
                val y = event.getY(pIdx)
                val current = activeKey
                if (isShowingAlternates && current != null && current.alternates.isNotEmpty()) {
                    val count = current.alternates.size
                    val relative = ((x - popupRect.left) / popupRect.width().coerceAtLeast(1f) * count).toInt()
                    val clamped = relative.coerceIn(0, count - 1)
                    if (clamped != selectedAlternateIndex) {
                        selectedAlternateIndex = clamped
                        triggerHaptic(isLight = true)
                        syncPopupOverlay()
                        invalidate()
                    }
                    return true
                }
                // Vuốt ngang trên phím Space để đổi ngôn ngữ Vi ↔ En ngay cả ở chế độ Parkinson.
                if (current?.type == KeyType.SPACE &&
                    antiTremorProcessor.mode == TouchRegistrationMode.RELEASE_TO_REGISTER &&
                    !parkinsonDwellLocked
                ) {
                    val dx = x - halfSwooshStartX
                    val dy = y - halfSwooshStartY
                    if (abs(dx) >= dp(52f) && abs(dx) > abs(dy) * 1.6f && !spaceLangSwitchedInGesture) {
                        spaceLangSwitchedInGesture = true
                        isSpaceLangSwiping = true
                        clearPendingRunnables()
                        antiTremorProcessor.onCancel(timeMs)
                        resetParkinsonGestureFields()
                        hideFloatingPopupContent()
                        triggerHaptic(isLight = true)
                        actionListener?.onToggleTelex()
                        return true
                    }
                }
                // Vuốt ngang (Swoosh) trên chế độ Half-QWERTY (Release-to-Register) để đổi nửa trái/phải.
                if (heightMode.isHalfQwertyMode &&
                    antiTremorProcessor.mode == TouchRegistrationMode.RELEASE_TO_REGISTER &&
                    !parkinsonDwellLocked &&
                    !parkinsonTouchDebounced
                ) {
                    val dx = x - halfSwooshStartX
                    val dy = y - halfSwooshStartY
                    val swooshThreshold = dp(72f)
                    if (abs(dx) >= swooshThreshold && abs(dx) > abs(dy) * 1.8f) {
                        clearPendingRunnables()
                        antiTremorProcessor.onCancel(timeMs)
                        resetParkinsonGestureFields()
                        hideFloatingPopupContent()
                        val nextHalf = if (dx < 0f) KeyboardHalf.RIGHT else KeyboardHalf.LEFT
                        switchParkinsonHalf(nextHalf, isManual = true)
                        triggerHaptic(isLight = true)
                        return true
                    }
                }
                val decision = antiTremorProcessor.onPointerMove(activePointerId, x, y, timeMs, targetResolver)
                applyParkinsonDecision(decision)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val liftedId = event.getPointerId(event.actionIndex)
                if (liftedId != activePointerId) return true
                val pIdx = event.actionIndex
                val x = event.getX(pIdx)
                val y = event.getY(pIdx)

                clearPendingRunnables()
                val key = activeKey
                val showingAlts = isShowingAlternates
                val altIndex = selectedAlternateIndex
                val wordDeleted = backspaceWordDeletedOnHold
                val openedSettings = quickSettingsOpenedOnHold
                val wasLocked = parkinsonDwellLocked

                if (key != null && (openedSettings || (key.type == KeyType.BACKSPACE && wordDeleted))) {
                    antiTremorProcessor.onCancel(timeMs)
                    resetParkinsonGestureFields()
                    hideFloatingPopupContent()
                    invalidate()
                    return true
                }

                if (key != null && showingAlts && key.alternates.isNotEmpty()) {
                    antiTremorProcessor.onCancel(timeMs)
                    resetParkinsonGestureFields()
                    hideFloatingPopupContent()
                    triggerFeedback()
                    if (key.type == KeyType.GLOBE_COMMA) {
                        when (altIndex.coerceIn(0, key.alternates.lastIndex)) {
                            0 -> actionListener?.onShowInputMethodPicker()
                            1 -> actionListener?.onToggleTelex()
                            else -> actionListener?.onOpenSettings()
                        }
                    } else {
                        val chosen = key.alternates[altIndex.coerceIn(0, key.alternates.lastIndex)]
                        if (chosen.length == 1) {
                            actionListener?.onCharKey(chosen[0])
                            lastKeyWasWordChar = chosen[0].isLetterOrDigit()
                        } else {
                            actionListener?.onDirectText(chosen)
                            lastKeyWasWordChar = false
                        }
                        consumeSingleShiftIfNeeded()
                    }
                    if (!heightMode.isPixelMode) hideQuickSettings()
                    invalidate()
                    return true
                }

                val decision = antiTremorProcessor.onPointerUp(liftedId, x, y, timeMs, targetResolver)
                resetParkinsonGestureFields()
                if (wasLocked) {
                    hideFloatingPopupContent()
                    invalidate()
                } else {
                    applyParkinsonDecision(decision)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                clearPendingRunnables()
                antiTremorProcessor.onCancel(timeMs)
                resetParkinsonGestureFields()
                hideFloatingPopupContent()
                invalidate()
                return true
            }
        }
        return true
    }

    private fun applyParkinsonDecision(decision: TouchDecision) {
        when (decision) {
            TouchDecision.Ignored -> return
            is TouchDecision.Debounced -> {
                parkinsonTouchDebounced = true
                activeKey = null
                popupProgress = 0f
                hideFloatingPopupContent()
                invalidate()
            }
            is TouchDecision.Active -> {
                if (parkinsonDwellLocked) return
                val resolved = decision.target?.let { findKeyById(it.id) }
                if (resolved?.id != activeKey?.id) {
                    mainHandler.removeCallbacks(altPopupRunnable)
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    mainHandler.removeCallbacks(quickSettingsLongPressRunnable)
                    activeKey = resolved
                    if (resolved != null) {
                        scheduleLongPressFor(resolved)
                    }
                }
                popupProgress = decision.dwellProgress
                syncPopupOverlay()
                invalidate()
            }
            is TouchDecision.DwellLocked -> {
                parkinsonDwellLocked = true
                mainHandler.removeCallbacks(dwellTickRunnable)
                val lockedKey = findKeyById(decision.target.id)
                if (lockedKey != null) {
                    activeKey = lockedKey
                    popupProgress = 1f
                    if (lockedKey.type != KeyType.BACKSPACE) {
                        mainHandler.removeCallbacks(altPopupRunnable)
                        mainHandler.removeCallbacks(quickSettingsLongPressRunnable)
                    }
                    activateKey(lockedKey, fromAccessibility = false, playFeedback = true)
                    // Ở chế độ Dwell, nếu vẫn giữ nút Xóa sau khi khóa phím và đã bật xóa lặp,
                    // tiếp tục xóa từng ký tự theo đúng độ trễ & tốc độ cài đặt.
                    if (lockedKey.type == KeyType.BACKSPACE && parkinsonBackspaceRepeatEnabled) {
                        mainHandler.postDelayed(
                            backspaceRepeatRunnable,
                            parkinsonBackspaceHoldDelayMs.toLong()
                        )
                    }
                }
                syncPopupOverlay()
                invalidate()
            }
            is TouchDecision.Commit -> {
                val winner = findKeyById(decision.target.id)
                if (winner != null) {
                    activateKey(winner, fromAccessibility = false, playFeedback = true)
                }
                hideFloatingPopupContent()
                invalidate()
            }
            is TouchDecision.RejectedShortTap, TouchDecision.Cancelled, TouchDecision.ReleasedWithoutCommit -> {
                hideFloatingPopupContent()
                invalidate()
            }
        }
    }

    private fun resetParkinsonGestureFields() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activeKey = null
        isShowingAlternates = false
        popupProgress = 0f
        backspaceWordDeletedOnHold = false
        backspaceFastTickCount = 0
        quickSettingsOpenedOnHold = false
        isSpaceLangSwiping = false
        spaceLangSwitchedInGesture = false
        spaceLongPressFired = false
        enterEmojiOpenedOnHold = false
        feedbackGivenOnDown = false
        downKeyAlreadyCommitted = false
        parkinsonDwellLocked = false
        parkinsonTouchDebounced = false
    }

    private fun KeyItem.toTouchTarget(): TouchTarget {
        val supportsDwell = type != KeyType.MODE_SYMBOLS && type != KeyType.MODE_LETTERS
        return TouchTarget(id = id, code = code, supportsDwell = supportsDwell)
    }

    private fun findKeyById(id: Int): KeyItem? {
        val items = layout.allItems
        for (i in items.indices) {
            if (items[i].id == id) return items[i]
        }
        return null
    }

    private fun cancelActiveTouch() {
        clearPendingRunnables()
        mainHandler.removeCallbacks(popupLingerRunnable)
        antiTremorProcessor.onCancel(SystemClock.uptimeMillis())
        lingeringKey = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        shiftChordPointerId = MotionEvent.INVALID_POINTER_ID
        activeKey = null
        isShowingAlternates = false
        popupProgress = 0f
        backspaceWordDeletedOnHold = false
        backspaceFastTickCount = 0
        quickSettingsOpenedOnHold = false
        isSpaceLangSwiping = false
        spaceLangSwitchedInGesture = false
        spaceLongPressFired = false
        enterEmojiOpenedOnHold = false
        feedbackGivenOnDown = false
        downKeyAlreadyCommitted = false
        parkinsonDwellLocked = false
        parkinsonTouchDebounced = false
        hideFloatingPopupContent()
        invalidate()
    }

    private fun scheduleLongPressFor(hit: KeyItem) {
        val fast = heightMode.isFastNormalMode
        val isDwellMode = !fast && antiTremorProcessor.mode == TouchRegistrationMode.DWELL
        when {
            !isDwellMode && (hit.type == KeyType.CHARACTER || hit.type == KeyType.GLOBE_COMMA) && hit.alternates.isNotEmpty() -> {
                mainHandler.postDelayed(
                    altPopupRunnable,
                    if (fast) FAST_LONG_PRESS_ALT_MS else LONG_PRESS_ALT_MS
                )
            }
            fast && hit.type == KeyType.SPACE -> {
                mainHandler.postDelayed(spaceHoldRunnable, FAST_SPACE_HOLD_MS)
            }
            fast && hit.type == KeyType.ENTER -> {
                mainHandler.postDelayed(enterEmojiLongPressRunnable, FAST_LONG_PRESS_ENTER_EMOJI_MS)
            }
            !isDwellMode && hit.type == KeyType.BACKSPACE && (fast || parkinsonBackspaceRepeatEnabled) -> {
                mainHandler.postDelayed(
                    backspaceRepeatRunnable,
                    if (fast) FAST_BACKSPACE_INITIAL_DELAY_MS else parkinsonBackspaceHoldDelayMs.toLong()
                )
            }
            !heightMode.isPixelMode &&
                (hit.type == KeyType.MODE_SYMBOLS || hit.type == KeyType.MODE_LETTERS) -> {
                mainHandler.postDelayed(
                    quickSettingsLongPressRunnable,
                    if (fast) FAST_LONG_PRESS_SETTINGS_MS else LONG_PRESS_SETTINGS_MS
                )
            }
        }
    }

    private fun clearPendingRunnables() {
        mainHandler.removeCallbacks(dwellTickRunnable)
        mainHandler.removeCallbacks(altPopupRunnable)
        mainHandler.removeCallbacks(spaceHoldRunnable)
        mainHandler.removeCallbacks(enterEmojiLongPressRunnable)
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        mainHandler.removeCallbacks(quickSettingsLongPressRunnable)
    }

    private fun activateKey(item: KeyItem, fromAccessibility: Boolean, playFeedback: Boolean = true) {
        if (playFeedback) triggerFeedback()
        val wasQuickSettingsVisible = quickSettingsVisible
        val keepToolbar = heightMode.isPixelMode
        val listener = actionListener ?: return
        when (item.type) {
            KeyType.CHARACTER -> {
                halfManualLockedUntilNextChar = false
                if (item.output.length == 1) {
                    listener.onCharKey(item.output[0])
                    lastKeyWasWordChar = item.output[0].isLetterOrDigit()
                } else {
                    listener.onDirectText(item.output)
                    lastKeyWasWordChar = false
                }
                lastSpaceTapMs = 0L
                if (shiftChordPointerId == MotionEvent.INVALID_POINTER_ID) {
                    consumeSingleShiftIfNeeded()
                }
            }
            KeyType.HALF_SWITCH -> {
                val nextHalf = if (parkinsonActiveHalf == KeyboardHalf.LEFT) {
                    KeyboardHalf.RIGHT
                } else {
                    KeyboardHalf.LEFT
                }
                switchParkinsonHalf(nextHalf, isManual = true)
                return
            }
            KeyType.SPACE -> {
                val now = SystemClock.uptimeMillis()
                if (heightMode.isFastNormalMode && lastKeyWasWordChar &&
                    now - lastSpaceTapMs in 1L..DOUBLE_SPACE_PERIOD_MS
                ) {
                    listener.onDoubleSpacePeriod()
                    lastSpaceTapMs = 0L
                    lastKeyWasWordChar = false
                } else {
                    listener.onSpace()
                    lastSpaceTapMs = now
                }
            }
            KeyType.BACKSPACE -> {
                listener.onBackspace()
                lastSpaceTapMs = 0L
                lastKeyWasWordChar = false
            }
            KeyType.ENTER -> {
                listener.onEnter()
                lastSpaceTapMs = 0L
                lastKeyWasWordChar = false
            }
            KeyType.SHIFT -> {
                val now = System.currentTimeMillis()
                val doubleTapWindow = if (heightMode.isFastNormalMode) {
                    FAST_DOUBLE_TAP_CAPS_MS
                } else {
                    DOUBLE_TAP_CAPS_MS
                }
                val wasAutoShift = isShiftAuto
                isShiftAuto = false
                shiftState = when (shiftState) {
                    ShiftState.LOWER -> ShiftState.SHIFTED
                    ShiftState.SHIFTED -> {
                        if (wasAutoShift) {
                            // Bấm Shift khi đang tự động viết hoa sẽ hạ về chữ thường thay vì nhảy lên Caps Lock.
                            ShiftState.LOWER
                        } else if (now - lastShiftTapTimeMs <= doubleTapWindow) {
                            ShiftState.CAPS_LOCK
                        } else {
                            ShiftState.LOWER
                        }
                    }
                    ShiftState.CAPS_LOCK -> ShiftState.LOWER
                }
                lastShiftTapTimeMs = now
                if (wasQuickSettingsVisible && !keepToolbar) {
                    setQuickSettingsVisible(false)
                } else {
                    rebuildLayout(width)
                    invalidate()
                }
                return
            }
            KeyType.MODE_SYMBOLS -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                setKeyboardMode(KeyboardMode.SYMBOLS)
                return
            }
            KeyType.MODE_SYMBOLS_PAGE2 -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                setKeyboardMode(KeyboardMode.SYMBOLS_PAGE2)
                return
            }
            KeyType.MODE_NUMPAD -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                setKeyboardMode(KeyboardMode.NUMPAD)
                return
            }
            KeyType.GLOBE_COMMA -> {
                listener.onCharKey(',')
                lastKeyWasWordChar = false
                lastSpaceTapMs = 0L
            }
            KeyType.MODE_LETTERS -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                setKeyboardMode(KeyboardMode.LETTERS)
                return
            }
            KeyType.EMOJI -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                listener.onOpenEmojiPicker()
                return
            }
            KeyType.TOOLBAR_VN_EN -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                listener.onToggleTelex()
                return
            }
            KeyType.TOOLBAR_VIET_ROW -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                listener.onToggleVietRow()
                return
            }
            KeyType.TOOLBAR_THEME -> {
                // Giữ thanh cài đặt mở để người dùng xem trực tiếp giao diện.
                listener.onCycleTheme()
                return
            }
            KeyType.TOOLBAR_TRANSPARENCY -> {
                // Giữ thanh cài đặt mở để người dùng chỉnh trực tiếp độ trong suốt từng nấc.
                listener.onCycleTransparency()
                return
            }
            KeyType.TOOLBAR_SETTINGS -> {
                if (!keepToolbar) setQuickSettingsVisible(false)
                listener.onOpenSettings()
                return
            }
        }
        if (wasQuickSettingsVisible && !keepToolbar) {
            setQuickSettingsVisible(false)
        } else if (fromAccessibility) {
            invalidate()
        }
    }

    private fun consumeSingleShiftIfNeeded() {
        if (shiftState == ShiftState.SHIFTED) {
            shiftState = ShiftState.LOWER
            isShiftAuto = false
            rebuildLayout(width)
            invalidate()
        }
    }

    private fun findItemAt(x: Float, y: Float): KeyItem? {
        val items = layout.allItems
        for (i in items.indices) {
            val item = items[i]
            if (item.bounds.contains(x, y)) return item
        }
        return null
    }

    /**
     * Vùng chạm động (Venn-style +20% bias) dành riêng cho chế độ Parkinson:
     * - Nếu chạm gọn trong lõi 60% giữa phím -> LUÔN chọn đúng phím đó (không bao giờ cướp phím bấm rõ ràng).
     * - Chỉ khi chạm ở viền ngoài 20% hoặc khe giữa 2 phím -> ưu tiên nhẹ (+22% trọng số) cho ký tự
     *   tiếng Việt có xác suất xuất hiện kế tiếp cao hơn.
     */
    private fun findParkinsonItemWithVennBias(x: Float, y: Float): KeyItem? {
        val exact = findItemAt(x, y)
        if (!parkinsonDynamicHitTargets || cachedNextCharWeights.isEmpty()) {
            return exact
        }
        if (exact != null) {
            if (exact.type != KeyType.CHARACTER || exact.output.length != 1) return exact
            val insetX = exact.bounds.width() * 0.2f
            val insetY = exact.bounds.height() * 0.2f
            val inCore = x in (exact.bounds.left + insetX)..(exact.bounds.right - insetX) &&
                y in (exact.bounds.top + insetY)..(exact.bounds.bottom - insetY)
            if (inCore) return exact
        }

        val rowSlack = dp(8f)
        var bestItem: KeyItem? = null
        var bestScore = Float.MAX_VALUE
        for (r in layout.keyRows.indices) {
            val row = layout.keyRows[r]
            if (row.isEmpty()) continue
            val rowTop = row[0].bounds.top - rowSlack
            val rowBottom = row[0].bounds.bottom + rowSlack
            if (y < rowTop || y > rowBottom) continue
            for (c in row.indices) {
                val item = row[c]
                if (item.type != KeyType.CHARACTER || item.output.length != 1) continue
                val dist = abs(x - item.bounds.centerX())
                if (dist > item.bounds.width() * 1.15f) continue
                val ch = item.output[0].lowercaseChar()
                val boost = cachedNextCharWeights[ch] ?: 0f
                val effectiveScore = dist / (1f + 0.22f * boost)
                if (effectiveScore < bestScore) {
                    bestScore = effectiveScore
                    bestItem = item
                }
            }
            if (bestItem != null) {
                // Nếu điểm chạm nằm trên phím chức năng (Shift/Backspace/Space/Enter) thì ưu tiên phím chức năng.
                return if (exact != null && exact.type != KeyType.CHARACTER) exact else bestItem
            }
        }
        return exact
    }

    /**
     * Ở chế độ Parkinson (LARGE): giữ đúng biên phím để tránh chạm trượt.
     * Ở chế độ gõ nhanh (STANDARD / PIXEL): nếu chạm vào khe nhỏ giữa 2 phím thì bắt phím gần nhất trong hàng.
     */
    private fun findItemForTouch(x: Float, y: Float): KeyItem? {
        val exact = findItemAt(x, y)
        if (exact != null || !heightMode.isFastNormalMode) return exact

        // Chế độ gõ nhanh (Laban / Pixel): bắt phím có tâm gần điểm chạm nhất trên toàn bàn phím
        // (không bao giờ rơi vào khe trống giữa các hàng hoặc ngoài lề hàng 2 -> cảm giác gõ rất thân thiện và không mất chữ!).
        var bestRow: List<KeyItem>? = null
        var bestRowDistY = Float.MAX_VALUE
        for (r in layout.keyRows.indices) {
            val row = layout.keyRows[r]
            if (row.isEmpty()) continue
            val top = row[0].bounds.top
            val bottom = row[0].bounds.bottom
            val dy = when {
                y < top -> top - y
                y > bottom -> y - bottom
                else -> 0f
            }
            if (dy < bestRowDistY) {
                bestRowDistY = dy
                bestRow = row
            }
        }
        if (bestRow == null || bestRowDistY > dp(24f)) return null

        var bestItem: KeyItem? = null
        var bestDistX = Float.MAX_VALUE
        for (c in bestRow.indices) {
            val item = bestRow[c]
            val dx = abs(x - item.bounds.centerX())
            if (dx < bestDistX) {
                bestDistX = dx
                bestItem = item
            }
        }
        return bestItem
    }

    private fun triggerFeedback() {
        triggerHaptic(isLight = false)
        if (soundEnabled) {
            hapticHelper.playKeySound(0.7f)
        }
    }

    private fun triggerHaptic(isLight: Boolean) {
        if (!hapticEnabled) return
        hapticHelper.vibrate(
            strengthPercent = hapticStrengthPercent,
            isLight = isLight,
            crispFastMode = heightMode.isFastNormalMode
        )
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        if (accessibilityHelper.dispatchHoverEvent(event)) {
            return true
        }
        return super.dispatchHoverEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (accessibilityHelper.dispatchKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        accessibilityHelper.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    override fun onDetachedFromWindow() {
        clearPendingRunnables()
        mainHandler.removeCallbacks(popupLingerRunnable)
        dismissFloatingPopup()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )

    companion object {
        // Thông số chế độ Parkinson (LARGE / HALF_QWERTY)
        private const val LONG_PRESS_ALT_MS = 550L
        private const val LONG_PRESS_SETTINGS_MS = 500L
        private const val DOUBLE_TAP_CAPS_MS = 500L

        // Thông số chế độ gõ nhanh cực tốc chuẩn Google Pixel (STANDARD / PIXEL)
        private const val FAST_LONG_PRESS_ALT_MS = 210L
        private const val FAST_LONG_PRESS_SETTINGS_MS = 280L
        private const val FAST_SPACE_HOLD_MS = 280L
        private const val FAST_LONG_PRESS_ENTER_EMOJI_MS = 280L
        private const val FAST_BACKSPACE_INITIAL_DELAY_MS = 220L
        private const val FAST_BACKSPACE_CHAR_INTERVAL_MS = 32L
        private const val FAST_BACKSPACE_WORD_INTERVAL_MS = 100L
        private const val FAST_BACKSPACE_CHAR_TICKS = 10
        private const val FAST_DOUBLE_TAP_CAPS_MS = 280L
        private const val DOUBLE_SPACE_PERIOD_MS = 300L
        private const val FADE_SLOTS = 8
        private const val KEY_FADE_DURATION_MS = 65L
        private const val POPUP_SCALE_DURATION_MS = 26L
        private const val POPUP_LINGER_MS = 18L
        private const val DWELL_TICK_INTERVAL_MS = 16L
    }
}
