package local.caloriecounter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import java.time.LocalDate

/** A ring split into coloured shares. The label in the middle is a separate view. */
class DonutView(context: Context, private val parts: List<Pair<Float, Int>>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.donut_width)
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val inset = paint.strokeWidth / 2
        val sum = parts.sumOf { it.first.toDouble() }.toFloat()
        fun arc(start: Float, sweep: Float, color: Int) {
            paint.color = color
            canvas.drawArc(inset, inset, width - inset, height - inset, start, sweep, false, paint)
        }
        if (sum <= 0) return arc(0f, 360f, context.getColor(R.color.track))
        var start = -90f
        // Rounded ends need a gap between slices, or they overlap. A single slice is a full ring.
        val visible = parts.count { it.first > 0 }
        val gap = if (visible > 1) 14f else 0f
        for ((value, color) in parts) {
            val sweep = value / sum * 360
            if (sweep > 0) arc(start + gap / 2, (sweep - gap).coerceAtLeast(0.1f), color)
            start += sweep
        }
    }
}

/** Weight over time, oldest on the left. Horizontal spacing follows the dates. */
class LineChartView(
    context: Context, history: List<Pair<LocalDate, Double>>,
    /** Smoothed values for the same dates. When given, the weigh-ins are drawn as dots only. */
    private val trend: List<Pair<LocalDate, Double>> = emptyList(),
    /** Used to describe the chart to screen readers. */
    what: String = "Weight chart", unit: String = "kg",
) : View(context) {
    private val points = history.sortedBy { it.first }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.primary)
        strokeWidth = resources.getDimension(R.dimen.chart_line)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.on_surface_variant) }
    private val grid = Paint().apply { color = context.getColor(R.color.track); strokeWidth = 2f }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.on_surface_variant)
        textSize = resources.getDimension(R.dimen.chart_text)
    }

    init {
        contentDescription = if (points.isEmpty()) "$what: no data" else
            "$what from ${points.first().second.show()} $unit on ${points.first().first} " +
                "to ${points.last().second.show()} $unit on ${points.last().first}"
    }

    override fun onDraw(canvas: Canvas) {
        if (points.isEmpty()) return
        val values = (points + trend).map { it.second }
        val low = values.min()
        val high = values.max()
        val range = (high - low).takeIf { it > 0 } ?: 1.0
        val text = label.textSize
        val left = label.measureText("000.0") + text / 2
        val right = width - text / 2
        val top = text
        val bottom = height - text * 2
        val first = points.first().first.toEpochDay()
        val days = (points.last().first.toEpochDay() - first).coerceAtLeast(1)
        fun x(d: LocalDate) =
            if (points.size == 1) (left + right) / 2 else left + (right - left) * (d.toEpochDay() - first) / days
        fun y(kg: Double) =
            if (high == low) (top + bottom) / 2 else (bottom - (bottom - top) * (kg - low) / range).toFloat()

        for (kg in listOf(low, high).distinct()) {
            canvas.drawLine(left, y(kg), right, y(kg), grid)
            canvas.drawText(kg.show(), 0f, y(kg) + text / 3, label)
        }
        val joined = trend.ifEmpty { points }.sortedBy { it.first }
        joined.zipWithNext { a, b -> canvas.drawLine(x(a.first), y(a.second), x(b.first), y(b.second), line) }
        val dots = if (trend.isEmpty()) line else dot
        for ((d, kg) in points) canvas.drawCircle(x(d), y(kg), line.strokeWidth * 2, dots)
        canvas.drawText(points.first().first.toString(), left, height - text / 2, label)
        if (points.size > 1) {
            val end = points.last().first.toString()
            canvas.drawText(end, right - label.measureText(end), height - text / 2, label)
        }
    }
}
