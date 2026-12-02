package local.caloriecounter

import android.content.Intent
import android.os.SystemClock
import android.widget.Chronometer
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.google.android.material.R as MaterialR

// Home cards for water and fasting, and sharing the diary as text.

private const val MAX_WATER_ML = 10_000

fun MainActivity.waterCard(box: LinearLayout, day: String) {
    val drunk = store.water(day)
    val goal = store.waterGoal
    box.addView(heading("Water"))
    box.addView(text("$drunk of $goal ml"), spaced(top = R.dimen.space_xs))
    box.addView(LinearProgressIndicator(this).apply {
        max = goal
        progress = drunk.coerceAtMost(goal)
        trackColor = getColor(R.color.track)
        // Material 3 Expressive wavy progress.
        waveAmplitude = px(R.dimen.bar_wave)
        setWavelength(px(R.dimen.bar_wavelength))
        trackThickness = px(R.dimen.bar)
    }, spaced(top = R.dimen.space_s))
    fun add(ml: Int) = outlined("+$ml ml") {
        store.setWater(day, (store.water(day) + ml).coerceAtMost(MAX_WATER_ML))
        render()
    }
    fun gap() = weighted().apply { marginEnd = px(R.dimen.space_s) }
    box.addView(hrow(add(250) to gap(), add(500) to weighted()), spaced(top = R.dimen.space_s))
    box.addView(link("Edit amount or goal") {
        val total = number("Water on this day (ml)", drunk.toDouble())
        val target = number("Daily goal (ml)", goal.toDouble())
        form("Water", listOf(total.layout, target.layout), "Save") {
            val ml = total.amount()
            val newGoal = target.amount(positive = true)
            if (newGoal != null && newGoal !in 500.0..5000.0) target.edit.error = "Enter 500 to 5000"
            if (ml != null && ml > MAX_WATER_ML) total.edit.error = "Enter at most $MAX_WATER_ML"
            val ok = ml != null && ml <= MAX_WATER_ML && newGoal != null && newGoal in 500.0..5000.0
            if (ok) {
                store.setWater(day, ml!!.toInt())
                store.waterGoal = newGoal!!.toInt()
                render()
            }
            ok
        }
    }, spaced())
}

fun MainActivity.fastingCard(box: LinearLayout, startQuiz: () -> Unit) {
    box.addView(heading("Fasting timer"))
    val body = store.body
    if (!canFast(body, store.weights().firstOrNull()?.second)) {
        store.stopFast()
        if (body == null) {
            box.addView(muted("Take the quiz first, so the app can check that fasting is suitable. " +
                "Saving the quiz replaces your daily targets."), spaced(top = R.dimen.space_xs))
            box.addView(outlined("Take the quiz", startQuiz), spaced(top = R.dimen.space_s))
        } else {
            box.addView(muted("The timer is off for under-18s and for a BMI under 18.5."),
                spaced(top = R.dimen.space_xs))
        }
        return
    }
    val fast = store.fast
    if (fast == null) {
        var hours = FAST_HOURS.first()
        box.addView(muted("Hours fasting : hours for eating. Not suitable if you are pregnant, " +
            "breastfeeding, have diabetes or have had an eating disorder. Ask a doctor if unsure."),
            spaced(top = R.dimen.space_xs))
        box.addView(chips(FAST_HOURS.map { "$it:${24 - it}" }, 0) { hours = FAST_HOURS[it] },
            spaced(top = R.dimen.space_s))
        box.addView(button("Start fast") { store.startFast(System.currentTimeMillis(), hours); render() },
            spaced(top = R.dimen.space_s))
        return
    }
    val (start, hours) = fast
    val goalMillis = hours * 3_600_000L
    fun elapsed() = System.currentTimeMillis() - start
    val end = Instant.ofEpochMilli(start + goalMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
    val status = muted("")
    fun update() {
        val value = if (elapsed() >= goalMillis) "$hours h goal reached. You can end your fast."
        else "$hours h goal ends $end"
        if (status.text.toString() != value) status.text = value
    }
    update()
    box.addView(Chronometer(this).apply {
        base = SystemClock.elapsedRealtime() - elapsed()
        textSize = 32f
        setTextColor(getColor(R.color.on_surface))
        setOnChronometerTickListener { update() }
        start()
    }, spaced(top = R.dimen.space_s))
    box.addView(status, spaced())
    box.addView(outlined("End fast") { confirm("End this fast?", "End fast") { store.stopFast(); render() } },
        spaced(top = R.dimen.space_s))
}

/** Asks for a period, then hands the text to Android's share menu. Nothing is sent until the user picks an app. */
fun MainActivity.shareDiary() {
    val periods = listOf(1, 7, 30)
    MaterialAlertDialogBuilder(this).setTitle("Share diary")
        .setItems(arrayOf("Today", "Last 7 days", "Last 30 days")) { _, picked ->
            val today = LocalDate.now()
            val days = (periods[picked] - 1 downTo 0).map { store.dayLog(today.minusDays(it.toLong())) }
                .filter { it.entries.isNotEmpty() || it.exercises.isNotEmpty() || it.waterMl > 0 || it.steps > 0 }
            if (days.isEmpty()) toast("Nothing logged in this period.")
            else startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, diaryText(days)),
                "Share diary",
            ))
        }
        .setNegativeButton("Cancel", null).show()
}
