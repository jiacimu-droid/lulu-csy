package com.lulucsy.annotation

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class Brush(val title: String, val shortTitle: String) {
    PRESSURE("压感钢笔", "钢笔"),
    ROUND("经典圆笔", "圆笔"),
    MARKER("荧光马克笔", "马克笔"),
    NEON("霓虹发光笔", "霓虹笔"),
    DASH("虚线笔", "虚线笔"),
    STARDUST("星尘点点笔", "星尘笔")
}

/** Coordinates and brush settings are captured in pixels for the whole stroke. */
internal class InkStroke(
    val brush: Brush,
    val color: Int,
    val width: Float,
    val erases: Boolean,
    val x: Float,
    val y: Float,
    time: Long,
    private val density: Float
) {
    val path = Path().apply { moveTo(x, y) }
    val pressureOutline = Path()
    var moved = false
        private set

    private var lastX = x
    private var lastY = y
    private var lastTime = time
    private var middleX = x
    private var middleY = y
    private var middleRadius = width * 0.57f
    private var lastRadius = middleRadius

    fun append(x: Float, y: Float, time: Long) {
        val distance = hypot(x - lastX, y - lastY)
        if (distance == 0f) return
        val midpointX = (x + lastX) / 2f
        val midpointY = (y + lastY) / 2f
        path.quadTo(lastX, lastY, midpointX, midpointY)
        if (brush == Brush.PRESSURE && !erases) {
            val speed = distance / density / (time - lastTime).coerceAtLeast(1)
            val radius = width * (0.72f - 0.45f * (speed / 1.7f).coerceIn(0f, 1f))
            val smoothed = lastRadius * 0.58f + radius * 0.42f
            val midpointRadius = (lastRadius + smoothed) / 2f
            appendOutline(midpointX, midpointY, midpointRadius, distance)
            middleRadius = midpointRadius
            lastRadius = smoothed
        }
        middleX = midpointX
        middleY = midpointY
        lastX = x
        lastY = y
        lastTime = time
        moved = true
    }

    fun finish() {
        if (!moved) return
        path.lineTo(lastX, lastY)
        if (brush == Brush.PRESSURE && !erases) {
            appendOutline(lastX, lastY, lastRadius, hypot(lastX - middleX, lastY - middleY))
        }
    }

    private fun appendOutline(endX: Float, endY: Float, endRadius: Float, distance: Float) {
        val steps = ceil(distance / max(1f, density * 2f)).toInt().coerceIn(1, 48)
        if (!moved) pressureOutline.addCircle(middleX, middleY, middleRadius, Path.Direction.CW)
        var previousX = middleX
        var previousY = middleY
        var previousRadius = middleRadius
        for (step in 1..steps) {
            val t = step.toFloat() / steps
            val u = 1f - t
            val nextX = u * u * middleX + 2f * u * t * lastX + t * t * endX
            val nextY = u * u * middleY + 2f * u * t * lastY + t * t * endY
            val nextRadius = u * middleRadius + t * endRadius
            val dx = nextX - previousX
            val dy = nextY - previousY
            val length = hypot(dx, dy)
            if (length > 0f) {
                val nx = -dy / length
                val ny = dx / length
                pressureOutline.moveTo(previousX + nx * previousRadius, previousY + ny * previousRadius)
                pressureOutline.lineTo(previousX - nx * previousRadius, previousY - ny * previousRadius)
                pressureOutline.lineTo(nextX - nx * nextRadius, nextY - ny * nextRadius)
                pressureOutline.lineTo(nextX + nx * nextRadius, nextY + ny * nextRadius)
                pressureOutline.close()
                pressureOutline.addCircle(nextX, nextY, nextRadius, Path.Direction.CW)
            }
            previousX = nextX
            previousY = nextY
            previousRadius = nextRadius
        }
    }
}

internal class InkRenderer {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val pathMeasure = PathMeasure()
    private val position = FloatArray(2)
    private val tangent = FloatArray(2)
    private val bounds = RectF()
    private val patchBounds = Rect()
    private val source = Rect()
    private var patch: Bitmap? = null
    private var patchCanvas: Canvas? = null

    fun draw(canvas: Canvas, stroke: InkStroke) {
        ink.color = stroke.color
        ink.alpha = 255
        ink.strokeCap = Paint.Cap.ROUND
        ink.strokeJoin = Paint.Join.ROUND
        ink.strokeWidth = stroke.width
        ink.style = Paint.Style.STROKE
        ink.xfermode = null
        ink.maskFilter = null
        ink.pathEffect = null

        if (stroke.erases) {
            ink.xfermode = clear
            line(canvas, stroke)
            ink.xfermode = null
            return
        }

        when (stroke.brush) {
            Brush.PRESSURE -> {
                ink.style = Paint.Style.FILL
                if (stroke.moved) canvas.drawPath(stroke.pressureOutline, ink)
                else canvas.drawCircle(stroke.x, stroke.y, stroke.width * 0.57f, ink)
            }
            Brush.ROUND -> line(canvas, stroke)
            Brush.MARKER -> {
                ink.alpha = 95
                ink.strokeCap = Paint.Cap.BUTT
                ink.strokeWidth *= 3.1f
                if (stroke.moved) canvas.drawPath(stroke.path, ink)
                else {
                    ink.style = Paint.Style.FILL
                    val half = ink.strokeWidth / 2f
                    canvas.drawRect(stroke.x - half, stroke.y - half, stroke.x + half, stroke.y + half, ink)
                }
            }
            Brush.NEON -> {
                if (canvas.isHardwareAccelerated) drawNeonPatch(canvas, stroke)
                else drawNeon(canvas, stroke)
            }
            Brush.DASH -> {
                ink.pathEffect = DashPathEffect(
                    floatArrayOf(stroke.width * 2.2f, stroke.width * 1.8f), 0f
                )
                line(canvas, stroke)
            }
            Brush.STARDUST -> drawStardust(canvas, stroke)
        }
    }

    private fun line(canvas: Canvas, stroke: InkStroke) {
        if (stroke.moved) {
            ink.style = Paint.Style.STROKE
            canvas.drawPath(stroke.path, ink)
        } else {
            ink.style = Paint.Style.FILL
            canvas.drawCircle(stroke.x, stroke.y, ink.strokeWidth / 2f, ink)
        }
    }

    private fun drawNeon(canvas: Canvas, stroke: InkStroke) {
        ink.color = stroke.color
        ink.alpha = 205
        ink.strokeWidth = stroke.width * 1.35f
        ink.maskFilter = BlurMaskFilter(stroke.width * 0.8f, BlurMaskFilter.Blur.NORMAL)
        line(canvas, stroke)
        ink.maskFilter = null
        ink.alpha = 255
        ink.strokeWidth = stroke.width
        line(canvas, stroke)
        ink.color = Color.WHITE
        ink.strokeWidth = stroke.width * 0.42f
        line(canvas, stroke)
    }

    @Suppress("DEPRECATION")
    private fun drawNeonPatch(canvas: Canvas, stroke: InkStroke) {
        if (stroke.moved) stroke.path.computeBounds(bounds, true)
        else bounds.set(stroke.x, stroke.y, stroke.x, stroke.y)
        val padding = stroke.width * 3f + 1f
        patchBounds.set(
            floor(bounds.left - padding).toInt(), floor(bounds.top - padding).toInt(),
            ceil(bounds.right + padding).toInt(), ceil(bounds.bottom + padding).toInt()
        )
        if (!patchBounds.intersect(0, 0, canvas.width, canvas.height)) return
        val width = patchBounds.width()
        val height = patchBounds.height()
        if (patch == null || width > patch!!.width || height > patch!!.height) {
            val bitmap = Bitmap.createBitmap(
                ((width + 63) / 64) * 64, ((height + 63) / 64) * 64, Bitmap.Config.ARGB_8888
            ).apply { density = Bitmap.DENSITY_NONE }
            patch = bitmap
            patchCanvas = Canvas(bitmap)
        }
        val bitmap = checkNotNull(patch)
        val software = checkNotNull(patchCanvas)
        bitmap.eraseColor(Color.TRANSPARENT)
        val layer = software.save()
        software.translate(-patchBounds.left.toFloat(), -patchBounds.top.toFloat())
        drawNeon(software, stroke)
        software.restoreToCount(layer)
        source.set(0, 0, width, height)
        canvas.drawBitmap(bitmap, source, patchBounds, bitmapPaint)
    }

    private fun drawStardust(canvas: Canvas, stroke: InkStroke) {
        ink.style = Paint.Style.FILL
        if (!stroke.moved) {
            drawStar(canvas, stroke, stroke.x, stroke.y, 0)
            return
        }
        pathMeasure.setPath(stroke.path, false)
        val spacing = stroke.width * 1.8f
        val count = (pathMeasure.length / spacing).toInt()
        for (index in 0..count) {
            if (!pathMeasure.getPosTan(index * spacing, position, tangent)) continue
            val offset = ((index * 7 % 9) - 4) * stroke.width * 0.18f
            drawStar(
                canvas, stroke,
                position[0] - tangent[1] * offset, position[1] + tangent[0] * offset, index
            )
        }
    }

    private fun drawStar(canvas: Canvas, stroke: InkStroke, x: Float, y: Float, index: Int) {
        val radius = stroke.width * (0.23f + (index * 13 % 11) * 0.045f)
        ink.color = stroke.color
        ink.alpha = 55
        canvas.drawCircle(x, y, radius * 1.7f, ink)
        ink.alpha = 223
        canvas.drawCircle(x, y, radius, ink)
        ink.color = Color.WHITE
        ink.alpha = (100 + (index % 4) * 32f).roundToInt()
        canvas.drawCircle(x - radius * 0.21f, y - radius * 0.21f, radius * 0.34f, ink)
    }
}
