package com.steadykey.vn.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Lưới Emoji / Kaomoji thuần Canvas có cuộn quán tính mượt ([OverScroller]) và
 * cắt vùng vẽ chặt ([Canvas.clipRect]) để tuyệt đối KHÔNG bao giờ tràn đè lên
 * thanh danh mục icon phía trên hoặc thanh điều khiển phía dưới.
 *
 * Bắt chạm trực tiếp, highlight ngay lúc `ACTION_DOWN` và xuất icon ngay lúc `ACTION_UP`
 * với độ trễ cực thấp (không bị `ScrollView` nuốt hoặc trễ cú chạm).
 */
class EmojiGridCanvasView(context: Context) : View(context) {

    var onEmojiTap: ((String) -> Unit)? = null
    var onTouchFeedback: ((isLight: Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private var palette: KeyboardPalette = KeyboardPalette.from(
        com.steadykey.vn.storage.KeyboardThemeMode.HIGH_CONTRAST_DARK
    )
    private var items: List<String> = emptyList()
    private var isWideText: Boolean = false
    private var cols: Int = 7
    private var rowHeightPx: Float = dp(46f)
    private var sidePadPx: Float = dp(4f)
    private var topPadPx: Float = dp(4f)
    private var bottomPadPx: Float = dp(8f)

    private var scrollOffsetY: Float = 0f
    private var maxScrollY: Float = 0f
    private var pressedIndex: Int = -1
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastTouchY: Float = 0f
    private var isDragging: Boolean = false
    private val dragSlopPx: Float = dp(12f)

    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null

    // Pre-allocated drawing objects (zero allocations in onDraw).
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val boldTypeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val normalTypeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollbarPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cellRect = RectF()
    private val scrollbarRect = RectF()
    private val fontMetrics = Paint.FontMetrics()

    init {
        isClickable = true
        isFocusable = true
    }

    fun setData(newItems: List<String>, wideText: Boolean, resetScroll: Boolean = true) {
        items = newItems
        isWideText = wideText
        cols = if (wideText) 3 else 7
        rowHeightPx = dp(if (wideText) 44f else 46f)
        pressedIndex = -1
        if (resetScroll) {
            scroller.forceFinished(true)
            scrollOffsetY = 0f
        }
        recomputeScrollBounds()
        invalidate()
    }

    fun applyPalette(newPalette: KeyboardPalette) {
        palette = newPalette
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeScrollBounds()
    }

    private fun recomputeScrollBounds() {
        val rowCount = if (items.isEmpty()) 0 else ceil(items.size / cols.toDouble()).toInt()
        val contentHeight = topPadPx + rowCount * rowHeightPx + bottomPadPx
        maxScrollY = (contentHeight - height.toFloat()).coerceAtLeast(0f)
        scrollOffsetY = scrollOffsetY.coerceIn(0f, maxScrollY)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollOffsetY = scroller.currY.toFloat().coerceIn(0f, maxScrollY)
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || items.isEmpty()) return

        // Cắt chặt trong khung lưới để icon không bao giờ đè lên thanh tab phía trên hoặc thanh đáy.
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)

        val cellWidth = (w - sidePadPx * 2f) / cols
        val firstRow = ((scrollOffsetY - topPadPx) / rowHeightPx).toInt().coerceAtLeast(0)
        val lastRow = ((scrollOffsetY + h - topPadPx) / rowHeightPx).toInt()
        val totalRows = ceil(items.size / cols.toDouble()).toInt()
        val clampedLastRow = lastRow.coerceAtMost(totalRows - 1)

        textPaint.typeface = if (isWideText) boldTypeface else normalTypeface
        textPaint.textSize = sp(if (isWideText) 13.5f else 25f)
        textPaint.color = palette.keyText
        textPaint.getFontMetrics(fontMetrics)
        val textCenterOffset = -(fontMetrics.ascent + fontMetrics.descent) / 2f

        val highlightColor = if (palette.pressHighlightEnabled) {
            palette.keyPressedBg
        } else {
            Color.argb(72, 255, 255, 255)
        }
        highlightPaint.color = highlightColor
        val highlightCorner = dp(10f)
        val cellInset = dp(2.5f)

        for (r in firstRow..clampedLastRow) {
            val rowTop = topPadPx + r * rowHeightPx - scrollOffsetY
            val rowBottom = rowTop + rowHeightPx
            val centerY = (rowTop + rowBottom) / 2f
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (idx >= items.size) break
                val left = sidePadPx + c * cellWidth
                val right = left + cellWidth
                val centerX = (left + right) / 2f

                if (idx == pressedIndex) {
                    cellRect.set(left + cellInset, rowTop + cellInset, right - cellInset, rowBottom - cellInset)
                    canvas.drawRoundRect(cellRect, highlightCorner, highlightCorner, highlightPaint)
                }

                canvas.drawText(items[idx], centerX, centerY + textCenterOffset, textPaint)
            }
        }

        // Thanh cuộn mảnh bên phải khi danh sách dài.
        if (maxScrollY > 0f) {
            val totalContent = maxScrollY + h
            val barW = dp(3f)
            val barTrackH = (h - dp(12f)).coerceAtLeast(1f)
            val thumbH = (barTrackH * (h / totalContent)).coerceIn(dp(24f), barTrackH)
            val thumbTop = dp(6f) + (barTrackH - thumbH) * (scrollOffsetY / maxScrollY)
            scrollbarRect.set(w - barW - dp(2f), thumbTop, w - dp(2f), thumbTop + thumbH)
            scrollbarPaint.color = Color.argb(
                110,
                Color.red(palette.keyText),
                Color.green(palette.keyText),
                Color.blue(palette.keyText)
            )
            canvas.drawRoundRect(scrollbarRect, barW / 2f, barW / 2f, scrollbarPaint)
        }

        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (items.isEmpty()) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (!scroller.isFinished) scroller.abortAnimation()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }

                downX = event.x
                downY = event.y
                lastTouchY = event.y
                isDragging = false
                pressedIndex = findIndexAt(event.x, event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dyTotal = event.y - downY
                val dxTotal = event.x - downX
                if (!isDragging && (abs(dyTotal) > dragSlopPx || abs(dxTotal) > dragSlopPx)) {
                    isDragging = true
                    pressedIndex = -1
                    invalidate()
                }
                if (isDragging) {
                    val stepY = lastTouchY - event.y
                    scrollOffsetY = (scrollOffsetY + stepY).coerceIn(0f, maxScrollY)
                    lastTouchY = event.y
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                velocityTracker?.addMovement(event)
                if (!isDragging) {
                    val hitIdx = pressedIndex.takeIf { it in items.indices } ?: findIndexAt(event.x, event.y)
                    pressedIndex = -1
                    invalidate()
                    if (hitIdx in items.indices) {
                        onTouchFeedback?.invoke(false)
                        onEmojiTap?.invoke(items[hitIdx])
                    }
                } else {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vy = velocityTracker?.yVelocity ?: 0f
                    if (abs(vy) > dp(120f) && maxScrollY > 0f) {
                        scroller.fling(
                            0,
                            scrollOffsetY.toInt(),
                            0,
                            (-vy).toInt(),
                            0,
                            0,
                            0,
                            maxScrollY.toInt()
                        )
                        postInvalidateOnAnimation()
                    }
                    pressedIndex = -1
                    invalidate()
                }
                releaseVelocityTracker()
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = -1
                isDragging = false
                releaseVelocityTracker()
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findIndexAt(x: Float, y: Float): Int {
        val w = width.toFloat()
        if (w <= 0f || items.isEmpty()) return -1
        val cellWidth = (w - sidePadPx * 2f) / cols
        val contentY = y + scrollOffsetY - topPadPx
        if (contentY < 0f) return -1
        val row = (contentY / rowHeightPx).toInt()
        val col = ((x - sidePadPx) / cellWidth).toInt().coerceIn(0, cols - 1)
        val idx = row * cols + col
        return if (idx in items.indices) idx else -1
    }

    private fun releaseVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    override fun onDetachedFromWindow() {
        scroller.abortAnimation()
        releaseVelocityTracker()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
