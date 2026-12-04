package local.caloriecounter

import kotlin.math.abs

/** Days to move for a swipe: left is the next day. 0 when it is too short or mostly vertical. */
fun swipeStep(dx: Float, dy: Float, min: Float) =
    if (abs(dx) < min || abs(dx) < 2 * abs(dy)) 0 else if (dx < 0) 1 else -1
