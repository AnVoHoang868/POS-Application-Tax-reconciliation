package com.pos.tax.reconciliation.ui.feature.reports.components.charts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure chart logic: axis scale (incl. negatives), compact labels, x label picking, slot layout, extremes. */
class ChartMathTest {

    @Test
    fun `scale of positive values starts at zero and ends on a nice tick above the max`() {
        val scale = niceScale(0, 1_150_000)
        assertEquals(0L, scale.min)
        assertEquals(1_500_000L, scale.max)
        assertEquals(listOf(0L, 500_000L, 1_000_000L, 1_500_000L), scale.ticks)
        assertEquals(1f, scale.fraction(1_500_000), 0.0001f)
        assertEquals(0.5f, scale.fraction(750_000), 0.0001f)
    }

    @Test
    fun `scale steps are one, two or five times a power of ten`() {
        assertEquals(listOf(0L, 500_000L, 1_000_000L), niceScale(0, 1_000_000).ticks)
        assertEquals(listOf(0L, 20L, 40L), niceScale(0, 37).ticks)
        assertEquals(listOf(0L, 1L, 2L, 3L), niceScale(0, 3).ticks)
    }

    @Test
    fun `negative values extend the axis below zero and the zero line stays inside`() {
        val scale = niceScale(-500_000, 1_000_000)
        assertTrue(scale.min <= -500_000)
        assertTrue(scale.max >= 1_000_000)
        assertTrue(0L in scale.ticks)
        assertTrue(scale.fraction(0) in 0f..1f)
        assertTrue(scale.fraction(-500_000) < scale.fraction(0))
        assertTrue(scale.fraction(1_000_000) > scale.fraction(0))
    }

    @Test
    fun `only negative values keep zero at the top`() {
        val scale = niceScale(-300, -100)
        assertEquals(0L, scale.max)
        assertTrue(scale.min <= -300)
        assertEquals(1f, scale.fraction(0), 0.0001f)
    }

    @Test
    fun `all zero values still give a usable axis`() {
        val scale = niceScale(0, 0)
        assertEquals(listOf(0L, 1L), scale.ticks)
        assertEquals(0f, scale.fraction(0), 0.0001f)
    }

    @Test
    fun `huge amounts do not overflow`() {
        val scale = niceScale(0, 10_000_000_000_000L)
        assertEquals(10_000_000_000_000L, scale.max)
        assertEquals(0L, scale.min)
    }

    @Test
    fun `compact amounts use one decimal and drop a zero decimal`() {
        assertEquals(CompactAmount("1,2", CompactUnit.Million), compactAmount(1_200_000))
        assertEquals(CompactAmount("1", CompactUnit.Million), compactAmount(1_000_000))
        assertEquals(CompactAmount("50", CompactUnit.Thousand), compactAmount(50_000))
        assertEquals(CompactAmount("2,5", CompactUnit.Billion), compactAmount(2_500_000_000))
        assertEquals(CompactAmount("800", CompactUnit.None), compactAmount(800))
        assertEquals(CompactAmount("0", CompactUnit.None), compactAmount(0))
    }

    @Test
    fun `compact amounts keep the sign`() {
        assertEquals(CompactAmount("-1,5", CompactUnit.Million), compactAmount(-1_500_000))
        assertEquals(CompactAmount("-50", CompactUnit.Thousand), compactAmount(-50_000))
        assertEquals(CompactAmount("-7", CompactUnit.None), compactAmount(-7))
    }

    private fun placements(count: Int, slot: Float, width: Float = 30f, total: Float = slot * count, gap: Float = 8f) =
        labelPlacements(count, slot, List(count) { width }, total, gap)

    private fun assertNoTouching(list: List<LabelPlacement>, width: Float, gap: Float) =
        list.zipWithNext().forEach { (a, b) -> assertTrue("$a $b", b.left >= a.left + width + gap) }

    @Test
    fun `7 columns on a phone all get a label`() {
        val p = placements(7, slot = 45f)
        assertEquals((0..6).toList(), p.map { it.index })
        assertNoTouching(p, 30f, 8f)
    }

    @Test
    fun `31 days keep every Nth label, evenly, never touching, first one kept`() {
        val p = placements(31, slot = 10f)
        assertEquals(0, p.first().index)
        assertEquals(listOf(0, 5, 9), p.map { it.index }.take(3))
        assertNoTouching(p, 30f, 8f)
        assertTrue(p.last().left + 30f <= 310f)
    }

    @Test
    fun `the last label is kept when it fits and replaces a neighbour when it would collide`() {
        assertEquals(8, placements(9, slot = 40f).last().index)
        val crowded = placements(31, slot = 10f)
        assertEquals(30, crowded.last().index)
        assertNoTouching(crowded, 30f, 8f)
    }

    @Test
    fun `366 columns never overlap at any width`() {
        listOf(3f, 10f, 28f, 60f).forEach { slot ->
            val p = placements(366, slot)
            assertNoTouching(p, 30f, 8f)
            assertEquals(0, p.first().index)
            assertTrue(p.size <= (366 * slot / 38f).toInt() + 2)
        }
    }

    @Test
    fun `scrolling plots with the minimum slot width label every step`() {
        val p = placements(31, slot = 28f)
        assertEquals(listOf(0, 2, 4), p.map { it.index }.take(3))
        assertEquals(30, p.last().index)
        assertNoTouching(p, 30f, 8f)
    }

    @Test
    fun `labels stay inside the plot and widths may differ`() {
        val widths = listOf(60f, 20f, 20f, 20f, 60f)
        val p = labelPlacements(5, 20f, widths, total = 100f, minGap = 4f)
        assertEquals(0f, p.first().left, 0.0001f)
        assertTrue(p.all { it.left >= 0f && it.left + widths[it.index] <= 100f })
        p.zipWithNext().forEach { (a, b) -> assertTrue(b.left >= a.left + widths[a.index] + 4f) }
    }

    @Test
    fun `no columns or a bad width give no labels`() {
        assertEquals(emptyList<LabelPlacement>(), placements(0, 10f))
        assertEquals(emptyList<LabelPlacement>(), labelPlacements(3, 0f, listOf(10f, 10f, 10f), 30f, 4f))
    }

    @Test
    fun `bar slots center each bar and find the slot under a touch`() {
        val slots = BarSlots(count = 4, plotLeft = 100f, plotWidth = 400f)
        assertEquals(100f, slots.slotWidth, 0.0001f)
        assertEquals(200f, slots.slotLeft(1), 0.0001f)
        assertTrue(slots.barWidth < slots.slotWidth)
        assertEquals(slots.slotLeft(1) + (slots.slotWidth - slots.barWidth) / 2f, slots.barLeft(1), 0.0001f)
        assertEquals(0, slots.indexAt(100f))
        assertEquals(1, slots.indexAt(299.9f))
        assertEquals(3, slots.indexAt(499.9f))
        assertNull(slots.indexAt(99f))
        assertNull(slots.indexAt(500f))
    }

    @Test
    fun `bar slots with no data find nothing`() {
        assertNull(BarSlots(0, 0f, 100f).indexAt(10f))
    }

    @Test
    fun `extreme indices pick the highest and the lowest, first on ties`() {
        assertEquals(1 to 2, extremeIndices(listOf(5, 9, -3, 9, -3)))
        assertNull(extremeIndices(emptyList()))
        assertEquals(0 to 0, extremeIndices(listOf(4)))
    }

    @Test
    fun `an axis has at most four marks`() {
        listOf(37L, 1_150_000L, 9_999_999L, 12_345L).forEach { assertTrue(niceScale(0, it).ticks.size <= 4) }
        assertTrue(niceScale(-500_000, 1_000_000).ticks.size <= 5)
    }

    @Test
    fun `the touched column is the strongest and the highest one is nudged`() {
        assertEquals(BarEmphasis.Selected, barEmphasis(2, selected = 2, peak = 2))
        assertEquals(BarEmphasis.Selected, barEmphasis(2, selected = 2, peak = 0))
        assertEquals(BarEmphasis.Peak, barEmphasis(0, selected = 2, peak = 0))
        assertEquals(BarEmphasis.Normal, barEmphasis(1, selected = 2, peak = 0))
        assertEquals(BarEmphasis.Normal, barEmphasis(1, selected = null, peak = null))
        assertTrue(emphasisAlpha(BarEmphasis.Normal) < emphasisAlpha(BarEmphasis.Peak))
        assertTrue(emphasisAlpha(BarEmphasis.Peak) < emphasisAlpha(BarEmphasis.Selected))
        assertEquals(1f, emphasisAlpha(BarEmphasis.Selected), 0.0001f)
    }

    @Test
    fun `the peak is only marked when it says something`() {
        assertEquals(1, peakIndex(listOf(5, 9, -3)))
        assertEquals(1, peakIndex(listOf(3, 9)))
        assertNull(peakIndex(listOf(7)))
        assertNull(peakIndex(emptyList()))
        assertNull(peakIndex(listOf(0, 0, 0)))
        assertNull(peakIndex(listOf(4, 4, 4)))
        assertNull(peakIndex(listOf(-5, -2)))
    }

    @Test
    fun `the average is rounded and an empty list averages zero`() {
        assertEquals(2L, averageOf(listOf(1, 2, 3)))
        assertEquals(3L, averageOf(listOf(2, 3)))
        assertEquals(-2L, averageOf(listOf(-1, -3, -2)))
        assertEquals(0L, averageOf(emptyList()))
        assertEquals(1_000_000L, averageOf(listOf(500_000, 1_500_000)))
    }

    @Test
    fun `the plot is as wide as the viewport until the columns would get too thin`() {
        assertEquals(300f, plotContentWidth(viewport = 300f, count = 10, minSlot = 28f), 0.0001f)
        assertEquals(868f, plotContentWidth(viewport = 300f, count = 31, minSlot = 28f), 0.0001f)
        assertEquals(300f, plotContentWidth(viewport = 300f, count = 0, minSlot = 28f), 0.0001f)
    }

    @Test
    fun `the tooltip stays inside the plot and sits above the bar unless there is no room`() {
        assertEquals(100f, tooltipLeft(center = 150f, width = 100f, total = 400f), 0.0001f)
        assertEquals(0f, tooltipLeft(center = 10f, width = 100f, total = 400f), 0.0001f)
        assertEquals(300f, tooltipLeft(center = 390f, width = 100f, total = 400f), 0.0001f)
        assertEquals(0f, tooltipLeft(center = 50f, width = 500f, total = 400f), 0.0001f)
        assertEquals(54f, tooltipTop(anchorY = 100f, height = 40f, gap = 6f), 0.0001f)
        assertEquals(0f, tooltipTop(anchorY = 20f, height = 40f, gap = 6f), 0.0001f)
    }

    @Test
    fun `columns grow from the zero line while the chart draws in`() {
        assertEquals(80f, animatedY(zeroY = 80f, targetY = 20f, progress = 0f), 0.0001f)
        assertEquals(50f, animatedY(zeroY = 80f, targetY = 20f, progress = 0.5f), 0.0001f)
        assertEquals(20f, animatedY(zeroY = 80f, targetY = 20f, progress = 1f), 0.0001f)
        assertEquals(110f, animatedY(zeroY = 80f, targetY = 140f, progress = 0.5f), 0.0001f)
    }

    @Test
    fun `the plot area maps a fraction to a y between its top and bottom`() {
        val area = PlotArea(top = 10f, bottom = 110f)
        assertEquals(100f, area.height, 0.0001f)
        assertEquals(110f, area.y(0f), 0.0001f)
        assertEquals(10f, area.y(1f), 0.0001f)
        assertEquals(60f, area.y(0.5f), 0.0001f)
    }
}
