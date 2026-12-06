package local.caloriecounter

import android.animation.ValueAnimator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as MaterialR
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// The ledger look: one big balance, and each food as a line with what was left after it.

/** The balance last drawn, and the foods last drawn for a day, so a change can be shown as it happens. */
object LedgerMotion {
    private var balanceKey: String? = null
    private var balance: Int? = null
    private var foodKey: String? = null
    private var foods: Set<Long> = emptySet()

    /** The balance shown before for [key], or null the first time. Remembers [now]. */
    fun balanceBefore(key: String, now: Int): Int? = balance.takeIf { balanceKey == key }.also { balanceKey = key; balance = now }

    /** The ids of [ids] not drawn before for [key]. Empty the first time a day is drawn. */
    fun seen(key: String, ids: List<Long>): Set<Long> {
        val fresh = if (foodKey == key) ids.toSet() - foods else emptySet()
        foodKey = key
        foods = ids.toSet()
        return fresh
    }
}

private fun MainActivity.animationsOn() =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

fun Int.grouped(): String = String.format(Locale.getDefault(), "%,d", this)

/** The big number. Rolls from the last value drawn for [key] when the balance changed. Red only when over. */
fun MainActivity.balanceNumber(left: Double, key: String): TextView {
    val value = left.roundToInt()
    val tv = text(abs(value).grouped(), MaterialR.attr.textAppearanceDisplayMedium).apply {
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        if (value < 0) setTextColor(themeColor(this, androidx.appcompat.R.attr.colorError))
        contentDescription = "${abs(value).grouped()} kcal ${if (value >= 0) "left" else "over"}"
    }
    val from = LedgerMotion.balanceBefore(key, value)
    if (from != null && from != value && animationsOn()) {
        ValueAnimator.ofInt(abs(from), abs(value)).apply {
            duration = 450
            addUpdateListener { tv.text = (it.animatedValue as Int).grouped() }
            start()
        }
    }
    return tv
}

/** "Target 2,000 − Food 760 + Burned 120". */
fun equation(goalName: String, goal: Double, food: Double, burned: Double) =
    "$goalName ${goal.roundToInt().grouped()} − Food ${food.roundToInt().grouped()}" +
        if (burned > 0) " + Burned ${burned.roundToInt().grouped()}" else ""

/** A diary line: name, detail, kcal and what was left after it. A [fresh] line slides in. */
fun MainActivity.ledgerRow(
    name: String, detail: String?, kcal: String, left: Double?, fresh: Boolean, onClick: () -> Unit,
): View {
    val row = listRow(name, detail, kcal, onClick) as LinearLayout
    if (left != null) {
        val value = left.roundToInt()
        row.addView(muted(value.grouped()).apply {
            gravity = Gravity.END
            minWidth = px(R.dimen.balance_column)
            if (value < 0) setTextColor(themeColor(this, androidx.appcompat.R.attr.colorError))
            contentDescription = "${abs(value).grouped()} ${if (value >= 0) "left" else "over"} after this food"
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(R.dimen.space_s) })
    }
    if (fresh && animationsOn()) {
        row.alpha = 0f
        row.translationX = px(R.dimen.space_l).toFloat()
        row.animate().alpha(1f).translationX(0f).setDuration(300).start()
    }
    return row
}
