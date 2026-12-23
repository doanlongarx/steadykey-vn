package com.steadykey.vn.airplane

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.steadykey.vn.storage.DeviceProtectedPrefs

/**
 * Dịch vụ Trợ năng chuyên biệt cho tính năng **Hẹn giờ Chế độ máy bay** trong SteadyKey VN.
 *
 * Bảo mật & quyền riêng tư:
 * - Tuyệt đối KHÔNG đọc nội dung gõ phím hay màn hình ở chế độ bình thường (`activeRequest == null`).
 * - Chỉ hoạt động trong cửa sổ tối đa 9 giây khi được lịch hẹn giờ hoặc nút "Thử ngay" kích hoạt:
 *   1. Mở màn hình Cài đặt Chế độ máy bay (`ACTION_AIRPLANE_MODE_SETTINGS`) và bấm công tắc tương ứng.
 *   2. Nếu OEM không hiện công tắc ở màn hình đó sau 3.5 giây, thử kéo Quick Settings để bấm ô Chế độ máy bay.
 *   3. Xác nhận trạng thái thực tế qua `Settings.Global.AIRPLANE_MODE_ON`, quay lại màn hình trước và kết thúc.
 *   4. Nếu không thành công, gửi thông báo 1 chạm dự phòng.
 */
class AirplaneModeAccessibilityService : AccessibilityService() {

    private data class ToggleRequest(
        val targetOn: Boolean,
        val returnAfterToggle: Boolean,
        val startedAtMs: Long,
        var usedQuickSettingsFallback: Boolean = false,
        var lastClickAtMs: Long = 0L,
        var clickAttempts: Int = 0
    )

    private val handler = Handler(Looper.getMainLooper())
    private var activeRequest: ToggleRequest? = null

    private val pollRunnable = object : Runnable {
        override fun run() {
            val req = activeRequest ?: return
            val elapsed = SystemClock.uptimeMillis() - req.startedAtMs

            // Kiểm tra đã đạt trạng thái mục tiêu chưa.
            if (AirplaneModeScheduler.isAirplaneModeOn(this@AirplaneModeAccessibilityService) == req.targetOn) {
                completeSuccess(req)
                return
            }

            if (elapsed >= TOTAL_TIMEOUT_MS) {
                completeFailure(req, "Không tìm thấy công tắc Chế độ máy bay tự động. Chạm thông báo để bật/tắt thủ công.")
                return
            }

            // Giai đoạn 2: Sau 3.5s ở Cài đặt vẫn chưa bấm được -> thử mở Quick Settings.
            if (!req.usedQuickSettingsFallback && elapsed >= QUICK_SETTINGS_FALLBACK_DELAY_MS && req.clickAttempts == 0) {
                req.usedQuickSettingsFallback = true
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                handler.postDelayed(this, POLL_INTERVAL_MS)
                return
            }

            tryClickAirplaneToggle(req)
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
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
        tryClickAirplaneToggle(req)
    }

    fun requestToggle(targetOn: Boolean, returnAfterToggle: Boolean) {
        handler.post {
            clearRequest()
            if (AirplaneModeScheduler.isAirplaneModeOn(this) == targetOn) {
                val word = if (targetOn) "BẬT" else "TẮT"
                DeviceProtectedPrefs(this).airplaneLastStatus =
                    "${AirplaneModeScheduler.currentTimeStamp()} • Chế độ máy bay đã đang $word sẵn"
                return@post
            }

            val req = ToggleRequest(
                targetOn = targetOn,
                returnAfterToggle = returnAfterToggle,
                startedAtMs = SystemClock.uptimeMillis()
            )
            activeRequest = req

            // Giai đoạn 1: Mở thẳng màn hình Cài đặt Chế độ máy bay.
            runCatching {
                startActivity(AirplaneModeScheduler.buildAirplaneSettingsIntent(this))
            }.onFailure {
                req.usedQuickSettingsFallback = true
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            }

            handler.postDelayed(pollRunnable, INITIAL_SCAN_DELAY_MS)
        }
    }

    private fun tryClickAirplaneToggle(req: ToggleRequest) {
        val now = SystemClock.uptimeMillis()
        // Chống bấm đúp: chờ ít nhất 1.2s sau mỗi lần bấm để hệ thống kịp cập nhật AIRPLANE_MODE_ON.
        if (req.lastClickAtMs != 0L && now - req.lastClickAtMs < CLICK_COOLDOWN_MS) return
        if (req.clickAttempts >= MAX_CLICK_ATTEMPTS) return

        // Kiểm tra lại trạng thái hệ thống ngay trước khi bấm.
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
        val result = ArrayList<AccessibilityNodeInfo>(4)
        rootInActiveWindow?.let { result.add(it) }
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (w in allWindows) {
            val r = w.root ?: continue
            if (result.none { it == r }) {
                result.add(r)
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
        // Trường hợp Quick Settings tile: chính node khớp nhãn vừa clickable vừa checkable (hoặc là nút).
        if (labelNode.isCheckable && labelNode.isClickable) {
            if (labelNode.isChecked == targetOn) return false
            return labelNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }

        // Duyệt ngược lên tối đa 3 cấp cha để tìm dòng cài đặt (Preference row) chứa công tắc.
        var current: AccessibilityNodeInfo? = labelNode
        var fallbackClickableRow: AccessibilityNodeInfo? = if (labelNode.isClickable) labelNode else null

        for (level in 0 until 4) {
            val container = current ?: break
            val checkableChild = findCheckableNode(container, depth = 0)
            if (checkableChild != null) {
                if (checkableChild.isChecked == targetOn) {
                    return false
                }
                if (checkableChild.isClickable && checkableChild.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                // Trên EMUI/AOSP nhiều dòng Settings đặt clickable ở dòng cha thay vì ở widget Switch.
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

        // Fallback cho ô Quick Settings không đánh dấu isCheckable chuẩn.
        return fallbackClickableRow?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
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

    private fun completeSuccess(req: ToggleRequest) {
        clearRequest()
        val word = if (req.targetOn) "BẬT" else "TẮT"
        DeviceProtectedPrefs(this).airplaneLastStatus =
            "${AirplaneModeScheduler.currentTimeStamp()} • Đã tự động $word Chế độ máy bay"
        if (req.returnAfterToggle) {
            handler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)
            }, 350L)
        }
    }

    private fun completeFailure(req: ToggleRequest, reason: String) {
        clearRequest()
        DeviceProtectedPrefs(this).airplaneLastStatus =
            "${AirplaneModeScheduler.currentTimeStamp()} • $reason"
        AirplaneModeScheduler.showFallbackNotification(this, req.targetOn, reason)
    }

    private fun clearRequest() {
        activeRequest = null
        handler.removeCallbacks(pollRunnable)
    }

    companion object {
        @Volatile
        var activeInstance: AirplaneModeAccessibilityService? = null
            private set

        private const val INITIAL_SCAN_DELAY_MS = 450L
        private const val POLL_INTERVAL_MS = 350L
        private const val CLICK_COOLDOWN_MS = 1_200L
        private const val QUICK_SETTINGS_FALLBACK_DELAY_MS = 3_500L
        private const val TOTAL_TIMEOUT_MS = 9_000L
        private const val MAX_CLICK_ATTEMPTS = 3
        private const val MAX_TREE_DEPTH = 14
    }
}
