package local.caloriecounter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FoodSearchTest {
    @get:Rule val folder = TemporaryFolder()

    private fun food(name: String, kcal: Double = 100.0) = Food(name, Macros(kcal, 1.0, 2.0, 3.0), 30.0)

    @Test fun matchingIgnoresAccentsAndWordOrder() {
        assertTrue(matches("Rapsöl (Rapso)", "rapsol"))
        assertTrue(matches("Chicken breast, cooked", "cooked chicken"))
        assertTrue(matches("Weißbrot", "weissbrot"))
        assertTrue(matches("Anything", ""))
        assertEquals(0, matchScore("Chicken breast", "chicken rice"))
    }

    @Test fun bestMatchFirst() {
        val names = listOf("Pineapple", "Green apple", "Apple pie", "Apple", "Applesauce")
        assertEquals(listOf("Apple", "Apple pie", "Applesauce", "Green apple", "Pineapple"),
            ranked(names, "apple") { it })
        assertEquals(names, ranked(names, "") { it })
    }

    @Test fun cacheKeepsNewestOnceWithBarcode() {
        val old = listOf(SavedFood(food("Rice"), "111111"), SavedFood(food("Egg")))
        val merged = remember(old, listOf(SavedFood(food("Oats")), SavedFood(food("rice"))), 10)
        assertEquals(listOf("Oats", "rice", "Egg"), merged.map { it.food.name })
        assertEquals("111111", merged[1].barcode)
        assertEquals(2, remember(old, listOf(SavedFood(food("Oats"))), 2).size)
        assertEquals(2, distinctFoods(listOf(food("Fries"), food("fries"), food("Fries", 151.0))).size)
    }

    @Test fun cacheSurvivesRestartAndDamage() {
        val file = File(folder.root, "cache.json")
        FoodCache(file).add(listOf(SavedFood(food("Rice"), "123456")))
        assertEquals(food("Rice"), FoodCache(file).barcode("123456"))
        assertNull(FoodCache(file).barcode("999999"))
        file.writeText("broken")
        assertTrue(FoodCache(file).all().isEmpty())
    }
}
