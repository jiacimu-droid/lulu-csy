package com.lulucsy.annotation

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingTest {
    private fun points(vararg coords: Pair<Int, Int>) = coords.mapIndexed { i, (x, y) ->
        InkPoint(x.toFloat(), y.toFloat(), 8L * i, 0.25f + 0.05f * i)
    }

    private fun refine(source: List<InkPoint>, strength: Beauty = Beauty.NATURAL) =
        Handwriting.refine(source, 1f, 4f, strength)

    @Test fun reducesJitterWithoutFlatteningSlantOrChangingPressure() {
        val raw = points(0 to 20, 10 to 21, 20 to 16, 30 to 19, 40 to 15, 50 to 15)
        var previous = Float.POSITIVE_INFINITY
        for (strength in Beauty.entries) {
            val result = refine(raw, strength)
            assertEquals(StrokeForm.HORIZONTAL, result.form)
            assertEquals(raw.first(), result.points.first())
            assertEquals(raw.last(), result.points.last())
            assertEquals(raw.map { it.time to it.pressure }, result.points.map { it.time to it.pressure })
            val error = result.points.map { abs(it.y + it.x * 0.1f - 20f) }.sum()
            assertTrue(error < previous)
            assertTrue(error > 0f)
            previous = error
        }
    }

    @Test fun distinguishesBasicStrokes() {
        assertEquals(StrokeForm.DOT, refine(points(1 to 2, 2 to 2)).form)
        assertEquals(StrokeForm.VERTICAL, refine(points(1 to 0, 2 to 20, 0 to 40)).form)
        assertEquals(StrokeForm.LEFT_FALLING, refine(points(40 to 0, 25 to 24, 0 to 40)).form)
        assertEquals(StrokeForm.RIGHT_FALLING, refine(points(0 to 0, 15 to 24, 40 to 40)).form)
        assertEquals(StrokeForm.CURVE, refine(points(0 to 0, 15 to 10, 35 to 10, 50 to 0)).form)
    }

    @Test fun preservesCornersHooksAndClosedLoops() {
        val corner = points(0 to 0, 20 to 0, 40 to 0, 40 to 20, 40 to 40)
        val turn = refine(corner, Beauty.STRONG)
        assertEquals(StrokeForm.TURN, turn.form)
        assertEquals(corner[2], turn.points[2])
        val hook = points(0 to 0, 0 to 20, 0 to 40, -5 to 36)
        assertEquals(hook[2], refine(hook, Beauty.STRONG).points[2])
        val loop = points(0 to 0, 20 to 0, 20 to 20, 0 to 20, 0 to 0)
        assertEquals(loop, refine(loop).points)
        assertEquals(StrokeForm.DOT, refine(points(1 to 1, 1 to 1)).form)
    }

    @Test fun speedPressureAndDirectionHaveDifferentEffects() {
        val ink = WritingTip.INK
        assertTrue(ink.radius(0.1f, Float.NaN, 1f, 0f) > ink.radius(2f, Float.NaN, 1f, 0f))
        assertTrue(ink.radius(0.2f, 0.9f, 1f, 0f) > ink.radius(0.2f, 0.1f, 1f, 0f))
        assertTrue(WritingTip.BENT.radius(1f, 0.5f, 0f, 1f) > WritingTip.BENT.radius(1f, 0.5f, 1f, 0f))
        val smart = WritingTip.SMART
        assertTrue(smart.finishScale(StrokeForm.HORIZONTAL, Beauty.NATURAL, 1f, 0f) >
            smart.finishScale(StrokeForm.LEFT_FALLING, Beauty.NATURAL, 1f, 0f))
    }

    @Test fun strongModeStraightensLargerWobblesAndKeepsWritingEndpoints() {
        val raw = points(0 to 0, 15 to 4, 25 to -5, 40 to 6, 55 to -3, 70 to 0)
        val result = refine(raw, Beauty.STRONG)
        assertEquals(StrokeForm.HORIZONTAL, result.form)
        assertTrue(result.points.all { abs(it.y) < 0.2f })
        assertEquals(raw.first(), result.points.first())
        assertEquals(raw.last(), result.points.last())
    }
}
