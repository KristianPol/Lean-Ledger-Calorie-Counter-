package local.caloriecounter

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// Strength training data and records. No Android code, so it can be unit tested.

/** One set. kg is 0 for body-weight exercises. */
data class WorkSet(val kg: Double, val reps: Int)

data class Lift(val name: String, val sets: List<WorkSet>)

data class Workout(val id: Long, val date: String, val name: String, val lifts: List<Lift>) {
    val setCount get() = lifts.sumOf { it.sets.size }

    /** Total weight moved, in kg. */
    val volume get() = lifts.sumOf { volumeOf(it.sets) }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("date", date).put("name", name)
        .put("lifts", JSONArray(lifts.map { lift ->
            JSONObject().put("name", lift.name).put("sets", JSONArray(lift.sets.map {
                JSONObject().put("kg", it.kg).put("reps", it.reps)
            }))
        }))

    companion object {
        private fun <T> JSONArray.items(parse: (JSONObject) -> T) = List(length()) { parse(getJSONObject(it)) }

        fun fromJson(o: JSONObject) = Workout(
            o.getLong("id"), o.getString("date"), o.getString("name"),
            o.getJSONArray("lifts").items { lift ->
                Lift(lift.getString("name"),
                    lift.getJSONArray("sets").items { WorkSet(it.getDouble("kg"), it.getInt("reps")) })
            },
        )
    }
}

val COMMON_LIFTS = listOf(
    "Bench press", "Incline dumbbell press", "Squat", "Deadlift", "Romanian deadlift", "Overhead press",
    "Barbell row", "Lat pulldown", "Pull-up", "Dip", "Leg press", "Leg curl", "Leg extension", "Calf raise",
    "Lateral raise", "Biceps curl", "Triceps pushdown", "Hip thrust",
)

val MAX_SET_KG = 0.0..1000.0
val MAX_SET_REPS = 1.0..1000.0

fun volumeOf(sets: List<WorkSet>) = sets.sumOf { it.kg * it.reps }

/** Estimated one-rep max (Epley). Only for sets of 1 to 12 reps: with more reps it gets unreliable. */
fun oneRepMax(set: WorkSet): Double? = when {
    set.kg <= 0 || set.reps !in 1..12 -> null
    set.reps == 1 -> set.kg
    else -> set.kg * (1 + set.reps / 30.0)
}

private fun sameLift(a: String, b: String) = searchKey(a) == searchKey(b)

/** One exercise in one workout. */
data class Session(val date: String, val workoutId: Long, val sets: List<WorkSet>)

/** Every time an exercise was done with at least one set, oldest first. */
fun sessions(workouts: List<Workout>, lift: String): List<Session> = workouts
    .sortedWith(compareBy<Workout> { it.date }.thenBy { it.id })
    .mapNotNull { w ->
        val sets = w.lifts.filter { sameLift(it.name, lift) }.flatMap { it.sets }
        if (sets.isEmpty()) null else Session(w.date, w.id, sets)
    }

/** The latest session before [current]: an earlier day, or an earlier workout on the same day. */
fun lastTime(workouts: List<Workout>, lift: String, current: Workout): Session? = sessions(workouts, lift)
    .lastOrNull { it.date < current.date || (it.date == current.date && it.workoutId < current.id) }

data class Records(
    val name: String,
    /** Most weight in one set, with the most reps done at that weight. */
    val heaviest: WorkSet,
    val bestOneRepMax: Double?,
    val mostReps: Int,
    val bestVolume: Double,
    val times: Int,
)

fun records(workouts: List<Workout>, lift: String): Records? {
    val done = sessions(workouts, lift)
    if (done.isEmpty()) return null
    val sets = done.flatMap { it.sets }
    return Records(
        lift,
        sets.maxWith(compareBy<WorkSet> { it.kg }.thenBy { it.reps }),
        sets.mapNotNull(::oneRepMax).maxOrNull(),
        sets.maxOf { it.reps },
        done.maxOf { volumeOf(it.sets) },
        done.size,
    )
}

/** Exercise names that have sets, most recently done first, using the newest spelling. */
fun liftNames(workouts: List<Workout>): List<String> = workouts
    .sortedWith(compareByDescending<Workout> { it.date }.thenByDescending { it.id })
    .flatMap { w -> w.lifts.filter { it.sets.isNotEmpty() }.map { it.name } }
    .distinctBy(::searchKey)

/**
 * One value per day for the chart: the best estimated one-rep max, or with [reps] the most reps in a set.
 * Days without a usable set are left out.
 */
fun progress(workouts: List<Workout>, lift: String, reps: Boolean): List<Pair<LocalDate, Double>> =
    sessions(workouts, lift).groupBy { it.date }.mapNotNull { (day, done) ->
        val sets = done.flatMap { it.sets }
        val best = if (reps) sets.maxOf { it.reps }.toDouble() else sets.mapNotNull(::oneRepMax).maxOrNull()
        best?.let { LocalDate.parse(day) to it }
    }.sortedBy { it.first }

// ---- Body measurements ----

val MEASURES = listOf("chest" to "Chest", "waist" to "Waist", "hips" to "Hips", "arm" to "Upper arm", "thigh" to "Thigh")
val MEASURE_CM = 10.0..300.0

/** The newest value of one measurement, and the change since its first value. */
fun measureSummary(days: Map<String, Map<String, Double>>, key: String): Triple<String, Double, Double>? {
    val values = days.entries.sortedBy { it.key }.mapNotNull { (day, v) -> v[key]?.let { day to it } }
    if (values.isEmpty()) return null
    val (day, latest) = values.last()
    return Triple(day, latest, latest - values.first().second)
}
