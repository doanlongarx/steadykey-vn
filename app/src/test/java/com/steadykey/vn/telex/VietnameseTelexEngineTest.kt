package com.steadykey.vn.telex

import org.junit.Assert.assertEquals
import org.junit.Test

class VietnameseTelexEngineTest {

    private fun typeText(
        input: String,
        toneStyle: TelexToneStyle = TelexToneStyle.MODERN,
        enabled: Boolean = true
    ): String {
        val engine = VietnameseTelexEngine(toneStyle = toneStyle, enabled = enabled)
        val output = StringBuilder()
        var composing = ""
        for (ch in input) {
            val res = engine.inputChar(ch)
            if (res.committedText.isNotEmpty()) {
                output.append(res.committedText)
            }
            composing = res.composingText
        }
        output.append(composing)
        return output.toString()
    }

    @Test
    fun testDoubleKeyModifiers() {
        assertEquals("đ", typeText("dd"))
        assertEquals("Đ", typeText("DD"))
        assertEquals("Đ", typeText("Dd"))
        assertEquals("â", typeText("aa"))
        assertEquals("Â", typeText("AA"))
        assertEquals("Â", typeText("Aa"))
        assertEquals("ê", typeText("ee"))
        assertEquals("Ê", typeText("EE"))
        assertEquals("ô", typeText("oo"))
        assertEquals("Ô", typeText("OO"))
    }

    @Test
    fun testHornAndBreveWithW() {
        assertEquals("ă", typeText("aw"))
        assertEquals("ơ", typeText("ow"))
        assertEquals("ư", typeText("uw"))
        assertEquals("ư", typeText("w"))
        assertEquals("Ư", typeText("W"))
        assertEquals("tư", typeText("tw"))
        assertEquals("ươ", typeText("uow"))
        assertEquals("trăng", typeText("trangw"))
        assertEquals("nhưng", typeText("nhungw"))
        assertEquals("mưa", typeText("muaw"))
        assertEquals("cưa", typeText("cuaw"))
        assertEquals("hoặc", typeText("hoacwj"))
        assertEquals("chơi", typeText("choiw"))
        assertEquals("mới", typeText("moisw"))
        assertEquals("quơ", typeText("quow"))
    }

    @Test
    fun testDelayedModifiersWithinSyllable() {
        assertEquals("đang", typeText("dangd"))
        assertEquals("tiếng", typeText("tienges"))
        assertEquals("việt", typeText("vietej"))
        assertEquals("cống", typeText("congos"))
        assertEquals("được", typeText("duocwjd"))
        assertEquals("người", typeText("nguoiwf"))
        assertEquals("thường", typeText("thuongwf"))
        assertEquals("thường", typeText("thuowngf"))
        assertEquals("thuở", typeText("thuowr"))
        assertEquals("rượu", typeText("ruouwj"))
    }

    @Test
    fun testAllFiveToneMarksAndRemoval() {
        assertEquals("á", typeText("as"))
        assertEquals("à", typeText("af"))
        assertEquals("ả", typeText("ar"))
        assertEquals("ã", typeText("ax"))
        assertEquals("ạ", typeText("aj"))
        assertEquals("à", typeText("asf")) // Đổi dấu sắc -> huyền
        assertEquals("a", typeText("asz")) // Xóa dấu bằng z
        assertEquals("toan", typeText("toansz"))
        assertEquals("z", typeText("z")) // Không có dấu thì giữ nguyên z
    }

    @Test
    fun testTonePlacementModernVsClassic() {
        // Kiểu mới: hoà, hoè, thuý, tuỳ, khoẻ (dấu trên âm chính)
        assertEquals("hoà", typeText("hoaf", TelexToneStyle.MODERN))
        assertEquals("hoè", typeText("hoef", TelexToneStyle.MODERN))
        assertEquals("thuý", typeText("thuys", TelexToneStyle.MODERN))
        assertEquals("tuỳ", typeText("tuyf", TelexToneStyle.MODERN))
        assertEquals("khoẻ", typeText("khoer", TelexToneStyle.MODERN))

        // Kiểu cũ: hòa, hòe, thúy, tùy, khỏe (dấu trên âm đầu)
        assertEquals("hòa", typeText("hoaf", TelexToneStyle.CLASSIC))
        assertEquals("hòe", typeText("hoef", TelexToneStyle.CLASSIC))
        assertEquals("thúy", typeText("thuys", TelexToneStyle.CLASSIC))
        assertEquals("tùy", typeText("tuyf", TelexToneStyle.CLASSIC))
        assertEquals("khỏe", typeText("khoer", TelexToneStyle.CLASSIC))
    }

    @Test
    fun testToneRepositioningAndComplexClusters() {
        // Khi thêm âm cuối 'n', dấu huyền chuyển sang 'a' ở cả 2 kiểu
        assertEquals("hoàn", typeText("hoafn", TelexToneStyle.CLASSIC))
        assertEquals("hoàn", typeText("hoafn", TelexToneStyle.MODERN))
        assertEquals("toán", typeText("toans"))
        assertEquals("hoàng", typeText("hoangf"))

        // Phụ âm đầu qu- và gi-
        assertEquals("quá", typeText("quas"))
        assertEquals("quý", typeText("quys"))
        assertEquals("giá", typeText("gias"))
        assertEquals("giò", typeText("giof"))
        assertEquals("gì", typeText("gif"))
        assertEquals("giữa", typeText("giuawx"))

        // Cụm 3 nguyên âm
        assertEquals("ngoài", typeText("ngoaif"))
        assertEquals("xoáy", typeText("xoays"))
        assertEquals("hiểu", typeText("hieeur"))
        assertEquals("tuổi", typeText("tuooir"))

        // Vần đôi mở khác
        assertEquals("mái", typeText("mais"))
        assertEquals("báo", typeText("baos"))
        assertEquals("mèo", typeText("meof"))
        assertEquals("mùa", typeText("muaf"))
        assertEquals("của", typeText("cuar"))
        assertEquals("gửi", typeText("guwir"))
        assertEquals("gửi", typeText("guiwr"))
        assertEquals("cứu", typeText("cuwus"))
    }

    @Test
    fun testUndoRepeatedModifierAndToneKeys() {
        assertEquals("dd", typeText("ddd"))
        assertEquals("Dd", typeText("Ddd"))
        assertEquals("DD", typeText("DDD"))
        assertEquals("aa", typeText("aaa"))
        assertEquals("ee", typeText("eee"))
        assertEquals("oo", typeText("ooo"))
        assertEquals("aw", typeText("aww"))
        assertEquals("ow", typeText("oww"))
        assertEquals("uw", typeText("uww"))
        assertEquals("w", typeText("ww"))
        assertEquals("W", typeText("Ww"))
        assertEquals("tw", typeText("tww"))
        assertEquals("uow", typeText("uoww"))

        assertEquals("as", typeText("ass"))
        assertEquals("af", typeText("aff"))
        assertEquals("ar", typeText("arr"))
        assertEquals("ax", typeText("axx"))
        assertEquals("aj", typeText("ajj"))

        assertEquals("toans", typeText("toanss"))
        assertEquals("hoaf", typeText("hoaff", TelexToneStyle.CLASSIC))
        assertEquals("cana", typeText("canaa"))
        assertEquals("tienge", typeText("tiengee"))
    }

    @Test
    fun testDirectVietnameseCharactersCombinedWithTelex() {
        assertEquals("đáng", typeText("đangs"))
        assertEquals("tiếng", typeText("tiêngs"))
        assertEquals("mừa", typeText("mưaf"))
        assertEquals("hoà", typeText("hoà", TelexToneStyle.MODERN))
        assertEquals("hòa", typeText("hòaf".replace("ò", "o"), TelexToneStyle.CLASSIC))
        assertEquals("được", typeText("đươcj"))
    }

    @Test
    fun testBackspaceMidWord() {
        val engine = VietnameseTelexEngine(toneStyle = TelexToneStyle.MODERN)
        "toans".forEach { engine.inputChar(it) }
        assertEquals("toán", engine.currentText())

        assertEquals("toá", engine.backspace())
        assertEquals("to", engine.backspace())
        assertEquals("t", engine.backspace())
        assertEquals("", engine.backspace())
        assertEquals("", engine.backspace())
    }

    @Test
    fun testSentencesAndNonVietnameseWords() {
        assertEquals(
            "Xin chào, tôi đang dùng SteadyKey VN!",
            typeText("Xin chaof, tooi dangd dungf SteadyKey VN!")
        )
        assertEquals(
            "Tôi uống thuốc lúc 8 giờ sáng.",
            typeText("Tooi uoongs thuoocs lucs 8 giowf sangs.")
        )
        assertEquals("camera", typeText("camera"))
        assertEquals("dangd", typeText("dangd", enabled = false))
    }
}
