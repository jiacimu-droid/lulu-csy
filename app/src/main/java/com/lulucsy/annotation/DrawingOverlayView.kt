package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

internal sealed interface DrawAction {
    data class Painting(val stroke: InkStroke) : DrawAction

    // The preceding vector actions form the snapshot restored by undo.
    data object Clear : DrawAction
}

internal class DrawingOverlayView(context: Context) : View(context) {
    var brush = Brush.PRESSURE
    var penNib = PenNib.PRESSURE
    var erasing = false
    var inkColor = DEFAULT_INK
    var penWidth = 4
    var eraserWidth = 22
    var onHistoryChanged: () -> Unit = {}
    var onStartGesture: () -> Boolean = { false }
    var drawingEnabled = true
        set(value) {
            field = value
            cancelStroke()
        }

    private val history = mutableListOf<DrawAction>()
    val canUndo get() = history.isNotEmpty()
    val canClear get() = history.lastOrNull() is DrawAction.Painting
    private val density = resources.displayMetrics.density
    private val renderer = InkRenderer()
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x59C85A32
        strokeWidth = density * 1.5f
        style = Paint.Style.STROKE
    }
    private var bitmap: Bitmap? = null
    private var bitmapCanvas: Canvas? = null
    private var pending: InkStroke? = null
    private var dismissingPanel = false
    private var pointer = MotionEvent.INVALID_POINTER_ID

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bitmap = if (w > 0 && h > 0) {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }
        } else null
        bitmapCanvas = bitmap?.let(::Canvas)
        rebuild()
    }

    override fun onDraw(canvas: Canvas) {
        val stroke = pending
        val layer = if (stroke?.erases == true) {
            canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        } else null
        bitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (stroke != null && (!dismissingPanel || stroke.moved)) renderer.draw(canvas, stroke)
        layer?.let(canvas::restoreToCount)
        if (drawingEnabled) {
            val inset = borderPaint.strokeWidth / 2f
            canvas.drawRect(inset, inset, width - inset, height - inset, borderPaint)
        }
    }

    fun cancelStroke() {
        pointer = MotionEvent.INVALID_POINTER_ID
        pending = null
        dismissingPanel = false
        invalidate()
    }

    fun undo() {
        cancelStroke()
        if (!canUndo) return
        history.removeAt(history.lastIndex)
        rebuild()
        onHistoryChanged()
    }

    fun clear() {
        cancelStroke()
        if (!canClear) return
        history.add(DrawAction.Clear)
        bitmap?.eraseColor(Color.TRANSPARENT)
        invalidate()
        onHistoryChanged()
    }

    private fun rebuild() {
        bitmap?.eraseColor(Color.TRANSPARENT)
        bitmapCanvas?.let { canvas ->
            val first = history.indexOfLast { it == DrawAction.Clear } + 1
            for (index in first until history.size) {
                renderer.draw(canvas, (history[index] as DrawAction.Painting).stroke)
            }
        }
        invalidate()
    }

    private fun finish() {
        val stroke = pending
        if (stroke != null && (!dismissingPanel || stroke.moved)) {
            stroke.finish()
            history.add(DrawAction.Painting(stroke))
            bitmapCanvas?.let { renderer.draw(it, stroke) }
            onHistoryChanged()
        }
        cancelStroke()
    }

    // Drawing requires the screen coordinates of the gesture.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dismissingPanel = onStartGesture()
                pointer = event.getPointerId(0)
                val width = if (erasing) eraserWidth else penWidth
                pending = InkStroke(
                    brush, inkColor, width * density, erasing, event.x, event.y,
                    event.eventTime, density, penNib
                )
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                val stroke = pending
                if (index >= 0 && stroke != null) {
                    for (sample in 0 until event.historySize) {
                        stroke.append(
                            event.getHistoricalX(index, sample), event.getHistoricalY(index, sample),
                            event.getHistoricalEventTime(sample)
                        )
                    }
                    stroke.append(event.getX(index), event.getY(index), event.eventTime)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == pointer) {
                    pending?.append(event.getX(index), event.getY(index), event.eventTime)
                    finish()
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        invalidate()
        return true
    }

    companion object {
        val DEFAULT_INK = INK
    }
}
