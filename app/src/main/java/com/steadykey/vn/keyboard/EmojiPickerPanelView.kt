package com.steadykey.vn.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.steadykey.vn.storage.KeyboardThemeMode

/**
 * Bảng chọn icon / mặt cười / biểu cảm chữ (Kaomoji) theo phong cách Laban Key.
 * - Thanh danh mục icon luôn ghim cố định ở trên (có nền tách biệt + đường kẻ mảnh).
 * - Lưới icon dùng [EmojiGridCanvasView] thuần Canvas có `clipRect`, cuộn mượt và bắt chạm tức thì,
 *   tuyệt đối không bao giờ trượt đè che mất thanh danh mục hay thanh điều khiển đáy.
 */
class EmojiPickerPanelView(context: Context) : LinearLayout(context) {

    interface Listener {
        fun onEmojiSelected(emoji: String)
        fun onSwitchToLetters()
        fun onSwitchToSymbols()
        fun onSpace()
        fun onBackspace()
        fun onBackspaceWord()
        fun getRecentEmojis(): List<String>
        fun playKeyFeedback(isLight: Boolean = false)
    }

    var listener: Listener? = null

    private var palette: KeyboardPalette = KeyboardPalette.from(KeyboardThemeMode.HIGH_CONTRAST_DARK)
    private var selectedCategory: EmojiData.Category = EmojiData.Category.SMILEYS
    private var panelHeightPx: Int = dp(285)
    private var bottomInsetPx: Int = 0

    private val tabBar: LinearLayout
    private val topDivider: View
    private val bottomDivider: View
    private val tabViews = mutableListOf<Pair<EmojiData.Category, TextView>>()
    private val emojiGrid: EmojiGridCanvasView
    private val bottomBar: LinearLayout
    private val abcButton: TextView
    private val symButton: TextView
    private val spaceButton: TextView
    private val backspaceButton: TextView

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var backspaceTicks = 0
    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            backspaceTicks++
            if (backspaceTicks <= 8) {
                listener?.onBackspace()
                listener?.playKeyFeedback(isLight = true)
                repeatHandler.postDelayed(this, 60L)
            } else {
                listener?.onBackspaceWord()
                listener?.playKeyFeedback(isLight = true)
                repeatHandler.postDelayed(this, 180L)
            }
        }
    }

    init {
        orientation = VERTICAL
        clipChildren = true
        clipToPadding = true

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            if (bottomInsetPx != navBars.bottom) {
                bottomInsetPx = navBars.bottom
                bottomBar.setPadding(dp(6), dp(5), dp(6), dp(6) + bottomInsetPx)
                requestLayout()
            }
            insets
        }

        // 1. Thanh tab danh mục icon cố định phía trên (nhạy ngay lúc chạm).
        tabBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(2).toFloat()
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            )
            setPadding(dp(4), dp(3), dp(4), dp(3))
        }
        for (cat in EmojiData.Category.entries) {
            val tab = TextView(context).apply {
                text = cat.icon
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (cat.isWideText) 12.5f else 19f)
                typeface = if (cat.isWideText) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                contentDescription = cat.title
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, if (cat.isWideText) 1.25f else 1f)
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        listener?.playKeyFeedback(isLight = true)
                        selectCategory(cat)
                        true
                    } else {
                        false
                    }
                }
            }
            tabViews.add(cat to tab)
            tabBar.addView(tab)
        }

        topDivider = View(context).apply {
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        }

        // 2. Lưới icon thuần Canvas cắt chặt trong khung riêng.
        emojiGrid = EmojiGridCanvasView(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            onTouchFeedback = { isLight ->
                listener?.playKeyFeedback(isLight)
            }
            onEmojiTap = { value ->
                listener?.onEmojiSelected(value)
            }
        }

        bottomDivider = View(context).apply {
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        }

        // 3. Thanh điều khiển đáy kiểu Laban Key: ABC | ?123 | Khoảng trắng | ⌫
        bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(2).toFloat()
            setPadding(dp(6), dp(5), dp(6), dp(6))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        }

        abcButton = createBottomButton("ABC", 1.35f, "Quay lại bàn phím chữ") {
            listener?.playKeyFeedback(isLight = false)
            listener?.onSwitchToLetters()
        }
        symButton = createBottomButton("?123", 1.25f, "Chuyển sang số và ký tự đặc biệt") {
            listener?.playKeyFeedback(isLight = false)
            listener?.onSwitchToSymbols()
        }
        spaceButton = createBottomButton("Khoảng trắng", 2.9f, "Phím cách") {
            listener?.playKeyFeedback(isLight = false)
            listener?.onSpace()
        }
        backspaceButton = TextView(context).apply {
            text = "⌫"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Xóa lùi"
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f).apply {
                marginStart = dp(5)
            }
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        backspaceTicks = 0
                        listener?.playKeyFeedback(isLight = false)
                        listener?.onBackspace()
                        repeatHandler.removeCallbacks(backspaceRepeatRunnable)
                        repeatHandler.postDelayed(backspaceRepeatRunnable, 340L)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        repeatHandler.removeCallbacks(backspaceRepeatRunnable)
                        true
                    }
                    else -> false
                }
            }
        }

        bottomBar.addView(abcButton)
        bottomBar.addView(symButton)
        bottomBar.addView(spaceButton)
        bottomBar.addView(backspaceButton)

        addView(tabBar)
        addView(topDivider)
        addView(emojiGrid)
        addView(bottomDivider)
        addView(bottomBar)

        renderGrid(resetScroll = true)
    }

    fun setTargetHeight(heightPx: Int, isLandscape: Boolean = false) {
        val minComfortable = dp(if (isLandscape) 185 else 275) + bottomInsetPx
        val target = heightPx.coerceAtLeast(minComfortable)
        if (panelHeightPx != target) {
            panelHeightPx = target
            val lp = layoutParams
            if (lp != null) {
                lp.height = target
                layoutParams = lp
            }
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val bottomExtra = bottomInsetPx
        val barHeight = dp(48) + bottomExtra
        bottomBar.layoutParams.height = barHeight
        val exactHeight = MeasureSpec.makeMeasureSpec(panelHeightPx, MeasureSpec.EXACTLY)
        super.onMeasure(widthMeasureSpec, exactHeight)
    }

    fun applyPalette(newPalette: KeyboardPalette) {
        this.palette = newPalette
        setBackgroundColor(newPalette.background)

        // Giữ nền thanh tab & thanh đáy luôn đủ độ mờ để danh mục icon không bị chìm vào nền app.
        val chromeAlpha = Color.alpha(newPalette.toolbarBg).coerceAtLeast(165)
        val chromeColor = Color.argb(
            chromeAlpha,
            Color.red(newPalette.toolbarBg),
            Color.green(newPalette.toolbarBg),
            Color.blue(newPalette.toolbarBg)
        )
        tabBar.setBackgroundColor(chromeColor)
        bottomBar.setBackgroundColor(chromeColor)

        val dividerColor = Color.argb(
            48,
            Color.red(newPalette.keyText),
            Color.green(newPalette.keyText),
            Color.blue(newPalette.keyText)
        )
        topDivider.setBackgroundColor(dividerColor)
        bottomDivider.setBackgroundColor(dividerColor)

        refreshTabStyles()

        val actionCorner = if (newPalette.isPebbleStyle) {
            dp(20).toFloat()
        } else if (newPalette.isPixelStyle) {
            dp(18).toFloat()
        } else {
            dp(10).toFloat()
        }
        styleBottomButton(abcButton, newPalette.actionKeyBg, newPalette.actionKeyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(symButton, newPalette.actionKeyBg, newPalette.actionKeyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(spaceButton, newPalette.keyBg, newPalette.keyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(backspaceButton, newPalette.backspaceBg, newPalette.backspaceText, newPalette.backspaceBorder, actionCorner)

        emojiGrid.applyPalette(newPalette)
    }

    fun openDefault() {
        val recents = listener?.getRecentEmojis().orEmpty()
        selectedCategory = if (recents.isNotEmpty() && selectedCategory == EmojiData.Category.RECENT) {
            EmojiData.Category.RECENT
        } else {
            EmojiData.Category.SMILEYS
        }
        refreshTabStyles()
        renderGrid(resetScroll = true)
    }

    private fun selectCategory(cat: EmojiData.Category) {
        if (selectedCategory == cat) return
        selectedCategory = cat
        refreshTabStyles()
        renderGrid(resetScroll = true)
    }

    private fun refreshTabStyles() {
        for ((cat, tv) in tabViews) {
            val isSelected = cat == selectedCategory
            tv.alpha = if (isSelected) 1f else 0.58f
            tv.setTextColor(if (isSelected) palette.keyText else palette.subLabelColor)
            if (isSelected) {
                tv.background = GradientDrawable().apply {
                    setColor(
                        Color.argb(
                            92,
                            Color.red(palette.enterBg),
                            Color.green(palette.enterBg),
                            Color.blue(palette.enterBg)
                        )
                    )
                    cornerRadius = dp(10).toFloat()
                }
            } else {
                tv.background = null
            }
        }
    }

    private fun renderGrid(resetScroll: Boolean) {
        val items = if (selectedCategory == EmojiData.Category.RECENT) {
            val saved = listener?.getRecentEmojis().orEmpty()
            saved.ifEmpty { EmojiData.DEFAULT_RECENTS }
        } else {
            selectedCategory.items
        }
        emojiGrid.setData(items, selectedCategory.isWideText, resetScroll = resetScroll)
    }

    private fun createBottomButton(
        label: String,
        weight: Float,
        desc: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = desc
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                marginEnd = dp(5)
            }
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onClick()
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun styleBottomButton(
        view: TextView,
        bgColor: Int,
        textColor: Int,
        borderColor: Int,
        cornerRadiusPx: Float
    ) {
        view.setTextColor(textColor)
        view.background = GradientDrawable().apply {
            setColor(bgColor)
            if (Color.alpha(borderColor) > 0 && !palette.isPixelStyle) {
                setStroke(dp(1), borderColor)
            }
            cornerRadius = cornerRadiusPx
        }
    }

    override fun onDetachedFromWindow() {
        repeatHandler.removeCallbacks(backspaceRepeatRunnable)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
