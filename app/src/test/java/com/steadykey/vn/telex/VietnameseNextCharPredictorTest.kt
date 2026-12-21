package com.steadykey.vn.telex

import com.steadykey.vn.telex.VietnameseNextCharPredictor.KeyboardHalf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VietnameseNextCharPredictorTest {

    @Test
    fun testExtractCurrentSyllable() {
        assertEquals("", VietnameseNextCharPredictor.extractCurrentSyllable(null))
        assertEquals("", VietnameseNextCharPredictor.extractCurrentSyllable(""))
        assertEquals("", VietnameseNextCharPredictor.extractCurrentSyllable("Xin chào "))
        assertEquals("ng", VietnameseNextCharPredictor.extractCurrentSyllable("Xin ng"))
        assertEquals("tiếng", VietnameseNextCharPredictor.extractCurrentSyllable("Học tiếng"))
        assertEquals("a", VietnameseNextCharPredictor.extractCurrentSyllable("Chào, a"))
    }

    @Test
    fun testVietnameseOnsetPredictions() {
        val afterQ = VietnameseNextCharPredictor.predictCharWeights("q", telexEnabled = true)
        assertEquals(1.0f, afterQ['u'] ?: 0f, 0.001f)
        assertEquals(KeyboardHalf.RIGHT, VietnameseNextCharPredictor.predictPreferredHalf("q"))

        val afterNgh = VietnameseNextCharPredictor.predictCharWeights("ngh", telexEnabled = true)
        assertTrue((afterNgh['i'] ?: 0f) > 0.8f)
        assertTrue((afterNgh['e'] ?: 0f) > 0.8f)

        val afterNg = VietnameseNextCharPredictor.predictCharWeights("ng", telexEnabled = true)
        assertTrue((afterNg['u'] ?: 0f) > 0.8f)
        assertTrue((afterNg['o'] ?: 0f) > 0.8f)
        assertTrue((afterNg['a'] ?: 0f) > 0.8f)
    }

    @Test
    fun testTelexTonePredictionsOnlyWhenNoToneYet() {
        val untoned = VietnameseNextCharPredictor.predictCharWeights("toa", telexEnabled = true)
        assertTrue((untoned['s'] ?: 0f) > 0.4f)
        assertTrue((untoned['f'] ?: 0f) > 0.4f)
        assertTrue((untoned['n'] ?: 0f) > 0.8f)

        val toned = VietnameseNextCharPredictor.predictCharWeights("toá", telexEnabled = true)
        assertNull(toned['s'])
        assertNull(toned['f'])
        assertTrue((toned['n'] ?: 0f) > 0.8f)

        val noTelex = VietnameseNextCharPredictor.predictCharWeights("toa", telexEnabled = false)
        assertNull(noTelex['s'])
        assertNull(noTelex['f'])
    }
}
