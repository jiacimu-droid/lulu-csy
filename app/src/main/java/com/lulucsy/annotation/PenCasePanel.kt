package com.lulucsy.annotation

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

@SuppressLint("ViewConstructor")
internal class PenCasePanel(
    context: Context,
    private val board: DrawingOverlayView,
    private val penCase: PenCase,
    private val onUse: () -> Unit,
    private val onResize: () -> Unit
) : LinearLayout(context) {
    private var editing: Int? = null
    private val heading = context.label("", 12, INK, true).apply { gravity = Gravity.CENTER_VERTICAL }
    private val cells = mutableListOf<View>()

    init {
        orientation = VERTICAL
        setPadding(context.dp(9), context.dp(8), context.dp(9), context.dp(9))
        rebuild()
    }

    private fun action(title: String, tint: Int = SAGE, block: () -> Unit) =
        context.label(title, 12, tint, true).apply {
            gravity = Gravity.CENTER
            background = context.ripple(SAGE_WASH, 16, HAIRLINE)
            overlayClick(block)
        }

    private fun rebuild() {
        removeAllViews()
        cells.clear()
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        (heading.parent as? LinearLayout)?.removeView(heading)
        top.addView(heading, LayoutParams(0, -2, 1f).apply { marginStart = context.dp(6) })
        val slot = editing
        if (slot == null) {
            top.addView(action("＋ 存入当前笔") {
                if (penCase.save(SavedPen.current(board))) {
                    reload()
                    post { (parent as? ScrollView)?.fullScroll(FOCUS_DOWN) }
                } else heading.text = "这支笔已在笔盒里"
            }, LayoutParams(context.dp(94), context.dp(36)))
        } else {
            top.addView(action("用当前笔替换") {
                if (penCase.save(SavedPen.current(board), slot)) reload()
                else heading.text = "已存过"
            }, LayoutParams(context.dp(88), context.dp(36)))
            top.addView(action("删除", TERRACOTTA) {
                penCase.remove(slot)
                reload()
            }, LayoutParams(context.dp(46), context.dp(36)).apply { marginStart = context.dp(4) })
            top.addView(action("取消") { reload() },
                LayoutParams(context.dp(46), context.dp(36)).apply { marginStart = context.dp(4) })
        }
        addView(top, LayoutParams(-1, -2))
        if (penCase.pens.isEmpty()) {
            addView(context.label("还没有保存的笔", 13, STONE).apply {
                gravity = Gravity.CENTER
            }, LayoutParams(-1, context.dp(56)))
        }
        penCase.pens.chunked(3).forEachIndexed { row, group ->
            val line = LinearLayout(context)
            repeat(3) { col ->
                val index = row * 3 + col
                val cell = group.getOrNull(col)?.let { penCell(index, it) } ?: View(context)
                line.addView(cell, LayoutParams(0, context.dp(62), 1f).apply {
                    marginStart = context.dp(2)
                    marginEnd = context.dp(2)
                })
            }
            addView(line, LayoutParams(-1, -2).apply { topMargin = context.dp(5) })
        }
        refreshSelection()
    }

    private fun penCell(index: Int, pen: SavedPen) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        orientation = VERTICAL
        val name = AnnotationToolbar.COLOR_NAMES[pen.color] ?: "自选色"
        contentDescription = "${pen.label}，$name，${pen.width} dp"
        val line = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            addView(ColorSwatch(context, 14).apply { tint = pen.color },
                LayoutParams(context.dp(22), context.dp(23)))
            addView(context.label("${pen.width} dp", 11, INK))
        }
        addView(line)
        addView(context.label(pen.label, 12, INK, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        })
        overlayClick {
            if (editing == null) {
                pen.applyTo(board)
                refreshSelection()
                onUse()
            } else reload()
        }
        setOnLongClickListener {
            reload(index)
            this@PenCasePanel.post { (this@PenCasePanel.parent as? ScrollView)?.scrollTo(0, 0) }
            true
        }
        cells.add(this)
    }

    private fun refreshSelection() {
        val pen = SavedPen.current(board)
        heading.text = editing?.let { "第 ${it + 1} 支" }
            ?: if (cells.isEmpty()) "我的笔盒" else "点选换笔 · 长按管理"
        cells.forEachIndexed { i, view ->
            val selected = editing?.let { it == i } ?: (!board.erasing && penCase.pens[i] == pen)
            view.isSelected = selected
            view.background = if (selected) context.rounded(SAGE_WASH, 14, SAGE)
                else context.ripple(HAIRLINE, 14, HAIRLINE)
        }
    }

    private fun reload(selected: Int? = null) {
        editing = selected
        rebuild()
        onResize()
    }
}
