package local.caloriecounter

import android.widget.LinearLayout
import java.time.LocalDate
import kotlin.math.abs

private fun signed(value: Double, text: String = value.whole()) = (if (value > 0) "+" else "") + text

private fun MainActivity.fact(box: LinearLayout, label: String, detail: String?, value: String) {
    box.addView(listRow(label, detail, value).apply { minimumHeight = 0 }, spaced())
    box.addView(divider())
}

private fun twoDecimals(value: Double) = (Math.round(value * 100) / 100.0).toString()

/** The seven days before today. Today is left out because it is not finished. */
fun MainActivity.weekCard(box: LinearLayout) {
    val today = LocalDate.now()
    val week = weekSummary((7L downTo 1L).map { store.dayLog(today.minusDays(it)) })
    box.addView(heading("Last 7 days"))
    box.addView(muted("${today.minusDays(7)} to ${today.minusDays(1)}. Today is not included."),
        spaced(bottom = R.dimen.space_xs))
    fun average(value: Double?, unit: String) = value?.let { "${it.whole()} $unit" } ?: "—"
    fact(box, "Average calories", "Food logged on ${week.foodDays} of 7 days", average(week.kcal, "kcal"))
    fact(box, "Average protein", "On the same days", average(week.protein, "g"))
    fact(box, "Average steps", "Steps on ${week.stepDays} of 7 days", average(week.steps, ""))
    fact(box, "Average water", "Water on ${week.waterDays} of 7 days", average(week.water, "ml"))
    fact(box, "Exercise", "Total logged", "${week.exerciseKcal.whole()} kcal")

    // Change in the smoothed weight, from the last value before the week to the last one in it.
    val trend = weightTrend(store.weights().map { LocalDate.parse(it.first) to it.second })
        .filter { it.first < today }
    val end = trend.lastOrNull { it.first >= today.minusDays(7) }
    val start = trend.lastOrNull { it.first < today.minusDays(7) }
        ?: trend.firstOrNull { it.first >= today.minusDays(7) }
    val change = if (end != null && start != null && start.first != end.first) end.second - start.second else null
    fact(box, "Weight trend change",
        if (change == null) "Needs two weigh-ins" else "From ${start!!.first} to ${end!!.first}",
        change?.let { "${signed(it, twoDecimals(it))} kg" } ?: "—")
}

/** Suggests a correction from real intake and weight change. Nothing changes without approval. */
fun MainActivity.estimateCard(box: LinearLayout) {
    box.addView(heading("Adaptive calorie estimate"))
    fun note(message: String) = box.addView(muted(message), spaced(top = R.dimen.space_s))
    val today = LocalDate.now()
    val settings = store.settingsFor(today)
    val body = settings.currentBody() ?: return Unit.also { note("Take the quiz to use this.") }
    if (allowedAim(body, Aim.LOSE) != Aim.LOSE) return Unit.also {
        note("Not offered under 18 or with a BMI under 18.5. Ask a doctor or dietitian about your calories.")
    }

    val first = today.minusDays(ESTIMATE_DAYS)
    val complete = (0 until ESTIMATE_DAYS).map { first.plusDays(it) }
        .map { it to total(store.entries(it.toString())).kcal }
        .filter { it.second >= COMPLETE_DAY_KCAL }
    val weighIns = store.weights().map { LocalDate.parse(it.first) to it.second }
        .filter { it.first >= first && it.first < today }
    val estimate = estimateMaintenance(complete.map { it.second }, weighIns)
    if (estimate == null) {
        note("Uses the last $ESTIMATE_DAYS full days. It needs:")
        fact(box, "Fully logged days", "At least ${COMPLETE_DAY_KCAL.whole()} kcal logged", "${complete.size} / $MIN_FOOD_DAYS")
        fact(box, "Weigh-ins", "Spread over at least $MIN_WEIGH_SPAN days", "${weighIns.size} / $MIN_WEIGH_INS")
        return
    }
    if (!plausible(estimate.maintenance, body.bmr)) {
        note("The food and weight data do not fit together, so no estimate is shown. " +
            "Check for missing food or wrong weigh-ins.")
        return
    }
    fact(box, "Estimated maintenance", "From ${complete.size} logged days and ${weighIns.size} weigh-ins",
        "${((estimate.maintenance / 10).toInt() * 10)} kcal")
    fact(box, "Weight trend", "Per week", "${signed(estimate.kgPerWeek, twoDecimals(estimate.kgPerWeek))} kg")
    note("This is rough. Unlogged food, water weight and changes in activity all affect it.")

    val tooFast = losingTooFast(estimate.kgPerWeek, body.weightKg)
    if (tooFast) note("You are losing more than 1 % of your weight a week. Consider eating more. " +
        "If this continues or you feel unwell, talk to a doctor.")
    if (!settings.usesBurn()) {
        note("Your target is fixed, so this is for information only. To let it adjust your target, retake the quiz " +
            "and choose weight loss.")
        return
    }

    // Compare with what the app counted as burned on the same days. If steps exist, only days with steps are fair.
    val withSteps = complete.filter { store.steps(it.first.toString()) > 0 }
    val compared = if (withSteps.isEmpty()) complete else withSteps
    if (compared.size < MIN_WEIGH_SPAN) {
        note("No adjustment yet: steps are recorded on only ${withSteps.size} of the logged days. " +
            "At least $MIN_WEIGH_SPAN are needed.")
        return
    }
    val counted = compared.map { (day, _) ->
        val past = store.settingsFor(day).currentBody() ?: body
        val key = day.toString()
        val digestion = if (settings.countTef) tef(total(store.entries(key))) else 0.0
        past.bmr + digestion + store.exercises(key).sumOf { it.kcal } + store.stepCalories(key)
    }.average()
    val current = settings.correction
    val next = nextCorrection(current, estimate.maintenance - counted)
    if (current != 0.0) {
        fact(box, "Current adjustment", store.correctionDate?.let { "Since $it" }, "${signed(current)} kcal")
        box.addView(link("Remove adjustment") {
            confirm("Remove the adjustment of ${signed(current)} kcal?", "Remove") { store.setCorrection(0.0); render() }
        }, spaced())
    }
    val allowedFrom = store.correctionDate?.plusDays(CORRECTION_WAIT_DAYS)
    when {
        abs(next - current) < CORRECTION_MINIMUM -> note("No change suggested. Your current calculation is close.")
        tooFast && next < current -> note("No lower target is suggested while you are losing this quickly.")
        allowedFrom != null && today < allowedFrom -> note("The next change is possible from $allowedFrom.")
        else -> box.addView(button("Review suggested change") {
            confirm(
                "Change the calories counted as burned by ${signed(next - current)} a day (adjustment " +
                    "${signed(next)} kcal)? This affects your target from today, within the usual limits. " +
                    "If you often forget to log food, this estimate is too low: do not apply a decrease then.",
                "Apply",
            ) { store.setCorrection(next); render() }
        }, spaced(top = R.dimen.space_s))
    }
}
