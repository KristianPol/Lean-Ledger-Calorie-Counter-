package local.caloriecounter

import android.content.Context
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

// How the water card looks. A device-only choice, so it stays out of backups.
private fun MainActivity.waterPrefs() = getSharedPreferences("look", Context.MODE_PRIVATE)

private val WATER_STYLES = listOf("pool" to "Pool", "glasses" to "Glasses", "bar" to "Bar")

fun MainActivity.waterCard(box: LinearLayout, day: String) {
    val drunk = store.water(day)
    val goal = store.waterGoal
    val style = waterPrefs().getString("waterStyle", "pool")
    val cup = waterPrefs().getInt("waterCup", 250)
    box.addView(heading("Water"))
    box.addView(text("$drunk of $goal ml" + if (drunk >= goal) " · goal reached" else ""), spaced(top = R.dimen.space_xs))
    box.addView(
        if (style == "bar") LinearProgressIndicator(this).apply {
            max = goal
            progress = drunk.coerceAtMost(goal)
            trackColor = getColor(R.color.track)
            // Material 3 Expressive wavy progress.
            waveAmplitude = px(R.dimen.bar_wave)
            setWavelength(px(R.dimen.bar_wavelength))
            trackThickness = px(R.dimen.bar)
        } else WaterView(this, drunk, goal, cup, pool = style == "pool"),
        spaced(top = R.dimen.space_s),
    )
    fun change(ml: Int) {
        store.setWater(day, (store.water(day) + ml).coerceIn(0, MAX_WATER_ML))
        render()
    }
    fun gap() = weighted().apply { marginEnd = px(R.dimen.space_s) }
    box.addView(hrow(
        outlined("−$cup ml") { change(-cup) } to gap(),
        button("+$cup ml") { change(cup) } to weighted(),
    ), spaced(top = R.dimen.space_s))
    box.addView(outlined("Add another amount") {
        val amount = number("Amount (ml)", null)
        form("Add water", listOf(amount.layout), "Add") {
            val ml = amount.amount(positive = true)
            if (ml != null && ml > 5000) amount.edit.error = "Enter at most 5000"
            val ok = ml != null && ml <= 5000
            if (ok) change(ml!!.toInt())
            ok
        }
    }, spaced(top = R.dimen.space_s))
    box.addView(link("Customize water") { customizeWater(day) }, spaced())
}

private fun MainActivity.customizeWater(day: String) {
    var style = WATER_STYLES.indexOfFirst { it.first == waterPrefs().getString("waterStyle", "pool") }.coerceAtLeast(0)
    val styles = chips(WATER_STYLES.map { it.second }, style) { style = it }
    val cup = number("Glass size (ml)", waterPrefs().getInt("waterCup", 250).toDouble())
    val goal = number("Daily goal (ml)", store.waterGoal.toDouble())
    val total = number("Water on this day (ml)", store.water(day).toDouble())
    form("Water", listOf(styles, cup.layout, goal.layout, total.layout), "Save") {
        val size = cup.amount(positive = true)
        val target = goal.amount(positive = true)
        val ml = total.amount()
        if (size != null && size !in 50.0..1000.0) cup.edit.error = "Enter 50 to 1000"
        if (target != null && target !in 500.0..5000.0) goal.edit.error = "Enter 500 to 5000"
        if (ml != null && ml > MAX_WATER_ML) total.edit.error = "Enter at most $MAX_WATER_ML"
        val ok = size != null && size in 50.0..1000.0 && target != null && target in 500.0..5000.0 &&
            ml != null && ml <= MAX_WATER_ML
        if (ok) {
            waterPrefs().edit().putString("waterStyle", WATER_STYLES[style].first).putInt("waterCup", size!!.toInt()).apply()
            store.waterGoal = target!!.toInt()
            store.setWater(day, ml!!.toInt())
            render()
        }
        ok
    }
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
