package com.steadykey.vn.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Thanh trượt viên nang (pill slider) phong cách One UI / Control Center mờ kính
 * giống hình mẫu người dùng gửi: kéo mượt, thanh fill trắng sáng có gradient nhẹ,
 * chữ tự đổi tương phản giữa phần đã kéo và phần nền.
 */
class PillSliderView(
    context: Context,
    private val title: String,
    private val minValue: Int,
    private val maxValue: Int,
    initialValue: Int,
    private val valueFormatter: (Int) -> String = { "$it%" }
) : View(context) {

    var onValueChanged: ((value: Int, fromUser: Boolean) -> Unit)? = null
    var onDragFinished: ((value: Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private var currentValue: Int = initialValue.coerceIn(minValue, maxValue)
    private var cachedWidth: Int = 0
    private var cachedFillWidth: Float = -1f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val trackRect = RectF()
    private val fillRect = RectF()
    private val fontMetrics = Paint.FontMetrics()

    init {
        isClickable = true
        isFocusable = true
        updateAccessibility()
    }

    fun getValue(): Int = currentValue

    fun setValue(value: Int, notify: Boolean = false) {
        val clamped = value.coerceIn(minValue, maxValue)
        if (clamped != currentValue) {
            currentValue = clamped
            updateAccessibility()
            invalidate()
            if (notify) {
                onValueChanged?.invoke(currentValue, false)
            }
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.42f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = dp(46f).toInt()
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = h / 2f
        trackRect.set(0f, 0f, w, h)

        // Nền rãnh mờ kính.
        trackPaint.color = Color.argb(66, 255, 255, 255)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        // Thanh fill trắng sáng kiểu Control Center.
        val fraction = ((currentValue - minValue).toFloat() / (maxValue - minValue).coerceAtLeast(1)).coerceIn(0f, 1f)
        val minFill = h
        val fillWidth = (minFill + (w - minFill) * fraction).coerceIn(minFill, w)
        fillRect.set(0f, 0f, fillWidth, h)

        if (cachedWidth != width || cachedFillWidth != fillWidth) {
            cachedWidth = width
            cachedFillWidth = fillWidth
            fillPaint.shader = LinearGradient(
                0f, 0f, fillWidth, 0f,
                Color.argb(205, 195, 202, 212),
                Color.argb(248, 245, 247, 250),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(fillRect, radius, radius, fillPaint)

        // Vẽ chữ 2 lớp clip: chữ tối trên phần sáng, chữ trắng trên phần nền tối.
        val valueText = valueFormatter(currentValue)
        textPaint.textSize = sp(13.5f)
        textPaint.getFontMetrics(fontMetrics)
        val baseline = h / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f
        val leftPad = dp(16f)
        val rightPad = dp(16f)

        // Lớp nền tối (phần chưa fill).
        canvas.save()
        canvas.clipRect(fillWidth, 0f, w, h)
        textPaint.color = Color.argb(240, 255, 255, 255)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(title, leftPad, baseline, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(valueText, w - rightPad, baseline, textPaint)
        canvas.restore()

        // Lớp trên phần fill sáng.
        canvas.save()
        canvas.clipRect(0f, 0f, fillWidth, h)
        textPaint.color = Color.argb(235, 20, 24, 32)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(title, leftPad, baseline, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(valueText, w - rightPad, baseline, textPaint)
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouchX(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateFromTouchX(event.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                updateFromTouchX(event.x)
                parent?.requestDisallowInterceptTouchEvent(false)
                onDragFinished?.invoke(currentValue)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateFromTouchX(x: Float) {
        val h = height.toFloat().coerceAtLeast(1f)
        val w = width.toFloat().coerceAtLeast(h + 1f)
        val usable = (w - h).coerceAtLeast(1f)
        val fraction = ((x - h / 2f) / usable).coerceIn(0f, 1f)
        val mapped = (minValue + fraction * (maxValue - minValue)).roundToInt().coerceIn(minValue, maxValue)
        if (mapped != currentValue) {
            currentValue = mapped
            updateAccessibility()
            invalidate()
            onValueChanged?.invoke(currentValue, true)
        }
    }

    private fun updateAccessibility() {
        contentDescription = "$title: ${valueFormatter(currentValue)}"
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
