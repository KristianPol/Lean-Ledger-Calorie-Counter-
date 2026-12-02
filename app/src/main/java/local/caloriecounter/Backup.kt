package local.caloriecounter

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// The backup file: a ZIP with data.json (every saved setting and record) and the progress photos.

private const val BACKUP_APP = "local.caloriecounter"
private const val DATA_FILE = "data.json"
private const val MAX_DATA_BYTES = 30L * 1024 * 1024
private const val MAX_PHOTO_BYTES = 1024L * 1024 * 1024
private val PHOTO_NAME = Regex("""\d{4}-\d{2}-\d{2}\.img""")

fun writeBackup(out: OutputStream, data: Map<String, Any?>, photos: List<File>) {
    val saved = photos.filter { PHOTO_NAME.matches(it.name) }
    val values = JSONObject()
    for ((key, value) in data) {
        val type = when (value) {
            is String -> "string"
            is Int -> "int"
            is Long -> "long"
            else -> error("Cannot back up $key")
        }
        values.put(key, JSONObject().put("type", type).put("value", value))
    }
    // The photo list lets a restore notice a file that was cut short.
    val root = JSONObject().put("app", BACKUP_APP).put("format", 1)
        .put("photos", JSONArray(saved.map { it.name })).put("data", values)
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(DATA_FILE))
        zip.write(root.toString().toByteArray())
        zip.closeEntry()
        for (photo in saved) {
            zip.putNextEntry(ZipEntry("photos/${photo.name}"))
            photo.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

/** Copies at most [limit] bytes and fails if there are more. */
private fun InputStream.copyLimited(out: OutputStream, limit: Long): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) return total
        total += n
        require(total <= limit) { "The backup is too large." }
        out.write(buffer, 0, n)
    }
}

/**
 * Reads and checks a backup. Photos are written into [photoDir], which should be empty.
 * Throws if the file is not a complete, readable backup, so nothing gets replaced by bad data.
 */
fun readBackup(input: InputStream, photoDir: File): Map<String, Any> {
    var root: JSONObject? = null
    val photos = mutableSetOf<String>()
    var photoBytes = 0L
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == DATA_FILE) {
                val bytes = java.io.ByteArrayOutputStream()
                zip.copyLimited(bytes, MAX_DATA_BYTES)
                root = JSONObject(bytes.toString("UTF-8"))
            } else {
                // Only plain photo names are accepted, so a crafted file cannot write anywhere else.
                val name = entry.name.removePrefix("photos/")
                require(entry.name.startsWith("photos/") && PHOTO_NAME.matches(name)) { "Unexpected file in backup." }
                photoDir.mkdirs()
                File(photoDir, name).outputStream().use {
                    photoBytes += zip.copyLimited(it, MAX_PHOTO_BYTES - photoBytes)
                }
                photos.add(name)
            }
        }
    }
    val found = requireNotNull(root) { "This is not a LeanLedger backup." }
    require(found.optString("app") == BACKUP_APP && found.optInt("format") == 1) {
        "This is not a LeanLedger backup, or it is from a newer version."
    }
    val listed = found.getJSONArray("photos")
    require((0 until listed.length()).all { listed.getString(it) in photos }) { "The backup is incomplete." }
    val values = found.getJSONObject("data")
    val data = values.keys().asSequence().associateWith { key ->
        val item = values.getJSONObject(key)
        when (item.getString("type")) {
            "string" -> item.getString("value")
            "int" -> item.getInt("value")
            "long" -> item.getLong("value")
            else -> throw IllegalArgumentException("Unknown value in backup.")
        } as Any
    }
    checkData(data)
    return data
}

/** Parses every known record the way the app will. Throws on anything it could not load. */
private fun checkData(data: Map<String, Any>) {
    fun text(key: String) = data[key]?.let { requireNotNull(it as? String) { "Bad value for $key." } }
    fun list(key: String, parse: (JSONObject) -> Unit) = text(key)?.let {
        val a = JSONArray(it)
        for (i in 0 until a.length()) parse(a.getJSONObject(i))
    }
    fun map(key: String, parse: (JSONObject, String) -> Unit) = text(key)?.let {
        val o = JSONObject(it)
        o.keys().forEach { name -> parse(o, name) }
    }
    list("entries") { Entry.fromJson(it) }
    list("exercises") { Exercise.fromJson(it) }
    list("foods") { CustomFood.fromJson(it) }
    list("meals") { SavedMeal.fromJson(it) }
    list("favourites") { Entry.fromJson(it) }
    list("workouts") { Workout.fromJson(it) }
    map("measurements") { o, k ->
        val day = o.getJSONObject(k)
        day.keys().forEach { day.getDouble(it) }
    }
    text("goal")?.let { Macros.fromJson(JSONObject(it)) }
    map("dayGoals") { o, k -> Macros.fromJson(o.getJSONObject(k)) }
    map("daySettings") { o, k -> DaySettings.fromJson(o.getJSONObject(k)) }
    map("weights") { o, k -> java.time.LocalDate.parse(k); o.getDouble(k) }
    map("water") { o, k -> o.getInt(k) }
    map("notes") { o, k -> o.getString(k) }
    map("steps") { o, k -> o.getLong(k) }
    text("body")?.let { if (JSONObject(it).has("age")) Body.fromJson(JSONObject(it)) }
    for (key in listOf("deficit", "correction")) text(key)?.toDouble()
    for (key in listOf("stepSource", "correctionDate", "lastBackup")) text(key)
    require(text("countTef") in listOf(null, "true", "false")) { "Bad value for countTef." }
    require(text("netCarbs") in listOf(null, "true", "false")) { "Bad value for netCarbs." }
    map("mealGoals") { o, k -> require(o.getInt(k) in 1..100) { "Bad meal goal." } }
    map("reminders") { o, k ->
        val r = o.getJSONObject(k)
        require(r.getInt("h") in 0..23 && r.getInt("m") in 0..59) { "Bad reminder time." }
    }
    for (key in listOf("waterGoal", "fastHours")) require(data[key] == null || data[key] is Int) { "Bad value for $key." }
    require(data["fastStart"] == null || data["fastStart"] is Long) { "Bad value for fastStart." }
}
