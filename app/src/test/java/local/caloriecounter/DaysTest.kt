package local.caloriecounter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DaysTest {
    private val base = Macros(2000.0, 150.0, 200.0, 66.7)
    private val adult = Body(Sex.MALE, 30, 180.0, 90.0)

    @Test fun savedCopyKeepsItsOwnWeightAndSettings() {
        // weight 80 gives BMR 1780; plus 520 added, minus 500
        // Ring slices end at protein, carbs, fat and the rest; half the budget fills half the ring.
        val stops = ringStops(Macros(1000.0, 50.0, 100.0, 40.0), 2000.0)
        assertEquals(0.1f, stops[0], 0.001f)
        assertEquals(0.5f, stops[3], 0.001f)
        val day = DaySettings(base, 500.0, adult, 80.0)
        // The usual day is a lower bound; a very active day goes above it, and old saved days ignore it.
        val usual = day.copy(typical = true)
        assertEquals(base.kcal, usual.target(0.0)!!.goal.kcal, 0.0)
        assertEquals(day.target(2000.0)!!.goal.kcal, usual.target(2000.0)!!.goal.kcal, 0.0)
        assertEquals(false, DaySettings.fromJson(day.toJson().apply { remove("typical") }).typical)
        assertEquals(day, DaySettings.fromJson(JSONObject(day.toJson().toString())))
        assertEquals(1800.0, day.target(520.0)!!.goal.kcal, 0.0)
        assertEquals(1900.0, day.copy(correction = 100.0).target(520.0)!!.goal.kcal, 0.0)
    }

    @Test fun sedentaryDaysUseBmrTimesFactor() {
        val day = DaySettings(base, 500.0, adult, 80.0, sedentary = true)
        // BMR 1780 × 0.2 = 356 on top of the added calories
        assertEquals(2156.0, day.target(520.0)!!.goal.kcal, 0.0)
        assertEquals(false, day.countsTef)
        assertEquals(0.0, day.stepCalories(2000), 0.0)
        assertEquals(day.copy(sedentary = false).stepCalories(3000), day.stepCalories(5000), 0.001)
        assertEquals(false, DaySettings.fromJson(day.toJson().apply { remove("sedentary") }).sedentary)
    }

    @Test fun tefSettingIsSavedWithTheDay() {
        val off = DaySettings(base, 500.0, adult, 80.0, countTef = false)
        assertEquals(off, DaySettings.fromJson(JSONObject(off.toJson().toString())))
        // Copies from earlier versions have no entry and counted TEF.
        assertEquals(true, DaySettings.fromJson(off.toJson().apply { remove("countTef") }).countTef)
    }

    @Test fun fixedTargetsIgnoreBurn() {
        for (day in listOf(
            DaySettings(base, null, adult, 80.0, 200.0), DaySettings(base, 500.0, adult.copy(age = 17), 80.0),
            DaySettings(base, 500.0, adult, 55.0), DaySettings(base, 500.0, null, 80.0),
        )) assertEquals(base, day.target(900.0)!!.goal)
        val empty = DaySettings(null, null, null, null)
        assertNull(empty.target(0.0))
        assertEquals(empty, DaySettings.fromJson(empty.toJson()))
        assertEquals(0.0, empty.stepCalories(10_000), 0.0)
    }
}
