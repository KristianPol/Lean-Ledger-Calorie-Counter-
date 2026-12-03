package local.caloriecounter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

// ponytail: everything is JSON strings in SharedPreferences, rewritten on each change.
// Move to SQLite if years of entries make saving or loading slow.
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("tracker", Context.MODE_PRIVATE)
    private val photoDir = File(context.filesDir, "weight-photos")

    private fun <T> readList(key: String, parse: (JSONObject) -> T): MutableList<T> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return MutableList(a.length()) { parse(a.getJSONObject(it)) }
    }

    private fun writeList(key: String, items: List<JSONObject>) =
        prefs.edit().putString(key, JSONArray(items).toString()).apply()

    private fun readObject(key: String) = JSONObject(prefs.getString(key, "{}")!!)

    private fun writeObject(key: String, o: JSONObject) = prefs.edit().putString(key, o.toString()).apply()

    // ---- Diary ----

    private val entries = readList("entries", Entry::fromJson)

    fun entries(date: String) = entries.filter { it.date == date }

    fun allEntries(): List<Entry> = entries

    fun save(entry: Entry) {
        val i = entries.indexOfFirst { it.id == entry.id }
        if (i < 0) entries.add(entry) else entries[i] = entry
        writeList("entries", entries.map { it.toJson() })
    }

    fun delete(id: Long) {
        entries.removeAll { it.id == id }
        writeList("entries", entries.map { it.toJson() })
    }

    // ---- Diary notes ----

    fun note(date: String): String = readObject("notes").optString(date)

    fun setNote(date: String, text: String) {
        val o = readObject("notes")
        if (text.isBlank()) o.remove(date) else o.put(date, text.trim())
        writeObject("notes", o)
    }

    // ---- Exercise ----

    private val exercises = readList("exercises", Exercise::fromJson)

    fun exercises(date: String) = exercises.filter { it.date == date }

    fun allExercises(): List<Exercise> = exercises

    fun saveExercise(exercise: Exercise) {
        val i = exercises.indexOfFirst { it.id == exercise.id }
        if (i < 0) exercises.add(exercise) else exercises[i] = exercise
        writeList("exercises", exercises.map { it.toJson() })
    }

    fun deleteExercise(id: Long) {
        exercises.removeAll { it.id == id }
        writeList("exercises", exercises.map { it.toJson() })
    }

    fun loggedDates(): Set<String> = entries.mapTo(HashSet()) { it.date }

    // ---- Steps, copied from Health Connect ----

    fun steps(date: String) = readObject("steps").optLong(date)

    /** Package name of the only app whose steps count. Null counts Health Connect's combined total. */
    var stepSource: String?
        get() = prefs.getString("stepSource", null)
        set(source) = prefs.edit().putString("stepSource", source).apply()

    fun hasSteps() = readObject("steps").length() > 0

    fun clearSteps() = prefs.edit().remove("steps").apply()

    /** Saves daily totals, keeping older days. True if anything changed. */
    fun setSteps(days: Map<String, Long>): Boolean {
        val o = readObject("steps")
        var changed = false
        for ((date, count) in days) if (o.optLong(date) != count) {
            if (count > 0) o.put(date, count) else o.remove(date)
            changed = true
        }
        if (changed) writeObject("steps", o)
        return changed
    }

    // ---- Water and fasting ----

    fun water(date: String) = readObject("water").optInt(date)

    fun setWater(date: String, ml: Int) = writeObject("water", readObject("water").put(date, ml))

    var waterGoal: Int
        get() = prefs.getInt("waterGoal", 2000)
        set(ml) = prefs.edit().putInt("waterGoal", ml).apply()

    /** Start time in epoch milliseconds and goal in hours of the running fast. */
    val fast: Pair<Long, Int>?
        get() = prefs.getLong("fastStart", 0).takeIf { it > 0 }?.let { it to prefs.getInt("fastHours", FAST_HOURS[0]) }

    fun startFast(millis: Long, hours: Int) =
        prefs.edit().putLong("fastStart", millis).putInt("fastHours", hours).apply()

    fun stopFast() = prefs.edit().remove("fastStart").remove("fastHours").apply()

    /** Quiz answers. Null until the quiz has been saved by version 0.5 or later. */
    var body: Body?
        get() = readObject("body").takeIf { it.has("age") }?.let(Body::fromJson)
        set(b) {
            freezePast()
            writeObject("body", b?.toJson() ?: JSONObject())
        }

    // ---- My foods, meals and recipes ----

    fun customFoods() = readList("foods", CustomFood::fromJson).sortedBy { it.food.name.lowercase() }

    fun saveCustomFood(food: CustomFood) =
        writeList("foods", (customFoods().filter { it.id != food.id } + food).map { it.toJson() })

    fun deleteCustomFood(id: Long) = writeList("foods", customFoods().filter { it.id != id }.map { it.toJson() })

    fun savedMeals() = readList("meals", SavedMeal::fromJson).sortedBy { it.name.lowercase() }

    fun saveMeal(meal: SavedMeal) =
        writeList("meals", (savedMeals().filter { it.id != meal.id } + meal).map { it.toJson() })

    fun deleteMeal(id: Long) = writeList("meals", savedMeals().filter { it.id != id }.map { it.toJson() })

    // ---- Favourites ----

    // ponytail: a favourite is a copy with its amount. Editing the original food does not update it; pin it again.
    fun favourites() = readList("favourites", Entry::fromJson).sortedBy { it.name.lowercase() }

    fun toggleFavourite(food: Entry) = writeList("favourites", toggled(favourites(), food).map { it.toJson() })

    // ---- Strength training ----

    fun workouts() = readList("workouts", Workout::fromJson)

    fun saveWorkout(workout: Workout) {
        val others = workouts().filter { it.id != workout.id }
        writeList("workouts", (others + workout).map { it.toJson() })
    }

    fun deleteWorkout(id: Long) = writeList("workouts", workouts().filter { it.id != id }.map { it.toJson() })

    // ---- Body measurements ----

    /** date to measurement name to centimetres. */
    fun measurements(): Map<String, Map<String, Double>> {
        val o = readObject("measurements")
        return o.keys().asSequence().associateWith { day ->
            val values = o.getJSONObject(day)
            values.keys().asSequence().associateWith { values.getDouble(it) }
        }
    }

    fun setMeasurements(date: String, values: Map<String, Double>) {
        val o = readObject("measurements")
        if (values.isEmpty()) o.remove(date)
        else o.put(date, JSONObject().also { day -> values.forEach { (k, v) -> day.put(k, v) } })
        writeObject("measurements", o)
    }

    // ---- Offline foods ----

    val foodCache = FoodCache(File(context.filesDir, "food-cache.json"))

    // ---- Goals ----

    /** The every-day goal. */
    var goal: Macros?
        get() = prefs.getString("goal", null)?.let { Macros.fromJson(JSONObject(it)) }
        set(g) {
            freezePast()
            prefs.edit().putString("goal", g?.toJson()?.toString()).apply()
        }

    /** Override for one weekday, 1 (Monday) to 7 (Sunday). */
    fun weekdayGoal(day: Int): Macros? = readObject("dayGoals").optJSONObject("$day")?.let(Macros::fromJson)

    fun setWeekdayGoal(day: Int, g: Macros?) {
        freezePast()
        val o = readObject("dayGoals")
        if (g == null) o.remove("$day") else o.put("$day", g.toJson())
        writeObject("dayGoals", o)
    }

    /** The daily deficit chosen in the quiz. Null means the every-day target is a fixed number. */
    var deficit: Double?
        get() = prefs.getString("deficit", null)?.toDouble()
        set(d) {
            freezePast()
            prefs.edit().putString("deficit", d?.toString()).apply()
        }

    /** The approved adjustment from the weight trend, in kcal a day. */
    val correction get() = prefs.getString("correction", null)?.toDouble() ?: 0.0

    /** The day the adjustment was last changed. */
    val correctionDate get() = prefs.getString("correctionDate", null)?.let(LocalDate::parse)

    fun setCorrection(kcal: Double) {
        freezePast()
        prefs.edit().putString("correction", kcal.toString())
            .putString("correctionDate", LocalDate.now().toString()).apply()
    }

    // Stored as text, because backups hold only text and whole numbers.
    val countTef get() = prefs.getString("countTef", "true") == "true"

    /** The digestion calories that count on a day: zero when that day's setting leaves TEF out. */
    fun countedTef(date: String) =
        if (settingsFor(LocalDate.parse(date)).countsTef) tef(total(entries(date))) else 0.0

    // ---- Display and meal goals ----

    /** Show carbs minus fibre. Stored as text, like the other switches. */
    var netCarbs: Boolean
        get() = prefs.getString("netCarbs", "false") == "true"
        set(on) = prefs.edit().putString("netCarbs", "$on").apply()

    /** Percent of the day's calorie target given to a meal. 0 means no goal for that meal. */
    fun mealShare(meal: String) = readObject("mealGoals").optInt(meal, 0)

    fun setMealShares(shares: Map<String, Int>) {
        val o = JSONObject()
        shares.forEach { (meal, percent) -> if (percent > 0) o.put(meal, percent) }
        writeObject("mealGoals", o)
    }

    // ---- Reminders ----

    /** Time of day for a reminder, or null when it is off. */
    fun reminder(kind: String): Pair<Int, Int>? =
        readObject("reminders").optJSONObject(kind)?.let { it.getInt("h") to it.getInt("m") }

    fun setReminder(kind: String, time: Pair<Int, Int>?) {
        val o = readObject("reminders")
        if (time == null) o.remove(kind) else o.put(kind, JSONObject().put("h", time.first).put("m", time.second))
        writeObject("reminders", o)
    }

    // ---- Settings by day ----

    /** What applies right now to a day of this weekday. A weekday target is always fixed. */
    private fun liveSettings(date: LocalDate, weightKg: Double? = weights().firstOrNull()?.second): DaySettings {
        val own = weekdayGoal(date.dayOfWeek.value)
        return DaySettings(own ?: goal, if (own == null) deficit else null, body, weightKg, correction, countTef, typical = true, sedentary = true)
    }

    /** Past days use their saved copy. Today and later follow the current settings. */
    fun settingsFor(date: LocalDate): DaySettings =
        (if (date < LocalDate.now()) readObject("daySettings").optJSONObject("$date") else null)
            ?.let(DaySettings::fromJson) ?: liveSettings(date)

    /**
     * Saves a copy for every past day that has none: since the first record, and at least the last 30 days.
     * Called before any setting changes, so a missing day gets the settings from before the change.
     */
    private fun freezePast() {
        val today = LocalDate.now()
        val recorded = entries.map { it.date } + exercises.map { it.date } + weights().map { it.first }
        val oldest = recorded.minOrNull()?.let(LocalDate::parse) ?: today
        var day = minOf(oldest, today.minusDays(30))
        val saved = readObject("daySettings")
        val weight = weights().firstOrNull()?.second
        var changed = false
        while (day < today) {
            if (!saved.has("$day")) {
                val settings = liveSettings(day, weight)
                // Before the first setup there is nothing worth keeping.
                if (settings.goal != null) {
                    saved.put("$day", settings.toJson())
                    changed = true
                }
            }
            day = day.plusDays(1)
        }
        if (changed) writeObject("daySettings", saved)
    }

    /**
     * An adjustment approved before daily burn became BMR × 1.2 would count movement twice. No saved day with
     * the new formula means it is from before. Returns true when one was removed.
     */
    private fun dropOldCorrection(): Boolean {
        if (correction == 0.0) return false
        val saved = readObject("daySettings")
        if (saved.keys().asSequence().any { saved.getJSONObject(it).optBoolean("sedentary") }) return false
        prefs.edit().remove("correction").remove("correctionDate").apply()
        return true
    }

    /** Keeps today's copy current. It stops changing once the day is over. True when an old adjustment was removed. */
    fun keepHistory(): Boolean {
        val dropped = dropOldCorrection()
        freezePast()
        val today = LocalDate.now()
        val saved = readObject("daySettings")
        val now = liveSettings(today).toJson()
        if (now.has("goal") && saved.optJSONObject("$today")?.toString() != now.toString()) {
            writeObject("daySettings", saved.put("$today", now))
        }
        return dropped
    }

    fun stepCalories(date: String) = settingsFor(LocalDate.parse(date)).stepCalories(steps(date))

    /** Calories added by digestion, exercise and steps. */
    fun addedCalories(date: String) =
        countedTef(date) + exercises(date).sumOf { it.kcal } + stepCalories(date)

    fun targetFor(date: LocalDate): DayTarget? = settingsFor(date).target(addedCalories(date.toString()))

    /** Everything about one day, for sharing and summaries. */
    fun dayLog(date: LocalDate): DayLog {
        val key = date.toString()
        return DayLog(
            key, targetFor(date)?.goal, entries(key), exercises(key), water(key), steps(key), stepCalories(key),
        )
    }

    // ---- Backup ----

    var lastBackup: String?
        get() = prefs.getString("lastBackup", null)
        set(day) = prefs.edit().putString("lastBackup", day).apply()

    /** The data as it was just before the last restore. */
    val safetyCopy = File(context.filesDir, "before-restore.zip")

    private val stagingDir = File(context.filesDir, "restore-photos")
    private val oldPhotoDir = File(context.filesDir, "replaced-photos")

    fun snapshot(): Map<String, Any?> = prefs.all.toMap()

    fun photos(): List<File> = photoDir.listFiles()?.toList().orEmpty()

    fun newStagingDir(): File = stagingDir.apply { deleteRecursively(); mkdirs() }

    /** Swaps in checked data. On failure the old data stays and false is returned. */
    fun replaceAll(data: Map<String, Any>, newPhotos: File): Boolean {
        oldPhotoDir.deleteRecursively()
        photoDir.mkdirs()
        if (!photoDir.renameTo(oldPhotoDir)) return false
        if (!newPhotos.renameTo(photoDir)) {
            oldPhotoDir.renameTo(photoDir)
            return false
        }
        val edit = prefs.edit().clear()
        for ((key, value) in data) when (value) {
            is String -> edit.putString(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
        }
        if (!edit.commit()) {
            photoDir.deleteRecursively()
            oldPhotoDir.renameTo(photoDir)
            return false
        }
        oldPhotoDir.deleteRecursively()
        return true
    }

    // ---- Weight ----

    /** date to kilograms, newest first. One value per day. */
    fun weights(): List<Pair<String, Double>> {
        val o = readObject("weights")
        return o.keys().asSequence().map { it to o.getDouble(it) }.sortedByDescending { it.first }.toList()
    }

    fun setWeight(date: String, kg: Double?) {
        freezePast()
        val o = readObject("weights")
        if (kg == null) o.remove(date) else o.put(date, kg)
        writeObject("weights", o)
        if (kg == null) photo(date).delete()
    }

    /** Where the progress photo for a day lives. The file may not exist. */
    fun photo(date: String): File = File(photoDir.apply { mkdirs() }, "$date.img")
}
