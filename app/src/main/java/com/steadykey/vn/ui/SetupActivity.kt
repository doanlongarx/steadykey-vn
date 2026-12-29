package com.steadykey.vn.ui

import android.Manifest
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.function.Consumer
import com.steadykey.vn.BuildConfig
import com.steadykey.vn.R
import com.steadykey.vn.airplane.AirplaneModeScheduler
import com.steadykey.vn.airplane.AirplaneScheduleCalculator
import com.steadykey.vn.keyboard.HapticFeedbackHelper
import com.steadykey.vn.storage.DeviceProtectedPrefs
import com.steadykey.vn.storage.GlassOverlayMode
import com.steadykey.vn.storage.KeyboardHeightMode
import com.steadykey.vn.storage.KeyboardThemeMode
import com.steadykey.vn.storage.PressHighlightColor
import com.steadykey.vn.telex.TelexToneStyle
import com.steadykey.vn.touch.AntiTremorTouchProcessor
import com.steadykey.vn.touch.TouchRegistrationMode
import com.steadykey.vn.updater.GitHubAppUpdater
import com.steadykey.vn.updater.ReleaseInfo
import com.steadykey.vn.updater.UpdateCheckResult

/**
 * Màn hình cài đặt SteadyKey VN phong cách kính mờ (Blur Control Center) giống hình mẫu:
 * - Nền làm mờ phần cứng Android 12+ (fallback gradient mờ đẹp trên Android 9–11).
 * - Các thanh trượt viên nang lớn (pill sliders) ghép với nút tròn bật/tắt nhanh.
 * - Lưới thẻ bo tròn 2 cột cho các tùy chọn chính.
 * - Kiểm tra & cài đặt cập nhật trực tiếp từ GitHub Releases ngay trong ứng dụng.
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var prefs: DeviceProtectedPrefs
    private lateinit var hapticHelper: HapticFeedbackHelper

    private lateinit var statusDot: TextView
    private lateinit var statusTitle: TextView
    private lateinit var statusActionBtn: TextView

    private lateinit var updateStatusText: TextView
    private lateinit var updateActionBtn: TextView
    private lateinit var updateProgressBar: ProgressBar
    private var pendingRelease: ReleaseInfo? = null
    private var isCheckingUpdate: Boolean = false
    private var isDownloadingUpdate: Boolean = false

    private lateinit var tileTelex: QuickTileViews
    private lateinit var tileVietRow: QuickTileViews
    private lateinit var tileTone: QuickTileViews
    private lateinit var tileHeight: QuickTileViews
    private lateinit var tileTheme: QuickTileViews
    private lateinit var tilePressColor: QuickTileViews
    private lateinit var tileAutoCap: QuickTileViews
    private lateinit var tileGlassOverlay: QuickTileViews
    private lateinit var tileParkinsonRegMode: QuickTileViews
    private lateinit var tileParkinsonDynamicHit: QuickTileViews
    private lateinit var tileParkinsonAutoSwitch: QuickTileViews
    private lateinit var tileParkinsonBsRepeat: QuickTileViews
    private lateinit var dwellSlider: PillSliderView
    private lateinit var debounceSlider: PillSliderView
    private lateinit var minTouchSlider: PillSliderView
    private lateinit var bsHoldDelaySlider: PillSliderView
    private lateinit var bsRepeatSpeedSlider: PillSliderView
    private lateinit var parkinsonDwellHint: TextView

    private lateinit var tileAirplaneEnable: QuickTileViews
    private lateinit var tileAirplaneAccessibility: QuickTileViews
    private lateinit var tileAirplaneOnTime: QuickTileViews
    private lateinit var tileAirplaneOffTime: QuickTileViews
    private val airplaneDayChips = mutableListOf<TextView>()
    private lateinit var airplaneSummaryText: TextView
    private lateinit var btnAirplaneTestNow: TextView
    private lateinit var btnAirplaneTestLocked: TextView
    private lateinit var btnAirplaneExactAlarm: TextView
    private lateinit var btnAirplaneNotifPerm: TextView

    private lateinit var btnTogglePressHighlight: TextView
    private lateinit var btnToggleBlur: TextView
    private lateinit var btnToggleSound: TextView
    private lateinit var btnToggleHaptic: TextView

    private lateinit var keyTransSlider: PillSliderView
    private lateinit var bgTransSlider: PillSliderView
    private lateinit var blurSlider: PillSliderView
    private lateinit var hapticSlider: PillSliderView
    private lateinit var blurStatusNote: TextView
    private var crossWindowBlurListener: Consumer<Boolean>? = null

    private data class QuickTileViews(
        val root: LinearLayout,
        val badge: TextView,
        val title: TextView,
        val subtitle: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = DeviceProtectedPrefs(this)
        hapticHelper = HapticFeedbackHelper(this)
        setContentView(buildContentView())
        applyFrostedWindowStyle()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = Consumer<Boolean> { _ -> refreshBlurStatusNote() }
            crossWindowBlurListener = listener
            runCatching { windowManager.addCrossWindowBlurEnabledListener(mainExecutor, listener) }
        }
        refreshAllTiles()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            crossWindowBlurListener?.let { listener ->
                runCatching { windowManager.removeCrossWindowBlurEnabledListener(listener) }
            }
            crossWindowBlurListener = null
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        updateImeStatus()
        refreshAllTiles()
        refreshBlurStatusNote()
    }

    private fun applyFrostedWindowStyle() {
        window.apply {
            val blurBg = ContextCompat.getDrawable(this@SetupActivity, R.drawable.ime_translucent_blur_bg)
            setBackgroundDrawable(blurBg ?: ColorDrawable(Color.TRANSPARENT))
            setFormat(PixelFormat.TRANSLUCENT)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                decorView // đảm bảo DecorView đã được khởi tạo trước khi gọi setBackgroundBlurRadius
                runCatching { setBackgroundBlurRadius(dp(28)) }
            }
        }
    }

    private fun buildContentView(): View {
        val root = FrameLayout(this)

        // Nền kính mờ với quầng sáng màu nhẹ giúp hiệu ứng Control Center nổi bật trên mọi thiết bị.
        root.addView(
            FrostedAmbientBackgroundView(this),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = dp(16)
            setPadding(padH, dp(42), padH, dp(36))
        }

        ViewCompat.setOnApplyWindowInsetsListener(container) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(16), sys.top + dp(18), dp(16), sys.bottom + dp(28))
            insets
        }

        // Header
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), dp(14))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = getString(R.string.setup_title)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = getString(R.string.setup_subtitle)
            setTextColor(Color.argb(190, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        })
        headerRow.addView(titleCol)
        headerRow.addView(TextView(this).apply {
            text = "v${BuildConfig.VERSION_NAME}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = glassRounded(Color.argb(64, 255, 255, 255), Color.argb(46, 255, 255, 255), 16f)
        })
        container.addView(headerRow)

        // 1. Thẻ thanh trượt viên nang lớn + nút tròn bật/tắt nhanh (phong cách giống hình mẫu).
        val sliderCard = createGlassCard(28f)
        keyTransSlider = PillSliderView(
            context = this,
            title = "Trong suốt phím",
            minValue = DeviceProtectedPrefs.MIN_KEY_TRANSPARENCY,
            maxValue = DeviceProtectedPrefs.MAX_KEY_TRANSPARENCY,
            initialValue = prefs.keyTransparencyPercent
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.keyTransparencyPercent = value
            }
        }
        btnTogglePressHighlight = createCircleToggle("Màu", "Đổi màu phím khi nhấn") {
            prefs.pressHighlightEnabled = !prefs.pressHighlightEnabled
            refreshSliderToggles()
            refreshAllTiles()
        }
        sliderCard.addView(createSliderRow(keyTransSlider, btnTogglePressHighlight))
        sliderCard.addView(space(10))

        bgTransSlider = PillSliderView(
            context = this,
            title = "Trong suốt nền",
            minValue = DeviceProtectedPrefs.MIN_BG_TRANSPARENCY,
            maxValue = DeviceProtectedPrefs.MAX_BG_TRANSPARENCY,
            initialValue = prefs.bgTransparencyPercent
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.bgTransparencyPercent = value
            }
        }
        btnToggleBlur = createCircleToggle("Blur", "Bật hoặc tắt làm mờ nền") {
            val next = !prefs.bgBlurEnabled
            prefs.bgBlurEnabled = next
            if (next && prefs.bgTransparencyPercent < 30) {
                prefs.bgTransparencyPercent = 55
                bgTransSlider.setValue(55, notify = false)
            }
            refreshSliderToggles()
        }
        sliderCard.addView(createSliderRow(bgTransSlider, btnToggleBlur))
        sliderCard.addView(space(10))

        blurSlider = PillSliderView(
            context = this,
            title = "Làm mờ nền",
            minValue = DeviceProtectedPrefs.MIN_BG_BLUR,
            maxValue = DeviceProtectedPrefs.MAX_BG_BLUR,
            initialValue = prefs.bgBlurPercent
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.bgBlurPercent = value
            }
        }
        btnToggleSound = createCircleToggle("♪", "Bật hoặc tắt âm thanh nhấn phím") {
            prefs.soundEnabled = !prefs.soundEnabled
            refreshSliderToggles()
        }
        sliderCard.addView(createSliderRow(blurSlider, btnToggleSound))
        sliderCard.addView(space(10))

        hapticSlider = PillSliderView(
            context = this,
            title = "Độ mạnh rung",
            minValue = DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
            maxValue = DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH,
            initialValue = prefs.hapticStrengthPercent,
            valueFormatter = { v -> "$v% (${HapticFeedbackHelper.durationMsFor(v)}ms)" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.hapticStrengthPercent = value
            }
            onDragFinished = { value ->
                if (prefs.hapticEnabled) hapticHelper.vibrate(value)
            }
        }
        btnToggleHaptic = createCircleToggle("≈", "Bật hoặc tắt phản hồi rung") {
            val next = !prefs.hapticEnabled
            prefs.hapticEnabled = next
            refreshSliderToggles()
            if (next) hapticHelper.vibrate(prefs.hapticStrengthPercent)
        }
        sliderCard.addView(createSliderRow(hapticSlider, btnToggleHaptic))

        blurStatusNote = TextView(this).apply {
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(8), dp(10), dp(8), 0)
            visibility = View.GONE
        }
        sliderCard.addView(blurStatusNote)
        refreshBlurStatusNote()
        container.addView(sliderCard)
        container.addView(space(12))

        // 2. Dải trạng thái bàn phím kiểu thanh "Phát nhạc | Đầu ra media" trong hình mẫu.
        val statusBar = createGlassPillBar()
        statusDot = TextView(this).apply {
            text = "●"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(4), 0, dp(10), 0)
        }
        statusTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusActionBtn = createPillActionButton("Bật") {
            handleStatusPrimaryAction()
        }
        statusBar.addView(statusDot)
        statusBar.addView(statusTitle)
        statusBar.addView(statusActionBtn)
        container.addView(statusBar)
        container.addView(space(10))

        // 3. Dải kiểm tra & cập nhật trực tiếp từ GitHub.
        val updateCard = createGlassCard(24f, padV = 12)
        val updateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val updateInfoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        }
        updateInfoCol.addView(TextView(this).apply {
            text = "Cập nhật GitHub"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.DEFAULT_BOLD
        })
        updateStatusText = TextView(this).apply {
            text = "Hiện tại: v${BuildConfig.VERSION_NAME} • Bấm để kiểm tra"
            setTextColor(Color.argb(190, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        updateInfoCol.addView(updateStatusText)

        updateActionBtn = createPillActionButton("Kiểm tra") {
            handleUpdateButtonClick()
        }
        updateRow.addView(updateInfoCol)
        updateRow.addView(updateActionBtn)
        updateCard.addView(updateRow)

        updateProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(8)
            ).apply {
                topMargin = dp(10)
            }
        }
        updateCard.addView(updateProgressBar)
        container.addView(updateCard)
        container.addView(space(12))

        // 4. Lưới thẻ 2 cột bo tròn (giống "Thiết bị ở gần / SmartThings / Smart View / Chế độ").
        tileTelex = createQuickTile("VN", "Telex Tiếng Việt", "") {
            prefs.telexEnabled = !prefs.telexEnabled
            refreshAllTiles()
        }
        tileVietRow = createQuickTile("Đ/Â", "Hàng phím phụ", "") {
            prefs.vietnameseRowVisible = !prefs.vietnameseRowVisible
            refreshAllTiles()
        }
        container.addView(createTwoColumnRow(tileTelex.root, tileVietRow.root))
        container.addView(space(10))

        tileTone = createQuickTile("Aa", "Vị trí dấu", "") {
            prefs.toneStyle = if (prefs.toneStyle == TelexToneStyle.MODERN) {
                TelexToneStyle.CLASSIC
            } else {
                TelexToneStyle.MODERN
            }
            refreshAllTiles()
        }
        tileHeight = createQuickTile("⌨", "Chế độ phím", "") {
            showHeightModeDialog()
        }
        container.addView(createTwoColumnRow(tileTone.root, tileHeight.root))
        container.addView(space(10))

        tileTheme = createQuickTile("◐", "Giao diện", "") {
            showThemeModeDialog()
        }
        tilePressColor = createQuickTile("◉", "Màu nhấn phím", "") {
            showPressColorDialog()
        }
        container.addView(createTwoColumnRow(tileTheme.root, tilePressColor.root))
        container.addView(space(10))

        tileAutoCap = createQuickTile("Aa↑", "Tự động viết hoa", "") {
            prefs.autoCapitalizeEnabled = !prefs.autoCapitalizeEnabled
            refreshAllTiles()
        }
        tileGlassOverlay = createQuickTile("◫", "Nền kính mờ", "") {
            showGlassOverlayModeDialog()
        }
        container.addView(createTwoColumnRow(tileAutoCap.root, tileGlassOverlay.root))
        container.addView(space(12))

        // 4b. Nhóm tùy chỉnh chống run (chỉ áp dụng riêng cho chế độ Parkinson).
        val parkinsonCard = createGlassCard(26f, padV = 14)
        parkinsonCard.addView(TextView(this).apply {
            text = "Chống run (riêng chế độ Parkinson)"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(4), dp(4))
        })
        parkinsonCard.addView(TextView(this).apply {
            text = "Không ảnh hưởng tới chế độ Thông thường & Pixel."
            setTextColor(Color.argb(180, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(4), 0, dp(4), dp(10))
        })
        tileParkinsonRegMode = createQuickTile("◎", "Cách nhận phím Parkinson", "") {
            prefs.parkinsonRegistrationMode =
                if (prefs.parkinsonRegistrationMode == TouchRegistrationMode.RELEASE_TO_REGISTER) {
                    TouchRegistrationMode.DWELL
                } else {
                    TouchRegistrationMode.RELEASE_TO_REGISTER
                }
            refreshAllTiles()
        }
        parkinsonCard.addView(tileParkinsonRegMode.root)
        parkinsonCard.addView(space(10))

        debounceSlider = PillSliderView(
            context = this,
            title = "Chống lặp nảy (Debounce)",
            minValue = AntiTremorTouchProcessor.MIN_DEBOUNCE_MS,
            maxValue = AntiTremorTouchProcessor.MAX_DEBOUNCE_MS,
            initialValue = prefs.parkinsonDebounceMs,
            valueFormatter = { v -> "${v}ms" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.parkinsonDebounceMs = value
            }
        }
        parkinsonCard.addView(
            debounceSlider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        )
        parkinsonCard.addView(space(10))

        dwellSlider = PillSliderView(
            context = this,
            title = "Thời gian giữ phím (Dwell)",
            minValue = AntiTremorTouchProcessor.MIN_DWELL_MS,
            maxValue = AntiTremorTouchProcessor.MAX_DWELL_MS,
            initialValue = prefs.parkinsonDwellTimeMs,
            valueFormatter = { v -> "${v}ms" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.parkinsonDwellTimeMs = value
            }
        }
        parkinsonCard.addView(
            dwellSlider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        )

        parkinsonDwellHint = TextView(this).apply {
            text = "Chế độ Dwell dùng vòng tròn tiến trình trong popup phóng to trên MỌI phím (cả Cách, Enter, Shift, Xóa) và khóa phím sau khi xuất. Nên bật hàng phím phụ Đ/Â để gõ trực tiếp đ â ê ô ă ơ ư."
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(6), dp(10), dp(6), 0)
        }
        parkinsonCard.addView(parkinsonDwellHint)
        parkinsonCard.addView(space(10))

        minTouchSlider = PillSliderView(
            context = this,
            title = "Chống chạm giật ngắn (Myoclonus)",
            minValue = AntiTremorTouchProcessor.MIN_TOUCH_DURATION_MS,
            maxValue = AntiTremorTouchProcessor.MAX_TOUCH_DURATION_MS,
            initialValue = prefs.parkinsonMinTouchDurationMs,
            valueFormatter = { v -> if (v == 0) "Tắt" else "${v}ms" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.parkinsonMinTouchDurationMs = value
            }
        }
        parkinsonCard.addView(
            minTouchSlider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        )
        parkinsonCard.addView(space(10))

        tileParkinsonDynamicHit = createQuickTile("◎", "Vùng chạm động", "") {
            prefs.parkinsonDynamicHitTargets = !prefs.parkinsonDynamicHitTargets
            refreshAllTiles()
        }
        tileParkinsonAutoSwitch = createQuickTile("⇄", "Tự chuyển nửa", "") {
            prefs.parkinsonAutoSwitchHalf = !prefs.parkinsonAutoSwitchHalf
            refreshAllTiles()
        }
        parkinsonCard.addView(createTwoColumnRow(tileParkinsonDynamicHit.root, tileParkinsonAutoSwitch.root))
        parkinsonCard.addView(space(10))

        tileParkinsonBsRepeat = createQuickTile("⌫", "Xóa liên tục khi ấn giữ", "") {
            prefs.parkinsonBackspaceRepeatEnabled = !prefs.parkinsonBackspaceRepeatEnabled
            refreshAllTiles()
        }
        parkinsonCard.addView(tileParkinsonBsRepeat.root)
        parkinsonCard.addView(space(10))

        bsHoldDelaySlider = PillSliderView(
            context = this,
            title = "Độ trễ bắt đầu xóa lặp",
            minValue = DeviceProtectedPrefs.MIN_PARKINSON_BS_HOLD_DELAY_MS,
            maxValue = DeviceProtectedPrefs.MAX_PARKINSON_BS_HOLD_DELAY_MS,
            initialValue = prefs.parkinsonBackspaceHoldDelayMs,
            valueFormatter = { v -> "${v}ms" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.parkinsonBackspaceHoldDelayMs = value
            }
        }
        parkinsonCard.addView(
            bsHoldDelaySlider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        )
        parkinsonCard.addView(space(10))

        bsRepeatSpeedSlider = PillSliderView(
            context = this,
            title = "Tốc độ xóa từng ký tự",
            minValue = DeviceProtectedPrefs.MIN_PARKINSON_BS_REPEAT_INTERVAL_MS,
            maxValue = DeviceProtectedPrefs.MAX_PARKINSON_BS_REPEAT_INTERVAL_MS,
            initialValue = prefs.parkinsonBackspaceRepeatIntervalMs,
            valueFormatter = { v -> "${v}ms/chữ" }
        ).apply {
            onValueChanged = { value, fromUser ->
                if (fromUser) prefs.parkinsonBackspaceRepeatIntervalMs = value
            }
        }
        parkinsonCard.addView(
            bsRepeatSpeedSlider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        )
        container.addView(parkinsonCard)
        container.addView(space(12))

        // 4c. Hẹn giờ tự động bật / tắt Chế độ máy bay (Trợ năng tự bấm + thông báo dự phòng khi khóa máy).
        val airplaneCard = createGlassCard(26f, padV = 14)
        airplaneCard.addView(TextView(this).apply {
            text = "Hẹn giờ Chế độ máy bay"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(4), dp(4))
        })
        airplaneSummaryText = TextView(this).apply {
            setTextColor(Color.argb(195, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        airplaneCard.addView(airplaneSummaryText)

        tileAirplaneEnable = createQuickTile("✈", "Bật hẹn giờ", "") {
            val next = !prefs.airplaneScheduleEnabled
            if (next && prefs.airplaneDaysMask == 0) {
                prefs.airplaneDaysMask = AirplaneScheduleCalculator.ALL_DAYS_MASK
            }
            prefs.airplaneScheduleEnabled = next
            AirplaneModeScheduler.scheduleAlarms(this)
            if (next && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !AirplaneModeScheduler.hasNotificationPermission(this)
            ) {
                requestNotificationPermission()
            }
            refreshAllTiles()
        }
        tileAirplaneAccessibility = createQuickTile("♿", "Quyền Trợ năng", "") {
            showAccessibilityGuideDialog()
        }
        airplaneCard.addView(createTwoColumnRow(tileAirplaneEnable.root, tileAirplaneAccessibility.root))
        airplaneCard.addView(space(10))

        tileAirplaneOnTime = createQuickTile("🌙", "Giờ tự BẬT", "") {
            TimePickerDialog(
                this,
                android.R.style.Theme_DeviceDefault_Dialog_Alert,
                { _, hour, minute ->
                    prefs.airplaneOnHour = hour
                    prefs.airplaneOnMinute = minute
                    AirplaneModeScheduler.scheduleAlarms(this)
                    refreshAllTiles()
                },
                prefs.airplaneOnHour,
                prefs.airplaneOnMinute,
                true
            ).show()
        }
        tileAirplaneOffTime = createQuickTile("☀", "Giờ tự TẮT", "") {
            TimePickerDialog(
                this,
                android.R.style.Theme_DeviceDefault_Dialog_Alert,
                { _, hour, minute ->
                    prefs.airplaneOffHour = hour
                    prefs.airplaneOffMinute = minute
                    AirplaneModeScheduler.scheduleAlarms(this)
                    refreshAllTiles()
                },
                prefs.airplaneOffHour,
                prefs.airplaneOffMinute,
                true
            ).show()
        }
        airplaneCard.addView(createTwoColumnRow(tileAirplaneOnTime.root, tileAirplaneOffTime.root))
        airplaneCard.addView(space(10))

        // Dải chọn các ngày lặp trong tuần (T2..CN).
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        airplaneDayChips.clear()
        for (i in AirplaneScheduleCalculator.ORDERED_DAY_BITS.indices) {
            val bit = AirplaneScheduleCalculator.ORDERED_DAY_BITS[i]
            val label = AirplaneScheduleCalculator.ORDERED_DAY_LABELS[i]
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    if (i > 0) marginStart = dp(4)
                }
                setOnClickListener {
                    val updated = prefs.airplaneDaysMask xor bit
                    // Luôn giữ tối thiểu 1 ngày nếu lịch đang bật.
                    if (updated != 0 || !prefs.airplaneScheduleEnabled) {
                        prefs.airplaneDaysMask = updated
                        AirplaneModeScheduler.scheduleAlarms(this@SetupActivity)
                        refreshAllTiles()
                    }
                }
            }
            airplaneDayChips.add(chip)
            daysRow.addView(chip)
        }
        airplaneCard.addView(daysRow)
        airplaneCard.addView(space(10))

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnAirplaneTestNow = createPillActionButton("Thử bật/tắt ngay") {
            val targetOn = !AirplaneModeScheduler.isAirplaneModeOn(this)
            if (!AirplaneModeScheduler.isAccessibilityServiceEnabled(this)) {
                showAccessibilityGuideDialog()
            } else {
                AirplaneModeScheduler.triggerNow(this, targetOn = targetOn, isManualTest = true)
                refreshAirplaneSection()
            }
        }
        actionRow.addView(btnAirplaneTestNow)

        btnAirplaneTestLocked = createPillActionButton("Thử khi khóa (6s)") {
            if (!AirplaneModeScheduler.isAccessibilityServiceEnabled(this)) {
                showAccessibilityGuideDialog()
            } else {
                val targetOn = !AirplaneModeScheduler.isAirplaneModeOn(this)
                val word = if (targetOn) "BẬT" else "TẮT"
                AirplaneModeScheduler.scheduleDelayedTest(this, targetOn = targetOn, delaySeconds = 6)
                prefs.airplaneLastStatus =
                    "${AirplaneModeScheduler.currentTimeStamp()} • Hãy tắt/khóa màn hình ngay — sẽ tự $word sau 6 giây..."
                refreshAirplaneSection()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(8)
            }
        }
        actionRow.addView(btnAirplaneTestLocked)

        airplaneCard.addView(actionRow)

        val permRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        btnAirplaneExactAlarm = createPillActionButton("Cấp lịch chính xác") {
            openExactAlarmSettings()
        }
        permRow.addView(btnAirplaneExactAlarm)

        btnAirplaneNotifPerm = createPillActionButton("Cấp thông báo") {
            requestNotificationPermission()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(8)
            }
        }
        permRow.addView(btnAirplaneNotifPerm)
        airplaneCard.addView(permRow)

        airplaneCard.addView(TextView(this).apply {
            text = "Hoạt động cả khi khóa màn hình: đến giờ máy tự sáng màn hình, mở Bảng điều khiển nhanh và bấm Chế độ máy bay (nếu máy bạn bật cho phép mở Bảng điều khiển trên màn hình khóa). Nếu màn hình khóa bị chặn, app sẽ gửi thông báo 1 chạm."
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), dp(10), dp(4), 0)
        })
        container.addView(airplaneCard)
        container.addView(space(12))

        // 5. Vùng gõ thử kính mờ.
        val testCard = createGlassCard(24f, padV = 12)
        val testHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, 0, dp(8))
        }
        testHeader.addView(TextView(this).apply {
            text = getString(R.string.section_test)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val testInput = EditText(this).apply {
            hint = getString(R.string.test_input_hint)
            setHintTextColor(Color.argb(150, 226, 232, 240))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            minHeight = dp(76)
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = glassRounded(Color.argb(38, 0, 0, 0), Color.TRANSPARENT, 16f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        testHeader.addView(createPillActionButton("Xóa") {
            testInput.setText("")
        })
        testCard.addView(testHeader)
        testCard.addView(testInput)
        container.addView(testCard)
        container.addView(space(12))

        // 6. Ghi chú quyền riêng tư.
        val privacyCard = createGlassCard(22f, padV = 12)
        privacyCard.addView(TextView(this).apply {
            text = "Quyền riêng tư & Offline"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(4), dp(4))
        })
        privacyCard.addView(TextView(this).apply {
            text = "Gõ phím, bộ gõ Telex, emoji và chống run chạy 100% offline. Ứng dụng chỉ kết nối mạng đến GitHub (doanlongarx/steadykey-vn) khi bạn bấm \"Kiểm tra\" để cập nhật phiên bản mới. Ô mật khẩu luôn tắt gợi ý/composing và dữ liệu cài đặt lưu ở Device Protected Storage (Direct Boot)."
            setTextColor(Color.argb(185, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(4), 0, dp(4), 0)
        })
        container.addView(privacyCard)

        scroll.addView(container)
        root.addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        return root
    }

    private fun refreshSliderToggles() {
        styleCircleToggle(btnTogglePressHighlight, prefs.pressHighlightEnabled)
        styleCircleToggle(btnToggleBlur, prefs.bgBlurEnabled)
        styleCircleToggle(btnToggleSound, prefs.soundEnabled)
        styleCircleToggle(btnToggleHaptic, prefs.hapticEnabled)

        blurSlider.isEnabled = prefs.bgBlurEnabled
        hapticSlider.isEnabled = prefs.hapticEnabled
        refreshBlurStatusNote()
    }

    private fun refreshBlurStatusNote() {
        if (!::blurStatusNote.isInitialized) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            blurStatusNote.text = getString(R.string.bg_blur_unsupported_note)
            blurStatusNote.visibility = View.VISIBLE
            return
        }
        val blurEnabledByOs = runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
        if (!blurEnabledByOs) {
            blurStatusNote.text = getString(R.string.bg_blur_os_disabled_note)
            blurStatusNote.visibility = View.VISIBLE
        } else {
            blurStatusNote.visibility = View.GONE
        }
    }

    private fun refreshAllTiles() {
        refreshSliderToggles()

        updateTile(
            tileTelex,
            active = prefs.telexEnabled,
            subtitle = if (prefs.telexEnabled) "Đang bật" else "Đang gõ tiếng Anh"
        )
        updateTile(
            tileVietRow,
            active = prefs.vietnameseRowVisible,
            subtitle = if (prefs.vietnameseRowVisible) "Đang hiện" else "đ â ê ô ă ơ ư"
        )
        updateTile(
            tileTone,
            active = prefs.toneStyle == TelexToneStyle.MODERN,
            subtitle = if (prefs.toneStyle == TelexToneStyle.MODERN) "Kiểu mới (hoà)" else "Kiểu cũ (hòa)"
        )
        updateTile(
            tileHeight,
            active = prefs.keyboardHeightMode != KeyboardHeightMode.LARGE,
            subtitle = when (prefs.keyboardHeightMode) {
                KeyboardHeightMode.LARGE -> "Parkinson (58dp)"
                KeyboardHeightMode.HALF_QWERTY -> "Parkinson 1/2 (siêu to)"
                KeyboardHeightMode.STANDARD -> "Slim key (40dp)"
                KeyboardHeightMode.PIXEL -> "Normal key"
            }
        )
        updateTile(
            tileTheme,
            active = true,
            subtitle = prefs.themeMode.shortLabel + " • " + when (prefs.themeMode) {
                KeyboardThemeMode.PEBBLE_SLATE -> "Pebble"
                KeyboardThemeMode.OCEAN_TEAL -> "Teal"
                KeyboardThemeMode.HIGH_CONTRAST_DARK -> "Mặc định"
                KeyboardThemeMode.HIGH_CONTRAST_LIGHT -> "Sáng"
                KeyboardThemeMode.HIGH_CONTRAST_YELLOW_BLACK -> "Vàng–Đen"
            }
        )
        updateTile(
            tilePressColor,
            active = prefs.pressHighlightEnabled,
            subtitle = if (prefs.pressHighlightEnabled) prefs.pressHighlightColor.displayLabel else "Đã tắt"
        )
        updateTile(
            tileAutoCap,
            active = prefs.autoCapitalizeEnabled,
            subtitle = if (prefs.autoCapitalizeEnabled) "Đầu câu, đầu dòng, sau . ? !" else "Đã tắt"
        )
        updateTile(
            tileGlassOverlay,
            active = prefs.glassOverlayMode != GlassOverlayMode.PUSH_UP,
            subtitle = prefs.glassOverlayMode.shortLabel
        )
        val isDwell = prefs.parkinsonRegistrationMode == TouchRegistrationMode.DWELL
        updateTile(
            tileParkinsonRegMode,
            active = isDwell,
            subtitle = if (isDwell) {
                "Giữ phím (Dwell ${prefs.parkinsonDwellTimeMs}ms) • Lock-on-Press"
            } else {
                "Nhấc tay (mặc định) • Centroid Averaging"
            }
        )
        dwellSlider.isEnabled = isDwell
        minTouchSlider.isEnabled = !isDwell
        parkinsonDwellHint.visibility = if (isDwell) View.VISIBLE else View.GONE
        updateTile(
            tileParkinsonDynamicHit,
            active = prefs.parkinsonDynamicHitTargets,
            subtitle = if (prefs.parkinsonDynamicHitTargets) "+20% kiểu Swoosh" else "Cố định"
        )
        updateTile(
            tileParkinsonAutoSwitch,
            active = prefs.parkinsonAutoSwitchHalf,
            subtitle = if (prefs.parkinsonAutoSwitchHalf) "Half-QWERTY tự đoán" else "Đổi tay (◀/▶)"
        )
        val bsRepeatOn = prefs.parkinsonBackspaceRepeatEnabled
        updateTile(
            tileParkinsonBsRepeat,
            active = bsRepeatOn,
            subtitle = if (bsRepeatOn) {
                "Bật • chờ ${prefs.parkinsonBackspaceHoldDelayMs}ms, xóa ${prefs.parkinsonBackspaceRepeatIntervalMs}ms/chữ"
            } else {
                "Tắt • mỗi lần chạm xóa đúng 1 ký tự"
            }
        )
        bsHoldDelaySlider.isEnabled = bsRepeatOn
        bsRepeatSpeedSlider.isEnabled = bsRepeatOn
        refreshAirplaneSection()
        val badgeColor = prefs.pressHighlightColor.bgColorOrNull()
        if (prefs.pressHighlightEnabled && badgeColor != null) {
            tilePressColor.badge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(badgeColor)
                setStroke(dp(1), Color.WHITE)
            }
            tilePressColor.badge.setTextColor(prefs.pressHighlightColor.textColorOrNull() ?: Color.WHITE)
        }
    }

    private fun refreshAirplaneSection() {
        val enabled = prefs.airplaneScheduleEnabled
        val a11yEnabled = AirplaneModeScheduler.isAccessibilityServiceEnabled(this)
        val exactOk = AirplaneModeScheduler.canScheduleExactAlarms(this)
        val notifOk = AirplaneModeScheduler.hasNotificationPermission(this)
        val isOnNow = AirplaneModeScheduler.isAirplaneModeOn(this)
        val onText = AirplaneScheduleCalculator.formatTime(prefs.airplaneOnHour, prefs.airplaneOnMinute)
        val offText = AirplaneScheduleCalculator.formatTime(prefs.airplaneOffHour, prefs.airplaneOffMinute)
        val daysSummary = AirplaneScheduleCalculator.formatDaysSummary(prefs.airplaneDaysMask)

        val sameWarning = if (enabled && AirplaneScheduleCalculator.isSameTime(
                prefs.airplaneOnHour, prefs.airplaneOnMinute,
                prefs.airplaneOffHour, prefs.airplaneOffMinute
            )
        ) "\n⚠ Giờ bật và giờ tắt đang trùng nhau." else ""
        val lastLog = prefs.airplaneLastStatus.takeIf { it.isNotBlank() }?.let { "\nGần nhất: $it" } ?: ""
        val nowState = if (isOnNow) "Đang BẬT" else "Đang TẮT"
        airplaneSummaryText.text = "Trạng thái máy bay: $nowState • Lặp: $daysSummary$sameWarning$lastLog"

        updateTile(
            tileAirplaneEnable,
            active = enabled,
            subtitle = if (enabled) "$onText → $offText" else "Đã tắt"
        )
        updateTile(
            tileAirplaneAccessibility,
            active = a11yEnabled,
            subtitle = if (a11yEnabled) "Đã bật • Tự bấm" else "Chưa bật • Bấm để cấp"
        )
        updateTile(
            tileAirplaneOnTime,
            active = enabled,
            subtitle = onText
        )
        updateTile(
            tileAirplaneOffTime,
            active = enabled,
            subtitle = offText
        )

        val mask = prefs.airplaneDaysMask
        for (i in airplaneDayChips.indices) {
            val active = (mask and AirplaneScheduleCalculator.ORDERED_DAY_BITS[i]) != 0
            val chip = airplaneDayChips[i]
            chip.setTextColor(if (active) Color.parseColor("#0F172A") else Color.WHITE)
            chip.background = glassRounded(
                fillColor = if (active) Color.argb(235, 241, 245, 249) else Color.argb(48, 255, 255, 255),
                strokeColor = if (active) Color.TRANSPARENT else Color.argb(46, 255, 255, 255),
                radiusDp = 18f
            )
        }

        btnAirplaneTestNow.text = if (isOnNow) "Thử TẮT ngay" else "Thử BẬT ngay"
        btnAirplaneExactAlarm.visibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactOk) {
            View.VISIBLE
        } else {
            View.GONE
        }
        btnAirplaneNotifPerm.visibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifOk) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun showAccessibilityGuideDialog() {
        val enabled = AirplaneModeScheduler.isAccessibilityServiceEnabled(this)
        val msg = if (enabled) {
            "Dịch vụ \"SteadyKey VN – Hẹn giờ Chế độ máy bay\" đang BẬT. Bạn có muốn mở Cài đặt Trợ năng để kiểm tra không?"
        } else {
            "Trong màn hình sắp mở, chọn mục \"Dịch vụ đã cài đặt\" (hoặc \"Ứng dụng đã tải xuống\") → \"SteadyKey VN – Hẹn giờ Chế độ máy bay\" → BẬT.\n\nDịch vụ chỉ kích hoạt vài giây đúng giờ hẹn để bấm công tắc Chế độ máy bay, không đọc nội dung gõ phím."
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Cấp Quyền Trợ năng")
            .setMessage(msg)
            .setPositiveButton("Mở Cài đặt Trợ năng") { _, _ ->
                runCatching {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
            .setNegativeButton("Để sau", null)
            .show()
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:$packageName")
                    }
                )
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_NOTIF_PERMISSION
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF_PERMISSION) {
            refreshAirplaneSection()
        }
    }

    private fun updateImeStatus() {
        val imm = getSystemService(InputMethodManager::class.java)
        val isEnabled = imm?.enabledInputMethodList.orEmpty().any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isDefault = defaultIme.startsWith("$packageName/")

        when {
            isEnabled && isDefault -> {
                statusDot.setTextColor(Color.parseColor("#4ADE80"))
                statusTitle.text = "Đang dùng SteadyKey VN"
                statusActionBtn.text = "Đổi bàn phím"
            }
            isEnabled -> {
                statusDot.setTextColor(Color.parseColor("#FACC15"))
                statusTitle.text = "Đã bật • Chưa chọn mặc định"
                statusActionBtn.text = "Chọn ngay"
            }
            else -> {
                statusDot.setTextColor(Color.parseColor("#F87171"))
                statusTitle.text = "Chưa bật bàn phím"
                statusActionBtn.text = "Bật ngay"
            }
        }
    }

    private fun handleStatusPrimaryAction() {
        val imm = getSystemService(InputMethodManager::class.java)
        val isEnabled = imm?.enabledInputMethodList.orEmpty().any { it.packageName == packageName }
        if (!isEnabled) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        } else {
            imm?.showInputMethodPicker()
        }
    }

    private fun handleUpdateButtonClick() {
        if (isCheckingUpdate || isDownloadingUpdate) return
        val release = pendingRelease
        if (release != null) {
            if (!GitHubAppUpdater.canInstallPackages(this)) {
                updateStatusText.text = "Hãy cấp quyền cài đặt từ nguồn này rồi bấm lại \"Cập nhật\""
                GitHubAppUpdater.openInstallPermissionSettings(this)
                return
            }
            isDownloadingUpdate = true
            updateActionBtn.text = "Đang tải..."
            updateProgressBar.visibility = View.VISIBLE
            updateProgressBar.progress = 0
            updateStatusText.text = "Đang tải ${release.tagName}..."
            GitHubAppUpdater.downloadAndInstallApk(
                context = this,
                release = release,
                onProgress = { percent ->
                    updateProgressBar.progress = percent
                    updateStatusText.text = "Đang tải ${release.tagName}: $percent%"
                },
                onReady = {
                    isDownloadingUpdate = false
                    updateProgressBar.visibility = View.GONE
                    updateStatusText.text = "Đã tải xong ${release.tagName}. Đang mở cài đặt..."
                    updateActionBtn.text = "Cài lại"
                },
                onError = { message ->
                    isDownloadingUpdate = false
                    updateProgressBar.visibility = View.GONE
                    updateStatusText.text = message
                    updateActionBtn.text = "Thử lại"
                }
            )
            return
        }

        isCheckingUpdate = true
        updateActionBtn.text = "Đang kiểm..."
        updateStatusText.text = "Đang kết nối GitHub Releases..."
        GitHubAppUpdater.checkForUpdate(BuildConfig.VERSION_NAME) { result ->
            isCheckingUpdate = false
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    pendingRelease = result.release
                    val sizeMb = result.release.apkSizeBytes / (1024.0 * 1024.0)
                    val sizeStr = if (result.release.apkSizeBytes > 0) String.format(" (%.1f MB)", sizeMb) else ""
                    updateStatusText.text = "Có bản mới ${result.release.tagName}$sizeStr"
                    updateActionBtn.text = "Cập nhật"
                }
                is UpdateCheckResult.UpToDate -> {
                    pendingRelease = null
                    updateStatusText.text = "Đang ở bản mới nhất (v${result.currentVersion})"
                    updateActionBtn.text = "Kiểm tra"
                }
                is UpdateCheckResult.Error -> {
                    pendingRelease = null
                    updateStatusText.text = result.message
                    updateActionBtn.text = "Thử lại"
                }
            }
        }
    }

    private fun showHeightModeDialog() {
        val modes = KeyboardHeightMode.entries
        val labels = modes.map { it.displayLabel }.toTypedArray()
        val checkedIndex = modes.indexOf(prefs.keyboardHeightMode).coerceAtLeast(0)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn chế độ & chiều cao phím")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                prefs.keyboardHeightMode = modes[which]
                refreshAllTiles()
                dialog.dismiss()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showThemeModeDialog() {
        val themes = KeyboardThemeMode.entries
        val labels = themes.map { it.displayLabel }.toTypedArray()
        val checkedIndex = themes.indexOf(prefs.themeMode).coerceAtLeast(0)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn giao diện bàn phím")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                prefs.themeMode = themes[which]
                refreshAllTiles()
                dialog.dismiss()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showPressColorDialog() {
        val colors = PressHighlightColor.entries
        val labels = colors.map { it.displayLabel }.toTypedArray()
        val checkedIndex = colors.indexOf(prefs.pressHighlightColor).coerceAtLeast(0)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn màu khi nhấn phím")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                prefs.pressHighlightColor = colors[which]
                prefs.pressHighlightEnabled = true
                refreshAllTiles()
                dialog.dismiss()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showGlassOverlayModeDialog() {
        val modes = GlassOverlayMode.entries
        val labels = modes.map { it.displayLabel }.toTypedArray()
        val checkedIndex = modes.indexOf(prefs.glassOverlayMode).coerceAtLeast(0)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chế độ nền kính mờ xuyên app")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                prefs.glassOverlayMode = modes[which]
                refreshAllTiles()
                dialog.dismiss()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun createSliderRow(slider: PillSliderView, circleBtn: TextView): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                slider,
                LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    marginEnd = dp(10)
                }
            )
            addView(circleBtn)
        }
    }

    private fun createCircleToggle(label: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            contentDescription = desc
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length >= 4) 11f else 13f)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            setOnClickListener { onClick() }
        }
    }

    private fun styleCircleToggle(view: TextView, active: Boolean) {
        view.setTextColor(if (active) Color.parseColor("#111827") else Color.WHITE)
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                if (active) {
                    Color.argb(238, 241, 245, 249)
                } else {
                    Color.argb(56, 255, 255, 255)
                }
            )
            if (!active) {
                setStroke(dp(1), Color.argb(55, 255, 255, 255))
            }
        }
    }

    private fun createGlassCard(radiusDp: Float, padV: Int = 14): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassRounded(
                fillColor = Color.argb(122, 22, 26, 34),
                strokeColor = Color.argb(38, 255, 255, 255),
                radiusDp = radiusDp
            )
            setPadding(dp(14), dp(padV), dp(14), dp(padV))
        }
    }

    private fun createGlassPillBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(58)
            background = glassRounded(
                fillColor = Color.argb(122, 22, 26, 34),
                strokeColor = Color.argb(38, 255, 255, 255),
                radiusDp = 29f
            )
            setPadding(dp(16), dp(8), dp(10), dp(8))
        }
    }

    private fun createPillActionButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(36)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = glassRounded(
                fillColor = Color.argb(72, 255, 255, 255),
                strokeColor = Color.argb(46, 255, 255, 255),
                radiusDp = 18f
            )
            setOnClickListener { onClick() }
        }
    }

    private fun createQuickTile(
        badgeText: String,
        title: String,
        initialSubtitle: String,
        onClick: () -> Unit
    ): QuickTileViews {
        val badge = TextView(this).apply {
            text = badgeText
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (badgeText.length >= 3) 10.5f else 13f)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginEnd = dp(10)
            }
        }
        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
        }
        val subView = TextView(this).apply {
            text = initialSubtitle
            setTextColor(Color.argb(190, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setSingleLine(true)
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(titleView)
            addView(subView)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(66)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(badge)
            addView(textCol)
            setOnClickListener { onClick() }
        }
        return QuickTileViews(root, badge, titleView, subView)
    }

    private fun updateTile(tile: QuickTileViews, active: Boolean, subtitle: String) {
        tile.subtitle.text = subtitle
        tile.root.background = glassRounded(
            fillColor = if (active) Color.argb(138, 44, 58, 78) else Color.argb(110, 22, 26, 34),
            strokeColor = if (active) Color.argb(66, 186, 214, 255) else Color.argb(34, 255, 255, 255),
            radiusDp = 26f
        )
        tile.badge.setTextColor(if (active) Color.parseColor("#0F172A") else Color.WHITE)
        tile.badge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                if (active) {
                    Color.argb(235, 241, 245, 249)
                } else {
                    Color.argb(56, 255, 255, 255)
                }
            )
        }
    }

    private fun createTwoColumnRow(left: View, right: View): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                left,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                }
            )
            addView(
                right,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(5)
                }
            )
        }
    }

    private fun glassRounded(fillColor: Int, strokeColor: Int, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            if (Color.alpha(strokeColor) > 0) {
                setStroke(dp(1), strokeColor)
            }
            cornerRadius = dp(radiusDp.toInt()).toFloat()
        }
    }

    private fun space(heightDp: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(heightDp)
            )
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val REQ_NOTIF_PERMISSION = 4301
    }

    /**
     * Vẽ lớp nền kính mờ khói kèm ánh sáng loang dịu nhẹ giống Control Center trong hình mẫu.
     */
    private class FrostedAmbientBackgroundView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastW = -1
        private var lastH = -1
        private var warmGlow: Shader? = null
        private var coolGlow: Shader? = null

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            // Nền tối bán trong suốt để nội dung màn hình sau mờ (Android 12+) thấm qua đẹp mắt.
            val baseAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 148 else 232
            paint.shader = null
            paint.color = Color.argb(baseAlpha, 14, 17, 23)
            canvas.drawRect(0f, 0f, w, h, paint)

            if (lastW != width || lastH != height) {
                lastW = width
                lastH = height
                warmGlow = RadialGradient(
                    w * 0.85f, h * 0.34f, w * 0.85f,
                    Color.argb(62, 130, 102, 74),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                coolGlow = RadialGradient(
                    w * 0.22f, h * 0.62f, w * 0.9f,
                    Color.argb(68, 52, 82, 128),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            paint.shader = warmGlow
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = coolGlow
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }
    }
}
