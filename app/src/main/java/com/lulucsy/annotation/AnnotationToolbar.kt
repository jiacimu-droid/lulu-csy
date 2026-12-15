package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar

@SuppressLint("ViewConstructor")
internal class AnnotationToolbar(
    context: Context,
    private val board: DrawingOverlayView,
    private val onMode: () -> Unit,
    private val onCollapse: () -> Unit
) : FrameLayout(context) {
    private enum class Panel { BRUSH, COLOR, ERASER, PENS }
    private val penCase = PenCase(context)

    private var panelType: Panel? = null
    var onGeometryChanged: () -> Unit = {}
    var onRotate: () -> Unit = {}
    private val gap = context.dp(8)
    private var vertical = false
    private var stripLength = 0
    private val stripThickness = context.dp(44)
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
    private val dragHandle = object : View(context) {
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = STONE }
        override fun onDraw(canvas: Canvas) {
            for (x in -1..1) for (y in -1..1) {
                canvas.drawCircle(width / 2f + x * context.dp(5),
                    height / 2f + y * context.dp(5), context.dp(2).toFloat() * 0.75f, dot)
            }
        }
    }.apply {
        overlayClick { onRotate() }
        background = context.ripple(Color.TRANSPARENT, 19, HAIRLINE)
    }
    val capsule = ToolbarStrip(context).apply {
        gravity = Gravity.CENTER
        layoutDirection = LAYOUT_DIRECTION_LTR
        background = context.rounded(CAPSULE_BACKGROUND, 22, 0x171C1B19)
        elevation = context.dp(8).toFloat()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            outlineAmbientShadowColor = 0x38292119
            outlineSpotShadowColor = 0x45292119
        }
        clipToOutline = true
    }
    private val caseButton = context.label("笔盒", 12, SAGE, true).apply {
        gravity = Gravity.CENTER
        contentDescription = "笔盒"
        background = context.ripple(SAGE_WASH, 15, HAIRLINE)
        overlayClick { togglePanel(Panel.PENS) }
    }
    private val modeIcon = context.icon(R.drawable.ic_draw_mode)
    private val modeLabel = context.label("标注", 13, WARM_WHITE, true).apply {
        maxLines = 1
        gravity = Gravity.CENTER
    }
    private val mode = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        addView(modeIcon, LinearLayout.LayoutParams(context.dp(14), context.dp(14)))
        addView(modeLabel, LinearLayout.LayoutParams(-2, -2).apply { marginStart = context.dp(4) })
        overlayClick(onMode)
    }

    private val pen = iconButton(R.drawable.ic_brush, "画笔") {
        if (board.erasing) {
            board.erasing = false
            closePanel()
            refresh()
        } else togglePanel(Panel.BRUSH)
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
    }
    private val undo = iconButton(R.drawable.ic_undo, "撤回") { board.undo() }
    private val clear = iconButton(R.drawable.ic_clear, "清屏") { board.clear() }

    private val close = iconButton(R.drawable.ic_close, "收起，长按清空并收起", 16, LIGHT_STONE) {
        collapse()
    }
    private val tools = listOf(pen, colorDot, erase, undo, clear)

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        clipChildren = false
        clipToPadding = false
        capsule.addView(dragHandle)
        tools.forEach { capsule.addView(it) }
        capsule.addView(caseButton, 3)
        capsule.addView(mode)
        capsule.addView(close)
        capsule.onHold(pen) {
            pen.bounce()
            board.erasing = false
            togglePanel(Panel.BRUSH)
            refresh()
        }
        capsule.onHold(erase) {
            erase.bounce()
            board.erasing = true
            togglePanel(Panel.ERASER)
            refresh()
        }
        capsule.onHold(close) {
            close.bounce()
            board.clear()
            collapse()
        }
        addView(capsule)
        addView(panelViewport)
        refresh()
    }

    private fun collapse() {
        postDelayed({ if (isAttachedToWindow) onCollapse() }, 120)
    }

    /** Size the strip independently of any open panel and keep every button in reach. */
    fun fit(area: Rect, preferVertical: Boolean): Size {
        val width = area.width() - 2 * gap
        val height = area.height() - 2 * gap
        val upright = when {
            width < context.dp(280) && height > width -> true
            height < context.dp(280) && width > height -> false
            else -> preferVertical
        }
        // Reserve a little horizontal travel on phones, without shrinking the
        // buttons further on very narrow displays. Upright frees the full width.
        val horizontal = minOf(width, (width - context.dp(20)).coerceIn(context.dp(296), context.dp(344)))
        val length = maxOf(1, if (upright) minOf(context.dp(342), height) else horizontal)
        if (stripLength != length || vertical != upright) {
            stripLength = length
            vertical = upright
            capsule.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            val end = context.dp(4)
            capsule.setPadding(0, 0, if (vertical) 0 else end, if (vertical) end else 0)
            dragHandle.contentDescription = if (vertical) "拖动工具栏，轻点横排" else "拖动工具栏，轻点竖排"
            val compact = vertical || length < context.dp(344)
            modeIcon.visibility = if (compact) GONE else VISIBLE
            modeLabel.textSize = if (compact) 12f else 13f
            modeLabel.layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                marginStart = if (compact) 0 else context.dp(4)
            }
            fun cell(along: Int, across: Int, weight: Float = 0f) =
                if (vertical) LinearLayout.LayoutParams(context.dp(across), context.dp(along), weight)
                else LinearLayout.LayoutParams(context.dp(along), context.dp(across), weight)
            dragHandle.layoutParams = cell(34, 44)
            tools.forEach { it.layoutParams = cell(0, 38, 1f) }
            caseButton.layoutParams = cell(36, 32)
            mode.layoutParams = when {
                vertical -> cell(36, 36)
                compact -> cell(44, 30)
                else -> cell(64, 30)
            }
            close.layoutParams = cell(0, 38, 1f)
        }
        val w = if (vertical) stripThickness else stripLength
        val h = if (vertical) stripLength else stripThickness
        return Size(w + 2 * gap, h + 2 * gap)
    }

    // Anchor the strip, then unfold the panel into the roomier side. Only move
    // the window temporarily if the two views cannot fit there together.
    fun windowBounds(area: Rect, anchor: Rect): Rect {
        val bar = Rect(anchor).apply { inset(gap, gap) }
        val bounds = Rect(bar)
        val panel = Rect()
        val body = panelViewport.getChildAt(0)
        if (body != null) {
            val maxWidth = area.width() - 2 * gap - if (vertical) bar.width() + gap else 0
            val maxHeight = if (vertical) area.height() - 2 * gap else
                maxOf(area.bottom - bar.bottom, bar.top - area.top) - 2 * gap
            val width = minOf(context.dp(264), maxWidth).coerceAtLeast(1)
            body.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
            val height = minOf(body.measuredHeight, maxHeight).coerceAtLeast(1)
            val x = when {
                !vertical -> (bar.centerX() - width / 2).coerceIn(
                    area.left + gap, maxOf(area.left + gap, area.right - gap - width)
                )
                bar.centerX() <= area.centerX() -> bar.right + gap
                else -> bar.left - gap - width
            }
            val y = when {
                vertical -> (bar.centerY() - height / 2).coerceIn(
                    area.top + gap, maxOf(area.top + gap, area.bottom - gap - height)
                )
                bar.centerY() <= area.centerY() -> bar.bottom + gap
                else -> bar.top - gap - height
            }
            panel.set(x, y, x + width, y + height)
            bounds.union(panel)
        }
        bounds.inset(-gap, -gap)
        fun place(view: View, rect: Rect) {
            val x = rect.left - bounds.left
            val y = rect.top - bounds.top
            val params = view.layoutParams as FrameLayout.LayoutParams
            if (params.width != rect.width() || params.height != rect.height() ||
                params.leftMargin != x || params.topMargin != y) {
                view.layoutParams = params.apply {
                    width = rect.width()
                    height = rect.height()
                    leftMargin = x
                    topMargin = y
                }
            }
        }
        place(capsule, bar)
        if (body != null) place(panelViewport, panel)
        bounds.offsetTo(
            bounds.left.coerceIn(area.left, maxOf(area.left, area.right - bounds.width())),
            bounds.top.coerceIn(area.top, maxOf(area.top, area.bottom - bounds.height()))
        )
        return bounds
    }

    fun stripX() = capsule.left - gap
    fun stripY() = capsule.top - gap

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
        val name = COLOR_NAMES[board.inkColor] ?: "自选色"
        colorDot.contentDescription = "选择颜色，当前$name"
        undo.isEnabled = board.canUndo
        undo.alpha = if (board.canUndo) 1f else 0.26f
        clear.isEnabled = board.canClear
        clear.alpha = if (board.canClear) 1f else 0.26f
    }

    // Keep the pen case open for repeated one-tap switches while writing.
    fun dismissForDrawing(): Boolean = panelType != Panel.PENS && closePanel()

    fun closePanel(): Boolean {
        if (panelType == null) return false
        panelType = null
        panelViewport.animate().cancel()
        panelViewport.visibility = GONE
        panelViewport.removeAllViews()
        onGeometryChanged()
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
            Panel.PENS -> PenCasePanel(context, board, penCase, ::refresh, onGeometryChanged)
            Panel.BRUSH -> widthPanel(false)
            Panel.COLOR -> palette()
            Panel.ERASER -> widthPanel(true)
        }
        panelViewport.addView(panel, FrameLayout.LayoutParams(-1, -2))
        onGeometryChanged()
        panelViewport.visibility = VISIBLE
        panelViewport.scrollTo(0, 0)
        panelViewport.alpha = 0f
        panelViewport.translationY = -context.dp(3).toFloat()
        panelViewport.animate().alpha(1f).translationY(0f).setDuration(120).start()
    }

    private fun panelColumn() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
    }

    private fun palette() = panelColumn().apply {
        COLORS.forEachIndexed { index, group ->
            val title = if (index == 0) "文具墨色" else "莫兰迪柔和色"
            addView(context.label(title, 11, STONE, true), LinearLayout.LayoutParams(-1, -2).apply {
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
                colors.addView(color, LinearLayout.LayoutParams(0, context.dp(39), 1f))
            }
            addView(colors, LinearLayout.LayoutParams(-1, -2))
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
            panel.addView(it, LinearLayout.LayoutParams(-1, context.dp(52)))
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
        if (preview != null) {
            val choices = mutableListOf<Pair<Brush, View>>()
            val nibOptions = nibOptions(preview)
            val beauty = BeautySelector(context, board, compact = true, preview::updateStroke).apply {
                visibility = if (board.brush == Brush.SMART) VISIBLE else GONE
            }
            fun choose(brush: Brush) {
                board.brush = brush
                board.erasing = false
                slider.progress = board.penWidth - min
                choices.forEach { (kind, view) -> select(view, kind == brush) }
                nibOptions.visibility = if (brush == Brush.PRESSURE) VISIBLE else GONE
                beauty.visibility = if (brush == Brush.SMART) VISIBLE else GONE
                onGeometryChanged()
                preview.updateStroke()
                refresh()
            }
            fun choice(brush: Brush) = context.label(brush.shortTitle, 12, INK, true).apply {
                contentDescription = brush.title
                gravity = Gravity.CENTER
                maxLines = 1
                select(this, board.brush == brush)
                overlayClick { choose(brush) }
                choices.add(brush to this)
            }
            val smart = choice(Brush.SMART).apply {
                text = "智能美字笔   ·   抬笔自动修饰"
                setTextColor(SAGE)
            }
            panel.addView(smart, LinearLayout.LayoutParams(-1, context.dp(36)).apply {
                topMargin = context.dp(5)
            })
            panel.addView(beauty, LinearLayout.LayoutParams(-1, context.dp(36)).apply {
                topMargin = context.dp(4)
                bottomMargin = context.dp(3)
            })
            Brush.entries.filterNot { it == Brush.SMART }.chunked(3).forEach { group ->
                val line = LinearLayout(context)
                group.forEach { brush ->
                    line.addView(choice(brush), LinearLayout.LayoutParams(0, context.dp(34), 1f).apply {
                        marginStart = context.dp(2)
                        marginEnd = context.dp(2)
                    })
                }
                panel.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(3) })
            }
            panel.addView(nibOptions, LinearLayout.LayoutParams(-1, context.dp(32)).apply {
                topMargin = context.dp(5)
            })
        } else {
            panel.addView(context.label("橡皮擦粗细", 12, STONE, true))
        }

        val value = context.label("${width()} dp", 11, STONE, true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val presets = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val dots = widths.mapIndexed { index, preset ->
            WidthDot(context, 4 + index * 3).apply {
                contentDescription = "${preset} dp"
                select(this, width() == preset)
                overlayClick {
                    slider.progress = preset - min
                    if (!eraser) board.rememberWidth()
                }
                presets.addView(this, LinearLayout.LayoutParams(0, context.dp(34), 1f))
            }
        }
        presets.addView(value, LinearLayout.LayoutParams(context.dp(42), -1))
        panel.addView(presets, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(3) })
        panel.addView(slider, LinearLayout.LayoutParams(-1, context.dp(30)))
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                val current = progress + min
                if (eraser) board.eraserWidth = current else board.penWidth = current
                value.text = "$current dp"
                dots.forEachIndexed { index, dot -> select(dot, current == widths[index]) }
                preview?.updateStroke()
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) {
                if (!eraser) board.rememberWidth()
            }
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
            addView(option, LinearLayout.LayoutParams(0, -1, 1f).apply {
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

    companion object {
        private val COLORS = listOf(
            listOf(
                "陶土红" to TERRACOTTA, "炭墨黑" to INK,
                "钢笔蓝" to 0xFF3D5A80.toInt(), "松针绿" to SAGE,
                "琥珀黄" to 0xFFD99B26.toInt(), "荧光黄" to 0xFFFFDA29.toInt(), "纯白" to Color.WHITE
            ),
            listOf(
                "干枯玫瑰" to 0xFFD48C84.toInt(), "灰藕紫" to 0xFF9A8C98.toInt(),
                "杏桃橘" to 0xFFE09F67.toInt(), "灰青绿" to 0xFF7CA59B.toInt(),
                "焦糖褐" to 0xFF8D7B68.toInt(), "雾霾蓝" to 0xFF89A4C7.toInt()
            )
        )
        val COLOR_NAMES = COLORS.flatten().associate { (name, value) -> value to name }
    }
}
