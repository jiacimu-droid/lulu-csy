package com.lulucsy.annotation

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "mdpi")
class InkRendererTest {
    private val context = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val board = DrawingOverlayView(context).apply { layout(0, 0, 160, 96) }

    private fun snapshot(view: DrawingOverlayView = board): Bitmap =
        Bitmap.createBitmap(160, 96, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    private fun drawLine(view: DrawingOverlayView = board) {
        for (i in 0..20) {
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                20 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(0L, i * 10L, action, 20f + 6f * i, 48f + i % 3, 0)
            assertTrue(view.onTouchEvent(event))
            event.recycle()
        }
    }

    @Test fun everyBrushDrawsAndCanBeRestoredAfterClearingOrErasing() {
        val empty = snapshot()
        for (brush in Brush.entries) {
            board.brush = brush
            drawLine()
            val written = snapshot()
            assertFalse(brush.name, empty.sameAs(written))
            board.clear()
            assertTrue(empty.sameAs(snapshot()))
            board.undo()
            assertTrue(brush.name, written.sameAs(snapshot()))
            board.erasing = true
            drawLine()
            assertFalse(brush.name, written.sameAs(snapshot()))
            board.erasing = false
            board.undo()
            assertTrue(brush.name, written.sameAs(snapshot()))
            board.undo()
            assertFalse(board.canUndo)
        }
    }

    @Test fun changingStrengthReplaysPracticeOnlyFromTheOriginalPoints() {
        val practice = DrawingOverlayView(context, practice = true).apply { layout(0, 0, 160, 96) }
        practice.beauty = Beauty.LIGHT
        drawLine(practice)
        drawLine()
        val light = snapshot(practice)
        val original = snapshot()
        board.beauty = Beauty.STRONG
        practice.refreshPractice()
        assertFalse(light.sameAs(snapshot(practice)))
        assertTrue(original.sameAs(snapshot()))
        practice.beauty = Beauty.LIGHT
        practice.refreshPractice()
        assertTrue(light.sameAs(snapshot(practice)))
        practice.clear()
        assertFalse(practice.canUndo)
        assertTrue(board.canUndo)
    }

    @Test fun settingsRememberEachPenIndependently() {
        board.brush = Brush.GEL
        board.penWidth = 3
        board.rememberWidth()
        board.brush = Brush.INK
        board.penWidth = 11
        board.rememberWidth()
        val next = DrawingOverlayView(context)
        assertEquals(Brush.INK, next.brush)
        assertEquals(11, next.penWidth)
        next.brush = Brush.GEL
        assertEquals(3, next.penWidth)
        assertEquals(Brush.SMART, DrawingOverlayView(context, practice = true).brush)
    }
}
