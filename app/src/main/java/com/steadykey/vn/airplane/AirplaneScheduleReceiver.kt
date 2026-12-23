package com.steadykey.vn.airplane

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Nhận sự kiện báo thức hẹn giờ Chế độ máy bay và tự động khôi phục lịch sau khi khởi động lại máy
 * hoặc thay đổi giờ/múi giờ (hỗ trợ Direct Boot).
 */
class AirplaneScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            AirplaneModeScheduler.ACTION_TRIGGER_ON -> {
                // Đặt lại lịch cho ngày lặp kế tiếp trước khi thực thi.
                AirplaneModeScheduler.scheduleAlarms(context)
                AirplaneModeScheduler.triggerNow(context, targetOn = true, isManualTest = false)
            }
            AirplaneModeScheduler.ACTION_TRIGGER_OFF -> {
                AirplaneModeScheduler.scheduleAlarms(context)
                AirplaneModeScheduler.triggerNow(context, targetOn = false, isManualTest = false)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                AirplaneModeScheduler.scheduleAlarms(context)
            }
        }
    }
}
