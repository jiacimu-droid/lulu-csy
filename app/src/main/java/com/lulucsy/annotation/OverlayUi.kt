package com.lulucsy.annotation

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

internal val ACCENT_BLUE = 0xFF3B82F6.toInt()
internal val ACCENT_GREEN = 0xFF10B981.toInt()
internal val SELECTED_BLUE = 0x333B82F6
internal val CAPSULE_BACKGROUND = 0xE61A1D24.toInt()
internal val PANEL_BACKGROUND = 0xF01A1D24.toInt()

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    stroke?.let { setStroke(dp(1), it) }
}

internal fun Context.ripple(fill: Int, radius: Int, touchColor: Int) = RippleDrawable(
    ColorStateList.valueOf(touchColor), rounded(fill, radius), rounded(Color.WHITE, radius)
)

internal fun Context.label(value: String, size: Int, tint: Int, medium: Boolean = false) = TextView(this).apply {
    text = value
    textSize = size.toFloat()
    setTextColor(tint)
    if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

internal fun Context.icon(resource: Int, tint: Int = Color.WHITE) = ImageView(this).apply {
    setImageResource(resource)
    setColorFilter(tint)
    scaleType = ImageView.ScaleType.FIT_CENTER
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun View.bounce() {
    animate().cancel()
    scaleX = 0.9f
    scaleY = 0.9f
    animate().scaleX(1f).scaleY(1f).setDuration(120).start()
}

internal fun View.overlayClick(action: () -> Unit) {
    isFocusable = true
    setOnClickListener {
        bounce()
        action()
    }
}

internal class ColorSwatch(
    context: Context,
    diameter: Int = 20,
    private val doubleRing: Boolean = false
) : View(context) {
    private val radius = context.dp(diameter) / 2f
    private val density = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    var tint = DrawingOverlayView.DEFAULT_INK
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        ink.style = Paint.Style.FILL
        ink.color = tint
        canvas.drawCircle(x, y, radius, ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = density * if (doubleRing) 1f else 2f
        ink.color = when {
            !doubleRing -> 0xB3FFFFFF.toInt()
            isSelected -> 0xE6FFFFFF.toInt()
            else -> 0x38FFFFFF
        }
        canvas.drawCircle(x, y, radius + ink.strokeWidth / 2f, ink)
        if (doubleRing && isSelected) {
            ink.color = Color.WHITE
            canvas.drawCircle(x, y, radius + density * 3f, ink)
        }
    }
}

internal class FloatingBall(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE01A1D24.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.5f
    }
    private val glyph = checkNotNull(context.getDrawable(R.drawable.ic_brush)).mutate()
    private val glyphSize = context.dp(21)

    init {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x01000000)
        }
        elevation = context.dp(8).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
                outline.alpha = 0.8f
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        ring.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            0xFF60A5FA.toInt(), 0xFFA78BFA.toInt(), Shader.TileMode.CLAMP
        )
        val left = (w - glyphSize) / 2
        val top = (h - glyphSize) / 2
        glyph.setBounds(left, top, left + glyphSize, top + glyphSize)
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val radius = minOf(x, y) - ring.strokeWidth / 2f
        canvas.drawCircle(x, y, radius, fill)
        canvas.drawCircle(x, y, radius, ring)
        glyph.draw(canvas)
    }
}
