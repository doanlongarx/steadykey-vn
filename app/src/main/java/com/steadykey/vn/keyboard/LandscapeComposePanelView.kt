package com.steadykey.vn.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.steadykey.vn.R
import com.steadykey.vn.storage.KeyboardThemeMode
import kotlin.math.abs

/**
 * Bảng hiển thị nội dung đang gõ phía trên bàn phím khi xoay ngang màn hình.
 * Cho phép chạm trực tiếp hoặc dí/kéo ngón tay trên từng ký tự trong câu để đặt con trỏ
 * sửa, xóa hoặc chèn chữ ngay bên trong câu, kèm 2 nút dịch con trỏ ◀ ▶ tinh chỉnh từng ký tự.
 */
class LandscapeComposePanelView(context: Context) : LinearLayout(context) {

    var onClearClicked: (() -> Unit)? = null
    var onCursorPositionRequested: ((Int) -> Unit)? = null
    var onCursorMoveStep: ((Int) -> Unit)? = null

    private var palette: KeyboardPalette = KeyboardPalette.from(KeyboardThemeMode.HIGH_CONTRAST_DARK)
    private var lastBeforeCursor: String = ""
    private var lastComposing: String = ""
    private var lastAfterCursor: String = ""
    private var lastCursorMarkerOffset: Int = 0
    private var lastDispatchedCursorIndex: Int = -1

    private val scrollView: ScrollView
    private val contentTextView: TextView
    private val moveLeftButton: Button
    private val moveRightButton: Button
    private val clearButton: Button

    @SuppressLint("ClickableViewAccessibility")
    private var touchDownX: Float = 0f
    private var touchDownY: Float = 0f
    private var isScrubbingCursor: Boolean = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val padH = dp(8)
        val padV = dp(6)
        setPadding(padH, padV, padH, padV)
        minimumHeight = dp(68)
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(68)
        )

        contentTextView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(), 1f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(12), dp(6), dp(12), dp(6))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            setOnTouchListener { v, event ->
                handleTextTouch(v as TextView, event)
            }
        }

        scrollView = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = dp(6)
            }
            addView(
                contentTextView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        moveLeftButton = Button(context).apply {
            text = "◀"
            contentDescription = "Dịch con trỏ sang trái 1 ký tự"
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minWidth = dp(40)
            minimumWidth = dp(40)
            minHeight = dp(48)
            setPadding(dp(6), 0, dp(6), 0)
            layoutParams = LayoutParams(dp(42), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = dp(4)
            }
            setOnClickListener {
                onCursorMoveStep?.invoke(-1)
            }
        }

        moveRightButton = Button(context).apply {
            text = "▶"
            contentDescription = "Dịch con trỏ sang phải 1 ký tự"
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minWidth = dp(40)
            minimumWidth = dp(40)
            minHeight = dp(48)
            setPadding(dp(6), 0, dp(6), 0)
            layoutParams = LayoutParams(dp(42), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                onCursorMoveStep?.invoke(1)
            }
        }

        clearButton = Button(context).apply {
            text = context.getString(R.string.landscape_panel_clear)
            contentDescription = context.getString(R.string.landscape_panel_clear_desc)
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            minWidth = dp(64)
            minHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener {
                onClearClicked?.invoke()
            }
        }

        addView(scrollView)
        addView(moveLeftButton)
        addView(moveRightButton)
        addView(clearButton)

        applyTheme(KeyboardThemeMode.HIGH_CONTRAST_DARK)
        updateContent("", "", "")
    }

    private fun handleTextTouch(tv: TextView, event: MotionEvent): Boolean {
        val hasText = lastBeforeCursor.isNotEmpty() || lastComposing.isNotEmpty() || lastAfterCursor.isNotEmpty()
        if (!hasText) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                isScrubbingCursor = false
                lastDispatchedCursorIndex = -1
                dispatchCursorAtTouch(tv, event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - touchDownX)
                val dy = abs(event.y - touchDownY)
                if (!isScrubbingCursor && dx > dp(6) && dx >= dy) {
                    isScrubbingCursor = true
                    scrollView.requestDisallowInterceptTouchEvent(true)
                }
                if (isScrubbingCursor || dy < dp(14)) {
                    dispatchCursorAtTouch(tv, event.x, event.y)
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    dispatchCursorAtTouch(tv, event.x, event.y)
                }
                isScrubbingCursor = false
                scrollView.requestDisallowInterceptTouchEvent(false)
                lastDispatchedCursorIndex = -1
                return true
            }
        }
        return false
    }

    private fun dispatchCursorAtTouch(tv: TextView, x: Float, y: Float) {
        val layout = tv.layout ?: return
        val renderedOffset = tv.getOffsetForPosition(x, y)
        val totalLogicalLen = lastBeforeCursor.length + lastComposing.length + lastAfterCursor.length
        // Bỏ qua ký tự con trỏ hiển thị "│" nằm tại vị trí lastCursorMarkerOffset.
        val logicalIndex = if (renderedOffset > lastCursorMarkerOffset) {
            (renderedOffset - 1).coerceIn(0, totalLogicalLen)
        } else {
            renderedOffset.coerceIn(0, totalLogicalLen)
        }
        if (logicalIndex != lastDispatchedCursorIndex) {
            lastDispatchedCursorIndex = logicalIndex
            onCursorPositionRequested?.invoke(logicalIndex)
        }
    }

    fun applyTheme(
        themeMode: KeyboardThemeMode,
        keyTransparencyPercent: Int = 0,
        bgTransparencyPercent: Int = 0,
        isPixelMode: Boolean = false,
        frostedFallbackBlurPercent: Int = 0
    ) {
        palette = KeyboardPalette.from(
            mode = themeMode,
            keyTransparencyPercent = keyTransparencyPercent,
            bgTransparencyPercent = bgTransparencyPercent,
            isPixelMode = isPixelMode,
            frostedFallbackBlurPercent = frostedFallbackBlurPercent
        )
        // Bỏ viền khung nhập liệu ngang, hòa liền mạch với nền bàn phím (đồng bộ độ trong suốt nền).
        setBackgroundColor(palette.background)
        scrollView.background = null

        if (Color.alpha(palette.background) < 180) {
            val shadowColor = if (themeMode == KeyboardThemeMode.HIGH_CONTRAST_LIGHT) {
                Color.argb(200, 255, 255, 255)
            } else {
                Color.argb(220, 0, 0, 0)
            }
            contentTextView.setShadowLayer(4f, 0f, 1.5f, shadowColor)
        } else {
            contentTextView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }

        val navBg = GradientDrawable().apply {
            setColor(palette.actionKeyBg)
            cornerRadius = dp(10).toFloat()
        }
        moveLeftButton.setTextColor(palette.actionKeyText)
        moveLeftButton.background = navBg
        moveRightButton.setTextColor(palette.actionKeyText)
        moveRightButton.background = GradientDrawable().apply {
            setColor(palette.actionKeyBg)
            cornerRadius = dp(10).toFloat()
        }

        clearButton.setTextColor(palette.backspaceText)
        clearButton.background = GradientDrawable().apply {
            setColor(palette.backspaceBg)
            cornerRadius = dp(10).toFloat()
        }

        updateContent(lastBeforeCursor, lastComposing, lastAfterCursor)
    }

    fun updateContent(beforeCursor: String, composing: String, afterCursor: String = "") {
        lastBeforeCursor = beforeCursor
        lastComposing = composing
        lastAfterCursor = afterCursor

        val hasText = beforeCursor.isNotEmpty() || composing.isNotEmpty() || afterCursor.isNotEmpty()
        clearButton.isEnabled = hasText
        clearButton.alpha = if (hasText) 1f else 0.4f

        val navVis = if (hasText) View.VISIBLE else View.GONE
        moveLeftButton.visibility = navVis
        moveRightButton.visibility = navVis
        moveLeftButton.isEnabled = beforeCursor.isNotEmpty() || composing.isNotEmpty()
        moveLeftButton.alpha = if (moveLeftButton.isEnabled) 1f else 0.35f
        moveRightButton.isEnabled = afterCursor.isNotEmpty()
        moveRightButton.alpha = if (moveRightButton.isEnabled) 1f else 0.35f

        if (!hasText) {
            lastCursorMarkerOffset = 0
            contentTextView.text = context.getString(R.string.landscape_panel_hint)
            contentTextView.setTextColor(blendMuted(palette.popupText))
            contentTextView.contentDescription = context.getString(R.string.landscape_panel_hint)
            return
        }

        val sb = SpannableStringBuilder()
        sb.append(beforeCursor)
        if (composing.isNotEmpty()) {
            val start = sb.length
            sb.append(composing)
            sb.setSpan(
                UnderlineSpan(),
                start,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        val cursorStart = sb.length
        lastCursorMarkerOffset = cursorStart
        sb.append("│")
        val cursorColor = if (Color.alpha(palette.progressRingActive) > 0) {
            palette.progressRingActive
        } else {
            palette.popupBorder
        }
        sb.setSpan(
            ForegroundColorSpan(cursorColor),
            cursorStart,
            sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        sb.append(afterCursor)

        contentTextView.setTextColor(palette.popupText)
        contentTextView.text = sb
        contentTextView.contentDescription = beforeCursor + composing + afterCursor

        scrollView.post {
            val textLayout = contentTextView.layout
            if (textLayout != null && cursorStart <= textLayout.text.length) {
                val line = textLayout.getLineForOffset(cursorStart)
                val lineTop = textLayout.getLineTop(line)
                val lineBottom = textLayout.getLineBottom(line)
                val viewHeight = scrollView.height
                val currentScroll = scrollView.scrollY
                if (lineTop < currentScroll) {
                    scrollView.scrollTo(0, lineTop)
                } else if (lineBottom > currentScroll + viewHeight && viewHeight > 0) {
                    scrollView.scrollTo(0, (lineBottom - viewHeight).coerceAtLeast(0))
                }
            } else if (afterCursor.isEmpty()) {
                scrollView.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun blendMuted(color: Int): Int {
        return Color.argb(150, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
