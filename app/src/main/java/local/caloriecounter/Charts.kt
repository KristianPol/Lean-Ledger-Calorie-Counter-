package local.caloriecounter

import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import android.graphics.Path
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

/** The wavy calorie ring, coloured by macro. [slices] are end points (parts of the ring) and colours, in order. */
class MacroRingView(context: Context, private val slices: List<Pair<Float, Int>>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.ring_width)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val wave = resources.getDimension(R.dimen.ring_wave) * 0.7f

    override fun onDraw(canvas: Canvas) {
        val centre = width / 2f
        val radius = centre - paint.strokeWidth / 2 - wave
        paint.color = context.getColor(R.color.track)
        canvas.drawCircle(centre, centre, radius, paint)
        // Longest first: each shorter slice is drawn over it, which leaves rounded joins without gaps.
        var drawn = 0f
        val visible = slices.filter { (end, _) -> (end > drawn + 0.001f).also { if (it) drawn = end } }
        for ((end, color) in visible.asReversed()) {
            paint.color = color
            val path = Path()
            val steps = maxOf(2, (end * 180).toInt())
            for (i in 0..steps) {
                val t = i.toFloat() / steps * end.coerceAtMost(0.9995f) * 2 * PI.toFloat()
                val r = radius + wave * sin(t * 16)
                val x = centre + r * sin(t)
                val y = centre - r * cos(t)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, paint)
        }
    }
}

/** Water drunk, as a pool filling up or as a row of glasses of [cup] ml. */
class WaterView(context: Context, private val ml: Int, private val goal: Int, private val cup: Int, private val pool: Boolean) :
    View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.primary) }
    private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.track) }
    private val density = resources.displayMetrics.density
    private val count = ((goal + cup - 1) / cup).coerceIn(1, 24)
    private val perRow = 8

    init {
        contentDescription = "$ml of $goal ml of water"
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val rows = (count + perRow - 1) / perRow
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), ((if (pool) 140 else rows * 52) * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (pool) drawPool(canvas) else drawGlasses(canvas)
    }

    private fun drawPool(canvas: Canvas) {
        val corner = 24 * density
        val shape = Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), corner, corner, Path.Direction.CW) }
        canvas.clipPath(shape)
        canvas.drawPaint(empty)
        val level = (ml.toFloat() / goal).coerceIn(0f, 1f)
        if (level <= 0) return
        val amp = if (level < 1) 5 * density else 0f
        val top = height - level * height
        // Two waves out of step give the surface some depth.
        for ((shift, alpha) in listOf(PI.toFloat() to 110, 0f to 255)) {
            val water = Path().apply {
                moveTo(0f, height.toFloat())
                var x = 0f
                while (x <= width + 4) {
                    lineTo(x, top + amp * sin(x / (28 * density) + shift))
                    x += 4
                }
                lineTo(width.toFloat(), height.toFloat())
                close()
            }
            fill.alpha = alpha
            canvas.drawPath(water, fill)
        }
    }

    private fun drawGlasses(canvas: Canvas) {
        val cell = width.toFloat() / perRow
        val w = minOf(cell * 0.72f, 30 * density)
        val h = 42 * density
        for (i in 0 until count) {
            val left = (i % perRow) * cell + (cell - w) / 2
            val top = (i / perRow) * 52 * density + 5 * density
            val glass = Path().apply {
                moveTo(left, top)
                lineTo(left + w, top)
                lineTo(left + w * 0.82f, top + h)
                lineTo(left + w * 0.18f, top + h)
                close()
            }
            val level = ((ml - i * cup).toFloat() / cup).coerceIn(0f, 1f)
            canvas.save()
            canvas.clipPath(glass)
            canvas.drawPath(glass, empty)
            canvas.drawRect(left, top + h * (1 - level), left + w, top + h, fill)
            canvas.restore()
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
