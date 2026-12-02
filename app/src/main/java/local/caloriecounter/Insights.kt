package local.caloriecounter

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToInt

// Weekly summary, weight trend and the adaptive maintenance estimate. No Android code, so it can be unit tested.

private const val SMOOTHING_PER_DAY = 0.1
private const val KCAL_PER_KG = 7700.0

/** Smoothed weight, oldest first. A longer gap between weigh-ins gives the newer one more influence. */
fun weightTrend(weighIns: List<Pair<LocalDate, Double>>): List<Pair<LocalDate, Double>> {
    var last: Pair<LocalDate, Double>? = null
    return weighIns.sortedBy { it.first }.map { (day, kg) ->
        val before = last
        val value = if (before == null) kg else {
            val share = 1 - (1 - SMOOTHING_PER_DAY).pow(ChronoUnit.DAYS.between(before.first, day).toDouble())
            before.second + share * (kg - before.second)
        }
        (day to value).also { last = it }
    }
}

/** Averages only count days that have that value, so a missed day does not pull them down. */
data class WeekSummary(
    val foodDays: Int, val kcal: Double?, val protein: Double?,
    val stepDays: Int, val steps: Double?,
    val waterDays: Int, val water: Double?,
    val exerciseKcal: Double,
)

fun weekSummary(days: List<DayLog>): WeekSummary {
    val food = days.filter { it.entries.isNotEmpty() }.map { total(it.entries) }
    val walked = days.filter { it.steps > 0 }
    val drunk = days.filter { it.waterMl > 0 }
    fun <T> mean(items: List<T>, value: (T) -> Double) = if (items.isEmpty()) null else items.sumOf(value) / items.size
    return WeekSummary(
        food.size, mean(food) { it.kcal }, mean(food) { it.protein },
        walked.size, mean(walked) { it.steps.toDouble() },
        drunk.size, mean(drunk) { it.waterMl.toDouble() },
        days.sumOf { day -> day.exercises.sumOf { it.kcal } },
    )
}

// ---- Adaptive estimate ----

const val ESTIMATE_DAYS = 28L
const val MIN_FOOD_DAYS = 21
const val MIN_WEIGH_INS = 6
const val MIN_WEIGH_SPAN = 14L

/** Days below this are treated as only partly logged and left out. */
const val COMPLETE_DAY_KCAL = 800.0

/** Limits for the adjustment: in total, per change, the smallest worth making, and days between changes. */
val CORRECTION_RANGE = -300.0..500.0
const val CORRECTION_STEP = 200.0
const val CORRECTION_MINIMUM = 50.0
const val CORRECTION_WAIT_DAYS = 14L

data class Estimate(val maintenance: Double, val kgPerWeek: Double)

/**
 * Maintenance from what was eaten and how the weight moved: average intake minus the energy stored or used per day.
 * [intake] holds the calories of completely logged days. Null when there is not enough data.
 */
fun estimateMaintenance(intake: List<Double>, weighIns: List<Pair<LocalDate, Double>>): Estimate? {
    if (intake.size < MIN_FOOD_DAYS || weighIns.size < MIN_WEIGH_INS) return null
    val days = weighIns.map { it.first.toEpochDay().toDouble() }
    if (days.max() - days.min() < MIN_WEIGH_SPAN) return null
    // The slope of a straight line through all weigh-ins is less affected by one odd day than first minus last.
    val meanDay = days.average()
    val meanKg = weighIns.map { it.second }.average()
    val slope = weighIns.indices.sumOf { (days[it] - meanDay) * (weighIns[it].second - meanKg) } /
        days.sumOf { (it - meanDay) * (it - meanDay) }
    return Estimate(intake.average() - slope * KCAL_PER_KG, slope * 7)
}

/** A result far outside what a body can plausibly burn points to missing food or weigh-in errors. */
fun plausible(maintenance: Double, bmr: Double) = maintenance >= bmr && maintenance <= bmr * 2.2

/** Losing more than 1 % of body weight a week. */
fun losingTooFast(kgPerWeek: Double, weightKg: Double) = -kgPerWeek > weightKg * 0.01

/** The next adjustment on the way to [wanted], inside both limits, in steps of 10 kcal. */
fun nextCorrection(current: Double, wanted: Double): Double {
    val target = wanted.coerceIn(CORRECTION_RANGE.start, CORRECTION_RANGE.endInclusive)
    val next = current + (target - current).coerceIn(-CORRECTION_STEP, CORRECTION_STEP)
    return (next / 10).roundToInt() * 10.0
}
