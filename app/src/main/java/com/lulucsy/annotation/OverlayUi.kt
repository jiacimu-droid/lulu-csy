package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal val PAPER = 0xFFF6F4EF.toInt()
internal val INK = 0xFF1C1B19.toInt()
internal val ICON_INK = 0xFF2C2A27.toInt()
internal val STONE = 0xFF76726A.toInt()
internal val LIGHT_STONE = 0xFFA6A198.toInt()
internal val TERRACOTTA = 0xFFC85A32.toInt()
internal val SAGE = 0xFF4E6E5D.toInt()
internal val SAGE_WASH = 0x1C4E6E5D
internal val HAIRLINE = 0x141C1B19
internal val CAPSULE_BACKGROUND = 0xE0FFFEFB.toInt()
internal val PANEL_BACKGROUND = 0xF0FFFEFB.toInt()
internal val WARM_WHITE = 0xFFFAF9F5.toInt()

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

@SuppressLint("ViewConstructor")
internal class ColorSwatch(
    context: Context,
    diameter: Int = 17,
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
        ink.strokeWidth = density
        ink.color = Color.WHITE
        canvas.drawCircle(x, y, radius + density / 2f, ink)
        ink.color = if (doubleRing && isSelected) STONE else 0x521C1B19
        canvas.drawCircle(x, y, radius + density * 1.5f, ink)
        if (doubleRing && isSelected) {
            ink.color = INK
            canvas.drawCircle(x, y, radius + density * 3.5f, ink)
        }
    }
}

internal class FloatingBall(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEBFFFEFB.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = 0x1A1C1B19
    }
    private val glyph = checkNotNull(context.getDrawable(R.drawable.ic_brush)).mutate().apply {
        setTint(ICON_INK)
    }
    private val inkDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TERRACOTTA }
    private val glyphSize = context.dp(18)

    init {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x01000000)
        }
        elevation = context.dp(4).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
                outline.alpha = 0.35f
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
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
        canvas.drawCircle(x - context.dp(10), y + context.dp(9), density * 2f, inkDot)
    }
}

/** Shared by the home practice sheet and the live pen palette. */
@SuppressLint("ViewConstructor")
internal class BeautySelector(
    context: Context,
    private val board: DrawingOverlayView,
    compact: Boolean = false,
    private val onChange: () -> Unit = {}
) : LinearLayout(context) {
    // The overlay can be used over the home page without pausing its activity.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == BEAUTY_KEY) {
            refresh()
            onChange()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.writingTools.registerOnSharedPreferenceChangeListener(listener)
        refresh()
    }

    override fun onDetachedFromWindow() {
        context.writingTools.unregisterOnSharedPreferenceChangeListener(listener)
        super.onDetachedFromWindow()
    }

    init {
        val pad = context.dp(3)
        setPadding(pad, pad, pad, pad)
        background = context.rounded(0x101C1B19, 24)
        Beauty.entries.forEach { level ->
            val option = context.label(level.title, if (compact) 12 else 14, STONE, true).apply {
                gravity = Gravity.CENTER
                contentDescription = "美化强度，${level.title}"
                overlayClick { board.beauty = level }
            }
            addView(option, LayoutParams(0, -1, 1f))
        }
        refresh()
    }

    private fun refresh() {
        val current = board.beauty
        Beauty.entries.forEachIndexed { i, level ->
            val option = getChildAt(i) as TextView
            val active = level == current
            option.isSelected = active
            option.setTextColor(if (active) WARM_WHITE else 0xFF5E5B54.toInt())
            option.background = context.ripple(if (active) INK else Color.TRANSPARENT, 24, HAIRLINE)
        }
    }
}
