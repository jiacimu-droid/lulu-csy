package com.lulucsy.annotation

import kotlin.math.abs

internal enum class Brush(
    val title: String,
    val shortTitle: String,
    val defaultWidth: Int = 4,
    val tip: WritingTip? = null
) {
    SMART("智能美字笔", "美字笔", 4, WritingTip.SMART),
    PRESSURE("压感钢笔", "钢笔", 4, WritingTip.PRESSURE),
    GEL("细字中性笔", "中性笔", 2, WritingTip.GEL),
    FINELINER("小楷秀丽笔", "秀丽笔", 4, WritingTip.FINELINER),
    INK("水墨毛笔", "毛笔", 7, WritingTip.INK),
    CURSIVE("行书笔", "行书笔", 5, WritingTip.CURSIVE),
    BENT("弯尖美工笔", "美工笔", 5, WritingTip.BENT),
    PENCIL("石墨铅笔", "铅笔", 3, WritingTip.PENCIL),
    ROUND("经典圆笔", "圆笔"),
    MARKER("荧光马克笔", "马克笔", 6),
    NEON("霓虹发光笔", "霓虹笔"),
    DASH("虚线笔", "虚线笔"),
    STARDUST("星尘点点笔", "星尘笔")
}

internal enum class PenNib(val title: String) {
    PRESSURE("压感圆尖"),
    CHISEL("刀锋斜尖")
}

/** Radii and taper distances are multiples of the selected pen width. */
internal enum class WritingTip(val entry: Float, val taper: Float = 0f) {
    PRESSURE(0.49f),
    GEL(0.43f),
    FINELINER(0.31f, 1.8f),
    INK(0.23f, 2.8f),
    CURSIVE(0.17f, 3.7f),
    BENT(0.37f),
    PENCIL(0.35f),
    SMART(0.32f, 2.7f);

    // Finger input often reports a constant pressure of 1. Use speed in that
    // case. A stylus contributes real pressure, including historical samples.
    fun radius(speed: Float, pressure: Float, unitX: Float, unitY: Float): Float {
        val slow = 1f - (speed / 1.7f).coerceIn(0f, 1f)
        val load = if (pressure.isFinite() && pressure > 0f) {
            0.25f * slow + 0.75f * pressure.coerceAtMost(1f)
        } else slow
        val vertical = abs(unitY)
        return when (this) {
            PRESSURE -> 0.27f + 0.45f * load
            GEL -> 0.41f + 0.055f * load
            FINELINER -> (0.17f + 0.42f * load) * (0.76f + 0.32f * vertical)
            INK -> (0.12f + 0.67f * load) * (0.86f + 0.2f * vertical)
            CURSIVE -> (0.09f + 0.49f * load) * if (unitY < -0.15f) 0.65f else 1f
            BENT -> (0.19f + 0.51f * abs(0.24f * unitX + 0.97f * unitY)) * (0.82f + 0.18f * load)
            PENCIL -> 0.26f + 0.19f * load
            SMART -> (0.26f + 0.32f * load) * (0.83f + 0.25f * vertical)
        }
    }

    fun finishScale(form: StrokeForm, beauty: Beauty, progress: Float, remaining: Float): Float {
        if (taper == 0f) return if (this == PRESSURE) 0.72f else 0.92f
        val lift = (remaining / taper).coerceIn(0f, 1f)
        if (this != SMART) return 0.07f + 0.93f * lift
        val body = when (form) {
            StrokeForm.HORIZONTAL -> 0.75f + 0.38f * progress
            StrokeForm.VERTICAL -> 1.22f
            StrokeForm.LEFT_FALLING -> 1.22f - 0.70f * progress
            StrokeForm.RIGHT_FALLING -> 0.68f + 0.93f * progress
            StrokeForm.TURN -> 1.04f
            else -> 1f
        }
        val end = when (form) {
            StrokeForm.DOT -> 0.9f
            StrokeForm.HORIZONTAL -> 0.78f
            StrokeForm.LEFT_FALLING, StrokeForm.RIGHT_FALLING -> 0.03f
            else -> 0.2f
        }
        val shaped = body * (end + (1f - end) * lift)
        return 1f + beauty.amount * (shaped - 1f)
    }
}
