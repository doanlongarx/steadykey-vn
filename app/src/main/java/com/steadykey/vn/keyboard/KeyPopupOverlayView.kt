package com.steadykey.vn.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import com.steadykey.vn.storage.KeyboardThemeMode
import kotlin.math.min

/**
 * View popup phóng to thuần Canvas dạng dải ngang toàn chiều rộng (zero-IPC strip)
 * nằm cố định phía trên hàng phím đầu trong 1 [android.widget.PopupWindow] tái sử dụng.
 *
 * Nhờ không gọi `showAtLocation` / `dismiss` / `update` giữa các lần gõ phím,
 * hiệu ứng popup ở chế độ thường & Pixel đạt tốc độ phản hồi ~1 khung hình như Google Pixel.
 */
class KeyPopupOverlayView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var palette: KeyboardPalette = KeyboardPalette.from(KeyboardThemeMode.HIGH_CONTRAST_DARK)

    private var hasPopup: Boolean = false
    private var popupLeft: Float = 0f
    private var popupTop: Float = 0f
    private var popupWidth: Float = 0f
    private var popupHeight: Float = 0f
    private var popupScale: Float = 1f

    private var previewLabel: String = ""
    private var alternates: List<String> = emptyList()
    private var selectedAltIndex: Int = 0
    private var isShowingAlts: Boolean = false
    private var popupProgress: Float = 0f
    private var isLandscapeCompact: Boolean = false
    private var useLabanStyle: Boolean = false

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

    fun updateStripPreview(
        left: Float,
        bottom: Float,
        width: Float,
        height: Float,
        palette: KeyboardPalette,
        label: String,
        progress: Float,
        landscapeCompact: Boolean,
        scale: Float = 1f,
        labanStyle: Boolean = false
    ) {
        this.hasPopup = true
        this.popupLeft = left
        this.popupWidth = width
        this.popupHeight = height
        this.popupTop = bottom - height
        this.popupScale = scale.coerceIn(0.7f, 1.05f)
        this.palette = palette
        this.previewLabel = label
        this.popupProgress = progress.coerceIn(0f, 1f)
        this.isShowingAlts = false
        this.isLandscapeCompact = landscapeCompact
        this.useLabanStyle = labanStyle
        invalidate()
    }

    fun updateStripAlternates(
        left: Float,
        bottom: Float,
        width: Float,
        height: Float,
        palette: KeyboardPalette,
        alternates: List<String>,
        selectedIndex: Int,
        landscapeCompact: Boolean
    ) {
        this.hasPopup = true
        this.popupLeft = left
        this.popupWidth = width
        this.popupHeight = height
        this.popupTop = bottom - height
        this.popupScale = 1f
        this.palette = palette
        this.alternates = alternates
        this.selectedAltIndex = selectedIndex.coerceIn(0, (alternates.size - 1).coerceAtLeast(0))
        this.isShowingAlts = true
        this.isLandscapeCompact = landscapeCompact
        this.useLabanStyle = false
        invalidate()
    }

    fun clearStrip() {
        if (hasPopup) {
            hasPopup = false
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasPopup || popupWidth <= 0f || popupHeight <= 0f) return

        val strokeW = dp(if (palette.isPixelStyle) 1f else 2.2f)
        val inset = strokeW / 2f
        // Ở chế độ thường kiểu Laban: popup gọn gàng màu đen nhám như video (khi không trong suốt).
        val bgColor = if (useLabanStyle) Color.parseColor("#0D0D0F") else palette.popupBg
        val corner = dp(if (useLabanStyle) 6f else if (palette.isPixelStyle) 14f else 12f)
        bgRect.set(
            popupLeft + inset,
            popupTop + inset,
            popupLeft + popupWidth - inset,
            popupTop + popupHeight - inset
        )

        val needScale = popupScale < 0.999f
        if (needScale) {
            canvas.save()
            canvas.scale(popupScale, popupScale, bgRect.centerX(), bgRect.bottom)
        }

        fillPaint.color = bgColor
        canvas.drawRoundRect(bgRect, corner, corner, fillPaint)
        if (useLabanStyle) {
            strokePaint.color = Color.argb(60, 255, 255, 255)
            strokePaint.strokeWidth = dp(0.8f)
            canvas.drawRoundRect(bgRect, corner, corner, strokePaint)
        } else if (Color.alpha(palette.popupBorder) > 0) {
            strokePaint.color = palette.popupBorder
            strokePaint.strokeWidth = strokeW
            canvas.drawRoundRect(bgRect, corner, corner, strokePaint)
        }
        textPaint.typeface = if (palette.isPixelStyle || useLabanStyle) normalTypeface else boldTypeface

        if (isShowingAlts && alternates.isNotEmpty()) {
            val count = alternates.size
            val pad = dp(4f)
            val cellWidth = (bgRect.width() - pad * 2f) / count
            textPaint.textSize = sp(if (isLandscapeCompact) 22f else 28f)
            for (i in 0 until count) {
                val left = bgRect.left + pad + i * cellWidth
                cellRect.set(left, bgRect.top + pad, left + cellWidth, bgRect.bottom - pad)
                if (i == selectedAltIndex) {
                    fillPaint.color = palette.popupAltSelectedBg
                    canvas.drawRoundRect(cellRect, dp(8f), dp(8f), fillPaint)
                    textPaint.color = palette.popupAltSelectedText
                } else {
                    textPaint.color = palette.popupText
                }
                drawCenteredText(canvas, alternates[i], cellRect)
            }
        } else {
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

            val baseSize = if (isLandscapeCompact) 24f else 32f
            val adjustedSize = when {
                previewLabel.length >= 4 -> baseSize * 0.56f
                previewLabel.length >= 2 -> baseSize * 0.66f
                else -> baseSize
            }
            textPaint.textSize = sp(adjustedSize)
            textPaint.color = palette.popupText
            drawCenteredText(canvas, previewLabel, bgRect)
        }

        if (needScale) {
            canvas.restore()
        }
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
