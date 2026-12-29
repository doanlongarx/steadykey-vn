package com.steadykey.vn.airplane

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.steadykey.vn.storage.DeviceProtectedPrefs

/**
 * Dịch vụ Trợ năng chuyên biệt cho tính năng **Hẹn giờ Chế độ máy bay** trong SteadyKey VN.
 * Hỗ trợ hoạt động **cả khi máy đang mở khóa lẫn khi đang tắt/khóa màn hình**:
 *
 * - **Khi mở khóa:** Mở thẳng `ACTION_AIRPLANE_MODE_SETTINGS` → bấm công tắc → xác nhận → quay lại.
 *   (Dự phòng kéo Quick Settings sau 3.5s nếu OEM không hiển thị công tắc ở màn hình cài đặt.)
 * - **Khi tắt/khóa màn hình:** Đánh thức màn hình qua [AirplaneWakeActivity] + WakeLock →
 *   mở Bảng điều khiển nhanh (`GLOBAL_ACTION_QUICK_SETTINGS`, dự phòng vuốt góc trên phải cho EMUI/MIUI) →
 *   bấm ô Chế độ máy bay → xác nhận `AIRPLANE_MODE_ON` → thu gọn bảng và tắt Activity đánh thức.
 * - **Nếu màn hình khóa bị chính sách máy chặn Quick Settings:** Không vượt rào bảo mật; ghi rõ lý do
 *   và gửi thông báo nhắc 1 chạm.
 *
 * Quyền riêng tư: tuyệt đối không đọc màn hình hay nội dung gõ phím khi `activeRequest == null`.
 */
class AirplaneModeAccessibilityService : AccessibilityService() {

    private data class ToggleRequest(
        val targetOn: Boolean,
        val returnAfterToggle: Boolean,
        val startedAtMs: Long,
        var lockScreenMode: Boolean,
        var openedPanelOnce: Boolean = false,
        var triedRightSwipeFallback: Boolean = false,
        var usedQuickSettingsFallback: Boolean = false,
        var lastClickAtMs: Long = 0L,
        var clickAttempts: Int = 0
    )

    private val handler = Handler(Looper.getMainLooper())
    private var activeRequest: ToggleRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val startAfterWakeRunnable = Runnable {
        val req = activeRequest ?: return@Runnable
        if (AirplaneModeScheduler.isAirplaneModeOn(this) == req.targetOn) {
            completeSuccess(req)
            return@Runnable
        }
        val stillLocked = AirplaneModeScheduler.isKeyguardLocked(this)
        req.lockScreenMode = stillLocked
        if (stillLocked) {
            req.openedPanelOnce = true
            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            handler.postDelayed(pollRunnable, INITIAL_SCAN_DELAY_MS)
        } else {
            // Màn hình chỉ tắt chứ không khóa mật khẩu -> mở thẳng Cài đặt Chế độ máy bay.
            AirplaneWakeActivity.finishIfActive()
            launchSettingsOrQuickSettings(req)
            handler.postDelayed(pollRunnable, INITIAL_SCAN_DELAY_MS)
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val req = activeRequest ?: return
            val elapsed = SystemClock.uptimeMillis() - req.startedAtMs

            if (AirplaneModeScheduler.isAirplaneModeOn(this@AirplaneModeAccessibilityService) == req.targetOn) {
                completeSuccess(req)
                return
            }

            if (elapsed >= TOTAL_TIMEOUT_MS) {
                val reason = if (req.lockScreenMode) {
                    "Màn hình khóa đang chặn Bảng điều khiển hoặc yêu cầu mở khóa để đổi Chế độ máy bay. Hãy kiểm tra mục 'Truy cập Bảng điều khiển trên màn hình khóa' trong Cài đặt máy."
                } else {
                    "Không tìm thấy công tắc Chế độ máy bay tự động. Chạm thông báo để bật/tắt thủ công."
                }
                completeFailure(req, reason)
                return
            }

            if (req.lockScreenMode) {
                // Trên Huawei EMUI 12 / MIUI có bảng điều khiển tách đôi (vuốt trái = thông báo, vuốt phải = điều khiển):
                // nếu GLOBAL_ACTION_QUICK_SETTINGS sau 2.4s chưa thấy ô Chế độ máy bay thì vuốt góc trên phải.
                if (!req.triedRightSwipeFallback && elapsed >= LOCK_RIGHT_SWIPE_FALLBACK_MS && req.clickAttempts == 0) {
                    req.triedRightSwipeFallback = true
                    dispatchControlPanelSwipeFromTopRight()
                    handler.postDelayed(this, 600L)
                    return
                }
            } else {
                // Chế độ mở khóa: sau 3.5s ở Cài đặt vẫn chưa bấm được -> thử mở Quick Settings.
                if (!req.usedQuickSettingsFallback && elapsed >= QUICK_SETTINGS_FALLBACK_DELAY_MS && req.clickAttempts == 0) {
                    req.usedQuickSettingsFallback = true
                    performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                    handler.postDelayed(this, POLL_INTERVAL_MS)
                    return
                }
            }

            tryClickAirplaneToggle(req)
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        // Khi nhàn rỗi (không có lịch bật/tắt đang chạy), tắt hoàn toàn nhận sự kiện Accessibility
        // để tránh phát sinh IPC + duyệt cây View trên main thread mỗi lần gõ phím.
        setEventMonitoringEnabled(activeRequest != null)
    }

    override fun onDestroy() {
        clearRequest()
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Không giữ tác vụ nền kéo dài.
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val req = activeRequest ?: return
        if (AirplaneModeScheduler.isAirplaneModeOn(this) == req.targetOn) {
            completeSuccess(req)
            return
        }
        if (req.lockScreenMode && !req.openedPanelOnce) return
        tryClickAirplaneToggle(req)
    }

    fun requestToggle(
        targetOn: Boolean,
        returnAfterToggle: Boolean,
        wasLockedOrScreenOff: Boolean = false
    ) {
        handler.post {
            clearRequest()
            if (AirplaneModeScheduler.isAirplaneModeOn(this) == targetOn) {
                val word = if (targetOn) "BẬT" else "TẮT"
                DeviceProtectedPrefs(this).airplaneLastStatus =
                    "${AirplaneModeScheduler.currentTimeStamp()} • Chế độ máy bay đã đang $word sẵn"
                return@post
            }

            val lockedOrOff = wasLockedOrScreenOff || AirplaneModeScheduler.isDeviceLockedOrScreenOff(this)
            val req = ToggleRequest(
                targetOn = targetOn,
                returnAfterToggle = returnAfterToggle,
                startedAtMs = SystemClock.uptimeMillis(),
                lockScreenMode = lockedOrOff
            )
            activeRequest = req
            setEventMonitoringEnabled(true)

            if (lockedOrOff) {
                acquireBriefWakeLock()
                launchWakeActivity()
                handler.postDelayed(startAfterWakeRunnable, WAKE_SETTLE_DELAY_MS)
            } else {
                launchSettingsOrQuickSettings(req)
                handler.postDelayed(pollRunnable, INITIAL_SCAN_DELAY_MS)
            }
        }
    }

    private fun launchWakeActivity() {
        runCatching {
            val wakeIntent = Intent(this, AirplaneWakeActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            startActivity(wakeIntent)
        }
    }

    private fun launchSettingsOrQuickSettings(req: ToggleRequest) {
        runCatching {
            startActivity(AirplaneModeScheduler.buildAirplaneSettingsIntent(this))
        }.onFailure {
            req.usedQuickSettingsFallback = true
            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        }
    }

    private fun dispatchControlPanelSwipeFromTopRight() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(360f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(640f)
        val startX = w * 0.84f
        val startY = (h * 0.015f).coerceAtLeast(12f)
        val endY = h * 0.44f

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(startX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        runCatching {
            dispatchGesture(gesture, null, null)
        }
    }

    private fun tryClickAirplaneToggle(req: ToggleRequest) {
        val now = SystemClock.uptimeMillis()
        if (req.lastClickAtMs != 0L && now - req.lastClickAtMs < CLICK_COOLDOWN_MS) return
        if (req.clickAttempts >= MAX_CLICK_ATTEMPTS) return

        if (AirplaneModeScheduler.isAirplaneModeOn(this) == req.targetOn) {
            completeSuccess(req)
            return
        }

        val roots = collectSearchRoots()
        for (root in roots) {
            val matched = findMatchingLabelNode(root, depth = 0)
            if (matched != null) {
                if (clickSwitchForLabelNode(matched, req.targetOn)) {
                    req.lastClickAtMs = now
                    req.clickAttempts++
                    return
                }
            }
        }
    }

    private fun collectSearchRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(6)
        // Ưu tiên quét các cửa sổ hệ thống (SystemUI Quick Settings / Control Panel) trước khi đang khóa màn hình.
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (w in allWindows) {
            val r = w.root ?: continue
            if (result.none { it == r }) {
                result.add(r)
            }
        }
        rootInActiveWindow?.let { activeRoot ->
            if (result.none { it == activeRoot }) {
                result.add(0, activeRoot)
            }
        }
        return result
    }

    private fun findMatchingLabelNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > MAX_TREE_DEPTH) return null
        if (AirplaneScheduleCalculator.matchesAirplaneModeLabel(node.text) ||
            AirplaneScheduleCalculator.matchesAirplaneModeLabel(node.contentDescription)
        ) {
            return node
        }
        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            val found = findMatchingLabelNode(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    /**
     * Tìm công tắc (`Switch` / `CheckBox` / ô Quick Settings) gắn với nhãn Chế độ máy bay và bấm 1 lần.
     */
    private fun clickSwitchForLabelNode(labelNode: AccessibilityNodeInfo, targetOn: Boolean): Boolean {
        if (labelNode.isCheckable && labelNode.isClickable) {
            if (isNodeChecked(labelNode) == targetOn) return false
            return labelNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }

        var current: AccessibilityNodeInfo? = labelNode
        var fallbackClickableRow: AccessibilityNodeInfo? = if (labelNode.isClickable) labelNode else null

        for (level in 0 until 4) {
            val container = current ?: break
            val checkableChild = findCheckableNode(container, depth = 0)
            if (checkableChild != null) {
                if (isNodeChecked(checkableChild) == targetOn) {
                    return false
                }
                if (checkableChild.isClickable && checkableChild.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                val clickableParent = findNearestClickableAncestor(checkableChild) ?: fallbackClickableRow
                if (clickableParent != null && clickableParent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            if (fallbackClickableRow == null && container.isClickable) {
                fallbackClickableRow = container
            }
            current = container.parent
        }

        // Fallback cho ô Quick Settings / EMUI Control Panel không gắn isCheckable.
        return fallbackClickableRow?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    @Suppress("DEPRECATION")
    private fun isNodeChecked(node: AccessibilityNodeInfo): Boolean {
        return node.isChecked
    }

    private fun findCheckableNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 4) return null
        if (node.isCheckable) return node
        val cls = node.className?.toString().orEmpty()
        if (cls.contains("Switch", ignoreCase = true) || cls.contains("CheckBox", ignoreCase = true)) {
            return node
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            val found = findCheckableNode(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun findNearestClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur = node.parent
        var steps = 0
        while (cur != null && steps < 4) {
            if (cur.isClickable) return cur
            cur = cur.parent
            steps++
        }
        return null
    }

    private fun acquireBriefWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(PowerManager::class.java) ?: return
        runCatching {
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "SteadyKeyVN:AirplaneWake"
            )
            wl.setReferenceCounted(false)
            wl.acquire(WAKE_LOCK_TIMEOUT_MS)
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        val wl = wakeLock ?: return
        wakeLock = null
        runCatching {
            if (wl.isHeld) wl.release()
        }
    }

    private fun completeSuccess(req: ToggleRequest) {
        val wasLocked = req.lockScreenMode
        clearRequest()
        val word = if (req.targetOn) "BẬT" else "TẮT"
        val suffix = if (wasLocked) " (khi khóa màn hình)" else ""
        DeviceProtectedPrefs(this).airplaneLastStatus =
            "${AirplaneModeScheduler.currentTimeStamp()} • Đã tự động $word Chế độ máy bay$suffix"
        if (req.returnAfterToggle || wasLocked) {
            handler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)
                AirplaneWakeActivity.finishIfActive()
            }, 350L)
        } else {
            AirplaneWakeActivity.finishIfActive()
        }
    }

    private fun completeFailure(req: ToggleRequest, reason: String) {
        val wasLocked = req.lockScreenMode
        clearRequest()
        if (wasLocked) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        AirplaneWakeActivity.finishIfActive()
        DeviceProtectedPrefs(this).airplaneLastStatus =
            "${AirplaneModeScheduler.currentTimeStamp()} • $reason"
        AirplaneModeScheduler.showFallbackNotification(this, req.targetOn, reason)
    }

    private fun clearRequest() {
        activeRequest = null
        handler.removeCallbacks(startAfterWakeRunnable)
        handler.removeCallbacks(pollRunnable)
        releaseWakeLock()
        setEventMonitoringEnabled(false)
    }

    /**
     * Bật/tắt động bộ lọc sự kiện Accessibility:
     * - `enabled = false` (nhàn rỗi): `eventTypes = 0`, `flags = 0` → 0 sự kiện IPC khi gõ phím.
     * - `enabled = true` (đang bật/tắt Chế độ máy bay ~10s): mở đầy đủ cờ đọc Cài đặt & Quick Settings.
     */
    private fun setEventMonitoringEnabled(enabled: Boolean) {
        val info = runCatching { serviceInfo }.getOrNull() ?: return
        val desiredEvents = if (enabled) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        } else {
            0
        }
        val desiredFlags = if (enabled) {
            AccessibilityServiceInfo.DEFAULT or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        } else {
            0
        }
        val desiredTimeout = if (enabled) 120L else 500L
        if (info.eventTypes == desiredEvents &&
            info.flags == desiredFlags &&
            info.notificationTimeout == desiredTimeout
        ) {
            return
        }
        info.eventTypes = desiredEvents
        info.flags = desiredFlags
        info.notificationTimeout = desiredTimeout
        runCatching { serviceInfo = info }
    }

    companion object {
        @Volatile
        var activeInstance: AirplaneModeAccessibilityService? = null
            private set

        private const val WAKE_SETTLE_DELAY_MS = 700L
        private const val INITIAL_SCAN_DELAY_MS = 450L
        private const val POLL_INTERVAL_MS = 350L
        private const val CLICK_COOLDOWN_MS = 1_400L
        private const val LOCK_RIGHT_SWIPE_FALLBACK_MS = 2_600L
        private const val QUICK_SETTINGS_FALLBACK_DELAY_MS = 3_500L
        private const val TOTAL_TIMEOUT_MS = 10_500L
        private const val WAKE_LOCK_TIMEOUT_MS = 13_000L
        private const val MAX_CLICK_ATTEMPTS = 3
        private const val MAX_TREE_DEPTH = 14
    }
}
