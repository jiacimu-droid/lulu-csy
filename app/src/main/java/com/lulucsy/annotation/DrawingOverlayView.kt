package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.MotionEvent
import android.view.View

internal enum class Tool { PEN, HIGHLIGHTER, ERASER }

internal sealed interface DrawAction {
    data class Stroke(
        val path: Path,
        val x: Float,
        val y: Float,
        val moved: Boolean,
        val tool: Tool,
        val color: Int,
        val width: Float
    ) : DrawAction

    // The actions preceding this marker are the vector snapshot for undo.
    data object Clear : DrawAction
}

internal class DrawingOverlayView(context: Context) : View(context) {
    var tool = Tool.PEN
    var inkColor = Color.rgb(232, 49, 69)
    var penWidth = 4f
    var eraserWidth = 22f
    var onHistoryChanged: () -> Unit = {}
    var drawingEnabled = true
        set(value) {
            field = value
            cancelStroke()
        }

    private val history = mutableListOf<DrawAction>()
    val canUndo get() = history.isNotEmpty()
    val canClear get() = history.lastOrNull() is DrawAction.Stroke
    private val density = resources.displayMetrics.density
    private val clearMode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7058D3FF
        strokeWidth = density
        style = Paint.Style.STROKE
    }
    private var bitmap: Bitmap? = null
    private var pending: DrawAction.Stroke? = null
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var lastX = 0f
    private var lastY = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bitmap = if (w > 0 && h > 0) {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }
        } else null
        rebuild()
    }

    private fun render(canvas: Canvas, stroke: DrawAction.Stroke) {
        strokePaint.color = stroke.color
        strokePaint.alpha = if (stroke.tool == Tool.HIGHLIGHTER) 90 else 255
        strokePaint.strokeWidth = stroke.width
        strokePaint.xfermode = if (stroke.tool == Tool.ERASER) clearMode else null
        if (stroke.moved) {
            strokePaint.style = Paint.Style.STROKE
            canvas.drawPath(stroke.path, strokePaint)
        } else {
            strokePaint.style = Paint.Style.FILL
            canvas.drawCircle(stroke.x, stroke.y, stroke.width / 2f, strokePaint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val stroke = pending
        val layer = if (stroke?.tool == Tool.ERASER) {
            canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        } else null
        bitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        stroke?.let { render(canvas, it) }
        layer?.let { canvas.restoreToCount(it) }
        if (drawingEnabled) {
            val inset = density / 2f
            canvas.drawRect(inset, inset, width - inset, height - inset, borderPaint)
        }
    }

    fun cancelStroke() {
        pointer = MotionEvent.INVALID_POINTER_ID
        pending = null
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
        bitmap?.let { cache ->
            cache.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(cache)
            val first = history.indexOfLast { it == DrawAction.Clear } + 1
            for (index in first until history.size) {
                render(canvas, history[index] as DrawAction.Stroke)
            }
        }
        invalidate()
    }

    private fun append(x: Float, y: Float) {
        val stroke = pending ?: return
        if (x == lastX && y == lastY) return
        stroke.path.quadTo(lastX, lastY, (lastX + x) / 2f, (lastY + y) / 2f)
        if (!stroke.moved) pending = stroke.copy(moved = true)
        lastX = x
        lastY = y
    }

    private fun finish() {
        pending?.let { stroke ->
            if (stroke.moved) stroke.path.lineTo(lastX, lastY)
            history.add(stroke)
            bitmap?.let { render(Canvas(it), stroke) }
            onHistoryChanged()
        }
        cancelStroke()
    }

    // Each drawing gesture requires screen coordinates from the pointer.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                lastX = event.x
                lastY = event.y
                val widthDp = when (tool) {
                    Tool.PEN -> penWidth
                    Tool.HIGHLIGHTER -> penWidth * 2.8f
                    Tool.ERASER -> eraserWidth
                }
                pending = DrawAction.Stroke(
                    Path().apply { moveTo(lastX, lastY) },
                    lastX, lastY, false, tool, inkColor, widthDp * density
                )
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0) {
                    for (sample in 0 until event.historySize) {
                        append(event.getHistoricalX(index, sample), event.getHistoricalY(index, sample))
                    }
                    append(event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == pointer) {
                    append(event.getX(index), event.getY(index))
                    finish()
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        invalidate()
        return true
    }
}
