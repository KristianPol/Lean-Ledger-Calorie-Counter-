package local.caloriecounter

import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The settings that decide a day's target. A copy is saved for each day, so changing the settings or the weight
 * later does not rewrite past days.
 *
 * [goal] is the fixed target, or the macro basis when [deficit] is set. [weightKg] is the latest weigh-in at the
 * time. [correction] is the approved calorie adjustment from the weight trend.
 */
data class DaySettings(
    val goal: Macros?, val deficit: Double?, val body: Body?, val weightKg: Double?, val correction: Double = 0.0,
    /** Whether the digestion estimate counts as burned calories. */
    val countTef: Boolean = true,
    /** The target never goes below the fixed number in [goal], the quiz's typical day. False on days saved before. */
    val typical: Boolean = false,
) {
    /** Quiz answers with that day's weight. */
    fun currentBody() = body?.copy(weightKg = weightKg ?: body.weightKg)

    fun stepCalories(steps: Long): Double {
        val weight = weightKg ?: body?.weightKg ?: return 0.0
        return stepKcal(steps, weight, body?.heightCm ?: DEFAULT_HEIGHT_CM)
    }

    /** True when the target is worked out from what was burned. */
    fun usesBurn(): Boolean {
        val b = currentBody()
        return goal != null && deficit != null && b != null && allowedAim(b, Aim.LOSE) == Aim.LOSE
    }

    /** [added] is the calories from digestion, exercise and steps. */
    fun target(added: Double): DayTarget? {
        val base = goal ?: return null
        if (!usesBurn()) return DayTarget(base)
        val body = currentBody()!!
        val burned = burnTarget(base, body, deficit!!, added + correction)
        val usual = base.kcal + correction
        if (!typical || burned.goal.kcal >= usual) return burned
        // Same calculation with the deficit that lands on the usual number, so the macros follow.
        val kcal = maxOf(usual, burned.goal.kcal).roundToInt().toDouble()
        val protein = minOf(base.protein, kcal * 0.4 / 4)
        val scale = (kcal - protein * 4) / (base.fat * 9 + base.carbs * 4).takeIf { it > 0 }.let { it ?: 1.0 }
        val goal = Macros(kcal, protein, base.carbs * scale, base.fat * scale)
        return DayTarget(goal, body.bmr + added + correction - kcal, typical = true)
    }

    fun toJson(): JSONObject = JSONObject()
        .putOpt("goal", goal?.toJson()).putOpt("deficit", deficit).putOpt("body", body?.toJson())
        .putOpt("weight", weightKg).put("correction", correction).put("countTef", countTef).put("typical", typical)

    companion object {
        fun fromJson(o: JSONObject) = DaySettings(
            o.optJSONObject("goal")?.let(Macros::fromJson),
            if (o.has("deficit")) o.getDouble("deficit") else null,
            o.optJSONObject("body")?.let(Body::fromJson),
            if (o.has("weight")) o.getDouble("weight") else null,
            o.optDouble("correction", 0.0),
            // Days saved before this setting existed counted TEF.
            o.optBoolean("countTef", true),
            o.optBoolean("typical", false),
        )
    }
}
