package com.lulucsy.annotation

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.toJavaDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h820dp-mdpi")
class ToolbarTest {
    private val context = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val board = DrawingOverlayView(context)
    private var toggles = 0
    private var collapses = 0
    private val toolbar = AnnotationToolbar(context, board, { toggles++ }, { collapses++ })
    private val strip = toolbar.capsule
    private val screen = Rect(0, 30, 400, 780)
    private var drags = 0
    private var ends = 0
    private var downTime = 0L

    init {
        context.setContentView(toolbar)
        strip.onStartDrag = { drags++ }
        strip.onEndDrag = { ends++ }
    }

    private fun layout(vertical: Boolean = false, bottom: Boolean = false): Rect {
        val size = toolbar.fit(screen, vertical)
        val left = screen.right - size.width
        val top = if (bottom) screen.bottom - size.height else screen.top
        val window = toolbar.windowBounds(screen, Rect(left, top, left + size.width, top + size.height))
        toolbar.measure(
            View.MeasureSpec.makeMeasureSpec(window.width(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(window.height(), View.MeasureSpec.EXACTLY)
        )
        toolbar.layout(0, 0, window.width(), window.height())
        assertTrue(screen.contains(window))
        return window
    }

    private fun dispatch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(downTime, now, action, x, y, 0)
        strip.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun gesture(child: View, drag: Boolean) {
        val x = (child.left + child.right) / 2f
        val y = (child.top + child.bottom) / 2f
        dispatch(MotionEvent.ACTION_DOWN, x, y)
        val offset = if (drag) 120f else 1f
        dispatch(MotionEvent.ACTION_MOVE, x + offset, y + offset)
        dispatch(MotionEvent.ACTION_UP, x + offset, y + offset)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun button(name: String) = (0 until strip.childCount).map(strip::getChildAt)
        .first { it.contentDescription?.startsWith(name) == true }

    @Test fun dragFromAnyControlOrSeparatorCancelsChildClicks() {
        var rotations = 0
        toolbar.onRotate = { rotations++ }
        layout()
        for (i in 0 until strip.childCount) gesture(strip.getChildAt(i), drag = true)
        assertEquals(strip.childCount, drags)
        assertEquals(drags, ends)
        assertEquals(0, rotations)
        assertEquals(0, toggles)
        assertEquals(0, collapses)
        assertFalse(board.erasing)
        assertFalse(toolbar.closePanel())
        gesture(button("标注模式"), drag = false)
        assertEquals(1, toggles)
        gesture(button("拖动"), drag = false)
        assertEquals(1, rotations)
    }

    @Test fun startingAHoldOnCloseCanStillBecomeADrag() {
        layout()
        val x = button("收起").left + 12f
        dispatch(MotionEvent.ACTION_DOWN, x, 20f)
        shadowOf(Looper.getMainLooper()).idleFor(750.milliseconds.toJavaDuration())
        dispatch(MotionEvent.ACTION_MOVE, x, 95f)
        dispatch(MotionEvent.ACTION_UP, x, 95f)
        shadowOf(Looper.getMainLooper()).idleFor(200.milliseconds.toJavaDuration())
        assertEquals(1, drags)
        assertEquals(0, collapses)
    }

    @Test fun brushPanelFitsAtTheEdgesAndDoesNotStealTheStripPosition() {
        for (vertical in listOf(false, true)) {
            for (bottom in listOf(false, true)) {
                val closed = layout(vertical, bottom)
                assertEquals(if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL, strip.orientation)
                gesture(button("画笔"), drag = false)
                val open = layout(vertical, bottom)
                assertTrue(open.contains(closed))
                assertEquals(closed.left, open.left + toolbar.stripX())
                assertEquals(closed.top, open.top + toolbar.stripY())
                assertTrue(toolbar.closePanel())
                assertEquals(closed, layout(vertical, bottom))
            }
        }
    }

    @Test fun cancelledGestureCannotTriggerTheButton() {
        layout()
        val x = button("标注模式").left + 16f
        dispatch(MotionEvent.ACTION_DOWN, x, 22f)
        dispatch(MotionEvent.ACTION_CANCEL, x, 22f)
        dispatch(MotionEvent.ACTION_UP, x, 22f)
        assertEquals(0, toggles)
        assertEquals(0, drags)
    }

    @Test fun phoneWidthsAllowSomeSidewaysTravelAndUprightFreesBothSides() {
        for (width in listOf(320, 360, 400)) {
            screen.right = width
            val horizontal = layout()
            assertTrue(horizontal.width() < width)
            val upright = layout(vertical = true)
            assertTrue(upright.width() <= 60)
            assertTrue(upright.height() < screen.height())
        }
    }
}
