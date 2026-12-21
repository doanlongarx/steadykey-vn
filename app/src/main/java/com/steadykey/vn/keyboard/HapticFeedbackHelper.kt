package com.steadykey.vn.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.steadykey.vn.storage.DeviceProtectedPrefs

/**
 * Bộ điều khiển phản hồi rung tối ưu cho cả thiết bị có và không có `amplitudeControl`,
 * đồng thời vẫn rung rõ khi người dùng tắt phản hồi chạm chung của hệ thống
 * (`haptic_feedback_enabled = 0`) nhưng vẫn bật rung riêng trong SteadyKey VN.
 */
class HapticFeedbackHelper(private val context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context)

    fun hasVibrator(): Boolean = vibrator?.hasVibrator() == true

    fun vibrate(strengthPercent: Int, isLight: Boolean = false) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val clampedStrength = strengthPercent.coerceIn(
            DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
            DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH
        )
        val durationMs = durationMsFor(clampedStrength, isLight)
        val amplitude = if (vib.hasAmplitudeControl()) {
            val baseAmp = 45f + (clampedStrength - 10) * (210f / 90f)
            val scaled = if (isLight) baseAmp * 0.65f else baseAmp
            scaled.toInt().coerceIn(1, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }

        val effect = VibrationEffect.createOneShot(durationMs, amplitude)
        val systemTouchHapticOn = isSystemTouchHapticEnabled()

        runCatching {
            vib.cancel()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val usage = if (systemTouchHapticOn) {
                    VibrationAttributes.USAGE_TOUCH
                } else {
                    VibrationAttributes.USAGE_MEDIA
                }
                val attrs = VibrationAttributes.Builder()
                    .setUsage(usage)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                val usage = if (systemTouchHapticOn) {
                    AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
                } else {
                    AudioAttributes.USAGE_MEDIA
                }
                val audioAttrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(usage)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            }
        }
    }

    private fun isSystemTouchHapticEnabled(): Boolean {
        return runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }

    companion object {
        fun durationMsFor(strengthPercent: Int, isLight: Boolean = false): Long {
            val clamped = strengthPercent.coerceIn(
                DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
                DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH
            )
            val baseMs = 12f + (clamped - 10) * (63f / 90f)
            return if (isLight) {
                (baseMs * 0.6f).toLong().coerceAtLeast(10L)
            } else {
                baseMs.toLong()
            }
        }

        private fun resolveVibrator(context: Context): Vibrator? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }
    }
}
