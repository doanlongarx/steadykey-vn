package com.steadykey.vn.ime

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.steadykey.vn.R
import java.util.function.Consumer
import com.steadykey.vn.keyboard.EmojiPickerPanelView
import com.steadykey.vn.keyboard.HapticFeedbackHelper
import com.steadykey.vn.keyboard.KeyboardActionListener
import com.steadykey.vn.keyboard.KeyboardCanvasView
import com.steadykey.vn.keyboard.KeyboardMode
import com.steadykey.vn.keyboard.KeyboardPalette
import com.steadykey.vn.keyboard.LandscapeComposePanelView
import com.steadykey.vn.storage.DeviceProtectedPrefs
import com.steadykey.vn.storage.GlassOverlayMode
import com.steadykey.vn.telex.AutoCapitalizer
import com.steadykey.vn.telex.InputConnectionBridge
import com.steadykey.vn.telex.LandscapeStagingBuffer
import com.steadykey.vn.telex.VietnameseNextCharPredictor
import com.steadykey.vn.telex.VietnameseTelexEngine
import com.steadykey.vn.ui.SetupActivity

/**
 * Dịch vụ bàn phím Android (InputMethodService) cho SteadyKey VN.
 * Direct Boot aware: chỉ sử dụng Device Protected Storage để hoạt động ngay trước khi mở khóa màn hình.
 *
 * Khi xoay ngang màn hình (và không phải ô mật khẩu), hiển thị [LandscapeComposePanelView] phía trên
 * bàn phím; toàn bộ ký tự/Telex được soạn trong bảng này, và ấn Enter ("Nhập ↵") sẽ chèn nội dung
 * vào ô đang chọn.
 */
class SteadyKeyImeService : InputMethodService(), KeyboardActionListener {

    private lateinit var prefs: DeviceProtectedPrefs
    private lateinit var telexEngine: VietnameseTelexEngine
    private lateinit var inputBridge: InputConnectionBridge
    private lateinit var landscapeBuffer: LandscapeStagingBuffer
    private var rootInputView: LinearLayout? = null
    private var landscapePanelView: LandscapeComposePanelView? = null
    private var keyboardView: KeyboardCanvasView? = null
    private var emojiPanelView: EmojiPickerPanelView? = null
    private var isEmojiPickerVisible: Boolean = false
    private lateinit var hapticHelper: HapticFeedbackHelper
    private var audioManager: AudioManager? = null
    private var currentEditorInfo: EditorInfo? = null
    private var isLandscapeMode: Boolean = false
    private var lastCharCommittedWasWord: Boolean = false
    private var isSystemCrossWindowBlurEnabled: Boolean = false
    private var crossWindowBlurListener: Consumer<Boolean>? = null

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        syncConfigToViewAndEngine()
    }

    private val blurRestoreFrame2Runnable = Runnable {
        applyBlurRadiusExact()
    }
    private val blurResyncImmediateRunnable = Runnable {
        triggerTwoFrameBlurNudge()
    }
    private val blurResyncPostAnimRunnable = Runnable {
        triggerTwoFrameBlurNudge()
    }

    override fun onCreate() {
        setTheme(R.style.Theme_SteadyKeyVN_Ime)
        super.onCreate()
        prefs = DeviceProtectedPrefs(this)
        hapticHelper = HapticFeedbackHelper(this)
        audioManager = getSystemService(AudioManager::class.java)
        telexEngine = VietnameseTelexEngine(
            toneStyle = prefs.toneStyle,
            enabled = prefs.telexEnabled
        )
        inputBridge = InputConnectionBridge(telexEngine)
        landscapeBuffer = LandscapeStagingBuffer(
            VietnameseTelexEngine(
                toneStyle = prefs.toneStyle,
                enabled = prefs.telexEnabled
            )
        )
        isLandscapeMode = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wm = getSystemService(WindowManager::class.java)
            isSystemCrossWindowBlurEnabled = runCatching { wm?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
            val listener = Consumer<Boolean> { enabled ->
                if (isSystemCrossWindowBlurEnabled != enabled) {
                    isSystemCrossWindowBlurEnabled = enabled
                    syncConfigToViewAndEngine()
                }
            }
            crossWindowBlurListener = listener
            runCatching { wm?.addCrossWindowBlurEnabledListener(mainExecutor, listener) }
        }
        prefs.registerListener(prefsListener)
    }

    override fun onDestroy() {
        cancelPendingBlurResync()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            crossWindowBlurListener?.let { listener ->
                runCatching {
                    getSystemService(WindowManager::class.java)
                        ?.removeCrossWindowBlurEnabledListener(listener)
                }
            }
            crossWindowBlurListener = null
        }
        prefs.unregisterListener(prefsListener)
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            background = null
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                val sizeChanged = (r - l) != (or - ol) || (b - t) != (ob - ot)
                if (sizeChanged && (r - l) > 0 && (b - t) > 0) {
                    applyTransparentWindowStyle(forceResyncBlur = true)
                }
            }
        }
        rootInputView = root

        val panel = LandscapeComposePanelView(this).apply {
            onClearClicked = {
                landscapeBuffer.clear()
                refreshLandscapePanelAndEnterLabel()
                refreshAutoCapState()
                refreshParkinsonPrediction()
            }
            onCursorPositionRequested = { index ->
                landscapeBuffer.setCursorPosition(index)
                refreshLandscapePanelAndEnterLabel()
                refreshAutoCapState()
                refreshParkinsonPrediction()
                if (prefs.hapticEnabled) {
                    hapticHelper.vibrate(prefs.hapticStrengthPercent, isLight = true, crispFastMode = true)
                }
            }
            onCursorMoveStep = { delta ->
                landscapeBuffer.moveCursorBy(delta)
                refreshLandscapePanelAndEnterLabel()
                refreshAutoCapState()
                refreshParkinsonPrediction()
                if (prefs.hapticEnabled) {
                    hapticHelper.vibrate(prefs.hapticStrengthPercent, isLight = true, crispFastMode = true)
                }
            }
        }
        landscapePanelView = panel

        val view = KeyboardCanvasView(this).apply {
            actionListener = this@SteadyKeyImeService
            background = null
            onQuickSettingsVisibilityChanged = {
                root.requestLayout()
                window?.window?.decorView?.requestLayout()
                applyTransparentWindowStyle(forceResyncBlur = true)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        keyboardView = view

        val emojiPanel = EmojiPickerPanelView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            listener = object : EmojiPickerPanelView.Listener {
                override fun onEmojiSelected(emoji: String) {
                    if (!inputBridge.isPasswordField) {
                        prefs.recordRecentEmoji(emoji)
                    }
                    onDirectText(emoji)
                }

                override fun onSwitchToLetters() {
                    showEmojiPicker(false)
                    keyboardView?.setKeyboardMode(KeyboardMode.LETTERS)
                }

                override fun onSwitchToSymbols() {
                    showEmojiPicker(false)
                    keyboardView?.setKeyboardMode(KeyboardMode.SYMBOLS)
                }

                override fun onSpace() {
                    this@SteadyKeyImeService.onSpace()
                }

                override fun onBackspace() {
                    this@SteadyKeyImeService.onBackspace()
                }

                override fun onBackspaceWord() {
                    this@SteadyKeyImeService.onBackspaceWord()
                }

                override fun getRecentEmojis(): List<String> {
                    return if (inputBridge.isPasswordField) emptyList() else prefs.getRecentEmojis()
                }

                override fun playKeyFeedback(isLight: Boolean) {
                    if (prefs.hapticEnabled) {
                        hapticHelper.vibrate(prefs.hapticStrengthPercent, isLight)
                    }
                    if (prefs.soundEnabled) {
                        hapticHelper.playKeySound(0.7f)
                    }
                }
            }
        }
        emojiPanelView = emojiPanel

        root.addView(panel)
        root.addView(view)
        root.addView(emojiPanel)

        applyTransparentWindowStyle()
        syncConfigToViewAndEngine()
        return root
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (refreshSystemCrossWindowBlurFlag()) {
            syncConfigToViewAndEngine()
        } else {
            applyTransparentWindowStyle(forceResyncBlur = true)
        }
    }

    override fun onConfigureWindow(win: android.view.Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        super.onConfigureWindow(win, isFullscreen, isCandidatesOnly)
        applyTransparentWindowStyle(win)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (shouldUseFloatingGlassOverlay()) {
            val decorH = window?.window?.decorView?.height ?: 0
            if (decorH > 0) {
                // Báo inset = đáy màn hình để ứng dụng vẽ tràn xuống phía sau bàn phím:
                // khi vuốt app phía trên, nội dung chạy lờ mờ xuyên qua lớp kính mờ (blurRegions) của bàn phím.
                // Cửa sổ InputMethod có chiều cao WRAP_CONTENT ở đáy nên TOUCHABLE_INSETS_FRAME chỉ bắt chạm đúng vùng bàn phím.
                outInsets.contentTopInsets = decorH
                outInsets.visibleTopInsets = decorH
                outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
                return
            }
        }
        // Chế độ đẩy khung chat chuẩn Android (Zalo, Messenger, SMS...).
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
    }

    private fun shouldUseFloatingGlassOverlay(): Boolean {
        if (!::prefs.isInitialized || !isTransparentOverlayActive()) return false
        return when (prefs.glassOverlayMode) {
            GlassOverlayMode.ALWAYS_GLASS -> true
            GlassOverlayMode.PUSH_UP -> false
            GlassOverlayMode.SMART -> isTopBarOrSearchEditor(currentEditorInfo)
        }
    }

    private fun isTopBarOrSearchEditor(info: EditorInfo?): Boolean {
        if (info == null) return false
        val inputType = info.inputType
        val typeClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        // Mọi ô nhập bên trong trang web (Facebook chat/comment trên Cốc Cốc, Chrome, WebView...)
        // hoặc ô nhiều dòng đều PHẢI đẩy khung nhập lên để không bị bàn phím che.
        if (typeClass == InputType.TYPE_CLASS_TEXT) {
            if (variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) {
                return false
            }
            val isMultiLine = (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 ||
                (inputType and InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0
            if (isMultiLine) return false
            if (variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_FILTER
            ) {
                return true
            }
        }

        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return action == EditorInfo.IME_ACTION_SEARCH
    }

    private fun isTransparentOverlayActive(): Boolean {
        return ::prefs.isInitialized &&
            (prefs.bgTransparencyPercent > 0 || prefs.keyTransparencyPercent > 0 || prefs.bgBlurEnabled)
    }

    private fun computeDesiredBlurRadiusPx(): Int {
        if (!::prefs.isInitialized || !prefs.bgBlurEnabled) return 0
        val radiusDp = 4f + (prefs.bgBlurPercent / 100f) * 32f
        return (radiusDp * resources.displayMetrics.density).toInt().coerceIn(12, 120)
    }

    private fun refreshSystemCrossWindowBlurFlag(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val wm = window?.window?.windowManager ?: getSystemService(WindowManager::class.java)
        val live = runCatching { wm?.isCrossWindowBlurEnabled == true }.getOrDefault(isSystemCrossWindowBlurEnabled)
        if (live != isSystemCrossWindowBlurEnabled) {
            isSystemCrossWindowBlurEnabled = live
            return true
        }
        return false
    }

    private fun isHardwareBlurActive(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            isSystemCrossWindowBlurEnabled &&
            computeDesiredBlurRadiusPx() > 0
    }

    private fun computeFrostedFallbackBlurPercent(): Int {
        if (!::prefs.isInitialized || !prefs.bgBlurEnabled) return 0
        return if (isHardwareBlurActive()) 0 else prefs.bgBlurPercent
    }

    /**
     * Đảm bảo DecorView luôn có nền [R.drawable.ime_translucent_blur_bg] (GradientDrawable alpha #02,
     * có Outline hình chữ nhật hợp lệ) trước khi gọi `setBackgroundBlurRadius`: trên Android 13/14
     * và Xiaomi MIUI/HyperOS (Mi Pad 5), nền ColorDrawable alpha=0 dễ khiến BackgroundBlurDrawable bị bỏ qua.
     * Không ghi đè nếu DecorView đã bọc sẵn LayerDrawable chứa BackgroundBlurDrawable.
     */
    private fun ensureBlurWindowBackground(win: android.view.Window) {
        val decor = win.peekDecorView() ?: return
        val currentBg = decor.background
        if (currentBg == null || (currentBg is ColorDrawable && currentBg.alpha == 0)) {
            ContextCompat.getDrawable(this, R.drawable.ime_translucent_blur_bg)?.let {
                win.setBackgroundDrawable(it)
            }
        }
    }

    private fun cancelPendingBlurResync() {
        val decor = window?.window?.peekDecorView() ?: return
        decor.removeCallbacks(blurRestoreFrame2Runnable)
        decor.removeCallbacks(blurResyncImmediateRunnable)
        decor.removeCallbacks(blurResyncPostAnimRunnable)
    }

    /**
     * Đồng bộ `BackgroundBlurDrawable` qua **2 khung hình VSYNC thực sự** trên Android 12+:
     * - Khung hình 1: đặt `blurRadius - 1` (lệch 1px, mắt thường không thấy) và vẽ khung hình thật
     *   để `ViewRootImpl.Aggregator` ghi nhận thay đổi so với cache `mLastSentBlurRegions`.
     * - Khung hình 2 (`postOnAnimation`): đặt lại đúng `blurRadius` -> ép SurfaceFlinger nhận
     *   `Transaction.setBackgroundBlurRegions` trên BLAST Surface mới / vừa đổi kích thước.
     */
    private fun triggerTwoFrameBlurNudge() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val win = window?.window ?: return
        val decor = win.peekDecorView() ?: return
        val blurRadiusPx = if (isSystemCrossWindowBlurEnabled) computeDesiredBlurRadiusPx() else 0
        decor.removeCallbacks(blurRestoreFrame2Runnable)
        if (blurRadiusPx > 0) {
            ensureBlurWindowBackground(win)
            val nudge = (blurRadiusPx - 1).coerceAtLeast(1)
            runCatching { win.setBackgroundBlurRadius(nudge) }
            decor.invalidate()
            rootInputView?.invalidate()
            keyboardView?.invalidate()
            decor.postOnAnimation(blurRestoreFrame2Runnable)
        } else {
            runCatching { win.setBackgroundBlurRadius(0) }
            decor.invalidate()
        }
    }

    private fun applyBlurRadiusExact() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val win = window?.window ?: return
        val decor = win.peekDecorView() ?: return
        val blurRadiusPx = if (isSystemCrossWindowBlurEnabled) computeDesiredBlurRadiusPx() else 0
        if (blurRadiusPx > 0) {
            ensureBlurWindowBackground(win)
        }
        runCatching { win.setBackgroundBlurRadius(blurRadiusPx) }
        decor.invalidate()
        rootInputView?.invalidate()
        keyboardView?.invalidate()
    }

    private fun applyTransparentWindowStyle(
        targetWindow: android.view.Window? = window?.window,
        forceResyncBlur: Boolean = false
    ) {
        val win = targetWindow ?: return
        win.setFormat(PixelFormat.TRANSLUCENT)
        win.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        // TUYỆT ĐỐI KHÔNG bật FLAG_BLUR_BEHIND vì cờ đó làm mờ cả màn hình phía trên bàn phím.
        win.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            win.isNavigationBarContrastEnforced = false
        }
        val transparent = isTransparentOverlayActive()
        if (transparent) {
            @Suppress("DEPRECATION")
            win.navigationBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            win.statusBarColor = Color.TRANSPARENT
        }

        // Android 12+ (API 31+): Chỉ dùng setBackgroundBlurRadius() để SurfaceFlinger CHỈ làm mờ
        // đúng vùng nền bàn phím (BackgroundBlurDrawable của decorView), giữ màn hình phía trên sắc nét 100%.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurRadiusPx = if (isSystemCrossWindowBlurEnabled) computeDesiredBlurRadiusPx() else 0
            val lp = win.attributes
            if (lp != null && lp.blurBehindRadius != 0) {
                lp.blurBehindRadius = 0
                win.attributes = lp
            }
            val decor = win.peekDecorView()
            if (decor != null) {
                ensureBlurWindowBackground(win)
                if (forceResyncBlur && blurRadiusPx > 0) {
                    cancelPendingBlurResync()
                    triggerTwoFrameBlurNudge()
                    decor.post(blurResyncImmediateRunnable)
                    // Đồng bộ thêm 1 nhịp sau hiệu ứng trượt lên (insets_animation) để SurfaceFlinger luôn giữ blur.
                    decor.postDelayed(blurResyncPostAnimRunnable, 220L)
                } else {
                    runCatching { win.setBackgroundBlurRadius(blurRadiusPx) }
                    decor.invalidate()
                }
            }
        } else {
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.decorView.background = null
        }

        // Xóa nền đục trên mọi container trung gian từ rootInputView tới dưới decorView
        // (KHÔNG chạm vào decorView.background để giữ nguyên BackgroundBlurDrawable).
        win.findViewById<View>(android.R.id.inputArea)?.background = null
        var parentView = rootInputView?.parent
        val decorView = win.peekDecorView()
        while (parentView is View && parentView !== decorView) {
            parentView.background = null
            parentView = parentView.parent
        }
        rootInputView?.background = null
        keyboardView?.background = null
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        isLandscapeMode = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val inputType = info?.inputType ?: InputType.TYPE_CLASS_TEXT

        inputBridge.onEditorStarted(
            inputType = inputType,
            telexEnabled = prefs.telexEnabled,
            toneStyle = prefs.toneStyle,
            initialSelStart = info?.initialSelStart ?: -1,
            initialSelEnd = info?.initialSelEnd ?: -1
        )
        landscapeBuffer.configure(
            telexEnabled = prefs.telexEnabled && !inputBridge.isPasswordField,
            toneStyle = prefs.toneStyle
        )
        if (!restarting) {
            landscapeBuffer.clear()
            keyboardView?.hideQuickSettings()
            showEmojiPicker(false)
        }

        val view = keyboardView ?: return
        val typeClass = inputType and InputType.TYPE_MASK_CLASS
        if (typeClass == InputType.TYPE_CLASS_NUMBER || typeClass == InputType.TYPE_CLASS_PHONE) {
            view.setKeyboardMode(KeyboardMode.NUMPAD)
        } else {
            view.setKeyboardMode(KeyboardMode.LETTERS)
        }
        refreshSystemCrossWindowBlurFlag()
        syncConfigToViewAndEngine()
        applyTransparentWindowStyle(forceResyncBlur = true)
        refreshAutoCapState()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val wasLandscape = isLandscapeMode
        val nowLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (wasLandscape != nowLandscape) {
            isLandscapeMode = nowLandscape
            if (wasLandscape && !nowLandscape) {
                // Chuyển từ ngang về dọc: chốt phần đang soạn vào ô nhập để không mất chữ.
                if (landscapeBuffer.hasText()) {
                    val pending = landscapeBuffer.consumeAllForCommit()
                    inputBridge.commitDirectText(currentInputConnection, pending)
                }
            } else {
                // Chuyển từ dọc sang ngang: hoàn tất composing đang dở trong ô nhập.
                inputBridge.finishComposing(currentInputConnection)
            }
            keyboardView?.onOrientationChanged()
            syncConfigToViewAndEngine()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val landscapeStaging = isLandscapeStagingActive()
        inputBridge.onSelectionChanged(
            ic = currentInputConnection,
            newSelStart = newSelStart,
            newSelEnd = newSelEnd,
            candidatesStart = candidatesStart,
            candidatesEnd = candidatesEnd,
            finishComposingOnSelection = !landscapeStaging
        )
        if (!landscapeStaging) {
            if (newSelStart == newSelEnd && !telexEngine.hasComposing()) {
                // Tránh gọi Binder IPC getTextBeforeCursor() giữa lúc đang gõ nhanh các ký tự thường liên tiếp.
                val likelyMidWord = lastCharCommittedWasWord && (newSelStart == oldSelStart + 1)
                if (!likelyMidWord) {
                    refreshAutoCapState()
                }
            }
        }
    }

    override fun onWindowHidden() {
        cancelPendingBlurResync()
        // Xóa cache blurRegions trong ViewRootImpl.Aggregator khi ẩn bàn phím để lần mở tiếp theo
        // (trên BLAST Surface mới) luôn phát transaction setBackgroundBlurRegions tươi mới ngay khung hình đầu.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window?.window?.let { win ->
                if (win.peekDecorView() != null) {
                    runCatching { win.setBackgroundBlurRadius(0) }
                }
            }
        }
        keyboardView?.dismissPopup()
        super.onWindowHidden()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboardView?.dismissPopup()
        keyboardView?.hideQuickSettings()
        showEmojiPicker(false)
        inputBridge.finishComposing(currentInputConnection)
        super.onFinishInputView(finishingInput)
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return false
    }

    private fun isLandscapeStagingActive(): Boolean {
        return isLandscapeMode && !inputBridge.isPasswordField
    }

    private fun syncConfigToViewAndEngine() {
        if (!::prefs.isInitialized || !::inputBridge.isInitialized) return
        val telexAllowed = prefs.telexEnabled && !inputBridge.isPasswordField
        inputBridge.updateTelexSettings(
            telexEnabled = prefs.telexEnabled,
            toneStyle = prefs.toneStyle
        )
        landscapeBuffer.configure(
            telexEnabled = telexAllowed,
            toneStyle = prefs.toneStyle
        )
        keyboardView?.applyConfig(
            themeMode = prefs.themeMode,
            telexEnabled = telexAllowed,
            vietnameseRowVisible = prefs.vietnameseRowVisible,
            hapticEnabled = prefs.hapticEnabled,
            soundEnabled = prefs.soundEnabled,
            keyTransparencyPercent = prefs.keyTransparencyPercent,
            bgTransparencyPercent = prefs.bgTransparencyPercent,
            pressHighlightEnabled = prefs.pressHighlightEnabled,
            pressHighlightColor = prefs.pressHighlightColor,
            hapticStrengthPercent = prefs.hapticStrengthPercent,
            heightMode = prefs.keyboardHeightMode,
            parkinsonRegistrationMode = prefs.parkinsonRegistrationMode,
            parkinsonDwellTimeMs = prefs.parkinsonDwellTimeMs,
            parkinsonDebounceMs = prefs.parkinsonDebounceMs,
            parkinsonMinTouchDurationMs = prefs.parkinsonMinTouchDurationMs,
            parkinsonAutoSwitchHalf = prefs.parkinsonAutoSwitchHalf,
            parkinsonDynamicHitTargets = prefs.parkinsonDynamicHitTargets,
            parkinsonBackspaceRepeatEnabled = prefs.parkinsonBackspaceRepeatEnabled,
            parkinsonBackspaceHoldDelayMs = prefs.parkinsonBackspaceHoldDelayMs,
            parkinsonBackspaceRepeatIntervalMs = prefs.parkinsonBackspaceRepeatIntervalMs,
            bgBlurActive = isHardwareBlurActive(),
            frostedFallbackBlurPercent = computeFrostedFallbackBlurPercent()
        )
        val frostedFallback = computeFrostedFallbackBlurPercent()
        landscapePanelView?.applyTheme(
            themeMode = prefs.themeMode,
            keyTransparencyPercent = prefs.keyTransparencyPercent,
            bgTransparencyPercent = prefs.bgTransparencyPercent,
            isPixelMode = prefs.keyboardHeightMode.isPixelMode,
            frostedFallbackBlurPercent = frostedFallback
        )
        if (!prefs.keyboardHeightMode.isFastNormalMode && isEmojiPickerVisible) {
            showEmojiPicker(false)
        }
        emojiPanelView?.applyPalette(
            KeyboardPalette.from(
                mode = prefs.themeMode,
                keyTransparencyPercent = prefs.keyTransparencyPercent,
                bgTransparencyPercent = prefs.bgTransparencyPercent,
                pressHighlightEnabled = prefs.pressHighlightEnabled,
                pressHighlightColor = prefs.pressHighlightColor,
                isPixelMode = prefs.keyboardHeightMode.isPixelMode,
                frostedFallbackBlurPercent = frostedFallback
            )
        )
        keyboardView?.let { kv ->
            emojiPanelView?.setTargetHeight(kv.computeTargetHeightPx(), isLandscapeMode)
        }
        if (prefs.bgTransparencyPercent > 0) {
            window?.window?.navigationBarColor = Color.TRANSPARENT
        }
        applyTransparentWindowStyle(forceResyncBlur = isInputViewShown)
        rootInputView?.requestLayout()
        window?.window?.decorView?.requestLayout()
        refreshLandscapePanelAndEnterLabel()
        if (currentEditorInfo != null) {
            refreshAutoCapState()
            refreshParkinsonPrediction()
        }
    }

    private fun refreshParkinsonPrediction() {
        if (!::prefs.isInitialized || prefs.keyboardHeightMode.isFastNormalMode) return
        val kv = keyboardView ?: return
        val syllable = if (isLandscapeStagingActive()) {
            VietnameseNextCharPredictor.extractCurrentSyllable(landscapeBuffer.textBeforeCursor())
        } else {
            val composing = telexEngine.currentText()
            if (composing.isNotEmpty()) {
                composing
            } else {
                val before = currentInputConnection?.getTextBeforeCursor(20, 0)
                VietnameseNextCharPredictor.extractCurrentSyllable(before)
            }
        }
        kv.updateParkinsonPrediction(syllable)
    }

    private fun isAutoCapActiveForCurrentEditor(): Boolean {
        val inputType = currentEditorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        return ::prefs.isInitialized &&
            prefs.autoCapitalizeEnabled &&
            !inputBridge.isPasswordField &&
            InputConnectionBridge.isAutoCapAllowedForEditor(inputType)
    }

    private fun refreshAutoCapState() {
        val kv = keyboardView ?: return
        val inputType = currentEditorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        val allowed = ::prefs.isInitialized &&
            prefs.autoCapitalizeEnabled &&
            !inputBridge.isPasswordField &&
            InputConnectionBridge.isAutoCapAllowedForEditor(inputType)
        if (!allowed) {
            kv.setAutoShift(false)
            return
        }
        val textBefore: CharSequence? = if (isLandscapeStagingActive()) {
            landscapeBuffer.textBeforeCursor()
        } else {
            currentInputConnection?.getTextBeforeCursor(40, 0)
        }
        val shouldCap = AutoCapitalizer.shouldCapitalize(
            textBeforeCursor = textBefore,
            autoCapEnabled = true,
            isCapAllowedForEditor = true,
            isCapWords = InputConnectionBridge.isCapWordsEditor(inputType),
            isCapCharacters = InputConnectionBridge.isCapCharactersEditor(inputType)
        )
        kv.setAutoShift(shouldCap)
    }

    private fun refreshLandscapePanelAndEnterLabel() {
        val staging = isLandscapeStagingActive()
        landscapePanelView?.visibility = if (staging) View.VISIBLE else View.GONE
        if (staging) {
            landscapePanelView?.updateContent(
                beforeCursor = landscapeBuffer.beforeCursorText(),
                composing = landscapeBuffer.composingText(),
                afterCursor = landscapeBuffer.afterCursorText()
            )
        }
        val enterLabel = if (staging && landscapeBuffer.hasText()) {
            getString(R.string.landscape_enter_commit)
        } else {
            resolveEnterLabel(currentEditorInfo)
        }
        keyboardView?.setEnterLabel(enterLabel)
    }

    override fun onCharKey(char: Char) {
        lastCharCommittedWasWord = char.isLetterOrDigit()
        if (isLandscapeStagingActive()) {
            landscapeBuffer.inputChar(char)
            refreshLandscapePanelAndEnterLabel()
            if (shouldCheckAutoCapAfterChar(char)) {
                refreshAutoCapState()
            }
            refreshParkinsonPrediction()
            return
        }
        inputBridge.commitCharacter(currentInputConnection, char)
        if (shouldCheckAutoCapAfterChar(char)) {
            refreshAutoCapState()
        }
        refreshParkinsonPrediction()
    }

    private fun shouldCheckAutoCapAfterChar(char: Char): Boolean {
        val inputType = currentEditorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        if (InputConnectionBridge.isCapCharactersEditor(inputType)) return true
        if (InputConnectionBridge.isCapWordsEditor(inputType) &&
            (char.isWhitespace() || char == '-' || char == '/' || char == '(' || char == '"' || char == '“' || char == '‘')
        ) {
            return true
        }
        return char.isWhitespace()
    }

    override fun onDirectText(text: String) {
        if (isLandscapeStagingActive()) {
            landscapeBuffer.appendDirectText(text)
            refreshLandscapePanelAndEnterLabel()
            if (text.isNotEmpty() && shouldCheckAutoCapAfterChar(text.last())) {
                refreshAutoCapState()
            }
            return
        }
        inputBridge.commitDirectText(currentInputConnection, text)
        if (text.isNotEmpty() && shouldCheckAutoCapAfterChar(text.last())) {
            refreshAutoCapState()
        }
    }

    override fun onBackspace() {
        lastCharCommittedWasWord = false
        if (isLandscapeStagingActive() && landscapeBuffer.hasText()) {
            landscapeBuffer.backspace()
            refreshLandscapePanelAndEnterLabel()
            refreshAutoCapState()
            refreshParkinsonPrediction()
            return
        }
        inputBridge.backspace(currentInputConnection)
        if (!telexEngine.hasComposing()) {
            refreshAutoCapState()
        }
        refreshParkinsonPrediction()
    }

    override fun onBackspaceWord() {
        if (isLandscapeStagingActive() && landscapeBuffer.hasText()) {
            landscapeBuffer.deletePreviousWord()
            refreshLandscapePanelAndEnterLabel()
            refreshAutoCapState()
            refreshParkinsonPrediction()
            return
        }
        inputBridge.deletePreviousWord(currentInputConnection)
        if (!telexEngine.hasComposing()) {
            refreshAutoCapState()
        }
        refreshParkinsonPrediction()
    }

    override fun onSpace() {
        lastCharCommittedWasWord = false
        if (isLandscapeStagingActive()) {
            landscapeBuffer.inputChar(' ')
            refreshLandscapePanelAndEnterLabel()
            refreshAutoCapState()
            refreshParkinsonPrediction()
            return
        }
        inputBridge.commitCharacter(currentInputConnection, ' ')
        refreshAutoCapState()
        refreshParkinsonPrediction()
    }

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        if (isLandscapeStagingActive() && landscapeBuffer.hasText()) {
            val textToInsert = landscapeBuffer.consumeAllForCommit()
            inputBridge.commitDirectText(ic, textToInsert)
            refreshLandscapePanelAndEnterLabel()
            refreshAutoCapState()
            return
        }

        inputBridge.finishComposing(ic)
        val info = currentEditorInfo
        val actionId = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val hasEnterAction = actionId != EditorInfo.IME_ACTION_NONE &&
            actionId != EditorInfo.IME_ACTION_UNSPECIFIED &&
            (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0

        if (hasEnterAction) {
            ic.performEditorAction(actionId)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            // Gửi phím Enter bất đồng bộ qua app đích nên bật sẵn viết hoa cho đầu dòng mới.
            if (isAutoCapActiveForCurrentEditor()) {
                keyboardView?.setAutoShift(true)
            }
        }
    }

    override fun onToggleTelex() {
        if (!isLandscapeStagingActive()) {
            inputBridge.finishComposing(currentInputConnection)
        }
        prefs.telexEnabled = !prefs.telexEnabled
        syncConfigToViewAndEngine()
    }

    override fun onToggleVietRow() {
        prefs.vietnameseRowVisible = !prefs.vietnameseRowVisible
        syncConfigToViewAndEngine()
    }

    override fun onCycleTheme() {
        prefs.themeMode = prefs.themeMode.next()
        syncConfigToViewAndEngine()
    }

    override fun onCycleTransparency() {
        prefs.cycleTransparencyPreset()
        syncConfigToViewAndEngine()
        applyTransparentWindowStyle(forceResyncBlur = true)
    }

    override fun onOpenSettings() {
        if (!isLandscapeStagingActive()) {
            inputBridge.finishComposing(currentInputConnection)
        }
        val intent = Intent(this, SetupActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    override fun onOpenEmojiPicker() {
        if (!isLandscapeStagingActive()) {
            inputBridge.finishComposing(currentInputConnection)
        }
        showEmojiPicker(!isEmojiPickerVisible)
    }

    override fun onShowInputMethodPicker() {
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        imm?.showInputMethodPicker()
    }

    private fun showEmojiPicker(show: Boolean) {
        isEmojiPickerVisible = show
        val kv = keyboardView
        val ep = emojiPanelView
        rootInputView?.clipChildren = isEmojiPickerVisible
        rootInputView?.clipToPadding = isEmojiPickerVisible
        if (isEmojiPickerVisible && kv != null && ep != null) {
            kv.dismissPopup()
            ep.setTargetHeight(kv.computeTargetHeightPx(), isLandscapeMode)
            ep.openDefault()
            kv.visibility = View.GONE
            ep.visibility = View.VISIBLE
        } else {
            kv?.visibility = View.VISIBLE
            ep?.visibility = View.GONE
        }
        rootInputView?.requestLayout()
        window?.window?.decorView?.requestLayout()
        applyTransparentWindowStyle(forceResyncBlur = true)
    }

    override fun onCursorMove(steps: Int) {
        if (steps == 0) return
        if (isLandscapeStagingActive() && landscapeBuffer.hasText()) {
            landscapeBuffer.moveCursorBy(steps)
            refreshLandscapePanelAndEnterLabel()
            refreshAutoCapState()
            refreshParkinsonPrediction()
            return
        }
        val ic = currentInputConnection ?: return
        inputBridge.finishComposing(ic)
        val keyCode = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val count = kotlin.math.abs(steps).coerceAtMost(20)
        repeat(count) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    override fun onDoubleSpacePeriod() {
        val inputType = currentEditorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        if (!InputConnectionBridge.isDoubleSpacePeriodAllowed(inputType)) {
            onSpace()
            return
        }
        if (isLandscapeStagingActive()) {
            val current = landscapeBuffer.textBeforeCursor()
            if (current.length >= 2 && current.last() == ' ' && current[current.length - 2].isLetterOrDigit()) {
                landscapeBuffer.backspace()
                landscapeBuffer.appendDirectText(". ")
                refreshLandscapePanelAndEnterLabel()
                refreshAutoCapState()
            } else {
                landscapeBuffer.inputChar(' ')
                refreshLandscapePanelAndEnterLabel()
                refreshAutoCapState()
            }
            return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(2, 0)
        if (before != null && before.length >= 2 && before[before.length - 1] == ' ' && before[before.length - 2].isLetterOrDigit()) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            if (isAutoCapActiveForCurrentEditor()) {
                keyboardView?.setAutoShift(true)
            }
        } else {
            onSpace()
        }
    }

    private fun resolveEnterLabel(info: EditorInfo?): String {
        if (info == null) return "↵"
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "↵"
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "Gửi"
            EditorInfo.IME_ACTION_SEARCH -> "Tìm"
            EditorInfo.IME_ACTION_GO -> "Đi"
            EditorInfo.IME_ACTION_NEXT -> "Tiếp"
            EditorInfo.IME_ACTION_DONE -> "Xong"
            else -> "↵"
        }
    }
}
