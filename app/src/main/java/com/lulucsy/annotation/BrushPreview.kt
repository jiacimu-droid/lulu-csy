package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import kotlin.math.sin

@SuppressLint("ViewConstructor")
internal class BrushPreview(context: Context, private val board: DrawingOverlayView) : View(context) {
    private val renderer = InkRenderer()
    private val density = resources.displayMetrics.density
    private val samples = mutableListOf<InkStroke>()

    init {
        background = context.rounded(if (board.inkColor == Color.WHITE) STONE else 0xFFF3F0E9.toInt(), 12)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        updateStroke()
    }

    fun updateStroke() {
        val inset = context.dp(12)
        val showGlyph = (board.brush.tip != null || board.brush == Brush.ROUND) && width > context.dp(136)
        val start = if (showGlyph) height + inset else inset
        val span = width - start - inset
        if (span <= 0) return
        val pen = board.penWidth * density
        val level = board.beauty
        samples.clear()
        if (showGlyph) {
            // Five actual strokes of 永 show direction, corners, dots and taper.
            val scale = height * 0.008f
            val top = height * 0.1f
            for (line in YONG) {
                val stroke = InkStroke(
                    board.brush, board.inkColor, minOf(pen * 0.72f, scale * 10f), false,
                    inset + line[0] * scale, top + line[1] * scale, 0L, density, board.penNib, level
                )
                for (i in 2 until line.size step 2) {
                    stroke.append(inset + line[i] * scale, top + line[i + 1] * scale, i * 6L)
                }
                stroke.finish()
                samples.add(stroke)
            }
        }
        val center = height / 2f
        val stroke = InkStroke(
            board.brush, board.inkColor, pen * 0.82f,
            false, start.toFloat(), center, 0L, density, board.penNib, level
        )
        for (step in 1..48) {
            val t = step / 48f
            val wave = sin(t * Math.PI * 4.0).toFloat() * (1f - 0.46f * t)
            val y = center + wave * context.dp(if (board.brush == Brush.MARKER) 5 else 10)
            stroke.append(start + t * span, y, (step * (12f - 4.5f * t)).toLong())
        }
        stroke.finish()
        samples.add(stroke)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        samples.forEach { renderer.draw(canvas, it) }
    }

    companion object {
        private val YONG = arrayOf(
            intArrayOf(40, 6, 48, 10, 55, 17),
            intArrayOf(27, 32, 38, 30, 50, 27, 54, 29, 53, 46, 52, 68, 51, 86, 48, 91, 36, 82),
            intArrayOf(10, 51, 21, 49, 34, 46, 36, 47, 30, 60, 22, 71, 6, 82),
            intArrayOf(80, 32, 75, 39, 66, 46, 54, 52),
            intArrayOf(53, 43, 61, 56, 69, 67, 78, 75, 94, 81)
        )
    }
}
