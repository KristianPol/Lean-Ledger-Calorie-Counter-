package local.caloriecounter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionTest {
    private val adult = Body(Sex.MALE, 30, 180.0, 80.0) // BMR 1780

    @Test fun knownValue() {
        assertEquals(1780.0, adult.bmr, 0.001)
        val p = plan(adult, Activity.MODERATE, Aim.MAINTAIN)
        assertEquals(2759.0, p.maintenanceKcal, 0.001)
        assertEquals(Macros(2760.0, 112.0, 371.0, 92.0), p.goal)
        assertNull(p.note)
    }

    @Test fun aimsMoveCalories() {
        assertEquals(2260.0, plan(adult, Activity.MODERATE, Aim.LOSE).goal.kcal, 0.0)
        assertEquals(3060.0, plan(adult, Activity.MODERATE, Aim.GAIN).goal.kcal, 0.0)
    }

    @Test fun chosenSize() {
        // maintenance 2759
        assertEquals(2510.0, plan(adult, Activity.MODERATE, Aim.LOSE, 250.0).goal.kcal, 0.0)
        assertNull(plan(adult, Activity.MODERATE, Aim.LOSE, 500.0).note)
        assertEquals(2910.0, plan(adult, Activity.MODERATE, Aim.GAIN, 150.0).goal.kcal, 0.0)
        assertEquals(3260.0, plan(adult, Activity.MODERATE, Aim.GAIN, 5000.0).goal.kcal, 0.0)
        // A quarter of maintenance is the largest deficit.
        val capped = plan(adult, Activity.MODERATE, Aim.LOSE, 1000.0)
        assertEquals(2070.0, capped.goal.kcal, 0.0)
        assertNotNull(capped.note)
        assertEquals(Aim.MAINTAIN, plan(adult.copy(age = 17), Activity.LIGHT, Aim.LOSE, 750.0).aim)
    }

    @Test fun targetFromBurn() {
        val base = Macros(2000.0, 150.0, 200.0, 66.7)
        // BMR 1780 + 520 added = 2300, minus 500
        val normal = burnTarget(base, adult, 500.0, 520.0)
        assertEquals(1800.0, normal.goal.kcal, 0.0)
        assertEquals(500.0, normal.deficit!!, 0.0)
        assertEquals(150.0, normal.goal.protein, 0.0)
        assertEquals(1800.0, normal.goal.protein * 4 + normal.goal.carbs * 4 + normal.goal.fat * 9, 0.01)
        // Nothing added yet: held at the 1500 minimum.
        val early = burnTarget(base, adult, 500.0, 0.0)
        assertEquals(1500.0, early.goal.kcal, 0.0)
        assertTrue(early.atMinimum)
        // At most a quarter of the burn: 3000 - 750
        assertEquals(2250.0, burnTarget(base, adult, 1000.0, 1220.0).goal.kcal, 0.0)
    }

    @Test fun noDeficitForMinorsOrUnderweight() {
        for (body in listOf(adult.copy(age = 17), adult.copy(weightKg = 55.0))) {
            val p = plan(body, Activity.LIGHT, Aim.LOSE)
            assertEquals(Aim.MAINTAIN, p.aim)
            assertNotNull(p.note)
            assertEquals(p.maintenanceKcal, p.goal.kcal, 5.0)
        }
    }

    @Test fun everyResultIsSane() {
        for (sex in Sex.values()) for (age in listOf(14, 18, 60, 100)) for (h in listOf(120.0, 170.0, 230.0))
            for (w in listOf(35.0, 70.0, 300.0)) for (a in Activity.values()) for (aim in Aim.values()) {
                val p = plan(Body(sex, age, h, w), a, aim)
                val g = p.goal
                assertTrue("$p", g.protein > 0 && g.carbs > 0 && g.fat > 0)
                assertEquals(g.kcal, g.protein * 4 + g.carbs * 4 + g.fat * 9, 4.0)
                val floor = minOf(if (sex == Sex.MALE) 1500.0 else 1200.0, p.maintenanceKcal)
                assertTrue("$p", g.kcal >= floor - 5)
            }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRange() { plan(adult.copy(age = 13), Activity.LIGHT, Aim.MAINTAIN) }
}
