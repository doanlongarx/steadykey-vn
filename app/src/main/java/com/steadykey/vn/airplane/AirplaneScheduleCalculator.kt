package com.steadykey.vn.airplane

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Bộ tính lịch hẹn giờ Chế độ máy bay thuần Kotlin (không phụ thuộc Android SDK để test trực tiếp trên JVM).
 *
 * Bitmask ngày trong tuần:
 * - Bit 0 (1): Thứ 2
 * - Bit 1 (2): Thứ 3
 * - Bit 2 (4): Thứ 4
 * - Bit 3 (8): Thứ 5
 * - Bit 4 (16): Thứ 6
 * - Bit 5 (32): Thứ 7
 * - Bit 6 (64): Chủ nhật
 */
object AirplaneScheduleCalculator {

    const val DAY_MON = 1 shl 0
    const val DAY_TUE = 1 shl 1
    const val DAY_WED = 1 shl 2
    const val DAY_THU = 1 shl 3
    const val DAY_FRI = 1 shl 4
    const val DAY_SAT = 1 shl 5
    const val DAY_SUN = 1 shl 6

    const val WEEKDAYS_MASK = DAY_MON or DAY_TUE or DAY_WED or DAY_THU or DAY_FRI
    const val WEEKEND_MASK = DAY_SAT or DAY_SUN
    const val ALL_DAYS_MASK = WEEKDAYS_MASK or WEEKEND_MASK

    val ORDERED_DAY_BITS = intArrayOf(
        DAY_MON, DAY_TUE, DAY_WED, DAY_THU, DAY_FRI, DAY_SAT, DAY_SUN
    )
    val ORDERED_DAY_LABELS = arrayOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")

    private val AIRPLANE_KEYWORDS = listOf(
        "chế độ máy bay",
        "che do may bay",
        "airplane mode",
        "flight mode",
        "aeroplane mode",
        "chế độ trên máy bay",
        "máy bay"
    )

    /**
     * Tính mốc thời gian (epoch millis) kế tiếp khớp giờ:phút và [daysMask] tính từ sau [nowMillis].
     * Trả về `null` nếu [daysMask] không chọn ngày nào.
     */
    fun computeNextTriggerMillis(
        nowMillis: Long,
        hour: Int,
        minute: Int,
        daysMask: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val cleanMask = daysMask and ALL_DAYS_MASK
        if (cleanMask == 0) return null

        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)

        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, clampedHour)
            set(Calendar.MINUTE, clampedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // Nếu thời điểm hôm nay đã qua hoặc trùng đúng hiện tại, dịch sang ngày hôm sau.
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        for (offset in 0 until 7) {
            val dayBit = calendarDayToBit(cal.get(Calendar.DAY_OF_WEEK))
            if ((cleanMask and dayBit) != 0) {
                return cal.timeInMillis
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    fun calendarDayToBit(calendarDayOfWeek: Int): Int {
        return when (calendarDayOfWeek) {
            Calendar.MONDAY -> DAY_MON
            Calendar.TUESDAY -> DAY_TUE
            Calendar.WEDNESDAY -> DAY_WED
            Calendar.THURSDAY -> DAY_THU
            Calendar.FRIDAY -> DAY_FRI
            Calendar.SATURDAY -> DAY_SAT
            Calendar.SUNDAY -> DAY_SUN
            else -> DAY_MON
        }
    }

    fun formatTime(hour: Int, minute: Int): String {
        return String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    fun formatDaysSummary(daysMask: Int): String {
        val clean = daysMask and ALL_DAYS_MASK
        return when (clean) {
            0 -> "Chưa chọn ngày"
            ALL_DAYS_MASK -> "Hằng ngày"
            WEEKDAYS_MASK -> "Thứ 2 – Thứ 6"
            WEEKEND_MASK -> "Cuối tuần (T7, CN)"
            else -> buildList {
                for (i in ORDERED_DAY_BITS.indices) {
                    if ((clean and ORDERED_DAY_BITS[i]) != 0) {
                        add(ORDERED_DAY_LABELS[i])
                    }
                }
            }.joinToString(", ")
        }
    }

    fun isSameTime(onHour: Int, onMinute: Int, offHour: Int, offMinute: Int): Boolean {
        return onHour.coerceIn(0, 23) == offHour.coerceIn(0, 23) &&
            onMinute.coerceIn(0, 59) == offMinute.coerceIn(0, 59)
    }

    /**
     * Nhận diện nhãn của nút/dòng "Chế độ máy bay" trên giao diện Cài đặt và Quick Settings
     * (hỗ trợ tiếng Việt, tiếng Anh và EMUI/AOSP/Samsung).
     */
    fun matchesAirplaneModeLabel(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        val normalized = text.toString().trim().lowercase(Locale.ROOT)
        // Tránh khớp nhầm với tiêu đề hướng dẫn dài của chính app SteadyKey VN.
        if (normalized.length > 48) return false
        if (normalized.contains("hẹn giờ") || normalized.contains("steadykey")) return false
        return AIRPLANE_KEYWORDS.any { keyword -> normalized.contains(keyword) }
    }
}
