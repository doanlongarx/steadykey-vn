package com.steadykey.vn.touch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTremorTouchProcessorTest {

    // Mô phỏng 3 phím liền nhau theo trục X:
    // D: [0..100), F: [100..200), G: [200..300)
    private val keyD = TouchTarget(id = 1, code = "d")
    private val keyF = TouchTarget(id = 2, code = "f")
    private val keyG = TouchTarget(id = 3, code = "g")
    private val keySym = TouchTarget(id = 4, code = "symbols", supportsDwell = false)

    private val resolver: (Float, Float) -> TouchTarget? = { x, y ->
        when {
            y < 0f || y >= 100f -> null
            x in 0f..<100f -> keyD
            x in 100f..<200f -> keyF
            x in 200f..<300f -> keyG
            x in 300f..<400f -> keySym
            else -> null
        }
    }

    @Test
    fun testMultiTouchAndPalmRejection() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER, debounceMs = 100)

        val d0 = p.onPointerDown(pointerId = 0, x = 50f, y = 50f, timeMs = 0L, resolver = resolver)
        assertTrue(d0 is TouchDecision.Active)
        assertEquals(keyD, (d0 as TouchDecision.Active).target)

        // Lòng bàn tay / ngón thứ 2 chạm thêm vào phím G -> bị bỏ qua hoàn toàn.
        assertEquals(
            TouchDecision.Ignored,
            p.onPointerDown(pointerId = 1, x = 250f, y = 50f, timeMs = 20L, resolver = resolver)
        )
        assertEquals(
            TouchDecision.Ignored,
            p.onPointerMove(pointerId = 1, x = 150f, y = 50f, timeMs = 40L, resolver = resolver)
        )
        assertEquals(
            TouchDecision.Ignored,
            p.onPointerUp(pointerId = 1, x = 250f, y = 50f, timeMs = 60L, resolver = resolver)
        )

        // Chỉ ngón đầu tiên (pointer 0) được nhận khi nhấc tay.
        val up0 = p.onPointerUp(pointerId = 0, x = 55f, y = 50f, timeMs = 120L, resolver = resolver)
        assertEquals(TouchDecision.Commit(keyD), up0)
    }

    @Test
    fun testReleaseToRegisterCentroidIgnoresTremorAndLiftOffSlip() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER, debounceMs = 100)

        // Ngón chạm ổn định quanh giữa phím F (x ~ 145..155), rung nhẹ sang mép G rồi trượt hẳn sang G khi nhấc tay.
        p.onPointerDown(0, 148f, 50f, 0L, resolver)
        p.onPointerMove(0, 152f, 48f, 30L, resolver)
        p.onPointerMove(0, 145f, 52f, 60L, resolver)
        p.onPointerMove(0, 155f, 49f, 90L, resolver)
        p.onPointerMove(0, 205f, 50f, 120L, resolver) // rung mép thoáng qua
        p.onPointerMove(0, 150f, 50f, 150L, resolver)
        val up = p.onPointerUp(0, 240f, 50f, 170L, resolver) // trượt mạnh lúc nhấc tay (170 - 150 = 20ms)

        assertEquals(TouchDecision.Commit(keyF), up)
    }

    @Test
    fun testDebounceMeasuredFromActionUpAndSameKeyOnly() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER, debounceMs = 125)

        // Giữ phím D trong 300ms (dài hơn debounce 125ms) rồi nhả tại 300ms.
        p.onPointerDown(0, 50f, 50f, 0L, resolver)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 300L, resolver))

        // Nảy ngón lại trên CÙNG phím D sau 80ms kể từ lúc nhấc tay (380 - 300 = 80 < 125) -> bị chặn.
        val bounce = p.onPointerDown(0, 52f, 50f, 380L, resolver)
        assertTrue(bounce is TouchDecision.Debounced)
        assertEquals(80L, (bounce as TouchDecision.Debounced).sinceReleaseMs)
        assertEquals(TouchDecision.ReleasedWithoutCommit, p.onPointerUp(0, 52f, 50f, 410L, resolver))

        // Bấm PHÍM KHÁC (F) ngay sau 50ms kể từ lúc nhả D -> ĐƯỢC NHẬN NGAY.
        p.resetAll()
        p.onPointerDown(0, 50f, 50f, 0L, resolver)
        p.onPointerUp(0, 50f, 50f, 100L, resolver)
        val diffKeyDown = p.onPointerDown(0, 150f, 50f, 130L, resolver)
        assertTrue(diffKeyDown is TouchDecision.Active)
        assertEquals(TouchDecision.Commit(keyF), p.onPointerUp(0, 150f, 50f, 200L, resolver))
    }

    @Test
    fun testDebounceCaseInsensitiveAndAllowsTelexDoubleKey() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER, debounceMs = 125)
        val keyDUpper = TouchTarget(id = 10, code = "D")
        val upperResolver: (Float, Float) -> TouchTarget? = { x, y ->
            if (x in 0f..<100f && y in 0f..<100f) keyDUpper else resolver(x, y)
        }

        // Lần 1 gõ 'D' hoa (đầu câu), nhả tại 150ms.
        p.onPointerDown(0, 50f, 50f, 0L, upperResolver)
        assertEquals(TouchDecision.Commit(keyDUpper), p.onPointerUp(0, 50f, 50f, 150L, upperResolver))

        // Lần 2 bị nảy sang 'd' thường sau 60ms -> vẫn nhận diện là CÙNG phím và chặn nảy.
        assertTrue(p.onPointerDown(0, 50f, 50f, 210L, resolver) is TouchDecision.Debounced)
        assertEquals(TouchDecision.ReleasedWithoutCommit, p.onPointerUp(0, 50f, 50f, 230L, resolver))

        // Lần 3 gõ đúp Telex 'd' chủ động sau 140ms (290 - 150 = 140 >= 125) -> xuất thành công (Dd -> Đ).
        assertTrue(p.onPointerDown(0, 50f, 50f, 290L, resolver) is TouchDecision.Active)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 360L, resolver))
    }

    @Test
    fun testDwellProgressCentroidAndLockOnPress() {
        val p = AntiTremorTouchProcessor(
            mode = TouchRegistrationMode.DWELL,
            dwellTimeMs = 400,
            debounceMs = 125
        )

        p.onPointerDown(0, 150f, 50f, 0L, resolver)

        val tick1 = p.onTick(100L, resolver) as TouchDecision.Active
        assertEquals(0.25f, tick1.dwellProgress, 0.01f)
        assertFalse(tick1.locked)

        // Rung nhẹ trong lúc giữ: chủ yếu quanh F (145, 155, 150), 1 mẫu sượt nhẹ sang 205 (G) -> centroid vẫn là F.
        val m1 = p.onPointerMove(0, 145f, 50f, 150L, resolver) as TouchDecision.Active
        assertEquals(keyF, m1.target)
        val m2 = p.onPointerMove(0, 205f, 50f, 220L, resolver) as TouchDecision.Active
        assertEquals(keyF, m2.target)
        val m3 = p.onPointerMove(0, 150f, 50f, 300L, resolver) as TouchDecision.Active
        assertEquals(keyF, m3.target)
        assertEquals(0.75f, m3.dwellProgress, 0.01f)

        // Đủ 400ms -> DwellLocked & khóa phím F.
        val locked = p.onTick(400L, resolver)
        assertEquals(TouchDecision.DwellLocked(keyF), locked)
        assertTrue(p.isLocked)

        // Trượt mạnh tay sang phím G sau khi đã khóa -> KHÔNG đổi phím và KHÔNG xuất thêm ký tự.
        val slideAfterLock = p.onPointerMove(0, 260f, 50f, 450L, resolver) as TouchDecision.Active
        assertEquals(keyF, slideAfterLock.target)
        assertTrue(slideAfterLock.locked)
        assertEquals(1f, slideAfterLock.dwellProgress, 0.001f)

        // Nhấc tay -> không xuất lặp ký tự.
        assertEquals(TouchDecision.ReleasedWithoutCommit, p.onPointerUp(0, 260f, 50f, 500L, resolver))
        assertFalse(p.hasActivePointer)

        // Nảy ngón lại trên F ngay sau khi nhấc tay (550 - 500 = 50ms < 125ms) -> bị debounce.
        assertTrue(p.onPointerDown(0, 150f, 50f, 550L, resolver) is TouchDecision.Debounced)
    }

    @Test
    fun testActionCancelBeforeAndAfterDwellLock() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER)
        p.onPointerDown(0, 50f, 50f, 0L, resolver)
        p.onPointerMove(0, 55f, 50f, 80L, resolver)
        assertEquals(TouchDecision.Cancelled, p.onCancel(100L))
        assertFalse(p.hasActivePointer)

        // Cancel ở chế độ Release-to-Register không ghi debounce -> bấm lại ngay vẫn nhận.
        assertTrue(p.onPointerDown(0, 50f, 50f, 110L, resolver) is TouchDecision.Active)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 180L, resolver))

        // Cancel sau khi đã Dwell-lock vẫn dọn trạng thái sạch sẽ.
        p.mode = TouchRegistrationMode.DWELL
        p.dwellTimeMs = 200
        p.debounceMs = 125
        p.onPointerDown(0, 150f, 50f, 300L, resolver)
        assertEquals(TouchDecision.DwellLocked(keyF), p.onTick(500L, resolver))
        assertEquals(TouchDecision.Cancelled, p.onCancel(550L))
        assertFalse(p.hasActivePointer)
        assertFalse(p.isLocked)
    }

    @Test
    fun testDwellFallbackOnNonDwellTarget() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.DWELL, dwellTimeMs = 300)
        p.onPointerDown(0, 350f, 50f, 0L, resolver)
        val tick = p.onTick(400L, resolver) as TouchDecision.Active
        assertFalse(tick.locked)
        assertEquals(0f, tick.dwellProgress, 0.001f)
        // Phím ?123 không dùng Dwell nên nhấc tay vẫn nhận bình thường.
        assertEquals(TouchDecision.Commit(keySym), p.onPointerUp(0, 350f, 50f, 450L, resolver))
    }

    @Test
    fun testZeroDebounceAllowsImmediateRepeat() {
        val p = AntiTremorTouchProcessor(mode = TouchRegistrationMode.RELEASE_TO_REGISTER, debounceMs = 0)
        p.onPointerDown(0, 50f, 50f, 0L, resolver)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 100L, resolver))
        assertTrue(p.onPointerDown(0, 50f, 50f, 105L, resolver) is TouchDecision.Active)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 160L, resolver))
    }

    @Test
    fun testStickyDwellGraceWindowPreventsResetOnBriefTremor() {
        val p = AntiTremorTouchProcessor(
            mode = TouchRegistrationMode.DWELL,
            dwellTimeMs = 400,
            stickyDwellGraceMs = 180L
        )
        p.onPointerDown(0, 50f, 50f, 0L, resolver) // D
        // Đang giữ D được 200ms, rung mạnh vọt hẳn sang phím G (300ms -> 380ms = 80ms < 180ms grace)
        val drift1 = p.onPointerMove(0, 260f, 50f, 300L, resolver) as TouchDecision.Active
        assertEquals(keyD, drift1.target)
        assertTrue(drift1.dwellProgress > 0.5f)
        // Quay lại D sau 80ms -> vẫn tiếp tục đầy vòng xoay, KHÔNG reset!
        val back = p.onPointerMove(0, 52f, 50f, 380L, resolver) as TouchDecision.Active
        assertEquals(keyD, back.target)
        // Đủ 400ms vẫn khóa đúng phím D!
        assertEquals(TouchDecision.DwellLocked(keyD), p.onTick(400L, resolver))
    }

    @Test
    fun testMyoclonusShortTapRejectionAndExtendedDebounce() {
        val p = AntiTremorTouchProcessor(
            mode = TouchRegistrationMode.RELEASE_TO_REGISTER,
            debounceMs = 600,
            minTouchDurationMs = 60
        )
        // Cú giật cơ ngắn 25ms (< 60ms) -> bị loại bỏ, không xuất ký tự, không ghi debounce.
        p.onPointerDown(0, 50f, 50f, 0L, resolver)
        val shortTap = p.onPointerUp(0, 50f, 50f, 25L, resolver)
        assertTrue(shortTap is TouchDecision.RejectedShortTap)
        assertEquals(25L, (shortTap as TouchDecision.RejectedShortTap).durationMs)

        // Cú chạm chủ động 80ms (>= 60ms) ngay sau đó -> nhận bình thường.
        assertTrue(p.onPointerDown(0, 50f, 50f, 50L, resolver) is TouchDecision.Active)
        assertEquals(TouchDecision.Commit(keyD), p.onPointerUp(0, 50f, 50f, 130L, resolver))

        // Dystonia dập lặp lại sau 450ms (< 600ms debounce mở rộng) -> vẫn chặn!
        assertTrue(p.onPointerDown(0, 50f, 50f, 580L, resolver) is TouchDecision.Debounced)
        assertEquals(TouchDecision.ReleasedWithoutCommit, p.onPointerUp(0, 50f, 50f, 680L, resolver))
        // Sau 620ms kể từ lần nhấc 130ms -> cho phép bấm lại.
        assertTrue(p.onPointerDown(0, 50f, 50f, 750L, resolver) is TouchDecision.Active)
    }
}
