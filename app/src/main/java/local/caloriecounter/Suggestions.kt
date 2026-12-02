package local.caloriecounter

// What the search screens recommend. Plain data and functions, so they can be unit tested.

/** One item per name, either most recently logged first or most often logged first. The newest copy is kept. */
fun <T> history(items: List<T>, name: (T) -> String, id: (T) -> Long, frequent: Boolean): List<T> {
    val groups = items.groupBy { name(it).lowercase() }.values.map { same -> same.maxBy(id) to same.size }
    val recent = groups.sortedByDescending { id(it.first) }
    return (if (frequent) recent.sortedByDescending { it.second } else recent).map { it.first }
}

private fun common(name: String, serving: Double, kcal: Double, protein: Double, carbs: Double, fat: Double) =
    Food(name, Macros(kcal, protein, carbs, fat), serving)

// Rounded reference values per 100 g.
private val egg = common("Egg, whole", 50.0, 143.0, 12.6, 0.7, 9.5)
private val oats = common("Oats, dry", 40.0, 389.0, 16.9, 66.3, 6.9)
private val banana = common("Banana", 118.0, 89.0, 1.1, 22.8, 0.3)
private val yogurt = common("Greek yogurt, plain, nonfat", 170.0, 59.0, 10.2, 3.6, 0.4)
private val chicken = common("Chicken breast, cooked", 140.0, 165.0, 31.0, 0.0, 3.6)
private val rice = common("White rice, cooked", 150.0, 130.0, 2.7, 28.2, 0.3)
private val bread = common("Wholemeal bread", 40.0, 247.0, 13.0, 41.0, 3.4)
private val broccoli = common("Broccoli", 90.0, 34.0, 2.8, 6.6, 0.4)
private val salmon = common("Salmon, cooked", 120.0, 206.0, 22.0, 0.0, 12.4)
private val pasta = common("Pasta, cooked", 180.0, 158.0, 5.8, 30.9, 0.9)
private val apple = common("Apple", 180.0, 52.0, 0.3, 13.8, 0.2)
private val almonds = common("Almonds", 28.0, 579.0, 21.2, 21.6, 49.9)

private val BY_MEAL = mapOf(
    MEALS[0] to listOf(egg, oats, banana, yogurt),
    MEALS[1] to listOf(chicken, rice, bread, broccoli),
    MEALS[2] to listOf(salmon, pasta, chicken, broccoli),
    MEALS[3] to listOf(apple, almonds, banana, yogurt),
)

val COMMON_FOODS = BY_MEAL.values.flatten().distinct()

/** Common foods for a meal. All of them for ingredients, which have no meal. */
fun commonFoods(meal: String) = BY_MEAL[meal] ?: COMMON_FOODS

/** A recommended exercise. met is its approximate intensity compared with resting. */
data class Sport(val name: String, val met: Double)

val SPORTS = listOf(
    Sport("Walking, brisk", 4.3), Sport("Running, 8 km/h", 8.3), Sport("Cycling, moderate", 6.8),
    Sport("Weight training", 3.5), Sport("Swimming, moderate", 5.8), Sport("Hiking", 5.3),
    Sport("Football", 7.0), Sport("Rowing machine", 7.0), Sport("Elliptical trainer", 5.0),
    Sport("Dancing", 5.0), Sport("Jump rope", 11.0), Sport("Yoga", 2.5),
)

// Matches the start of a word, so "crunches" is not a run.
private val STEP_ACTIVITY = Regex("""\b(walk|run|jog|hik|treadmill|spazier|wander|jogg|lauf|gehen)""", RegexOption.IGNORE_CASE)

/** True when an exercise is probably already counted by a step counter. */
fun countsAsSteps(name: String) = STEP_ACTIVITY.containsMatchIn(name)

const val STEPS_WARNING = "Your steps for this day are already counted. If they include this activity, " +
    "do not log it again."

/** Calories on top of resting (MET minus 1), because the daily target already covers resting. */
fun burned(met: Double, weightKg: Double, minutes: Double) = (met - 1) * weightKg * minutes / 60
