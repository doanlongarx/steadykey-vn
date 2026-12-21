package com.steadykey.vn.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.steadykey.vn.storage.DeviceProtectedPrefs
import java.util.concurrent.Executors

/**
 * Bộ điều khiển phản hồi rung & âm thanh chạy **bất đồng bộ trên luồng nền**
 * để tuyệt đối không làm nghẽn main thread (giữ độ trễ gõ phím < 1 frame như Google Pixel).
 *
 * Vẫn rung rõ khi người dùng tắt phản hồi chạm chung của hệ thống
 * (`haptic_feedback_enabled = 0`) nhưng vẫn bật rung riêng trong SteadyKey VN.
 */
class HapticFeedbackHelper(private val context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context)
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var cachedSystemTouchHapticOn: Boolean = true
    @Volatile
    private var lastSettingsCheckMs: Long = 0L

    fun hasVibrator(): Boolean = vibrator?.hasVibrator() == true

    fun vibrate(strengthPercent: Int, isLight: Boolean = false, crispFastMode: Boolean = false) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        executor.execute {
            performVibrateSync(vib, strengthPercent, isLight, crispFastMode)
        }
    }

    fun playKeySound(volume: Float = 0.7f) {
        val am = audioManager ?: return
        executor.execute {
            runCatching {
                am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, volume)
            }
        }
    }

    private fun performVibrateSync(
        vib: Vibrator,
        strengthPercent: Int,
        isLight: Boolean,
        crispFastMode: Boolean
    ) {
        val clampedStrength = strengthPercent.coerceIn(
            DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
            DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH
        )
        val durationMs = if (crispFastMode) {
            crispDurationMsFor(clampedStrength, isLight)
        } else {
            durationMsFor(clampedStrength, isLight)
        }
        val amplitude = if (vib.hasAmplitudeControl()) {
            val baseAmp = 45f + (clampedStrength - 10) * (210f / 90f)
            val scaled = if (isLight) baseAmp * 0.65f else baseAmp
            scaled.toInt().coerceIn(1, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }

        val effect = VibrationEffect.createOneShot(durationMs, amplitude)
        val systemTouchHapticOn = isSystemTouchHapticEnabledCached()

        runCatching {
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

    private fun isSystemTouchHapticEnabledCached(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSettingsCheckMs >= SETTINGS_CACHE_MS) {
            lastSettingsCheckMs = now
            cachedSystemTouchHapticOn = runCatching {
                Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.HAPTIC_FEEDBACK_ENABLED,
                    1
                ) != 0
            }.getOrDefault(true)
        }
        return cachedSystemTouchHapticOn
    }

    companion object {
        private const val SETTINGS_CACHE_MS = 3_000L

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

        /**
         * Xung rung ngắn và đanh kiểu Laban Key / Gboard cho các chế độ gõ nhanh (STANDARD / PIXEL),
         * giúp gõ liên tục nhanh mà tay không có cảm giác bị "ì" hay nặng máy.
         */
        fun crispDurationMsFor(strengthPercent: Int, isLight: Boolean = false): Long {
            val clamped = strengthPercent.coerceIn(
                DeviceProtectedPrefs.MIN_HAPTIC_STRENGTH,
                DeviceProtectedPrefs.MAX_HAPTIC_STRENGTH
            )
            val baseMs = 7f + (clamped - 10) * (17f / 90f)
            return if (isLight) {
                (baseMs * 0.65f).toLong().coerceAtLeast(5L)
            } else {
                baseMs.toLong().coerceAtLeast(7L)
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
