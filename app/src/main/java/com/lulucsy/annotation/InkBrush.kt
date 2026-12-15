package com.lulucsy.annotation

import android.graphics.Bitmap
import android.graphics.BitmapShader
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
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Coordinates and brush settings are captured in pixels for the whole stroke. */
internal class InkStroke(
    val brush: Brush,
    val color: Int,
    val width: Float,
    val erases: Boolean,
    val x: Float,
    val y: Float,
    time: Long,
    private val density: Float,
    val penNib: PenNib = PenNib.PRESSURE,
    private var beauty: Beauty = Beauty.NATURAL,
    pressure: Float = Float.NaN
) {
    val path = Path().apply { moveTo(x, y) }
    val penOutline = Path()
    private val chisel = if (brush == Brush.PRESSURE && !erases && penNib == PenNib.CHISEL) {
        Chisel(width).also { it.stamp(penOutline, x, y) }
    } else null
    private val tip = if (!erases && chisel == null) brush.tip else null
    private var samples = if (tip != null && tip.taper > 0f) {
        arrayListOf(InkPoint(x, y, time, pressure))
    } else null
    private var trace: Trace? = Trace(time, pressure)
    var moved = false
        private set

    fun append(x: Float, y: Float, time: Long, pressure: Float = Float.NaN) {
        val live = trace ?: return
        val distance = hypot(x - live.lastX, y - live.lastY)
        if (distance == 0f || ((tip != null || chisel != null) && distance < density * 0.4f)) return
        samples?.add(InkPoint(x, y, time, pressure))
        live.append(x, y, time, pressure)
        moved = true
    }

    fun refreshPractice(level: Beauty) {
        if (level == beauty || samples == null) return
        beauty = level
        finish(keepSamples = true)
    }

    fun finish(keepSamples: Boolean = false) {
        val points = samples
        if (moved && points != null) {
            // Paint live incrementally. Only on lift do we know the stroke's form
            // and how far its tip is from each sample (independent of event rate).
            val refined = if (brush == Brush.SMART) Handwriting.refine(points, density, width, beauty)
                else RefinedStroke(StrokeForm.CURVE, points)
            val marks = refined.points
            var length = 0f
            for (i in 1..marks.lastIndex) length += marks[i].distance(marks[i - 1])
            penOutline.rewind()
            val first = marks.first()
            val final = Trace(first.time, first.pressure, length, refined.form)
            for (i in 1..marks.lastIndex) {
                val mark = marks[i]
                final.append(mark.x, mark.y, mark.time, mark.pressure)
            }
            trace = final
        }
        if (moved) trace?.finish()
        // Only the home sheet needs to compare the same gesture at different strengths.
        trace = null
        if (!keepSamples) samples = null
    }

    private inner class Trace(
        private var lastTime: Long,
        pressure: Float,
        private val total: Float = 0f,
        private val form: StrokeForm = StrokeForm.CURVE
    ) {
        var lastX = x
        var lastY = y
        private var middleX = x
        private var middleY = y
        private var middleRadius = width * (tip?.entry ?: 0.5f) *
            if (pressure.isFinite() && pressure > 0f) 0.58f + 0.6f * pressure.coerceAtMost(1f) else 1f
        private var lastRadius = middleRadius
        private var speed = 0f
        private var travelled = 0f
        private var middleDistance = 0f

        fun append(x: Float, y: Float, time: Long, pressure: Float) {
            val dx = x - lastX
            val dy = y - lastY
            val distance = hypot(dx, dy)
            if (distance == 0f) return
            val mx = (x + lastX) / 2f
            val my = (y + lastY) / 2f
            if (tip == null && chisel == null) {
                path.quadTo(lastX, lastY, mx, my)
            } else {
                val sampleSpeed = distance / density / (time - lastTime).coerceAtLeast(1)
                speed += (sampleSpeed.coerceAtMost(3f) - speed) * 0.45f
                val radius = width * (tip?.radius(speed, pressure, dx / distance, dy / distance) ?: 0.5f)
                val smoothing = if (tip == WritingTip.BENT || tip == WritingTip.SMART) 0.7f else 0.42f
                val smoothed = lastRadius + (radius - lastRadius) * smoothing
                val midpoint = (lastRadius + smoothed) / 2f
                val endDistance = travelled + distance / 2f
                // Preserve a deliberate bend instead of rounding off a large
                // part of a sparsely sampled horizontal-to-vertical stroke.
                if (tip == WritingTip.SMART && form == StrokeForm.TURN) {
                    val ax = lastX - middleX
                    val ay = lastY - middleY
                    val before = hypot(ax, ay)
                    if (before >= 2f * density && distance >= 4f * density &&
                        ax * dx + ay * dy < 0.42f * before * distance) {
                        val t = beauty.amount
                        val cx = middleX + ax * t
                        val cy = middleY + ay * t
                        val cd = middleDistance + (travelled - middleDistance) * t
                        appendOutline(cx, cy, lastRadius, cd)
                        middleX = cx
                        middleY = cy
                        middleRadius = lastRadius
                        middleDistance = cd
                    }
                }
                appendOutline(mx, my, midpoint, endDistance)
                middleRadius = midpoint
                lastRadius = smoothed
                middleDistance = endDistance
            }
            travelled += distance
            middleX = mx
            middleY = my
            lastX = x
            lastY = y
            lastTime = time
        }

        fun finish() {
            if (tip == null && chisel == null) {
                path.lineTo(lastX, lastY)
                return
            }
            val endRadius = if (tip != null && tip.taper == 0f) {
                lastRadius * tip.finishScale(form, beauty, 1f, 0f)
            } else lastRadius
            appendOutline(lastX, lastY, endRadius, travelled)
        }

        private fun scale(at: Float): Float {
            if (total <= 0f || tip == null) return 1f
            // Cap the tapered section for short strokes so dots and hooks stay visible.
            val tail = minOf(width, total * 0.42f / tip.taper)
            return tip.finishScale(form, beauty, at / total, (total - at) / tail)
        }

        private fun appendOutline(endX: Float, endY: Float, endRadius: Float, endDistance: Float) {
            val distance = endDistance - middleDistance
            val steps = ceil(distance / max(1f, density * 1.6f)).toInt().coerceIn(1, 64)
            var previousX = middleX
            var previousY = middleY
            var previousRadius = middleRadius * scale(middleDistance)
            if (middleDistance == 0f && chisel == null) {
                penOutline.addCircle(middleX, middleY, previousRadius, Path.Direction.CW)
            }
            for (step in 1..steps) {
                val t = step.toFloat() / steps
                val u = 1f - t
                val nextX = u * u * middleX + 2f * u * t * lastX + t * t * endX
                val nextY = u * u * middleY + 2f * u * t * lastY + t * t * endY
                val nextRadius = (u * middleRadius + t * endRadius) * scale(middleDistance + distance * t)
                val dx = nextX - previousX
                val dy = nextY - previousY
                val length = hypot(dx, dy)
                if (length > 0f) {
                    if (chisel != null) {
                        chisel.sweep(penOutline, previousX, previousY, nextX, nextY)
                    } else {
                        val nx = -dy / length
                        val ny = dx / length
                        penOutline.moveTo(previousX + nx * previousRadius, previousY + ny * previousRadius)
                        penOutline.lineTo(previousX - nx * previousRadius, previousY - ny * previousRadius)
                        penOutline.lineTo(nextX - nx * nextRadius, nextY - ny * nextRadius)
                        penOutline.lineTo(nextX + nx * nextRadius, nextY + ny * nextRadius)
                        penOutline.close()
                        penOutline.addCircle(nextX, nextY, nextRadius, Path.Direction.CW)
                    }
                }
                previousX = nextX
                previousY = nextY
                previousRadius = nextRadius
            }
        }
    }

    /** A broad, fixed-angle rectangle swept along the smoothed centerline. */
    private class Chisel(width: Float) {
        // Cosine and sine of 35 degrees, with a narrow edge perpendicular to the broad edge.
        private val broadX = width * 0.68f * 0.81915f
        private val broadY = -width * 0.68f * 0.57358f
        private val narrowX = width * 0.11f * 0.57358f
        private val narrowY = width * 0.11f * 0.81915f
        private val x = floatArrayOf(-broadX - narrowX, broadX - narrowX, broadX + narrowX, -broadX + narrowX)
        private val y = floatArrayOf(-broadY - narrowY, broadY - narrowY, broadY + narrowY, -broadY + narrowY)

        fun stamp(outline: Path, atX: Float, atY: Float) {
            outline.moveTo(atX + x[0], atY + y[0])
            for (index in 1..3) outline.lineTo(atX + x[index], atY + y[index])
            outline.close()
        }

        fun sweep(outline: Path, fromX: Float, fromY: Float, toX: Float, toY: Float) {
            val dx = toX - fromX
            val dy = toY - fromY
            for (index in 0..3) {
                val next = (index + 1) % 4
                // Trailing edges span the strip; clockwise contours keep overlaps filled.
                if ((x[next] - x[index]) * dy - (y[next] - y[index]) * dx <= 0f) continue
                outline.moveTo(fromX + x[index], fromY + y[index])
                outline.lineTo(fromX + x[next], fromY + y[next])
                outline.lineTo(toX + x[next], toY + y[next])
                outline.lineTo(toX + x[index], toY + y[index])
                outline.close()
            }
            stamp(outline, toX, toY)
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
    private var pencilColor = 0
    private var pencilGrain: BitmapShader? = null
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
        ink.shader = null

        if (stroke.erases) {
            ink.xfermode = clear
            line(canvas, stroke)
            ink.xfermode = null
            return
        }

        when (stroke.brush) {
            Brush.SMART, Brush.PRESSURE, Brush.GEL, Brush.INK, Brush.CURSIVE,
            Brush.BENT, Brush.FINELINER, Brush.PENCIL -> {
                ink.style = Paint.Style.FILL
                if (stroke.brush == Brush.PENCIL) ink.shader = graphite(stroke.color)
                if (!stroke.penOutline.isEmpty) canvas.drawPath(stroke.penOutline, ink)
                else {
                    val radius = if (stroke.brush == Brush.PRESSURE) 0.57f else 0.46f
                    canvas.drawCircle(stroke.x, stroke.y, stroke.width * radius, ink)
                }
            }
            Brush.ROUND -> line(canvas, stroke)
            Brush.MARKER -> {
                ink.alpha = 88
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

    // Fixed paper grain prevents the pencil from flickering while writing or replaying undo.
    private fun graphite(color: Int): BitmapShader {
        if (pencilGrain == null || pencilColor != color) {
            val noise = java.util.Random(73)
            val pixels = IntArray(64 * 64) {
                val alpha = 50 + noise.nextInt(185)
                (color and 0x00FFFFFF) or (alpha shl 24)
            }
            val tile = Bitmap.createBitmap(pixels, 64, 64, Bitmap.Config.ARGB_8888)
            pencilGrain = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            pencilColor = color
        }
        return checkNotNull(pencilGrain)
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
