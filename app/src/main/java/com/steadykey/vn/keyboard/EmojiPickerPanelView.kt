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
import android.widget.ScrollView
import android.widget.TextView
import com.steadykey.vn.storage.KeyboardThemeMode

/**
 * Bảng chọn icon / mặt cười / biểu cảm chữ (Kaomoji) theo phong cách Laban Key.
 * Sử dụng View thuần (không Jetpack Compose) và đồng bộ màu/trong suốt với [KeyboardPalette].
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
    private var panelHeightPx: Int = dp(260)

    private val tabBar: LinearLayout
    private val tabViews = mutableListOf<Pair<EmojiData.Category, TextView>>()
    private val scrollView: ScrollView
    private val gridContainer: LinearLayout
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
        clipChildren = false
        clipToPadding = false

        // 1. Thanh tab danh mục phía trên (giống Laban Key: Gần đây, Mặt cười, Kaomoji, Cử chỉ, Tim, Động vật, Đồ ăn, Hoạt động).
        tabBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            )
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        for (cat in EmojiData.Category.entries) {
            val tab = TextView(context).apply {
                text = cat.icon
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (cat.isWideText) 12.5f else 19f)
                typeface = if (cat.isWideText) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                contentDescription = cat.title
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, if (cat.isWideText) 1.2f else 1f)
                setOnClickListener {
                    listener?.playKeyFeedback(isLight = true)
                    selectCategory(cat)
                }
            }
            tabViews.add(cat to tab)
            tabBar.addView(tab)
        }

        // 2. Lưới cuộn chứa Emoji hoặc Kaomoji.
        gridContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(
                gridContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // 3. Thanh điều khiển đáy giống Laban Key: ABC | ?123 | Cách | ⌫
        bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(6))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46)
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
        addView(scrollView)
        addView(bottomBar)

        renderGrid()
    }

    fun setTargetHeight(heightPx: Int) {
        val target = heightPx.coerceAtLeast(dp(190))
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
        val exactHeight = MeasureSpec.makeMeasureSpec(panelHeightPx, MeasureSpec.EXACTLY)
        super.onMeasure(widthMeasureSpec, exactHeight)
    }

    fun applyPalette(newPalette: KeyboardPalette) {
        this.palette = newPalette
        setBackgroundColor(newPalette.background)

        val tabBg = if (Color.alpha(newPalette.toolbarBg) > 0) newPalette.toolbarBg else Color.TRANSPARENT
        tabBar.setBackgroundColor(tabBg)
        refreshTabStyles()

        val actionCorner = if (newPalette.isPebbleStyle) dp(20).toFloat() else if (newPalette.isPixelStyle) dp(18).toFloat() else dp(10).toFloat()
        styleBottomButton(abcButton, newPalette.actionKeyBg, newPalette.actionKeyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(symButton, newPalette.actionKeyBg, newPalette.actionKeyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(spaceButton, newPalette.keyBg, newPalette.keyText, newPalette.keyBorder, actionCorner)
        styleBottomButton(backspaceButton, newPalette.backspaceBg, newPalette.backspaceText, newPalette.backspaceBorder, actionCorner)

        renderGrid()
    }

    fun openDefault() {
        val recents = listener?.getRecentEmojis().orEmpty()
        selectedCategory = if (recents.isNotEmpty() && selectedCategory == EmojiData.Category.RECENT) {
            EmojiData.Category.RECENT
        } else {
            EmojiData.Category.SMILEYS
        }
        refreshTabStyles()
        renderGrid()
    }

    private fun selectCategory(cat: EmojiData.Category) {
        selectedCategory = cat
        refreshTabStyles()
        renderGrid()
        scrollView.scrollTo(0, 0)
    }

    private fun refreshTabStyles() {
        for ((cat, tv) in tabViews) {
            val isSelected = cat == selectedCategory
            tv.alpha = if (isSelected) 1f else 0.52f
            tv.setTextColor(if (isSelected) palette.keyText else palette.subLabelColor)
            if (isSelected) {
                tv.background = GradientDrawable().apply {
                    setColor(
                        Color.argb(
                            55,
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

    private fun renderGrid() {
        gridContainer.removeAllViews()
        val items = if (selectedCategory == EmojiData.Category.RECENT) {
            val saved = listener?.getRecentEmojis().orEmpty()
            saved.ifEmpty { EmojiData.DEFAULT_RECENTS }
        } else {
            selectedCategory.items
        }

        val isWide = selectedCategory.isWideText
        val cols = if (isWide) 3 else 7
        val rowHeight = dp(if (isWide) 42 else 44)
        var index = 0
        while (index < items.size) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    rowHeight
                )
            }
            for (c in 0 until cols) {
                val cell = TextView(context).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                }
                if (index < items.size) {
                    val value = items[index++]
                    cell.text = value
                    cell.contentDescription = value
                    cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isWide) 13.5f else 25f)
                    cell.setTextColor(palette.keyText)
                    if (isWide) {
                        cell.typeface = Typeface.DEFAULT_BOLD
                        cell.setSingleLine(true)
                    }
                    cell.setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                if (palette.pressHighlightEnabled) {
                                    v.background = GradientDrawable().apply {
                                        setColor(palette.keyPressedBg)
                                        cornerRadius = dp(8).toFloat()
                                    }
                                }
                                false
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                v.background = null
                                false
                            }
                            else -> false
                        }
                    }
                    cell.setOnClickListener {
                        listener?.playKeyFeedback(isLight = false)
                        listener?.onEmojiSelected(value)
                    }
                }
                row.addView(cell)
            }
            gridContainer.addView(row)
        }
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
            setOnClickListener { onClick() }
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
