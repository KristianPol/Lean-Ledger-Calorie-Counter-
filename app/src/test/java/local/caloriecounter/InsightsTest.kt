package local.caloriecounter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InsightsTest {
    private val start = LocalDate.parse("2026-11-01")

    @Test fun trendSmoothsAndRespectsGaps() {
        val daily = weightTrend(listOf(start.plusDays(1) to 81.0, start to 80.0))
        assertEquals(80.1, daily.last().second, 0.001)
        val gap = weightTrend(listOf(start to 80.0, start.plusDays(10) to 81.0))
        assertEquals(80.651, gap.last().second, 0.001)
        assertTrue(weightTrend(emptyList()).isEmpty())
    }

    @Test fun weekAveragesSkipMissingDays() {
        val food = Entry(1, "d", "Lunch", "Rice", 100.0, Macros(2000.0, 100.0, 0.0, 0.0))
        val week = weekSummary(listOf(
            DayLog("a", null, listOf(food), listOf(Exercise(2, "a", "Swim", 200.0)), 1000, 8000),
            DayLog("b", null, emptyList(), emptyList(), 0, 0),
        ))
        assertEquals(WeekSummary(1, 2000.0, 100.0, 1, 8000.0, 1, 1000.0, 200.0), week)
        assertNull(weekSummary(emptyList()).kcal)
    }

    @Test fun maintenanceFromIntakeAndWeight() {
        val intake = List(MIN_FOOD_DAYS) { 2000.0 }
        // Losing 0.05 kg a day while eating 2000: 2000 + 385
        val weights = (0L..14L step 2).map { start.plusDays(it) to 80.0 - 0.05 * it }
        val result = estimateMaintenance(intake, weights)!!
        assertEquals(2385.0, result.maintenance, 0.001)
        assertEquals(-0.35, result.kgPerWeek, 0.001)
        assertNull(estimateMaintenance(intake.drop(1), weights))
        assertNull(estimateMaintenance(intake, weights.take(5)))
        assertNull(estimateMaintenance(intake, (0L..5L).map { start.plusDays(it) to 80.0 }))
        assertFalse(plausible(1500.0, 1800.0))
        assertTrue(plausible(2400.0, 1800.0))
        assertTrue(losingTooFast(-0.9, 80.0))
        assertFalse(losingTooFast(-0.5, 80.0))
        assertFalse(losingTooFast(0.9, 80.0))
    }

    @Test fun correctionStaysInsideItsLimits() {
        assertEquals(200.0, nextCorrection(0.0, 900.0), 0.0)
        assertEquals(500.0, nextCorrection(400.0, 900.0), 0.0)
        assertEquals(-200.0, nextCorrection(0.0, -900.0), 0.0)
        assertEquals(-300.0, nextCorrection(-200.0, -900.0), 0.0)
        assertEquals(120.0, nextCorrection(0.0, 123.0), 0.0)
    }

    @Test fun stepActivities() {
        for (name in listOf("Running, 8 km/h", "Walking, brisk", "Hiking", "Morning jog", "Treadmill", "Laufen"))
            assertTrue(name, countsAsSteps(name))
        for (name in listOf("Crunches", "Swimming", "Cycling", "Weight training", "Yoga"))
            assertFalse(name, countsAsSteps(name))
    }
}
