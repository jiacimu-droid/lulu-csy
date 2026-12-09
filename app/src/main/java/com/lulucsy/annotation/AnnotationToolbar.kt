package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import kotlin.math.sin

@SuppressLint("ViewConstructor")
internal class AnnotationToolbar(
    context: Context,
    private val board: DrawingOverlayView,
    private val onMode: () -> Unit,
    private val onCollapse: () -> Unit
) : LinearLayout(context) {
    private enum class Panel { BRUSH, COLOR, ERASER }

    private var panelType: Panel? = null
    private var widthLimit = Int.MAX_VALUE / 2
    private var heightLimit = Int.MAX_VALUE
    private val panelViewport = ScrollView(context).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        visibility = GONE
        background = context.rounded(PANEL_BACKGROUND, 22, 0x171C1B19)
        elevation = context.dp(8).toFloat()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            outlineAmbientShadowColor = 0x38292119
            outlineSpotShadowColor = 0x45292119
        }
    }
    private val controls = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }
    // The handle is outside the scrolling controls, so it is always reachable.
    val dragHandle: View = object : View(context) {
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = STONE }
        override fun onDraw(canvas: Canvas) {
            for (x in -1..1) for (y in -1..1) {
                canvas.drawCircle(width / 2f + x * context.dp(5),
                    height / 2f + y * context.dp(5), context.dp(2).toFloat() * 0.75f, dot)
            }
        }
    }.apply {
        contentDescription = "拖动移动工具栏"
        background = context.ripple(Color.TRANSPARENT, 19, HAIRLINE)
    }
    private val capsule = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        background = context.rounded(CAPSULE_BACKGROUND, 22, 0x171C1B19)
        elevation = context.dp(8).toFloat()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            outlineAmbientShadowColor = 0x38292119
            outlineSpotShadowColor = 0x45292119
        }
        clipToOutline = true
    }
    private val row = LinearLayout(context).apply {
        layoutDirection = LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(8), 0, context.dp(8), 0)
    }
    private val modeIcon = context.icon(R.drawable.ic_draw_mode)
    private val modeLabel = context.label("标注", 13, WARM_WHITE, true)
    private val mode = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        setPadding(context.dp(10), 0, context.dp(10), 0)
        addView(modeIcon, LayoutParams(context.dp(14), context.dp(14)))
        addView(modeLabel, LayoutParams(-2, -2).apply { marginStart = context.dp(4) })
        overlayClick(onMode)
    }

    private val pen = iconButton(R.drawable.ic_brush, "画笔") {
        if (board.erasing) {
            board.erasing = false
            closePanel()
            refresh()
        } else togglePanel(Panel.BRUSH)
    }.apply {
        setOnLongClickListener {
            bounce()
            board.erasing = false
            togglePanel(Panel.BRUSH)
            refresh()
            true
        }
    }
    private val colorDot = ColorSwatch(context).apply {
        overlayClick { togglePanel(Panel.COLOR) }
    }
    private val erase = iconButton(R.drawable.ic_erase, "橡皮擦") {
        if (board.erasing) togglePanel(Panel.ERASER)
        else {
            board.erasing = true
            closePanel()
            refresh()
        }
    }.apply {
        setOnLongClickListener {
            bounce()
            board.erasing = true
            togglePanel(Panel.ERASER)
            refresh()
            true
        }
    }
    private val undo = iconButton(R.drawable.ic_undo, "撤回") { board.undo() }
    private val clear = iconButton(R.drawable.ic_clear, "清屏") { board.clear() }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false
        val shadow = context.dp(8)
        setPadding(shadow, shadow, shadow, shadow)

        listOf(pen, colorDot, erase, undo, clear).forEach { button ->
            row.addView(button, LayoutParams(context.dp(38), context.dp(38)))
        }
        row.addView(View(context).apply { setBackgroundColor(0x1A1C1B19) },
            LayoutParams(context.dp(1), context.dp(16)).apply {
                marginStart = context.dp(6)
                marginEnd = context.dp(6)
            }
        )
        row.addView(mode, LayoutParams(-2, context.dp(30)))
        val close = iconButton(R.drawable.ic_close, "收起，长按清空并收起", 16, LIGHT_STONE) {
            postDelayed({ if (isAttachedToWindow) onCollapse() }, 120)
        }.apply {
            setOnLongClickListener {
                bounce()
                board.clear()
                postDelayed({ if (isAttachedToWindow) onCollapse() }, 120)
                true
            }
        }
        row.addView(close, LayoutParams(context.dp(34), context.dp(38)))
        controls.addView(row, FrameLayout.LayoutParams(-2, -1))
        capsule.addView(dragHandle, LayoutParams(context.dp(32), context.dp(44)))
        capsule.addView(controls, LayoutParams(0, context.dp(44), 1f))
        addView(capsule, LayoutParams(-2, context.dp(44)))
        addView(panelViewport, LayoutParams(context.dp(264), -2).apply { topMargin = context.dp(8) })
        refresh()
    }

    fun fit(availableWidth: Int, availableHeight: Int) {
        if (widthLimit != availableWidth) {
            widthLimit = availableWidth
            requestLayout()
        }
        val capsuleWidth = capsuleSize(availableWidth)
        if (capsule.layoutParams.width != capsuleWidth) {
            capsule.layoutParams = capsule.layoutParams.apply { width = capsuleWidth }
        }
        heightLimit = (availableHeight - context.dp(52)).coerceAtLeast(1)
        sizePanel()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = minOf(MeasureSpec.getSize(widthMeasureSpec), widthLimit + paddingLeft + paddingRight)
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), heightMeasureSpec)
    }

    private fun sizePanel() {
        val body = panelViewport.getChildAt(0) ?: return
        val width = minOf(context.dp(264), widthLimit)
        body.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val height = minOf(body.measuredHeight, heightLimit)
        val params = panelViewport.layoutParams as LayoutParams
        if (params.width != width || params.height != height) {
            panelViewport.layoutParams = params.apply {
                this.width = width
                this.height = height
            }
        }
    }

    fun capsuleSize(availableWidth: Int): Int {
        row.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.makeMeasureSpec(context.dp(44), MeasureSpec.EXACTLY))
        return minOf(row.measuredWidth + context.dp(32), availableWidth)
    }

    fun refresh() {
        val drawing = board.drawingEnabled
        modeLabel.text = if (drawing) "标注" else "穿透"
        modeIcon.setImageResource(if (drawing) R.drawable.ic_draw_mode else R.drawable.ic_pass_mode)
        val modeInk = if (drawing) WARM_WHITE else SAGE
        modeIcon.setColorFilter(modeInk)
        modeLabel.setTextColor(modeInk)
        mode.background = context.ripple(
            if (drawing) INK else SAGE_WASH, 15, if (drawing) 0x26FFFFFF else HAIRLINE
        )
        mode.contentDescription = if (drawing) "标注模式，切换到穿透" else "穿透模式，切换到标注"
        val penName = if (board.brush == Brush.PRESSURE && board.penNib == PenNib.CHISEL) {
            "刀锋钢笔"
        } else board.brush.title
        pen.contentDescription = "画笔，$penName"
        select(pen, !board.erasing)
        select(erase, board.erasing)
        colorDot.tint = board.inkColor
        val name = COLOR_NAMES.getValue(board.inkColor)
        colorDot.contentDescription = "选择颜色，当前$name"
        undo.isEnabled = board.canUndo
        undo.alpha = if (board.canUndo) 1f else 0.26f
        clear.isEnabled = board.canClear
        clear.alpha = if (board.canClear) 1f else 0.26f
    }

    fun closePanel(): Boolean {
        if (panelType == null) return false
        panelType = null
        panelViewport.animate().cancel()
        panelViewport.visibility = GONE
        panelViewport.removeAllViews()
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (!board.drawingEnabled) closePanel()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    private fun iconButton(
        resource: Int,
        description: String,
        size: Int = 18,
        tint: Int = ICON_INK,
        action: () -> Unit
    ) = FrameLayout(context).apply {
        contentDescription = description
        addView(context.icon(resource, tint), FrameLayout.LayoutParams(
            context.dp(size), context.dp(size), Gravity.CENTER
        ))
        background = context.ripple(Color.TRANSPARENT, 19, HAIRLINE)
        overlayClick(action)
    }

    private fun select(view: View, active: Boolean) {
        view.isSelected = active
        view.background = context.ripple(if (active) HAIRLINE else Color.TRANSPARENT, 19, HAIRLINE)
    }

    private fun togglePanel(target: Panel) {
        val previous = panelType
        closePanel()
        if (target == previous) return
        panelType = target
        val panel = when (target) {
            Panel.BRUSH -> widthPanel(false)
            Panel.COLOR -> palette()
            Panel.ERASER -> widthPanel(true)
        }
        panelViewport.addView(panel, FrameLayout.LayoutParams(-1, -2))
        sizePanel()
        panelViewport.visibility = VISIBLE
        panelViewport.scrollTo(0, 0)
        panelViewport.alpha = 0f
        panelViewport.translationY = -context.dp(3).toFloat()
        panelViewport.animate().alpha(1f).translationY(0f).setDuration(120).start()
    }

    private fun panelColumn() = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
    }

    private fun palette() = panelColumn().apply {
        COLORS.forEachIndexed { index, group ->
            val title = if (index == 0) "文具墨色" else "莫兰迪柔和色"
            addView(context.label(title, 11, STONE, true), LayoutParams(-1, -2).apply {
                marginStart = context.dp(8)
                topMargin = context.dp(if (index == 0) 3 else 5)
            })
            val colors = LinearLayout(context).apply { gravity = Gravity.CENTER }
            group.forEach { (name, value) ->
                val color = ColorSwatch(context, 19, doubleRing = true).apply {
                    tint = value
                    isSelected = board.inkColor == value
                    contentDescription = name
                    overlayClick {
                        board.inkColor = value
                        board.erasing = false
                        refresh()
                        postDelayed({ if (panelType == Panel.COLOR) closePanel() }, 120)
                    }
                }
                colors.addView(color, LayoutParams(0, context.dp(39), 1f))
            }
            addView(colors, LayoutParams(-1, -2))
        }
    }

    @SuppressLint("SetTextI18n")
    private fun widthPanel(eraser: Boolean): View {
        val panel = panelColumn()
        val min = if (eraser) 6 else 1
        val max = if (eraser) 56 else 16
        val widths = if (eraser) intArrayOf(10, 22, 34, 48) else intArrayOf(2, 4, 8, 14)
        fun width() = if (eraser) board.eraserWidth else board.penWidth
        val preview = if (eraser) null else BrushPreview(context, board).also {
            it.background = context.rounded(0xFFF3F0E9.toInt(), 12)
            panel.addView(it, LayoutParams(-1, context.dp(40)))
        }

        val choices = mutableListOf<Pair<Brush, View>>()
        val nibOptions = if (preview != null) nibOptions(preview) else null
        if (!eraser) {
            Brush.entries.chunked(3).forEach { group ->
                val line = LinearLayout(context)
                group.forEach { brush ->
                    val choice = context.label(brush.shortTitle, 12, INK, true).apply {
                        contentDescription = brush.title
                        gravity = Gravity.CENTER
                        maxLines = 1
                        select(this, board.brush == brush)
                        overlayClick {
                            board.brush = brush
                            board.erasing = false
                            choices.forEach { (kind, view) -> select(view, kind == board.brush) }
                            nibOptions?.visibility = if (brush == Brush.PRESSURE) VISIBLE else GONE
                            sizePanel()
                            preview?.updateStroke()
                            refresh()
                        }
                    }
                    choices.add(brush to choice)
                    line.addView(choice, LayoutParams(0, context.dp(32), 1f).apply {
                        marginStart = context.dp(2)
                        marginEnd = context.dp(2)
                    })
                }
                panel.addView(line, LayoutParams(-1, -2).apply { topMargin = context.dp(3) })
            }
            if (nibOptions != null) panel.addView(nibOptions, LayoutParams(-1, context.dp(30)).apply {
                topMargin = context.dp(5)
            })
        } else {
            val heading = context.label("橡皮擦粗细", 12, STONE, true)
            panel.addView(heading)
        }

        val slider = SeekBar(context).apply {
            this.max = max - min
            progress = width() - min
            contentDescription = if (eraser) "橡皮擦粗细" else "画笔粗细"
            thumbTintList = ColorStateList.valueOf(INK)
            progressTintList = ColorStateList.valueOf(STONE)
            progressBackgroundTintList = ColorStateList.valueOf(0x291C1B19)
            setPadding(context.dp(9), 0, context.dp(9), 0)
        }
        val value = context.label("${width()} dp", 11, STONE, true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val presets = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val dots = widths.mapIndexed { index, preset ->
            WidthDot(context, 4 + index * 3).apply {
                contentDescription = "${preset} dp"
                select(this, width() == preset)
                overlayClick { slider.progress = preset - min }
                presets.addView(this, LayoutParams(0, context.dp(34), 1f))
            }
        }
        presets.addView(value, LayoutParams(context.dp(42), -1))
        panel.addView(presets, LayoutParams(-1, -2).apply { topMargin = context.dp(3) })
        panel.addView(slider, LayoutParams(-1, context.dp(30)))
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                val current = progress + min
                if (eraser) board.eraserWidth = current else board.penWidth = current
                value.text = "$current dp"
                dots.forEachIndexed { index, dot -> select(dot, current == widths[index]) }
                preview?.updateStroke()
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        return panel
    }

    private fun nibOptions(preview: BrushPreview) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        visibility = if (board.brush == Brush.PRESSURE) VISIBLE else GONE
        PenNib.entries.forEach { nib ->
            val option = context.label(nib.title, 11, STONE, true).apply {
                tag = nib
                gravity = Gravity.CENTER
                select(this, board.penNib == nib)
                overlayClick {
                    board.penNib = nib
                    val options = parent as LinearLayout
                    for (index in 0 until options.childCount) {
                        val view = options.getChildAt(index)
                        select(view, view.tag == nib)
                    }
                    preview.updateStroke()
                    refresh()
                }
            }
            addView(option, LayoutParams(0, -1, 1f).apply {
                marginStart = context.dp(4)
                marginEnd = context.dp(4)
            })
        }
    }

    private class WidthDot(context: Context, size: Int) : View(context) {
        private val radius = context.dp(size) / 2f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }

        override fun onDraw(canvas: Canvas) {
            canvas.drawCircle(width / 2f, height / 2f, radius, paint)
        }
    }

    private class BrushPreview(context: Context, private val board: DrawingOverlayView) : View(context) {
        private val renderer = InkRenderer()
        private val density = resources.displayMetrics.density
        private var sample: InkStroke? = null

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            updateStroke()
        }

        fun updateStroke() {
            val inset = context.dp(12)
            val span = width - inset * 2
            if (span <= 0) return
            val center = height / 2f
            val stroke = InkStroke(
                board.brush, board.inkColor, board.penWidth * density * 0.82f,
                false, inset.toFloat(), center, 0L, density, board.penNib
            )
            for (step in 1..42) {
                val fraction = step / 42f
                val y = center + sin(fraction * Math.PI * 5.0).toFloat() * context.dp(6)
                stroke.append(inset + fraction * span, y, (step * (3f + fraction * 10f)).toLong())
            }
            stroke.finish()
            sample = stroke
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            sample?.let { renderer.draw(canvas, it) }
        }
    }

    companion object {
        private val COLORS = listOf(
            listOf(
                "陶土红" to TERRACOTTA, "炭墨黑" to INK,
                "钢笔蓝" to 0xFF3D5A80.toInt(), "松针绿" to SAGE,
                "琥珀黄" to 0xFFD99B26.toInt(), "纯白" to Color.WHITE
            ),
            listOf(
                "干枯玫瑰" to 0xFFD48C84.toInt(), "灰藕紫" to 0xFF9A8C98.toInt(),
                "杏桃橘" to 0xFFE09F67.toInt(), "灰青绿" to 0xFF7CA59B.toInt(),
                "焦糖褐" to 0xFF8D7B68.toInt(), "雾霾蓝" to 0xFF89A4C7.toInt()
            )
        )
        private val COLOR_NAMES = COLORS.flatten().associate { (name, value) -> value to name }
    }
}
