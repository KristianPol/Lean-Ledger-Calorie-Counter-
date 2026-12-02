package local.caloriecounter

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

// Matching and ranking for every search, plus the foods saved for offline use.

private val MARKS = Regex("\\p{Mn}+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

/** Lower case without accents or punctuation, so "rapsol" finds "Rapsöl". */
fun searchKey(text: String): String =
    Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
        .replace(MARKS, "").replace(NOT_WORD, " ").trim()

/**
 * How well [name] fits [query], higher is better. 0 means some typed word is missing.
 * Word order does not matter.
 */
fun matchScore(name: String, query: String): Int {
    val q = searchKey(query)
    if (q.isEmpty()) return 1
    val n = searchKey(name)
    val words = q.split(' ')
    if (!words.all { it in n }) return 0
    val parts = n.split(' ')
    return when {
        n == q -> 5
        n.startsWith("$q ") -> 4
        n.startsWith(q) -> 3
        words.all { word -> parts.any { it.startsWith(word) } } -> 2
        else -> 1
    }
}

fun matches(name: String, query: String) = matchScore(name, query) > 0

/** Best matches first. Equal matches keep their order. */
fun <T> ranked(items: List<T>, query: String, name: (T) -> String): List<T> =
    items.sortedByDescending { matchScore(name(it), query) }

/** Drops repeats with the same name and calories. */
fun distinctFoods(foods: List<Food>) = foods.distinctBy { searchKey(it.name) to it.per100.kcal.toInt() }

/** A food seen online, with its barcode if it was looked up by one. */
data class SavedFood(val food: Food, val barcode: String? = null) {
    fun toJson(): JSONObject = CustomFood(0, food).toJson().putOpt("barcode", barcode)

    companion object {
        fun fromJson(o: JSONObject) = SavedFood(CustomFood.fromJson(o).food, o.optString("barcode").ifEmpty { null })
    }
}

/** Puts [fresh] first, keeps one copy of each food and its barcode, and cuts off the oldest beyond [limit]. */
fun remember(saved: List<SavedFood>, fresh: List<SavedFood>, limit: Int): List<SavedFood> =
    (fresh + saved).groupBy { searchKey(it.food.name) to it.food.per100.kcal.toInt() }.values
        .map { same -> same.first().copy(barcode = same.firstNotNullOfOrNull { it.barcode }) }
        .take(limit)

/** Online results kept on the phone, so they can be found again without internet. Not part of backups. */
class FoodCache(private val file: File, private val limit: Int = 800) {
    // A damaged cache is only a lost shortcut, so it is simply started again.
    fun all(): List<SavedFood> = runCatching {
        val a = JSONArray(file.readText())
        List(a.length()) { SavedFood.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun add(fresh: List<SavedFood>) {
        runCatching {
            val temp = File(file.path + ".tmp")
            temp.writeText(JSONArray(remember(all(), fresh, limit).map { it.toJson() }).toString())
            temp.renameTo(file)
        }
    }

    fun barcode(code: String) = all().firstOrNull { it.barcode == code }?.food
}
