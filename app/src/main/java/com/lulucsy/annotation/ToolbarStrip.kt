package com.lulucsy.annotation

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** Only the strip is draggable. The brush panel has its own scroll and slider gestures. */
internal class ToolbarStrip(context: Context) : LinearLayout(context) {
    var onStartDrag: () -> Unit = {}
    var onDrag: (Int, Int) -> Unit = { _, _ -> }
    var onEndDrag: () -> Unit = {}

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var dragging = false
    private var heldAction: (() -> Unit)? = null

    // A hold can still turn into a drag. In particular, never clear ink while the
    // finger is resting on ×. Accessibility actions have no touch stream to await.
    fun onHold(button: View, action: () -> Unit) {
        button.setOnLongClickListener {
            if (tracking) heldAction = action else action()
            true
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                dragging = false
                heldAction = null
                downX = event.rawX
                downY = event.rawY
                super.dispatchTouchEvent(event)
                return true // Includes the separator and gaps between buttons.
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                if (tracking && !dragging) cancelButton(event)
                finishGesture()
                return true
            }
        }
        if (!tracking) return true
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        if (!dragging && dx * dx + dy * dy > slop * slop) {
            cancelButton(event)
            dragging = true
            onStartDrag()
        }
        if (dragging) {
            onDrag(dx.roundToInt(), dy.roundToInt())
        } else {
            super.dispatchTouchEvent(event)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val action = heldAction
            finishGesture()
            action?.invoke()
        }
        return true
    }

    private fun cancelButton(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        heldAction = null
    }

    private fun finishGesture() {
        if (dragging) onEndDrag()
        tracking = false
        dragging = false
        heldAction = null
    }
}
