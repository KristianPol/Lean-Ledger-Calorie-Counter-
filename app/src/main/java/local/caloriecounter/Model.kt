package local.caloriecounter

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToInt

val MEALS = listOf("Breakfast", "Lunch", "Dinner", "Snacks")

data class Macros(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(f: Double) = Macros(kcal * f, protein * f, carbs * f, fat * f)

    fun toJson(): JSONObject = JSONObject().put("kcal", kcal).put("protein", protein).put("carbs", carbs).put("fat", fat)

    companion object {
        fun fromJson(o: JSONObject) =
            Macros(o.getDouble("kcal"), o.getDouble("protein"), o.getDouble("carbs"), o.getDouble("fat"))
    }
}

val ZERO = Macros(0.0, 0.0, 0.0, 0.0)

/**
 * A nutrient beyond the four macros. key is the Open Food Facts name, whose per-100 g values are in grams.
 * perGram converts grams to the displayed unit.
 */
data class Nutrient(val key: String, val label: String, val unit: String, val perGram: Double = 1.0, val sub: Boolean = false)

val NUTRIENTS = listOf(
    Nutrient("saturated-fat", "Saturated fat", "g", sub = true),
    Nutrient("polyunsaturated-fat", "Polyunsaturated fat", "g", sub = true),
    Nutrient("monounsaturated-fat", "Monounsaturated fat", "g", sub = true),
    Nutrient("trans-fat", "Trans fat", "g", sub = true),
    Nutrient("cholesterol", "Cholesterol", "mg", 1_000.0),
    Nutrient("sodium", "Sodium", "mg", 1_000.0),
    Nutrient("potassium", "Potassium", "mg", 1_000.0),
    Nutrient("fiber", "Dietary fiber", "g"),
    Nutrient("sugars", "Sugars", "g"),
    Nutrient("added-sugars", "Added sugars", "g", sub = true),
    Nutrient("vitamin-a", "Vitamin A", "µg", 1_000_000.0),
    Nutrient("vitamin-c", "Vitamin C", "mg", 1_000.0),
    Nutrient("vitamin-d", "Vitamin D", "µg", 1_000_000.0),
    Nutrient("vitamin-e", "Vitamin E", "mg", 1_000.0),
    Nutrient("vitamin-k", "Vitamin K", "µg", 1_000_000.0),
    Nutrient("vitamin-b1", "Vitamin B1 (thiamin)", "mg", 1_000.0),
    Nutrient("vitamin-b2", "Vitamin B2 (riboflavin)", "mg", 1_000.0),
    Nutrient("vitamin-pp", "Vitamin B3 (niacin)", "mg", 1_000.0),
    Nutrient("vitamin-b6", "Vitamin B6", "mg", 1_000.0),
    Nutrient("vitamin-b9", "Folate (B9)", "µg", 1_000_000.0),
    Nutrient("vitamin-b12", "Vitamin B12", "µg", 1_000_000.0),
    Nutrient("calcium", "Calcium", "mg", 1_000.0),
    Nutrient("iron", "Iron", "mg", 1_000.0),
    Nutrient("magnesium", "Magnesium", "mg", 1_000.0),
    Nutrient("zinc", "Zinc", "mg", 1_000.0),
    Nutrient("phosphorus", "Phosphorus", "mg", 1_000.0),
)

/** Extra nutrients, in grams. A missing key means unknown, which is not the same as zero. */
typealias Extras = Map<String, Double>

fun Extras.scaled(f: Double): Extras = mapValues { it.value * f }

private fun Extras.toJson() = JSONObject().also { o -> forEach { (k, v) -> o.put(k, v) } }

private fun extrasFromJson(o: JSONObject?): Extras =
    o?.keys()?.asSequence()?.associateWith { o.getDouble(it) } ?: emptyMap()

/** A database or custom food. Values are per 100 g (or 100 ml). */
data class Food(val name: String, val per100: Macros, val servingGrams: Double?, val extra: Extras = emptyMap())

/** A food the user created. */
data class CustomFood(val id: Long, val food: Food) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", food.name)
        .put("per100", food.per100.toJson()).putOpt("serving", food.servingGrams).put("extra", food.extra.toJson())

    companion object {
        fun fromJson(o: JSONObject) = CustomFood(
            o.getLong("id"),
            Food(
                o.getString("name"), Macros.fromJson(o.getJSONObject("per100")),
                o.optDouble("serving").takeIf { it > 0 }, extrasFromJson(o.optJSONObject("extra")),
            ),
        )
    }
}

/** A diary line, or an item inside a saved meal. grams is null for quick-add entries. */
data class Entry(
    val id: Long, val date: String, val meal: String,
    val name: String, val grams: Double?, val macros: Macros,
    /** Size of one serving in grams, if the food has one. Absent in entries saved by version 0.1. */
    val servingGrams: Double? = null,
    /** Absent in entries saved before version 0.3. */
    val extra: Extras = emptyMap(),
) {
    fun scaled(f: Double) = copy(grams = grams?.times(f), macros = macros * f, extra = extra.scaled(f))

    fun withGrams(g: Double) = scaled(g / grams!!).copy(grams = g)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("date", date).put("meal", meal).put("name", name)
        .put("grams", grams ?: JSONObject.NULL)
        .put("kcal", macros.kcal).put("protein", macros.protein)
        .put("carbs", macros.carbs).put("fat", macros.fat)
        .putOpt("serving", servingGrams)
        .putOpt("extra", if (extra.isEmpty()) null else extra.toJson())

    companion object {
        fun fromJson(o: JSONObject) = Entry(
            o.getLong("id"), o.getString("date"), o.getString("meal"), o.getString("name"),
            if (o.isNull("grams")) null else o.getDouble("grams"),
            Macros.fromJson(o),
            o.optDouble("serving").takeIf { it > 0 },
            extrasFromJson(o.optJSONObject("extra")),
        )
    }
}

/**
 * Calories spent digesting food (thermic effect of food), from the middle of the usual ranges:
 * protein 20-30 %, carbs 5-10 %, fat 0-3 % of each macro's energy. Entries without macros add nothing.
 */
fun tef(m: Macros) = m.protein * 4 * 0.25 + m.carbs * 4 * 0.075 + m.fat * 9 * 0.02

/** A logged workout. kcal is what it burned. */
data class Exercise(val id: Long, val date: String, val name: String, val kcal: Double) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("date", date).put("name", name).put("kcal", kcal)

    companion object {
        fun fromJson(o: JSONObject) =
            Exercise(o.getLong("id"), o.getString("date"), o.getString("name"), o.getDouble("kcal"))
    }
}

/**
 * Where each macro's slice of the calorie ring ends, as parts of the full ring: protein, carbs, fat, then calories
 * without macros. The ring is full once the food reaches the budget.
 */
fun ringStops(eaten: Macros, budget: Double): List<Float> {
    val kcal = listOf(eaten.protein * 4, eaten.carbs * 4, eaten.fat * 9)
    val parts = kcal + maxOf(0.0, eaten.kcal - kcal.sum())
    val total = parts.sum()
    if (total <= 0 || budget <= 0) return parts.map { 0f }
    val filled = minOf(1.0, eaten.kcal / budget)
    var sum = 0.0
    return parts.map { sum += it; (sum / total * filled).toFloat() }
}

/** Days in a row with food logged. An empty today does not break the streak, because the day is not over. */
fun streak(logged: Set<String>, today: LocalDate): Int {
    val start = if (today.toString() in logged) today else today.minusDays(1)
    return generateSequence(start) { it.minusDays(1) }.takeWhile { it.toString() in logged }.count()
}

/** Everything logged on one day, for sharing. */
data class DayLog(
    val date: String, val goal: Macros?, val entries: List<Entry>, val exercises: List<Exercise>, val waterMl: Int,
    val steps: Long = 0, val stepKcal: Double = 0.0,
)

fun diaryText(days: List<DayLog>): String {
    fun Double.n() = roundToInt().toString()
    fun Macros.line() = "${kcal.n()} kcal, protein ${protein.n()} g, carbs ${carbs.n()} g, fat ${fat.n()} g"
    return "My food diary. TEF and step calories are estimates.\n\n" + days.joinToString("\n\n") { day ->
        buildList {
            add(day.date)
            day.goal?.let { add("Target: ${it.line()}") }
            val eaten = total(day.entries)
            add("Eaten: ${eaten.line()}")
            add("TEF: ${tef(eaten).n()} kcal")
            add("Water: ${day.waterMl} ml")
            if (day.steps > 0) add("Steps: ${day.steps}, about ${day.stepKcal.n()} kcal burned")
            for (e in day.entries.sortedBy { MEALS.indexOf(it.meal) }) {
                val grams = e.grams?.let { " (${it.n()} g)" }.orEmpty()
                add("- ${e.meal}: ${e.name}$grams: ${e.macros.line()}")
            }
            day.exercises.forEach { add("- Exercise: ${it.name}: ${it.kcal.n()} kcal burned") }
        }.joinToString("\n")
    }
}

/** A date and meal that has food, to copy from. */
data class PastMeal(val date: String, val meal: String, val items: List<Entry>)

/** Meals up to [date] that can be copied into [meal] on that day, newest day first. */
fun mealsToCopy(entries: List<Entry>, date: String, meal: String, limit: Int = 30): List<PastMeal> =
    entries.filter { it.date <= date && !(it.date == date && it.meal == meal) }
        .groupBy { it.date to it.meal }
        .map { (key, items) -> PastMeal(key.first, key.second, items) }
        .sortedWith(compareByDescending<PastMeal> { it.date }.thenBy { MEALS.indexOf(it.meal) })
        .take(limit)

/** Adds the food to the favourites, or removes it. Foods are told apart by name, ignoring case. */
fun toggled(favourites: List<Entry>, food: Entry): List<Entry> {
    val rest = favourites.filterNot { it.name.equals(food.name, ignoreCase = true) }
    return if (rest.size < favourites.size) rest else rest + food.copy(date = "", meal = "")
}

/** Carbs minus fibre, never below zero. Foods with no fibre value count all their carbs. */
fun Entry.carbsShown(net: Boolean) = if (net) (macros.carbs - (extra["fiber"] ?: 0.0)).coerceAtLeast(0.0) else macros.carbs

fun carbsOf(entries: List<Entry>, net: Boolean) = entries.sumOf { it.carbsShown(net) }

fun total(entries: List<Entry>) = entries.fold(ZERO) { sum, e -> sum + e.macros }

/**
 * A saved meal (recipeServings is null: logs each item) or a recipe
 * (logs a single entry worth some of its servings).
 */
data class SavedMeal(val id: Long, val name: String, val recipeServings: Double?, val items: List<Entry>) {
    val isRecipe get() = recipeServings != null

    /** One recipe serving as a loggable entry with id, date and meal left blank. */
    fun oneServing(): Entry {
        val f = 1 / recipeServings!!
        // A total weight only exists if every ingredient has one.
        val grams = if (items.all { it.grams != null }) items.sumOf { it.grams!! } * f else null
        // Only keep nutrients that every ingredient reports, so totals are never undercounted.
        val keys = items.map { it.extra.keys }.reduceOrNull { a, b -> a intersect b }.orEmpty()
        val extra = keys.associateWith { k -> items.sumOf { it.extra.getValue(k) } * f }
        return Entry(0, "", "", name, grams, total(items) * f, grams, extra)
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
        .putOpt("recipeServings", recipeServings).put("items", JSONArray(items.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): SavedMeal {
            val a = o.getJSONArray("items")
            return SavedMeal(
                o.getLong("id"), o.getString("name"), o.optDouble("recipeServings").takeIf { it > 0 },
                List(a.length()) { Entry.fromJson(a.getJSONObject(it)) },
            )
        }
    }
}

/** Grams of protein, carbs and fat from calories and percentages of calories. */
fun fromPercent(kcal: Double, protein: Double, carbs: Double, fat: Double) =
    Macros(kcal, kcal * protein / 100 / 4, kcal * carbs / 100 / 4, kcal * fat / 100 / 9)

private var lastId = 0L

/** Millisecond timestamp that stays unique when several items are created at once. */
fun newId(): Long {
    lastId = maxOf(System.currentTimeMillis(), lastId + 1)
    return lastId
}

/** Accepts "1.5" and "1,5". Rejects negatives, NaN and absurd values. */
fun parseAmount(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it <= 100_000 }

/** Open Food Facts product to Food. Null if it has no name or no energy value. */
fun parseFood(product: JSONObject): Food? {
    val n = product.optJSONObject("nutriments") ?: return null
    val name = product.optString("product_name").trim()
    val kcal = n.optDouble("energy-kcal_100g")
    if (name.isEmpty() || !(kcal >= 0)) return null
    fun grams(key: String) = n.optDouble(key, 0.0).takeIf { it >= 0 } ?: 0.0
    val extra = NUTRIENTS.mapNotNull { x ->
        n.optDouble("${x.key}_100g").takeIf { it >= 0 }?.let { x.key to it }
    }.toMap()
    // "brands" is a string in the product API and an array in the search API.
    val brands = product.optJSONArray("brands")?.optString(0) ?: product.optString("brands")
    return Food(
        if (brands.isBlank()) name else "$name ($brands)",
        Macros(kcal, grams("proteins_100g"), grams("carbohydrates_100g"), grams("fat_100g")),
        product.optDouble("serving_quantity").takeIf { it > 0 },
        extra,
    )
}
