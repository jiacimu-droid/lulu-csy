package com.lulucsy.annotation

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** The home page uses the same pen and strength settings as the overlay, but its own history. */
internal class PracticeSheet(context: Context) : FrameLayout(context) {
    private val configuration = resources.configuration
    private val largePortrait = configuration.screenWidthDp >= 600 &&
        configuration.screenHeightDp >= configuration.screenWidthDp
    val board = DrawingOverlayView(context, practice = true).apply {
        contentDescription = "智能美字笔试写区"
    }
    private val lake = ImageView(context).apply {
        setImageResource(R.drawable.lake)
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.FIT_CENTER
        if (configuration.screenWidthDp >= 640) {
            val mist = IntArray(12) { PAPER and 0x00FFFFFF }
            mist[0] = PAPER
            mist[mist.lastIndex] = PAPER
            foreground = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, mist)
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val title = sample()
    private val reset = context.label("重新试写", 13, SAGE, true).apply {
        gravity = Gravity.CENTER
        background = context.ripple(0xCAFFFFFF.toInt(), 24, HAIRLINE)
        overlayClick {
            board.clear()
            showSample(true)
        }
    }

    init {
        val art = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(View(context), LinearLayout.LayoutParams(-1, context.dp(12), 1.15f))
            addView(title, LinearLayout.LayoutParams(-1, -2))
            addView(View(context), LinearLayout.LayoutParams(-1, context.dp(14), 0.75f))
            addView(lake, LinearLayout.LayoutParams(-1, -2))
            addView(View(context), LinearLayout.LayoutParams(-1, 0, 0.22f))
        }
        addView(art, LayoutParams(-1, -1))
        addView(board, LayoutParams(-1, -1))
        addView(reset, LayoutParams(context.dp(92), context.dp(48), Gravity.TOP or Gravity.END).apply {
            marginEnd = context.dp(18)
        })
        board.onStartGesture = {
            showSample(false)
            false
        }
        showSample(true)
    }

    private fun showSample(show: Boolean) {
        title.visibility = if (show) VISIBLE else INVISIBLE
        lake.alpha = if (show) 1f else 0.22f
        reset.visibility = if (show) GONE else VISIBLE
    }

    private fun sample() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val script = context.resources.getFont(R.font.zhi_mang_xing)
        val headline = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            val phrase = context.label("见字如面", 60, INK).apply {
                typeface = script
                setAutoSizeTextTypeUniformWithConfiguration(24, if (largePortrait) 84 else 66, 1, TypedValue.COMPLEX_UNIT_DIP)
                maxLines = 1
                includeFontPadding = false
                gravity = Gravity.CENTER
            }
            val seal = context.label("浮\n墨", 12, Color.WHITE).apply {
                typeface = script
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                background = context.rounded(TERRACOTTA, 3)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                rotation = -4f
            }
            addView(phrase, LinearLayout.LayoutParams(0, context.dp(if (largePortrait) 110 else 84), 1f))
            addView(seal, LinearLayout.LayoutParams(context.dp(17), context.dp(33)).apply {
                topMargin = context.dp(18)
            })
        }
        val span = if (largePortrait) 382 else minOf(288, configuration.screenWidthDp - 36)
        addView(headline, LinearLayout.LayoutParams(context.dp(span), -2).apply {
            marginEnd = context.dp(10)
        })
        addView(context.label("在这里试写，抬笔自动美化", 14, 0xFF67655F.toInt()).apply {
            letterSpacing = 0.06f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = context.dp(8)
            marginStart = context.dp(18)
            marginEnd = context.dp(18)
        })
    }
}
