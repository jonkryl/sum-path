package com.jonkryl.sumpath

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.jonkryl.sumpath.core.MovePreview
import com.jonkryl.sumpath.core.Puzzle
import com.jonkryl.sumpath.core.RelativeToTarget
import kotlin.math.min

/** Equal square touch targets; labels fit using the platform's actual font scaling and layout. */
class PuzzleBoard(context: Context) : ViewGroup(context) {
    private var puzzle: Puzzle? = null
    private var path: List<Int> = emptyList()
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(23, 109, 120)
        strokeWidth = dp(5).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    init { setWillNotDraw(false); id = R.id.board }

    fun display(board: Puzzle, route: List<Int>, guidedNext: Int?, previews: List<MovePreview>, onTap: (Int) -> Unit) {
        if (puzzle != board) {
            removeAllViews()
            board.cells.indices.forEach { index ->
                addView(CellView(context).apply {
                    id = cellIds[index]
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onTap(index) }
                })
            }
        }
        puzzle = board
        path = route.toList()
        contentDescription = context.getString(R.string.board_description, board.size)
        val end = route.last()
        val effects = previews.associateBy(MovePreview::cell)
        board.cells.forEachIndexed { index, cell ->
            val visited = route.indexOf(index)
            val adjacent = kotlin.math.abs(index / board.size - end / board.size) +
                kotlin.math.abs(index % board.size - end % board.size) == 1
            val next = visited == -1 && adjacent && end != board.finish
            val effect = effects[index]
            val marker = buildList {
                if (index == board.start) add(context.getString(R.string.start_marker))
                if (index == board.finish) add(context.getString(R.string.finish_marker))
                if (cell.key) add(context.getString(R.string.key_marker))
            }.joinToString(" ")
            val state = buildList {
                if (index == board.start) add(context.getString(R.string.cell_start))
                if (index == board.finish) add(context.getString(R.string.cell_finish))
                if (cell.key) add(context.getString(R.string.cell_key))
                if (visited >= 0) add(context.getString(R.string.cell_visited, visited + 1))
                if (index == end) add(context.getString(R.string.cell_current))
                else if (next) add(context.getString(R.string.cell_next))
                if (index == guidedNext) add(context.getString(R.string.cell_hint))
                if (effect != null) add(context.getString(when (effect.relativeToTarget) {
                    RelativeToTarget.BELOW -> R.string.cell_preview_below
                    RelativeToTarget.EXACT -> R.string.cell_preview_exact
                    RelativeToTarget.ABOVE -> R.string.cell_preview_above
                }, effect.resultingSum))
            }.joinToString(" ") { it.trim() }
            (getChildAt(index) as CellView).show(cell.value, marker, visited + 1,
                index == end, visited >= 0, next, index == guidedNext, effect)
            getChildAt(index).contentDescription = context.getString(R.string.cell_description,
                index / board.size + 1, index % board.size + 1, cell.value, state)
            getChildAt(index).isSelected = visited >= 0
        }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = puzzle?.size ?: 4
        val available = MeasureSpec.getSize(widthMeasureSpec)
        val side = min(available, dp(440))
        setMeasuredDimension(side, side)
        val cell = side / size
        val inner = cell - dp(4)
        for (i in 0 until childCount) getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val size = puzzle?.size ?: 4
        val gap = dp(2)
        for (i in 0 until childCount) {
            val left = i % size * width / size + gap
            val top = i / size * height / size + gap
            getChildAt(i).layout(left, top, (i % size + 1) * width / size - gap,
                (i / size + 1) * height / size - gap)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        path.zipWithNext().forEach { (from, to) ->
            val a = getChildAt(from) ?: return@forEach
            val b = getChildAt(to) ?: return@forEach
            canvas.drawLine((a.left + a.right) / 2f, (a.top + a.bottom) / 2f,
                (b.left + b.right) / 2f, (b.top + b.bottom) / 2f, trail)
        }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    private class CellView(context: Context) : ViewGroup(context) {
        private val number = label(24f, true)
        private val marker = label(11f, true)
        private val step = label(9f, false)
        private var showsPreview = false
        init {
            addView(number); addView(marker); addView(step)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            minimumWidth = dp(48); minimumHeight = dp(48)
        }
        fun show(value: Int, badge: String, order: Int, current: Boolean, visited: Boolean, next: Boolean,
                 guided: Boolean, preview: MovePreview?) {
            number.text = value.toString()
            marker.text = badge
            showsPreview = preview != null
            step.text = when {
                order > 0 -> order.toString()
                preview != null -> "→${preview.resultingSum}"
                else -> ""
            }
            val ink = Color.rgb(24, 45, 70)
            val teal = Color.rgb(23, 109, 120)
            val fill = when { current -> teal; visited -> Color.rgb(213, 234, 224); else -> Color.WHITE }
            val border = when { guided -> Color.rgb(227, 162, 49); current -> ink; next -> teal; else -> Color.rgb(218, 223, 224) }
            background = GradientDrawable().apply {
                setColor(fill)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(if (guided || current) 3 else 1), border)
            }
            val textColor = if (current) Color.WHITE else ink
            number.setTextColor(textColor)
            marker.setTextColor(textColor)
            step.setTextColor(when (preview?.relativeToTarget) {
                RelativeToTarget.EXACT -> teal
                RelativeToTarget.ABOVE -> Color.rgb(156, 66, 31)
                else -> textColor
            })
        }
        private fun label(size: Float, bold: Boolean) = TextView(context).apply {
            textSize = size
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)
            val textWidth = w - dp(8)
            fitAndMeasure(number, 24f, textWidth, (h * .51f).toInt())
            fitAndMeasure(marker, 11f, textWidth, (h * .24f).toInt())
            fitAndMeasure(step, 9f, (w * if (showsPreview) .60f else .30f).toInt(), (h * .21f).toInt())
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val x = dp(4)
            val top = (height * .21f).toInt()
            number.layout(x, top, width - x, top + number.measuredHeight)
            marker.layout(x, height - marker.measuredHeight - dp(3), width - x, height - dp(3))
            step.layout(width - step.measuredWidth - dp(3), dp(2), width - dp(3), dp(2) + step.measuredHeight)
        }
        private fun fitAndMeasure(view: TextView, max: Float, width: Int, height: Int) {
            val widthSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
            val heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            var size = max
            while (true) {
                // Android 14+ scales SP nonlinearly. Measure the real TextView layout,
                // including fallback glyphs and integer line-height rounding.
                val pixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                    size, resources.displayMetrics)
                view.setTextSize(TypedValue.COMPLEX_UNIT_PX, pixels)
                view.measure(widthSpec, heightSpec)
                val layout = view.layout
                val fits = view.text.isEmpty() || (layout != null && layout.lineCount == 1 &&
                    layout.getLineWidth(0) <= width - dp(2) && layout.getLineBottom(0) <= height)
                if (fits || size <= 6f) break
                size -= .5f
            }
        }
        private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    }

    companion object {
        val cellIds = intArrayOf(R.id.cell_0, R.id.cell_1, R.id.cell_2, R.id.cell_3, R.id.cell_4,
            R.id.cell_5, R.id.cell_6, R.id.cell_7, R.id.cell_8, R.id.cell_9, R.id.cell_10,
            R.id.cell_11, R.id.cell_12, R.id.cell_13, R.id.cell_14, R.id.cell_15, R.id.cell_16,
            R.id.cell_17, R.id.cell_18, R.id.cell_19, R.id.cell_20, R.id.cell_21, R.id.cell_22,
            R.id.cell_23, R.id.cell_24)
    }
}
