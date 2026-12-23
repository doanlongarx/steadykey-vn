package com.steadykey.vn.airplane

import android.Manifest
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.steadykey.vn.R
import com.steadykey.vn.storage.DeviceProtectedPrefs
import com.steadykey.vn.ui.SetupActivity
import java.util.Calendar
import java.util.Locale

/**
 * Điều phối lịch hẹn giờ tự động bật/tắt Chế độ máy bay:
 * - Đặt lịch chính xác qua [AlarmManager] (tương thích Direct Boot và Doze mode).
 * - Khi đến giờ:
 *   + Nếu máy đang mở khóa và Dịch vụ Trợ năng [AirplaneModeAccessibilityService] đã bật -> tự động bấm công tắc.
 *   + Nếu máy đang khóa màn hình hoặc chưa bật Trợ năng -> gửi thông báo ưu tiên 1 chạm mở thẳng Cài đặt Chế độ máy bay.
 */
object AirplaneModeScheduler {

    const val ACTION_TRIGGER_ON = "com.steadykey.vn.action.AIRPLANE_TRIGGER_ON"
    const val ACTION_TRIGGER_OFF = "com.steadykey.vn.action.AIRPLANE_TRIGGER_OFF"

    private const val REQ_CODE_ON = 4101
    private const val REQ_CODE_OFF = 4102
    private const val REQ_CODE_OPEN_SETTINGS = 4103
    private const val REQ_CODE_SHOW_SETUP = 4104
    private const val REQ_CODE_DELAYED_TEST = 4105

    private const val CHANNEL_ID = "airplane_schedule_channel"
    private const val NOTIFICATION_ID = 4201

    fun isAirplaneModeOn(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, AirplaneModeAccessibilityService::class.java)
        val enabledList = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
        }.getOrDefault("")
        if (enabledList.isBlank()) return false
        return enabledList.split(':').any { entry ->
            val parsed = ComponentName.unflattenFromString(entry.trim())
            parsed == expected || entry.trim().equals(expected.flattenToShortString(), ignoreCase = true)
        }
    }

    fun isKeyguardLocked(context: Context): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java)
        return km?.isKeyguardLocked == true
    }

    fun isDeviceLockedOrScreenOff(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val locked = isKeyguardLocked(context)
        val screenOff = pm != null && !pm.isInteractive
        return locked || screenOff
    }

    fun buildAirplaneSettingsIntent(context: Context): Intent {
        val primary = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        if (primary.resolveActivity(context.packageManager) != null) {
            return primary
        }
        val wireless = Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        if (wireless.resolveActivity(context.packageManager) != null) {
            return wireless
        }
        return Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Đồng bộ lại toàn bộ lịch bật/tắt với [AlarmManager] dựa trên cấu hình trong [DeviceProtectedPrefs].
     */
    fun scheduleAlarms(context: Context) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(AlarmManager::class.java) ?: return
        val prefs = DeviceProtectedPrefs(appContext)

        val onPi = createAlarmPendingIntent(appContext, ACTION_TRIGGER_ON, REQ_CODE_ON)
        val offPi = createAlarmPendingIntent(appContext, ACTION_TRIGGER_OFF, REQ_CODE_OFF)
        am.cancel(onPi)
        am.cancel(offPi)

        if (!prefs.airplaneScheduleEnabled) return
        val daysMask = prefs.airplaneDaysMask
        if (daysMask == 0) return

        val now = System.currentTimeMillis()
        val nextOn = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = now,
            hour = prefs.airplaneOnHour,
            minute = prefs.airplaneOnMinute,
            daysMask = daysMask
        )
        val nextOff = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = now,
            hour = prefs.airplaneOffHour,
            minute = prefs.airplaneOffMinute,
            daysMask = daysMask
        )

        if (nextOn != null) {
            setSingleAlarm(appContext, am, nextOn, onPi)
        }
        if (nextOff != null && !AirplaneScheduleCalculator.isSameTime(
                prefs.airplaneOnHour, prefs.airplaneOnMinute,
                prefs.airplaneOffHour, prefs.airplaneOffMinute
            )
        ) {
            setSingleAlarm(appContext, am, nextOff, offPi)
        }
    }

    /**
     * Đặt 1 báo thức thử nghiệm sau [delaySeconds] giây (dùng để kiểm tra tự động bật/tắt
     * ngay sau khi người dùng bấm khóa màn hình).
     */
    fun scheduleDelayedTest(context: Context, targetOn: Boolean, delaySeconds: Int = 6) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(AlarmManager::class.java) ?: return
        val action = if (targetOn) ACTION_TRIGGER_ON else ACTION_TRIGGER_OFF
        val intent = Intent(appContext, AirplaneScheduleReceiver::class.java).apply {
            this.action = action
        }
        val pi = PendingIntent.getBroadcast(
            appContext,
            REQ_CODE_DELAYED_TEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + delaySeconds.coerceIn(3, 30) * 1000L
        setSingleAlarm(appContext, am, triggerAt, pi)
    }

    private fun setSingleAlarm(
        context: Context,
        am: AlarmManager,
        triggerAtMillis: Long,
        pi: PendingIntent
    ) {
        val canExact = canScheduleExactAlarms(context)
        runCatching {
            if (canExact) {
                // Dùng setAlarmClock để đảm bảo đánh thức CPU đúng từng phút ngay cả trong Deep Doze / EMUI ban đêm.
                val showIntent = PendingIntent.getActivity(
                    context,
                    REQ_CODE_SHOW_SETUP,
                    Intent(context, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }.onFailure {
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    private fun createAlarmPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, AirplaneScheduleReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Thực thi bật hoặc tắt Chế độ máy bay ngay lập tức (gọi từ báo thức đến giờ hoặc nút "Thử ngay").
     */
    fun triggerNow(context: Context, targetOn: Boolean, isManualTest: Boolean = false) {
        val appContext = context.applicationContext
        val prefs = DeviceProtectedPrefs(appContext)
        val actionWord = if (targetOn) "BẬT" else "TẮT"
        val stamp = currentTimeStamp()

        if (isAirplaneModeOn(appContext) == targetOn) {
            prefs.airplaneLastStatus = "$stamp • Chế độ máy bay đã đang $actionWord sẵn"
            return
        }

        val service = AirplaneModeAccessibilityService.activeInstance
        if (service != null) {
            val lockedOrOff = !isManualTest && isDeviceLockedOrScreenOff(appContext)
            val modeNote = if (lockedOrOff) " (khi khóa màn hình)" else ""
            prefs.airplaneLastStatus = "$stamp • Đang tự động $actionWord Chế độ máy bay$modeNote..."
            service.requestToggle(
                targetOn = targetOn,
                returnAfterToggle = true,
                wasLockedOrScreenOff = lockedOrOff
            )
            return
        }

        val reason = if (isAccessibilityServiceEnabled(appContext)) {
            "Dịch vụ Trợ năng chưa kết nối. Chạm để mở nhanh Cài đặt $actionWord Chế độ máy bay."
        } else {
            "Chưa bật Trợ năng SteadyKey VN. Chạm để mở Cài đặt và $actionWord Chế độ máy bay."
        }
        prefs.airplaneLastStatus = "$stamp • $reason"
        showFallbackNotification(appContext, targetOn, reason)
    }

    fun showFallbackNotification(context: Context, targetOn: Boolean, reason: String) {
        val appContext = context.applicationContext
        if (!hasNotificationPermission(appContext)) return
        val nm = appContext.getSystemService(NotificationManager::class.java) ?: return

        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.airplane_notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = appContext.getString(R.string.airplane_notif_channel_desc)
        }
        nm.createNotificationChannel(channel)

        val settingsIntent = buildAirplaneSettingsIntent(appContext)
        val openPi = PendingIntent.getActivity(
            appContext,
            REQ_CODE_OPEN_SETTINGS,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (targetOn) {
            "Đến giờ BẬT Chế độ máy bay"
        } else {
            "Đến giờ TẮT Chế độ máy bay"
        }

        val notif = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_steadykey_launcher)
            .setContentTitle(title)
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Mở Cài đặt máy bay", openPi)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID, notif)
        }
    }

    fun currentTimeStamp(): String {
        val cal = Calendar.getInstance()
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE)
        )
    }
}
