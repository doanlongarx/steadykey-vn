package com.steadykey.vn.keyboard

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
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.steadykey.vn.R
import com.steadykey.vn.storage.KeyboardThemeMode

/**
 * Bảng hiển thị nội dung đang gõ phía trên bàn phím khi xoay ngang màn hình.
 * Sử dụng View thuần (không Compose) và đồng bộ bảng màu tương phản cao với [KeyboardCanvasView].
 */
class LandscapeComposePanelView(context: Context) : LinearLayout(context) {

    var onClearClicked: (() -> Unit)? = null

    private var palette: KeyboardPalette = KeyboardPalette.from(KeyboardThemeMode.HIGH_CONTRAST_DARK)
    private var lastCommitted: String = ""
    private var lastComposing: String = ""

    private val scrollView: ScrollView
    private val contentTextView: TextView
    private val clearButton: Button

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
        }

        scrollView = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = dp(8)
            }
            addView(
                contentTextView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        clearButton = Button(context).apply {
            text = context.getString(R.string.landscape_panel_clear)
            contentDescription = context.getString(R.string.landscape_panel_clear_desc)
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            minWidth = dp(68)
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
        addView(clearButton)

        applyTheme(KeyboardThemeMode.HIGH_CONTRAST_DARK)
        updateContent("", "")
    }

    fun applyTheme(
        themeMode: KeyboardThemeMode,
        keyTransparencyPercent: Int = 0,
        bgTransparencyPercent: Int = 0,
        isPixelMode: Boolean = false
    ) {
        palette = KeyboardPalette.from(
            mode = themeMode,
            keyTransparencyPercent = keyTransparencyPercent,
            bgTransparencyPercent = bgTransparencyPercent,
            isPixelMode = isPixelMode
        )
        // Bỏ viền khung nhập liệu ngang, hòa liền mạch với nền bàn phím (đồng bộ độ trong suốt nền).
        setBackgroundColor(palette.background)
        scrollView.background = null

        if (bgTransparencyPercent >= 45) {
            val shadowColor = if (themeMode == KeyboardThemeMode.HIGH_CONTRAST_LIGHT) {
                Color.argb(200, 255, 255, 255)
            } else {
                Color.argb(220, 0, 0, 0)
            }
            contentTextView.setShadowLayer(4f, 0f, 1.5f, shadowColor)
        } else {
            contentTextView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }

        clearButton.setTextColor(palette.backspaceText)
        clearButton.background = GradientDrawable().apply {
            setColor(palette.backspaceBg)
            cornerRadius = dp(10).toFloat()
        }

        updateContent(lastCommitted, lastComposing)
    }

    fun updateContent(committed: String, composing: String) {
        lastCommitted = committed
        lastComposing = composing

        val hasText = committed.isNotEmpty() || composing.isNotEmpty()
        clearButton.isEnabled = hasText
        clearButton.alpha = if (hasText) 1f else 0.4f

        if (!hasText) {
            contentTextView.text = context.getString(R.string.landscape_panel_hint)
            contentTextView.setTextColor(blendMuted(palette.popupText))
            contentTextView.contentDescription = context.getString(R.string.landscape_panel_hint)
            return
        }

        val sb = SpannableStringBuilder()
        sb.append(committed)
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
        sb.append("│")
        sb.setSpan(
            ForegroundColorSpan(palette.popupBorder),
            cursorStart,
            sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        contentTextView.setTextColor(palette.popupText)
        contentTextView.text = sb
        contentTextView.contentDescription = committed + composing
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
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
