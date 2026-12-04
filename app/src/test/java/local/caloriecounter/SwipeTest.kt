package local.caloriecounter

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeTest {
    @Test fun swipes() {
        assertEquals(1, swipeStep(-200f, 20f, 100f))
        assertEquals(-1, swipeStep(200f, -20f, 100f))
        assertEquals(0, swipeStep(-50f, 0f, 100f))
        assertEquals(0, swipeStep(-200f, 150f, 100f))
    }
}
