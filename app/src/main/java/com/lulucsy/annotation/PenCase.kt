package com.lulucsy.annotation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A saved pen is a snapshot. Editing the current pen never edits a saved pen. */
internal data class SavedPen(
    val brush: Brush,
    val color: Int,
    val width: Int,
    val nib: PenNib = PenNib.PRESSURE,
    val beauty: Beauty = Beauty.NATURAL
) {
    val label: String get() = when (brush) {
        Brush.PRESSURE -> if (nib == PenNib.CHISEL) "斜尖钢笔" else "圆尖钢笔"
        Brush.SMART -> "美字·${beauty.title}"
        else -> brush.shortTitle
    }

    fun applyTo(board: DrawingOverlayView) {
        board.brush = brush
        board.inkColor = color
        board.penWidth = width
        board.rememberWidth()
        if (brush == Brush.PRESSURE) board.penNib = nib
        if (brush == Brush.SMART) board.beauty = beauty
        board.erasing = false
    }

    fun encode(): JSONObject = JSONObject().put("brush", brush.name).put("color", color)
        .put("width", width).put("nib", nib.name).put("beauty", beauty.name)

    companion object {
        fun current(board: DrawingOverlayView) = SavedPen(
            board.brush, board.inkColor, board.penWidth,
            if (board.brush == Brush.PRESSURE) board.penNib else PenNib.PRESSURE,
            if (board.brush == Brush.SMART) board.beauty else Beauty.NATURAL
        )

        fun decode(json: JSONObject): SavedPen? = runCatching {
            SavedPen(
                Brush.valueOf(json.getString("brush")), json.getInt("color"),
                json.getInt("width").coerceIn(1, 16), PenNib.valueOf(json.getString("nib")),
                Beauty.valueOf(json.getString("beauty"))
            )
        }.getOrNull()
    }
}

internal class PenCase(context: Context) {
    private val prefs = context.writingTools
    private val key = "saved_pens"
    private val items = mutableListOf<SavedPen>()
    val pens: List<SavedPen> get() = items

    init {
        val list = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrNull()
        if (list != null) for (i in 0 until list.length()) {
            list.optJSONObject(i)?.let(SavedPen::decode)?.let(items::add)
        }
    }

    fun save(pen: SavedPen, replacing: Int? = null): Boolean {
        if (pen in items) return false
        if (replacing == null) items.add(pen) else items[replacing] = pen
        persist()
        return true
    }

    fun remove(index: Int) {
        items.removeAt(index)
        persist()
    }

    private fun persist() {
        val list = JSONArray()
        items.forEach { list.put(it.encode()) }
        prefs.edit().putString(key, list.toString()).apply()
    }
}
