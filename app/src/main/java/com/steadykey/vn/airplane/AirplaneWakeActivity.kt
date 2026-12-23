package com.steadykey.vn.airplane

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * Activity trong suốt tạm thời dùng các API chính thức của Android (`setShowWhenLocked`, `setTurnScreenOn`)
 * để đánh thức màn hình trong vài giây khi báo thức Hẹn giờ Chế độ máy bay kích hoạt lúc máy đang tắt/khóa,
 * cho phép [AirplaneModeAccessibilityService] mở Bảng điều khiển nhanh và bấm công tắc Chế độ máy bay.
 */
class AirplaneWakeActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val autoFinishRunnable = Runnable {
        if (!isFinishing) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = this

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout(1, 1)
        window.setGravity(Gravity.TOP or Gravity.START)

        setContentView(FrameLayout(this))
        // Tự đóng sau tối đa 12 giây làm lưới an toàn để màn hình tắt trở lại bình thường.
        handler.postDelayed(autoFinishRunnable, MAX_ALIVE_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoFinishRunnable)
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeInstance: AirplaneWakeActivity? = null

        private const val MAX_ALIVE_MS = 12_000L

        fun finishIfActive() {
            val act = activeInstance ?: return
            act.runOnUiThread {
                if (!act.isFinishing) {
                    act.finish()
                }
            }
        }
    }
}
