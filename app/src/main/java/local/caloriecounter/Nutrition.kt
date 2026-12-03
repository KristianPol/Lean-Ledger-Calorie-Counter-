package local.caloriecounter

import org.json.JSONObject
import kotlin.math.roundToInt

enum class Sex { MALE, FEMALE }

enum class Activity(val factor: Double) { SEDENTARY(1.2), LIGHT(1.375), MODERATE(1.55), VERY(1.725) }

enum class Aim { LOSE, MAINTAIN, GAIN }

data class Body(val sex: Sex, val age: Int, val heightCm: Double, val weightKg: Double) {
    val bmi get() = weightKg / (heightCm / 100 * (heightCm / 100))

    /** Resting calories a day (Mifflin-St Jeor). */
    val bmr get() = 10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161

    fun toJson(): JSONObject =
        JSONObject().put("sex", sex.name).put("age", age).put("height", heightCm).put("weight", weightKg)

    companion object {
        fun fromJson(o: JSONObject) =
            Body(Sex.valueOf(o.getString("sex")), o.getInt("age"), o.getDouble("height"), o.getDouble("weight"))
    }
}

const val DEFAULT_HEIGHT_CM = 170.0

/**
 * Rough calories for walking, on top of resting: about 0.5 kcal per kg per km,
 * with a stride of 0.414 times the height.
 */
fun stepKcal(steps: Long, weightKg: Double, heightCm: Double) = 0.5 * weightKg * steps * heightCm * 0.414 / 100_000

/** Steps a day already covered by the sedentary factor, so they earn no extra calories. */
const val BASELINE_STEPS = 2000L

/** A day's target. deficit is set when it was calculated from what was burned, and null for a fixed target. */
data class DayTarget(val goal: Macros, val deficit: Double? = null, val atMinimum: Boolean = false, val typical: Boolean = false)

/**
 * BMR plus the calories added by digestion, exercise and steps, minus the deficit. The deficit is at most a quarter
 * of that burn, and the target stays above the usual minimum (never above the burn itself).
 * Protein stays as in [base]; the other calories keep the fat to carbs ratio of [base].
 */
fun burnTarget(base: Macros, body: Body, deficit: Double, added: Double): DayTarget {
    val burn = body.bmr + added
    val wanted = burn - minOf(deficit, burn * 0.25)
    val floor = minOf(if (body.sex == Sex.MALE) 1500.0 else 1200.0, burn)
    val kcal = maxOf(wanted, floor).roundToInt().toDouble()
    val protein = minOf(base.protein, kcal * 0.4 / 4)
    val rest = kcal - protein * 4
    val energy = base.fat * 9 + base.carbs * 4
    val fatShare = if (energy > 0) base.fat * 9 / energy else 0.5
    val goal = Macros(kcal, protein, rest * (1 - fatShare) / 4, rest * fatShare / 9)
    return DayTarget(goal, burn - kcal, atMinimum = floor > wanted)
}

val FAST_HOURS = listOf(12, 14, 16)

/** No fasting without known body data, under 18, or with a BMI under 18.5. */
fun canFast(body: Body?, latestKg: Double?) =
    body != null && body.age >= 18 && body.copy(weightKg = latestKg ?: body.weightKg).bmi >= 18.5

/** aim is what was actually applied, which can differ from what was asked. */
data class Plan(val goal: Macros, val maintenanceKcal: Double, val aim: Aim, val note: String?, val bmr: Double)

/** Daily deficits and surpluses the quiz offers, in kcal: small, moderate, large. */
val DEFICITS = listOf(250, 500, 750)
val SURPLUSES = listOf(150, 300, 500)

/** Limits for a typed amount. A deficit is further limited to a quarter of maintenance. */
val CUSTOM_DEFICIT = 50.0..1000.0
val CUSTOM_SURPLUS = 50.0..500.0

/** The aim that can be applied: no deficit for under-18s or underweight users, and no surplus under 18. */
fun allowedAim(body: Body, wanted: Aim) =
    if (body.age < 18 || (wanted == Aim.LOSE && body.bmi < 18.5)) Aim.MAINTAIN else wanted

val AGES = 14..100
val HEIGHTS_CM = 120.0..230.0
val WEIGHTS_KG = 35.0..300.0

/**
 * Estimate using the Mifflin-St Jeor equation (derived from adults).
 * Under-18s and underweight users never get a calorie deficit.
 */
fun plan(body: Body, activity: Activity, wanted: Aim, size: Double? = null): Plan {
    require(body.age in AGES && body.heightCm in HEIGHTS_CM && body.weightKg in WEIGHTS_KG)
    val male = body.sex == Sex.MALE
    val bmr = body.bmr
    val maintenance = bmr * activity.factor

    val aim = allowedAim(body, wanted)
    var note: String? = null
    if (body.age < 18) {
        note = "Under 18: this formula is made for adults and you may still be growing, so this is a rough " +
            "maintenance figure only. Ask a doctor or dietitian before changing your weight."
    } else if (wanted == Aim.LOSE && body.bmi < 18.5) {
        note = "Your BMI is under 18.5, so no calorie deficit was applied. Talk to a doctor about your weight."
    }

    // Without a chosen size: 500 kcal or 20 % below maintenance, or 300 kcal above.
    val deficit = if (size == null) minOf(500.0, maintenance * 0.2)
        else minOf(size, CUSTOM_DEFICIT.endInclusive, maintenance * 0.25)
    var kcal = when (aim) {
        Aim.LOSE -> maintenance - deficit
        Aim.MAINTAIN -> maintenance
        Aim.GAIN -> maintenance + minOf(size ?: 300.0, CUSTOM_SURPLUS.endInclusive)
    }
    // Lower limit for a deficit. It never pushes the target above maintenance.
    val floor = minOf(if (male) 1500.0 else 1200.0, maintenance)
    if (aim == Aim.LOSE && size != null && (deficit < size || kcal < floor)) {
        note = "Your chosen deficit was made smaller. It is limited to a quarter of maintenance, and the target " +
            "does not go below a minimum."
    }
    kcal = (maxOf(kcal, floor) / 10).roundToInt() * 10.0

    // At high body weight, base protein on the weight at BMI 25.
    val proteinWeight = if (body.bmi > 30) 25 * (body.heightCm / 100) * (body.heightCm / 100) else body.weightKg
    val perKg = if (aim == Aim.MAINTAIN) 1.4 else 1.8
    val protein = minOf(proteinWeight * perKg, kcal * 0.35 / 4).roundToInt().toDouble()
    val fat = (kcal * 0.30 / 9).roundToInt().toDouble()
    val carbs = ((kcal - protein * 4 - fat * 9) / 4).roundToInt().toDouble()
    return Plan(Macros(kcal, protein, carbs, fat), maintenance, aim, note, bmr)
}
