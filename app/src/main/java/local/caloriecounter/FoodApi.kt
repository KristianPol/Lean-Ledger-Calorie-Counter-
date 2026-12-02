package local.caloriecounter

import org.json.JSONObject
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Open Food Facts (ODbL). Blocking calls: never use on the main thread. */
object FoodApi {
    private const val FIELDS = "code,product_name,brands,nutriments,serving_quantity"

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "CalorieTracker/0.1")
        try {
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    fun search(query: String): List<Food> {
        val q = URLEncoder.encode(query, "UTF-8")
        val hits = get("https://search.openfoodfacts.org/search?q=$q&page_size=30&fields=$FIELDS")
            .getJSONArray("hits")
        return (0 until hits.length()).mapNotNull { parseFood(hits.getJSONObject(it)) }
    }

    /** Null when the barcode is unknown or has no usable nutrition data. */
    fun barcode(code: String): Food? = try {
        get("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=$FIELDS")
            .optJSONObject("product")?.let(::parseFood)
    } catch (e: FileNotFoundException) {
        null // HTTP 404
    }
}
