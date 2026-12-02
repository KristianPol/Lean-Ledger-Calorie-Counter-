package local.caloriecounter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrainingTest {
    private fun day(id: Long, date: String, vararg sets: WorkSet, name: String = "Bench press") =
        Workout(id, date, "Push", listOf(Lift(name, sets.toList())))

    private val first = day(1, "2026-11-20", WorkSet(80.0, 8), WorkSet(90.0, 3))
    private val second = day(2, "2026-11-27", WorkSet(90.0, 5), WorkSet(60.0, 20), name = "bench Press")
    private val empty = day(3, "2026-12-01")
    private val all = listOf(second, empty, first)

    @Test fun jsonAndTotals() {
        assertEquals(first, Workout.fromJson(JSONObject(first.toJson().toString())))
        assertEquals(910.0, first.volume, 0.001)
        assertEquals(2, first.setCount)
    }

    @Test fun oneRepMaxOnlyForSensibleSets() {
        assertEquals(100.0, oneRepMax(WorkSet(100.0, 1))!!, 0.001)
        assertEquals(105.0, oneRepMax(WorkSet(90.0, 5))!!, 0.001)
        assertNull(oneRepMax(WorkSet(60.0, 13)))
        assertNull(oneRepMax(WorkSet(0.0, 5)))
    }

    @Test fun lastTimeLooksBackOnly() {
        assertEquals(2L, lastTime(all, "Bench press", empty)!!.workoutId)
        assertEquals(1L, lastTime(all, "Bench press", second)!!.workoutId)
        assertNull(lastTime(all, "Bench press", first))
        val laterSameDay = day(4, "2026-11-27", WorkSet(50.0, 5))
        assertEquals(2L, lastTime(all + laterSameDay, "Bench press", laterSameDay)!!.workoutId)
    }

    @Test fun recordsAndProgress() {
        val best = records(all, "Bench press")!!
        assertEquals(WorkSet(90.0, 5), best.heaviest)
        assertEquals(105.0, best.bestOneRepMax!!, 0.001)
        assertEquals(20, best.mostReps)
        assertEquals(1650.0, best.bestVolume, 0.001)
        assertEquals(2, best.times)
        assertNull(records(all, "Squat"))
        assertEquals(listOf("bench Press"), liftNames(all))
        assertEquals(listOf(101.333, 105.0).map { Math.round(it) },
            progress(all, "Bench press", reps = false).map { Math.round(it.second) })
        assertEquals(listOf(8.0, 20.0), progress(all, "Bench press", reps = true).map { it.second })
    }

    @Test fun measurementChange() {
        val days = mapOf("2026-12-01" to mapOf("waist" to 80.0), "2026-11-01" to mapOf("waist" to 84.0, "arm" to 35.0))
        assertEquals(Triple("2026-12-01", 80.0, -4.0), measureSummary(days, "waist"))
        assertEquals(Triple("2026-11-01", 35.0, 0.0), measureSummary(days, "arm"))
        assertNull(measureSummary(days, "hips"))
    }
}
