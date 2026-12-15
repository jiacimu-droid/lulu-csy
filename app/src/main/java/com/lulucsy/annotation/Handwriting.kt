package com.lulucsy.annotation

import kotlin.math.abs
import kotlin.math.hypot

internal enum class Beauty(val title: String, val amount: Float) {
    LIGHT("轻柔", 0.32f), NATURAL("自然", 0.72f), STRONG("明显", 0.98f)
}

internal enum class StrokeForm { DOT, HORIZONTAL, VERTICAL, LEFT_FALLING, RIGHT_FALLING, TURN, CURVE }

internal data class InkPoint(val x: Float, val y: Float, val time: Long, val pressure: Float = Float.NaN) {
    fun distance(other: InkPoint) = hypot(x - other.x, y - other.y)
}

internal data class RefinedStroke(val form: StrokeForm, val points: List<InkPoint>)

/** Per-stroke geometry only. No text conversion, model downloads or access to the underlying screen. */
internal object Handwriting {
    fun refine(points: List<InkPoint>, density: Float, width: Float, beauty: Beauty): RefinedStroke {
        val first = points.first()
        val last = points.last()
        val dx = last.x - first.x
        val dy = last.y - first.y
        val chord = first.distance(last)
        val reach = (width * 0.9f + density * (3f + beauty.amount * 5f))
            .coerceIn(4f * density, 14f * density)
        var length = 0f
        var deviation = 0f
        var furthest = 0f
        var backtrack = 0f
        val ux = if (chord > 0f) dx / chord else 0f
        val uy = if (chord > 0f) dy / chord else 0f
        for (i in 1..points.lastIndex) {
            val p = points[i]
            length += p.distance(points[i - 1])
            val x = p.x - first.x
            val y = p.y - first.y
            val along = x * ux + y * uy
            furthest = maxOf(furthest, along)
            backtrack = maxOf(backtrack, furthest - along)
            deviation = maxOf(deviation, abs(x * uy - y * ux))
        }
        if (length < 4f * density) return RefinedStroke(StrokeForm.DOT, points)

        // Work in the writer's own coordinate frame so an intentional slant survives.
        val axisAligned = abs(dy) <= abs(dx) * 0.24f || abs(dx) <= abs(dy) * 0.22f
        val tolerance = if (axisAligned) {
            minOf((4f + 6f * beauty.amount) * density, chord * (0.05f + 0.075f * beauty.amount) + density)
        } else minOf(4f * density, chord * 0.044f + density)
        val direct = chord >= 7f * density && backtrack < 1.5f * density && deviation < tolerance
        var hasTurn = false
        val result = points.mapIndexed { index, p ->
            if (index == 0 || index == points.lastIndex) return@mapIndexed p
            val shiftX: Float
            val shiftY: Float
            if (direct) {
                val normal = (p.x - first.x) * uy - (p.y - first.y) * ux
                shiftX = -uy * normal
                shiftY = ux * normal
            } else {
                // Sample by distance, not just by event count. Preserve corners and hooks.
                var a = index - 1
                var b = index + 1
                while (a > 0 && index - a < 8 && p.distance(points[a]) < reach) a--
                while (b < points.lastIndex && b - index < 8 && p.distance(points[b]) < reach) b++
                val left = points[a]
                val right = points[b]
                val inLength = p.distance(left)
                val outLength = p.distance(right)
                val product = inLength * outLength
                if (product == 0f) return@mapIndexed p
                val cosine = ((p.x - left.x) * (right.x - p.x) +
                    (p.y - left.y) * (right.y - p.y)) / product
                if (cosine < 0.42f) {
                    hasTurn = true
                    return@mapIndexed p
                }
                val t = inLength / (inLength + outLength)
                val weight = ((cosine - 0.42f) / 0.58f).coerceIn(0f, 1f)
                shiftX = (left.x + t * (right.x - left.x) - p.x) * weight
                shiftY = (left.y + t * (right.y - left.y) - p.y) * weight
            }
            val limit = if (direct) tolerance else (2f + 3f * beauty.amount) * density
            val factor = beauty.amount * limit / maxOf(limit, hypot(shiftX, shiftY))
            p.copy(x = p.x + shiftX * factor, y = p.y + shiftY * factor)
        }
        val form = when {
            direct && abs(dy) <= abs(dx) * 0.24f -> StrokeForm.HORIZONTAL
            direct && abs(dx) <= abs(dy) * 0.22f -> StrokeForm.VERTICAL
            hasTurn -> StrokeForm.TURN
            dy > 0f && abs(dx) > 0.22f * dy && length < 1.28f * chord ->
                if (dx < 0f) StrokeForm.LEFT_FALLING else StrokeForm.RIGHT_FALLING
            else -> StrokeForm.CURVE
        }
        return RefinedStroke(form, result)
    }
}
