package com.steadykey.vn.airplane

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AirplaneScheduleCalculatorTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun epochUtc(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long {
        return Calendar.getInstance(utc).apply {
            set(year, monthZeroBased, day, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun testNextTriggerSameDayWhenInFuture() {
        // 2026-12-23 là Thứ 4 (Wednesday), lúc 21:15 UTC -> hẹn 23:00 cùng ngày.
        val now = epochUtc(2026, Calendar.DECEMBER, 23, 21, 15)
        val next = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = now,
            hour = 23,
            minute = 0,
            daysMask = AirplaneScheduleCalculator.ALL_DAYS_MASK,
            timeZone = utc
        )
        assertNotNull(next)
        assertEquals(epochUtc(2026, Calendar.DECEMBER, 23, 23, 0), next)
    }

    @Test
    fun testNextTriggerMovesToNextDayWhenPassedOrExact() {
        // 2026-12-23 lúc 23:00:00 -> hẹn 23:00 phải nhảy sang ngày 24/12.
        val nowExact = epochUtc(2026, Calendar.DECEMBER, 23, 23, 0, 0)
        val next = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = nowExact,
            hour = 23,
            minute = 0,
            daysMask = AirplaneScheduleCalculator.ALL_DAYS_MASK,
            timeZone = utc
        )
        assertEquals(epochUtc(2026, Calendar.DECEMBER, 24, 23, 0), next)

        // 2026-12-23 lúc 23:05 -> hẹn 06:30 sáng phải là 24/12 06:30.
        val nowLate = epochUtc(2026, Calendar.DECEMBER, 23, 23, 5)
        val nextMorning = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = nowLate,
            hour = 6,
            minute = 30,
            daysMask = AirplaneScheduleCalculator.ALL_DAYS_MASK,
            timeZone = utc
        )
        assertEquals(epochUtc(2026, Calendar.DECEMBER, 24, 6, 30), nextMorning)
    }

    @Test
    fun testWeekdayMaskSkipsWeekend() {
        // 2026-12-25 là Thứ 6 (Friday) lúc 23:10 -> lịch T2-T6 lúc 23:00 phải nhảy qua T7, CN tới Thứ 2 28/12.
        val fridayLate = epochUtc(2026, Calendar.DECEMBER, 25, 23, 10)
        val next = AirplaneScheduleCalculator.computeNextTriggerMillis(
            nowMillis = fridayLate,
            hour = 23,
            minute = 0,
            daysMask = AirplaneScheduleCalculator.WEEKDAYS_MASK,
            timeZone = utc
        )
        assertEquals(epochUtc(2026, Calendar.DECEMBER, 28, 23, 0), next)
    }

    @Test
    fun testEmptyDaysMaskReturnsNull() {
        val now = epochUtc(2026, Calendar.DECEMBER, 23, 10, 0)
        assertNull(
            AirplaneScheduleCalculator.computeNextTriggerMillis(
                nowMillis = now,
                hour = 22,
                minute = 0,
                daysMask = 0,
                timeZone = utc
            )
        )
    }

    @Test
    fun testFormattingHelpers() {
        assertEquals("06:05", AirplaneScheduleCalculator.formatTime(6, 5))
        assertEquals("23:30", AirplaneScheduleCalculator.formatTime(23, 30))
        assertEquals("Hằng ngày", AirplaneScheduleCalculator.formatDaysSummary(AirplaneScheduleCalculator.ALL_DAYS_MASK))
        assertEquals("Thứ 2 – Thứ 6", AirplaneScheduleCalculator.formatDaysSummary(AirplaneScheduleCalculator.WEEKDAYS_MASK))
        assertEquals("Cuối tuần (T7, CN)", AirplaneScheduleCalculator.formatDaysSummary(AirplaneScheduleCalculator.WEEKEND_MASK))
        assertEquals(
            "T2, T4, T6",
            AirplaneScheduleCalculator.formatDaysSummary(
                AirplaneScheduleCalculator.DAY_MON or
                    AirplaneScheduleCalculator.DAY_WED or
                    AirplaneScheduleCalculator.DAY_FRI
            )
        )
        assertTrue(AirplaneScheduleCalculator.isSameTime(22, 30, 22, 30))
        assertFalse(AirplaneScheduleCalculator.isSameTime(22, 30, 6, 30))
    }

    @Test
    fun testMatchesAirplaneModeLabel() {
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Chế độ máy bay"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("CHẾ ĐỘ MÁY BAY"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Chế độ máy bay, Đã tắt"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Chế độ máy bay, Đã bật, Nút chuyển đổi"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Chế độ trên máy bay"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Airplane mode"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Flight mode"))
        assertTrue(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Máy bay"))

        // Không khớp nhầm mô tả của chính app hoặc các mục khác.
        assertFalse(AirplaneScheduleCalculator.matchesAirplaneModeLabel(null))
        assertFalse(AirplaneScheduleCalculator.matchesAirplaneModeLabel(""))
        assertFalse(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Wi-Fi"))
        assertFalse(AirplaneScheduleCalculator.matchesAirplaneModeLabel("Hẹn giờ Chế độ máy bay"))
        assertFalse(AirplaneScheduleCalculator.matchesAirplaneModeLabel("SteadyKey VN – Hẹn giờ Chế độ máy bay"))
    }
}
