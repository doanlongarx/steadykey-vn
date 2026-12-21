package com.steadykey.vn.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import kotlin.math.min

/**
 * View popup phóng to thuần Canvas dùng bên trong [android.widget.PopupWindow]
 * cho hàng phím đầu khi không có vùng đệm phía trên, giúp cửa sổ bàn phím
 * ôm sát phím để hiệu ứng làm mờ nền (Blur) không tạo dải mờ thừa phía trên.
 */
class KeyPopupOverlayView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var palette: KeyboardPalette = KeyboardPalette.from(
        com.steadykey.vn.storage.KeyboardThemeMode.HIGH_CONTRAST_DARK
    )

    private var previewLabel: String = ""
    private var alternates: List<String> = emptyList()
    private var selectedAltIndex: Int = 0
    private var isShowingAlts: Boolean = false
    private var popupProgress: Float = 0f
    private var isLandscapeCompact: Boolean = false

    // Pre-allocated objects: không cấp phát trong onDraw().
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val boldTypeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val normalTypeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bgRect = RectF()
    private val cellRect = RectF()
    private val ringRect = RectF()
    private val fontMetrics = Paint.FontMetrics()

    fun updatePreview(
        palette: KeyboardPalette,
        label: String,
        progress: Float,
        landscapeCompact: Boolean
    ) {
        this.palette = palette
        this.previewLabel = label
        this.popupProgress = progress.coerceIn(0f, 1f)
        this.isShowingAlts = false
        this.isLandscapeCompact = landscapeCompact
        invalidate()
    }

    fun updateAlternates(
        palette: KeyboardPalette,
        alternates: List<String>,
        selectedIndex: Int,
        landscapeCompact: Boolean
    ) {
        this.palette = palette
        this.alternates = alternates
        this.selectedAltIndex = selectedIndex.coerceIn(0, (alternates.size - 1).coerceAtLeast(0))
        this.isShowingAlts = true
        this.isLandscapeCompact = landscapeCompact
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val strokeW = dp(if (palette.isPixelStyle) 1f else 2.2f)
        val inset = strokeW / 2f
        val corner = dp(if (palette.isPixelStyle) 14f else 12f)
        bgRect.set(inset, inset, w - inset, h - inset)

        fillPaint.color = palette.popupBg
        canvas.drawRoundRect(bgRect, corner, corner, fillPaint)
        if (android.graphics.Color.alpha(palette.popupBorder) > 0) {
            strokePaint.color = palette.popupBorder
            strokePaint.strokeWidth = strokeW
            canvas.drawRoundRect(bgRect, corner, corner, strokePaint)
        }
        textPaint.typeface = if (palette.isPixelStyle) normalTypeface else boldTypeface

        if (isShowingAlts && alternates.isNotEmpty()) {
            val count = alternates.size
            val pad = dp(4f)
            val cellWidth = (w - pad * 2f) / count
            textPaint.textSize = sp(if (isLandscapeCompact) 22f else 28f)
            for (i in 0 until count) {
                val left = pad + i * cellWidth
                cellRect.set(left, pad, left + cellWidth, h - pad)
                if (i == selectedAltIndex) {
                    fillPaint.color = palette.popupAltSelectedBg
                    canvas.drawRoundRect(cellRect, dp(8f), dp(8f), fillPaint)
                    textPaint.color = palette.popupAltSelectedText
                } else {
                    textPaint.color = palette.popupText
                }
                drawCenteredText(canvas, alternates[i], cellRect)
            }
            return
        }

        if (popupProgress > 0f) {
            val ringInset = dp(6f)
            val diameter = min(bgRect.width(), bgRect.height()) - ringInset * 2f
            val rLeft = bgRect.centerX() - diameter / 2f
            val rTop = bgRect.centerY() - diameter / 2f
            ringRect.set(rLeft, rTop, rLeft + diameter, rTop + diameter)
            ringPaint.strokeWidth = dp(4f)
            ringPaint.color = palette.progressRingTrack
            canvas.drawArc(ringRect, -90f, 360f, false, ringPaint)
            ringPaint.color = palette.progressRingActive
            canvas.drawArc(ringRect, -90f, 360f * popupProgress, false, ringPaint)
        }

        textPaint.textSize = sp(if (isLandscapeCompact) 24f else 32f)
        textPaint.color = palette.popupText
        drawCenteredText(canvas, previewLabel, bgRect)
    }

    private fun drawCenteredText(canvas: Canvas, text: String, rect: RectF) {
        textPaint.getFontMetrics(fontMetrics)
        val baseline = rect.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(text, rect.centerX(), baseline, textPaint)
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
