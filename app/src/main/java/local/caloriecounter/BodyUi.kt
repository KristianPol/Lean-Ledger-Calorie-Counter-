package local.caloriecounter

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate

// Body measurements and the side by side photo comparison.

fun MainActivity.measurementsCard(box: LinearLayout) {
    val days = store.measurements()
    box.addView(heading("Body measurements"))
    if (days.isEmpty()) box.addView(muted("Track chest, waist, hips, upper arm and thigh in cm."),
        spaced(top = R.dimen.space_xs))
    for ((key, label) in MEASURES) {
        val (day, latest, change) = measureSummary(days, key) ?: continue
        val since = if (change == 0.0) "" else ", ${if (change > 0) "+" else ""}${change.show()} cm since the start"
        box.addView(listRow(label, "$day$since", "${latest.show()} cm") { measureDetail(key, label) }, spaced())
        box.addView(divider())
    }
    box.addView(button("Log measurements") { measureDialog(LocalDate.now().toString()) },
        spaced(top = R.dimen.space_s))
}

/** Empty fields are not recorded. Clearing every field removes the day. */
private fun MainActivity.measureDialog(day: String, saved: () -> Unit = {}) {
    val current = store.measurements()[day].orEmpty()
    val inputs = MEASURES.map { (key, label) -> key to number("$label (cm)", current[key]) }
    val hint = muted("Measure the same way each time. Leave a field empty to skip it.")
    form("Measurements on $day", listOf<View>(hint) + inputs.map { it.second.layout }, "Save") {
        val values = inputs.filter { it.second.string.isNotEmpty() }.map { (key, input) ->
            val value = parseAmount(input.string)?.takeIf { it in MEASURE_CM }
            if (value == null) input.edit.error = "Enter 10 to 300"
            key to value
        }
        val ok = values.all { it.second != null }
        if (ok) {
            store.setMeasurements(day, values.associate { it.first to it.second!! })
            render()
            saved()
        }
        ok
    }
}

private fun MainActivity.measureDetail(key: String, label: String) {
    val screen = screen(label)
    fun show() {
        screen.body.removeAllViews()
        val values = store.measurements().entries.mapNotNull { (day, v) -> v[key]?.let { day to it } }
            .sortedByDescending { it.first }
        if (values.isEmpty()) return screen.close()
        card(screen.body) { box ->
            box.addView(heading("$label (cm)"))
            box.addView(
                LineChartView(this, values.map { LocalDate.parse(it.first) to it.second },
                    what = "$label chart", unit = "cm"),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(R.dimen.chart)),
            )
        }
        card(screen.body) { box ->
            box.addView(muted("Tap a day to change its measurements."))
            values.forEach { (day, value) ->
                box.addView(listRow(day, null, "${value.show()} cm") { measureDialog(day, ::show) }, spaced())
                box.addView(divider())
            }
        }
    }
    show()
}

fun MainActivity.photoCompareCard(box: LinearLayout) {
    val days = store.weights().map { it.first }.filter { store.photo(it).exists() }.sorted()
    box.addView(heading("Compare photos"))
    if (days.size < 2) {
        box.addView(muted("Add progress photos to two weigh-ins to compare them. Tap a weigh-in below to add one."),
            spaced(top = R.dimen.space_xs))
    } else {
        box.addView(button("Compare two photos") { comparePhotos(days) }, spaced(top = R.dimen.space_s))
    }
}

/** [days] have photos, oldest first. */
private fun MainActivity.comparePhotos(days: List<String>) {
    val screen = screen("Compare photos")
    val picked = mutableListOf(days.first(), days.last())
    val weights = store.weights().toMap()
    fun show() {
        screen.body.removeAllViews()
        val columns = picked.mapIndexed { side, day ->
            column(R.dimen.space_xs).apply {
                val photo = ImageView(context).apply {
                    adjustViewBounds = true
                    contentDescription = "Progress photo for $day"
                }
                addView(outlined(day) {
                    MaterialAlertDialogBuilder(this@comparePhotos).setTitle("Choose a photo")
                        .setItems(days.toTypedArray()) { _, i -> picked[side] = days[i]; show() }.show()
                }, spaced())
                addView(muted(weights[day]?.let { "${it.show()} kg" } ?: "").centered(), spaced())
                addView(photo, spaced(top = R.dimen.space_s))
                loadPhoto(store.photo(day), photo)
            }
        }
        screen.body.addView(hrow(columns[0] to weighted(), columns[1] to weighted())
            .apply { gravity = android.view.Gravity.TOP }, spaced())
        val before = weights[picked[0]]
        val after = weights[picked[1]]
        if (before != null && after != null) screen.body.addView(muted(
            "Weight difference: ${if (after > before) "+" else ""}${(after - before).show()} kg",
        ).centered(), spaced(top = R.dimen.space_m))
    }
    show()
}
