package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

internal const val BEAUTY_KEY = "beauty"
internal val Context.writingTools get() = getSharedPreferences("writing_tools", Context.MODE_PRIVATE)

internal sealed interface DrawAction {
    data class Painting(val stroke: InkStroke) : DrawAction

    // The preceding vector actions form the snapshot restored by undo.
    data object Clear : DrawAction
}

@SuppressLint("ViewConstructor")
internal class DrawingOverlayView(context: Context, private val practice: Boolean = false) : View(context) {
    private val preferences = context.writingTools
    private inline fun <reified T : Enum<T>> savedChoice(key: String, fallback: T): T {
        val saved = preferences.getString(key, null)
        return enumValues<T>().find { it.name == saved } ?: fallback
    }
    var brush = if (practice) Brush.SMART else
        savedChoice("brush", Brush.SMART)
        set(value) {
            field = value
            if (!practice) preferences.edit().putString("brush", value.name).apply()
        }
    var penNib = savedChoice("nib", PenNib.PRESSURE)
        set(value) {
            field = value
            preferences.edit().putString("nib", value.name).apply()
        }
    var beauty: Beauty
        get() = savedChoice(BEAUTY_KEY, Beauty.NATURAL)
        set(value) {
            preferences.edit().putString(BEAUTY_KEY, value.name).apply()
        }
    var erasing = false
    var inkColor = if (practice) DEFAULT_INK else preferences.getInt("ink", DEFAULT_INK)
        set(value) {
            field = value
            if (!practice) preferences.edit().putInt("ink", value).apply()
        }

    private val widths = Brush.entries.associateWith {
        preferences.getInt("width_${it.name}", it.defaultWidth).coerceIn(1, 16)
    }.toMutableMap()
    var penWidth: Int
        get() = widths.getValue(brush)
        set(value) { widths[brush] = value.coerceIn(1, 16) }

    fun rememberWidth() {
        preferences.edit().putInt("width_${brush.name}", penWidth).apply()
    }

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
        if (drawingEnabled && !practice) {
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
        if (practice) history.clear() else history.add(DrawAction.Clear)
        bitmap?.eraseColor(Color.TRANSPARENT)
        invalidate()
        onHistoryChanged()
    }

    fun refreshPractice() {
        if (!practice) return
        val level = beauty
        history.forEach { (it as? DrawAction.Painting)?.stroke?.refreshPractice(level) }
        rebuild()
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
            stroke.finish(keepSamples = practice)
            history.add(DrawAction.Painting(stroke))
            bitmapCanvas?.let { renderer.draw(it, stroke) }
            onHistoryChanged()
        }
        cancelStroke()
    }

    private fun MotionEvent.stylusPressure(index: Int, sample: Int = -1): Float {
        if (getToolType(index) != MotionEvent.TOOL_TYPE_STYLUS) return Float.NaN
        return if (sample < 0) getPressure(index) else getHistoricalPressure(index, sample)
    }

    // Drawing requires the screen coordinates of the gesture.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (practice) parent?.requestDisallowInterceptTouchEvent(true)
                dismissingPanel = onStartGesture()
                pointer = event.getPointerId(0)
                val width = if (erasing) eraserWidth else penWidth
                pending = InkStroke(
                    brush, inkColor, width * density, erasing, event.x, event.y,
                    event.eventTime, density, penNib, beauty, event.stylusPressure(0)
                )
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                val stroke = pending
                if (index >= 0 && stroke != null) {
                    for (sample in 0 until event.historySize) {
                        stroke.append(
                            event.getHistoricalX(index, sample), event.getHistoricalY(index, sample),
                            event.getHistoricalEventTime(sample), event.stylusPressure(index, sample)
                        )
                    }
                    stroke.append(event.getX(index), event.getY(index), event.eventTime, event.stylusPressure(index))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == pointer) {
                    pending?.append(event.getX(index), event.getY(index), event.eventTime, event.stylusPressure(index))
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
