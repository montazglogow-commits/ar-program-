package pl.kaszmirmeble.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementMathTest {
    private fun p(x: Float, z: Float, y: Float = 0f) = floatArrayOf(x, y, z)

    @Test fun wallsNetAndManualCorrection() {
        val pts = listOf(p(0f, 0f), p(3f, 0f), p(3f, 2f))
        assertEquals(listOf(3000, 2000), MeasurementMath.wallsMm(pts))
        assertEquals(4400, MeasurementMath.netMm(listOf(3000, 2000), 600))
        assertEquals(listOf(3050, 2000), MeasurementMath.wallsMm(pts, mapOf(0 to 3050)))
    }

    @Test fun angleAndSignedDeviation() {
        val pts = listOf(p(0f, 0f), p(3f, 0f), p(3f, 2f))
        assertEquals(90.0, MeasurementMath.anglesDeg(pts).single(), 0.001)
        assertEquals(0, MeasurementMath.countertopDeviationMm(90.0, 600))
        assertTrue(MeasurementMath.countertopDeviationMm(95.0, 600) > 0)
        assertTrue(MeasurementMath.countertopDeviationMm(85.0, 600) < 0)
    }

    @Test fun curvatureDeviationAndPosition() {
        val c = MeasurementMath.curvature(0, p(0f, 0f), p(3f, 0f), p(1.5f, 0.02f))!!
        assertEquals(20, kotlin.math.abs(c.deviationMm))
        assertEquals(1500, c.alongMm)
        assertEquals(50, c.percent)
    }

    @Test fun medianAndSpread() {
        val samples = listOf(p(1.000f, 2.000f), p(1.010f, 2.000f), p(0.990f, 2.020f))
        val median = MeasurementMath.medianPoint(samples)!!
        assertEquals(1.000f, median[0], 0.0001f)
        assertEquals(2.000f, median[2], 0.0001f)
        assertTrue(MeasurementMath.maxSpreadMm(samples, median) <= 25)
    }

    @Test fun drcDoesNotInventModules() {
        assertTrue(MeasurementMath.drcSummary(listOf(300), 600, isWardrobe = false).contains("1 × 300mm mod."))
        assertTrue(MeasurementMath.drcSummary(listOf(3000, 400), 600, isWardrobe = false).contains("za krótka"))
    }

    @Test fun controlVerdict() {
        assertTrue(MeasurementMath.controlVerdict(3000, 3005).startsWith("zgodny"))
        assertTrue(MeasurementMath.controlVerdict(3000, 3100).startsWith("DUŻY"))
    }

    @Test fun equalPartsSumExactly() {
        val mods = MeasurementMath.equalPartsMm(3001, 600)
        assertEquals(3001, mods.sum())
        assertTrue(mods.all { it <= 600 })
        assertTrue(mods.max() - mods.min() <= 1)
        // Szafa 1306: 2 skrzydła po 648/649 + szczeliny 3x3 = 1306 (nie 3 skrzydła).
        val drc = MeasurementMath.drcSummary(listOf(1306), 600, isWardrobe = true)
        assertTrue(drc, drc.contains("2 × 648"))
        assertTrue(MeasurementMath.drcSummary(listOf(3001), 600, isWardrobe = false).contains("6 × 500"))
    }

    @Test fun completenessChecklist() {
        val full = MeasurementMath.completeness(
            wallsMm = listOf(3000, 2000), depthMm = 600, anglesDeg = listOf(90.0),
            hasCeiling = true, hasControl = true, curvatureCount = 1, manualCount = 0
        )
        assertEquals(100, full.scorePercent)
        val bare = MeasurementMath.completeness(
            wallsMm = listOf(3000, 2000), depthMm = 600, anglesDeg = listOf(90.0),
            hasCeiling = false, hasControl = false, curvatureCount = 0, manualCount = 0
        )
        assertEquals(60, bare.scorePercent)
        assertTrue(bare.summary.contains("sufitu"))
    }

    @Test fun priceRange() {
        // 4,4 mb kuchni: 4.4*4400=19360; -5% / +10%, zaokrąglenie do 50 zł.
        assertTrue(MeasurementMath.priceRange(4400, isWardrobe = false, heightMm = 2600).contains("zł"))
        assertEquals("-- zł", MeasurementMath.priceRange(0, isWardrobe = false, heightMm = 2600))
        val tall = MeasurementMath.priceRange(4400, isWardrobe = false, heightMm = 2800)
        val normal = MeasurementMath.priceRange(4400, isWardrobe = false, heightMm = 2600)
        assertTrue(tall != normal)
    }
}
