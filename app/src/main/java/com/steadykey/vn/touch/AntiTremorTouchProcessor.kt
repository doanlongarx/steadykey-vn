package com.steadykey.vn.touch

/**
 * Cơ chế nhận phím dành riêng cho chế độ Parkinson (LARGE):
 * - [RELEASE_TO_REGISTER]: Nhả tay mới nhận phím (mặc định).
 * - [DWELL]: Giữ đủ thời gian Dwell sẽ khóa phím (Lock-on-Press) và xuất ký tự ngay.
 */
enum class TouchRegistrationMode(val prefValue: String, val displayLabel: String) {
    RELEASE_TO_REGISTER("release", "Nhấc tay (mặc định)"),
    DWELL("dwell", "Giữ phím (Dwell)");

    companion object {
        fun fromPrefValue(value: String?): TouchRegistrationMode {
            return entries.firstOrNull { it.prefValue == value } ?: RELEASE_TO_REGISTER
        }
    }
}

/**
 * Mô tả tối giản của 1 phím cho bộ xử lý chống run (thuần Kotlin, không phụ thuộc Android SDK).
 */
data class TouchTarget(
    val id: Int,
    val code: String,
    val supportsDwell: Boolean = true
)

/**
 * Kết quả trả về từ [AntiTremorTouchProcessor] sau mỗi sự kiện chạm hoặc tick thời gian.
 */
sealed interface TouchDecision {
    /** Bỏ qua sự kiện (ngón phụ / lòng bàn tay / đã bị debounce). */
    data object Ignored : TouchDecision

    /** Đang giữ phím; [dwellProgress] nằm trong [0f, 1f], [locked] = true nếu Dwell đã xuất ký tự. */
    data class Active(
        val target: TouchTarget?,
        val dwellProgress: Float,
        val locked: Boolean
    ) : TouchDecision

    /** Đủ thời gian Dwell: khóa phím và xuất ký tự 1 lần duy nhất. */
    data class DwellLocked(val target: TouchTarget) : TouchDecision

    /** Chặn chạm lặp ngoài ý muốn trên CÙNG phím trong khoảng debounce tính từ lúc nhấc tay. */
    data class Debounced(val target: TouchTarget, val sinceReleaseMs: Long) : TouchDecision

    /** Nhả tay ở chế độ Release-to-Register: xuất phím thắng cuộc theo Centroid Averaging. */
    data class Commit(val target: TouchTarget) : TouchDecision

    /** Hủy chạm quá ngắn kiểu giật cơ phản xạ (myoclonus spike) khi bật Hold-to-Activate. */
    data class RejectedShortTap(val target: TouchTarget, val durationMs: Long) : TouchDecision

    /** Hủy chạm (ACTION_CANCEL): không xuất thêm ký tự. */
    data object Cancelled : TouchDecision

    /** Nhả tay sau khi đã Dwell-lock, bị debounce, hoặc ngoài mọi phím: không xuất thêm ký tự. */
    data object ReleasedWithoutCommit : TouchDecision
}

/**
 * Bộ lọc chống run (GĐ2) thuần Kotlin dành riêng cho chế độ Parkinson:
 * - Multi-touch / Palm rejection: chỉ theo dõi [activePointerId] đầu tiên đang hoạt động.
 * - Centroid Averaging: tính tâm chạm trung bình suốt lần chạm và loại bỏ nhiễu lúc nhấc tay.
 * - Release-to-Register (mặc định) và Dwell (tùy chọn) với Lock-on-Press không chồng chéo.
 * - Debounce tính từ lúc NHẤC TAY (ACTION_UP) đến lần chạm tiếp theo (ACTION_DOWN),
 *   chỉ chặn lặp trên CÙNG phím để tương thích gõ đúp Telex (dd, aa, ee, oo).
 */
class AntiTremorTouchProcessor(
    var mode: TouchRegistrationMode = TouchRegistrationMode.RELEASE_TO_REGISTER,
    var dwellTimeMs: Int = DEFAULT_DWELL_MS,
    var debounceMs: Int = DEFAULT_DEBOUNCE_MS,
    var minTouchDurationMs: Int = DEFAULT_MIN_TOUCH_DURATION_MS,
    var stickyDwellGraceMs: Long = DEFAULT_STICKY_DWELL_GRACE_MS
) {
    private var activePointerId: Int = INVALID_POINTER_ID
    private var isTouchDebounced: Boolean = false
    private var isDwellLocked: Boolean = false
    private var lockedTarget: TouchTarget? = null
    private var lastResolvedTarget: TouchTarget? = null
    private var downTimeMs: Long = 0L
    private var gestureStartTimeMs: Long = 0L
    private var offTargetSinceMs: Long = NO_OFF_TARGET_MS

    private var lastCommittedKeyNormalized: String? = null
    private var lastReleaseTimeMs: Long = NEVER_RELEASED_MS

    // Bộ đệm vòng cố định lưu mẫu chạm (không cấp phát object trong đường dẫn cảm ứng).
    private val sampleX = FloatArray(MAX_SAMPLES)
    private val sampleY = FloatArray(MAX_SAMPLES)
    private val sampleTime = LongArray(MAX_SAMPLES)
    private var sampleCount: Int = 0
    private var sampleStart: Int = 0

    val hasActivePointer: Boolean
        get() = activePointerId != INVALID_POINTER_ID

    val isLocked: Boolean
        get() = isDwellLocked

    val currentTarget: TouchTarget?
        get() = if (isDwellLocked) lockedTarget else lastResolvedTarget

    fun resetAll() {
        clearGestureState()
        lastCommittedKeyNormalized = null
        lastReleaseTimeMs = NEVER_RELEASED_MS
    }

    fun onPointerDown(
        pointerId: Int,
        x: Float,
        y: Float,
        timeMs: Long,
        resolver: (Float, Float) -> TouchTarget?
    ): TouchDecision {
        // Multi-touch / Palm rejection: bỏ qua mọi pointer khác khi đã có pointer đầu tiên.
        if (activePointerId != INVALID_POINTER_ID) {
            return TouchDecision.Ignored
        }

        clearGestureState()
        activePointerId = pointerId
        downTimeMs = timeMs
        gestureStartTimeMs = timeMs
        offTargetSinceMs = NO_OFF_TARGET_MS
        recordSample(x, y, timeMs)

        val hit = resolver(x, y)
        if (hit != null && isSameKeyDebounced(hit, timeMs)) {
            isTouchDebounced = true
            lastResolvedTarget = hit
            return TouchDecision.Debounced(hit, timeMs - lastReleaseTimeMs)
        }

        lastResolvedTarget = hit
        return TouchDecision.Active(target = hit, dwellProgress = 0f, locked = false)
    }

    fun onPointerMove(
        pointerId: Int,
        x: Float,
        y: Float,
        timeMs: Long,
        resolver: (Float, Float) -> TouchTarget?
    ): TouchDecision {
        if (pointerId != activePointerId) {
            return TouchDecision.Ignored
        }
        if (isTouchDebounced) {
            return TouchDecision.Ignored
        }
        if (isDwellLocked) {
            // Lock-on-Press: dù người dùng trượt tay sang mép phím khác cũng không đổi phím.
            return TouchDecision.Active(target = lockedTarget, dwellProgress = 1f, locked = true)
        }

        recordSample(x, y, timeMs)
        val centroidTarget = resolveCentroidTarget(trimLiftOffTail = false, resolver = resolver)
        val prevTarget = lastResolvedTarget

        // Sticky Dwell (chống reset vòng xoay khi rung mép biên độ lớn của MSA/Parkinson-plus):
        // Nếu đang Dwell trên 1 phím mà ngón tay thoáng lệch khỏi phím trong < stickyDwellGraceMs,
        // giữ nguyên phím và KHÔNG reset đồng hồ Dwell.
        val effectiveTarget: TouchTarget? = if (
            mode == TouchRegistrationMode.DWELL &&
            prevTarget != null &&
            prevTarget.supportsDwell &&
            centroidTarget?.id != prevTarget.id &&
            stickyDwellGraceMs > 0L
        ) {
            if (offTargetSinceMs == NO_OFF_TARGET_MS) {
                offTargetSinceMs = timeMs
            }
            if (timeMs - offTargetSinceMs < stickyDwellGraceMs) {
                prevTarget
            } else {
                offTargetSinceMs = NO_OFF_TARGET_MS
                downTimeMs = timeMs
                lastResolvedTarget = centroidTarget
                centroidTarget
            }
        } else {
            offTargetSinceMs = NO_OFF_TARGET_MS
            if (centroidTarget?.id != prevTarget?.id) {
                downTimeMs = timeMs
                lastResolvedTarget = centroidTarget
            }
            centroidTarget
        }

        if (mode == TouchRegistrationMode.DWELL && effectiveTarget != null && effectiveTarget.supportsDwell) {
            val progress = computeDwellProgress(timeMs)
            if (progress >= 1f) {
                isDwellLocked = true
                lockedTarget = effectiveTarget
                return TouchDecision.DwellLocked(effectiveTarget)
            }
            return TouchDecision.Active(target = effectiveTarget, dwellProgress = progress, locked = false)
        }

        return TouchDecision.Active(target = effectiveTarget, dwellProgress = 0f, locked = false)
    }

    /**
     * Gọi định kỳ theo khung hình (chế độ Dwell) để cập nhật vòng tròn tiến trình và tự khóa phím
     * ngay cả khi ngón tay giữ hoàn toàn đứng yên (không phát sinh sự kiện MOVE).
     */
    fun onTick(
        timeMs: Long,
        resolver: (Float, Float) -> TouchTarget?
    ): TouchDecision {
        if (activePointerId == INVALID_POINTER_ID || isTouchDebounced || isDwellLocked) {
            return TouchDecision.Ignored
        }
        if (mode != TouchRegistrationMode.DWELL) {
            return TouchDecision.Ignored
        }

        val target = if (
            offTargetSinceMs != NO_OFF_TARGET_MS &&
            lastResolvedTarget != null &&
            timeMs - offTargetSinceMs < stickyDwellGraceMs
        ) {
            lastResolvedTarget
        } else {
            resolveCentroidTarget(trimLiftOffTail = false, resolver = resolver) ?: lastResolvedTarget
        } ?: return TouchDecision.Active(target = null, dwellProgress = 0f, locked = false)
        if (!target.supportsDwell) {
            return TouchDecision.Active(target = target, dwellProgress = 0f, locked = false)
        }

        lastResolvedTarget = target
        val progress = computeDwellProgress(timeMs)
        return if (progress >= 1f) {
            isDwellLocked = true
            lockedTarget = target
            TouchDecision.DwellLocked(target)
        } else {
            TouchDecision.Active(target = target, dwellProgress = progress, locked = false)
        }
    }

    fun onPointerUp(
        pointerId: Int,
        x: Float,
        y: Float,
        timeMs: Long,
        resolver: (Float, Float) -> TouchTarget?
    ): TouchDecision {
        if (pointerId != activePointerId) {
            return TouchDecision.Ignored
        }

        if (isTouchDebounced) {
            clearGestureState()
            return TouchDecision.ReleasedWithoutCommit
        }

        if (isDwellLocked) {
            val committed = lockedTarget
            if (committed != null) {
                lastCommittedKeyNormalized = normalizeKeyCode(committed.code)
                lastReleaseTimeMs = timeMs
            }
            clearGestureState()
            return TouchDecision.ReleasedWithoutCommit
        }

        // Lưu mẫu cuối rồi cắt bỏ nhiễu lúc nhấc tay để tìm phím thắng cuộc ổn định nhất.
        recordSample(x, y, timeMs)
        val winner = resolveCentroidTarget(trimLiftOffTail = true, resolver = resolver) ?: lastResolvedTarget
        val canCommitFromDwellFallback = mode == TouchRegistrationMode.DWELL &&
            winner != null && !winner.supportsDwell

        val shouldCommit = winner != null && (mode == TouchRegistrationMode.RELEASE_TO_REGISTER || canCommitFromDwellFallback)
        if (shouldCommit) {
            val minHold = minTouchDurationMs.coerceIn(MIN_TOUCH_DURATION_MS, MAX_TOUCH_DURATION_MS)
            val touchDuration = (timeMs - gestureStartTimeMs).coerceAtLeast(0L)
            if (mode == TouchRegistrationMode.RELEASE_TO_REGISTER && minHold > 0 && touchDuration < minHold.toLong()) {
                clearGestureState()
                return TouchDecision.RejectedShortTap(winner, touchDuration)
            }
            lastCommittedKeyNormalized = normalizeKeyCode(winner.code)
            lastReleaseTimeMs = timeMs
            clearGestureState()
            return TouchDecision.Commit(winner)
        }

        clearGestureState()
        return TouchDecision.ReleasedWithoutCommit
    }

    fun onCancel(timeMs: Long): TouchDecision {
        if (activePointerId == INVALID_POINTER_ID) {
            return TouchDecision.Ignored
        }
        if (isDwellLocked) {
            val committed = lockedTarget
            if (committed != null) {
                lastCommittedKeyNormalized = normalizeKeyCode(committed.code)
                lastReleaseTimeMs = timeMs
            }
        }
        clearGestureState()
        return TouchDecision.Cancelled
    }

    private fun isSameKeyDebounced(target: TouchTarget, nowMs: Long): Boolean {
        val deb = debounceMs.coerceIn(MIN_DEBOUNCE_MS, MAX_DEBOUNCE_MS)
        if (deb <= 0) return false
        val prevKey = lastCommittedKeyNormalized ?: return false
        if (lastReleaseTimeMs == NEVER_RELEASED_MS) return false
        val elapsed = nowMs - lastReleaseTimeMs
        return elapsed in 0L until deb.toLong() && normalizeKeyCode(target.code) == prevKey
    }

    private fun computeDwellProgress(nowMs: Long): Float {
        val targetMs = dwellTimeMs.coerceIn(MIN_DWELL_MS, MAX_DWELL_MS).toFloat()
        val elapsed = (nowMs - downTimeMs).coerceAtLeast(0L).toFloat()
        return (elapsed / targetMs).coerceIn(0f, 1f)
    }

    private fun recordSample(x: Float, y: Float, timeMs: Long) {
        if (sampleCount < MAX_SAMPLES) {
            val idx = (sampleStart + sampleCount) % MAX_SAMPLES
            sampleX[idx] = x
            sampleY[idx] = y
            sampleTime[idx] = timeMs
            sampleCount++
        } else {
            // Đè lên mẫu cũ nhất khi vượt sức chứa bộ đệm vòng.
            sampleX[sampleStart] = x
            sampleY[sampleStart] = y
            sampleTime[sampleStart] = timeMs
            sampleStart = (sampleStart + 1) % MAX_SAMPLES
        }
    }

    private fun resolveCentroidTarget(
        trimLiftOffTail: Boolean,
        resolver: (Float, Float) -> TouchTarget?
    ): TouchTarget? {
        if (sampleCount == 0) return null

        val lastIdx = (sampleStart + sampleCount - 1) % MAX_SAMPLES
        val lastTime = sampleTime[lastIdx]

        // Khi nhả tay: loại bỏ nhiễu trượt ở cuối lần chạm (~35ms cuối hoặc tối đa 25% số mẫu nếu có >= 4 mẫu).
        var usedCount = sampleCount
        if (trimLiftOffTail && sampleCount >= 4) {
            val minKeep = (sampleCount * 3 + 3) / 4 // giữ tối thiểu ~75% mẫu ổn định
            while (usedCount > minKeep) {
                val idx = (sampleStart + usedCount - 1) % MAX_SAMPLES
                if (lastTime - sampleTime[idx] <= LIFT_OFF_NOISE_WINDOW_MS) {
                    usedCount--
                } else {
                    break
                }
            }
            if (usedCount == sampleCount) {
                // Luôn bỏ ít nhất 1 mẫu cuối cùng nếu có >= 4 mẫu để chống rung bật ngón lúc nhấc tay.
                usedCount = sampleCount - 1
            }
        }

        var sumX = 0.0
        var sumY = 0.0
        for (i in 0 until usedCount) {
            val idx = (sampleStart + i) % MAX_SAMPLES
            sumX += sampleX[idx].toDouble()
            sumY += sampleY[idx].toDouble()
        }
        val cx = (sumX / usedCount).toFloat()
        val cy = (sumY / usedCount).toFloat()
        return resolver(cx, cy)
    }

    private fun clearGestureState() {
        activePointerId = INVALID_POINTER_ID
        isTouchDebounced = false
        isDwellLocked = false
        lockedTarget = null
        lastResolvedTarget = null
        downTimeMs = 0L
        gestureStartTimeMs = 0L
        offTargetSinceMs = NO_OFF_TARGET_MS
        sampleCount = 0
        sampleStart = 0
    }

    private fun normalizeKeyCode(code: String): String {
        return code.lowercase()
    }

    companion object {
        const val INVALID_POINTER_ID = -1
        private const val NEVER_RELEASED_MS = Long.MIN_VALUE
        private const val NO_OFF_TARGET_MS = Long.MIN_VALUE
        private const val MAX_SAMPLES = 64
        private const val LIFT_OFF_NOISE_WINDOW_MS = 40L

        const val MIN_DEBOUNCE_MS = 0
        const val MAX_DEBOUNCE_MS = 600
        const val DEBOUNCE_STEP_MS = 25
        const val DEFAULT_DEBOUNCE_MS = 125

        const val MIN_DWELL_MS = 200
        const val MAX_DWELL_MS = 1200
        const val DWELL_STEP_MS = 50
        const val DEFAULT_DWELL_MS = 450

        const val MIN_TOUCH_DURATION_MS = 0
        const val MAX_TOUCH_DURATION_MS = 200
        const val TOUCH_DURATION_STEP_MS = 10
        const val DEFAULT_MIN_TOUCH_DURATION_MS = 0

        const val DEFAULT_STICKY_DWELL_GRACE_MS = 180L
    }
}
