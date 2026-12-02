package local.caloriecounter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelTest {
    private val entry = Entry(1, "2026-12-01", "Lunch", "Rice", 100.0, Macros(130.0, 3.0, 28.0, 0.5))

    @Test fun scalingAndTotals() {
        val double = entry.withGrams(200.0)
        assertEquals(Macros(260.0, 6.0, 56.0, 1.0), double.macros)
        assertEquals(390.0, total(listOf(entry, double)).kcal, 0.001)
        assertEquals(ZERO, total(emptyList()))
    }

    @Test fun jsonRoundTrip() {
        for (e in listOf(entry, entry.copy(grams = null))) {
            assertEquals(e, Entry.fromJson(JSONObject(e.toJson().toString())))
        }
    }

    @Test fun readsVersion01Entries() {
        val old = """{"id":1,"date":"2026-12-01","meal":"Lunch","name":"Rice","grams":100,"kcal":130,"protein":3,"carbs":28,"fat":0.5}"""
        assertEquals(entry, Entry.fromJson(JSONObject(old)))
        val withServing = entry.copy(servingGrams = 45.0)
        assertEquals(withServing, Entry.fromJson(JSONObject(withServing.toJson().toString())))
    }

    @Test fun thermicEffectAndExercise() {
        // 100 g of each: protein 400*0.25 + carbs 400*0.075 + fat 900*0.02
        assertEquals(148.0, tef(Macros(1700.0, 100.0, 100.0, 100.0)), 0.001)
        assertEquals(0.0, tef(ZERO), 0.0)
        val run = Exercise(1, "2026-12-01", "Run", 300.0)
        assertEquals(run, Exercise.fromJson(JSONObject(run.toJson().toString())))
    }

    @Test fun streaks() {
        val today = java.time.LocalDate.parse("2026-12-01")
        assertEquals(0, streak(emptySet(), today))
        assertEquals(2, streak(setOf("2026-11-30", "2026-11-29", "2026-11-27"), today))
        assertEquals(2, streak(setOf("2026-12-01", "2026-11-30"), today))
        assertEquals(0, streak(setOf("2026-11-29"), today))
    }

    @Test fun fastingEligibility() {
        val adult = Body(Sex.MALE, 18, 180.0, 75.0)
        assertEquals(true, canFast(adult, null))
        assertEquals(false, canFast(null, 75.0))
        assertEquals(false, canFast(adult.copy(age = 17), null))
        assertEquals(false, canFast(adult, 55.0))
    }

    @Test fun sharedText() {
        val run = Exercise(2, "2026-12-01", "Run", 300.0)
        val out = diaryText(listOf(DayLog("2026-12-01", null, listOf(entry), listOf(run), 500)))
        for (part in listOf("Lunch: Rice (100 g): 130 kcal", "Water: 500 ml", "Run: 300 kcal burned")) {
            assertEquals(part, true, part in out)
        }
    }

    @Test fun recommendations() {
        val logged = listOf(entry.copy(id = 1), entry.copy(id = 2, name = "Egg"), entry.copy(id = 3, name = "rice"),
            entry.copy(id = 4, name = "Oats"))
        assertEquals(listOf(4L, 3L, 2L), history(logged, { it.name }, { it.id }, false).map { it.id })
        assertEquals(listOf(3L, 4L, 2L), history(logged, { it.name }, { it.id }, true).map { it.id })
        for (meal in MEALS) assertEquals(4, commonFoods(meal).size)
        assertEquals(COMMON_FOODS, commonFoods(""))
        assertEquals(245.0, burned(8.0, 70.0, 30.0), 0.001)
    }

    @Test fun stepCalories() {
        assertEquals(253.6, stepKcal(10_000, 70.0, 175.0), 0.1)
        assertEquals(0.0, stepKcal(0, 70.0, 175.0), 0.0)
        val out = diaryText(listOf(DayLog("2026-12-01", null, emptyList(), emptyList(), 0, 10_000, 253.6)))
        assertEquals(true, "Steps: 10000, about 254 kcal burned" in out)
    }

    @Test fun copySources() {
        val log = listOf(
            entry.copy(id = 1, date = "2026-11-30", meal = "Dinner"), entry.copy(id = 2, date = "2026-11-30", meal = "Breakfast"),
            entry.copy(id = 3, date = "2026-12-01", meal = "Lunch"), entry.copy(id = 4, date = "2026-12-01", meal = "Breakfast"),
            entry.copy(id = 5, date = "2026-12-02", meal = "Lunch"),
        )
        // Not the target itself and nothing from later days.
        assertEquals(listOf(3L, 2L, 1L), mealsToCopy(log, "2026-12-01", "Breakfast").map { it.items.single().id })
    }

    @Test fun favouritesToggleByName() {
        val one = toggled(emptyList(), entry)
        assertEquals("", one.single().date)
        assertEquals(2, toggled(one, entry.copy(name = "Egg")).size)
        assertEquals(emptyList<Entry>(), toggled(one, entry.copy(id = 9, name = "RICE")))
    }

    @Test fun amounts() {
        assertEquals(1.5, parseAmount(" 1,5 ")!!, 0.0)
        for (bad in listOf("", "-1", "NaN", "Infinity", "1.2.3", "9999999")) assertNull(bad, parseAmount(bad))
    }

    @Test fun foods() {
        val n = """"nutriments":{"energy-kcal_100g":539,"fat_100g":30.9}"""
        val a = parseFood(JSONObject("""{"product_name":"Spread","brands":"Acme",$n,"serving_quantity":"15"}"""))!!
        assertEquals("Spread (Acme)", a.name)
        assertEquals(Macros(539.0, 0.0, 0.0, 30.9), a.per100)
        assertEquals(15.0, a.servingGrams!!, 0.0)
        assertEquals("Spread (Acme)", parseFood(JSONObject("""{"product_name":"Spread","brands":["Acme"],$n}"""))!!.name)
        assertNull(parseFood(JSONObject("""{"product_name":"No data"}""")))
        assertNull(parseFood(JSONObject("""{"product_name":"No energy","nutriments":{}}""")))
    }
}
