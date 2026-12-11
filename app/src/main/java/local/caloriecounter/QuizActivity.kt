package local.caloriecounter

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import android.widget.ViewFlipper
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import android.view.View

/** Index of the deficit or surplus page, which comes just before the results. */
private const val SIZE_PAGE = 4

class QuizActivity : AppCompatActivity() {
    private lateinit var pages: ViewFlipper

    /** The calories as first shown. If the user changes them, the target becomes fixed. */
    private var calculatedKcal: String? = null

    private val results get() = listOf(R.id.r_kcal, R.id.r_protein, R.id.r_carbs, R.id.r_fat).map { edit(it) }

    override fun onCreate(state: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(state)
        setContentView(R.layout.activity_quiz)
        findViewById<android.view.View>(R.id.root).padForSystemBars()
        pages = findViewById(R.id.pages)
        pages.displayedChild = state?.getInt("step") ?: 0
        calculatedKcal = state?.getString("calculatedKcal")

        findViewById<RadioGroup>(R.id.size).setOnCheckedChangeListener { _, _ -> showCustom() }
        findViewById<Button>(R.id.back).setOnClickListener { goBack() }
        findViewById<Button>(R.id.next).setOnClickListener { goNext() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        show()
        // On recreation the saved field text is restored after onCreate, so only the summary needs rebuilding.
        if (pages.displayedChild == pages.childCount - 1) {
            findViewById<TextView>(R.id.summary).text = state?.getString("summary")
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", pages.displayedChild)
        out.putString("calculatedKcal", calculatedKcal)
        out.putString("summary", findViewById<TextView>(R.id.summary).text.toString())
    }

    private fun show() {
        val step = pages.displayedChild
        findViewById<LinearProgressIndicator>(R.id.steps).apply {
            max = pages.childCount
            progress = step + 1
            contentDescription = "Step ${step + 1} of ${pages.childCount}"
        }
        findViewById<Button>(R.id.back).text = if (step == 0) "Skip quiz" else "Back"
        findViewById<Button>(R.id.next).text = if (step == pages.childCount - 1) "Save targets" else "Next"
        if (step == SIZE_PAGE) labelSizes()
    }

    private val losing get() = checked(R.id.aim) == R.id.lose
    private val sizeIds = listOf(R.id.size_small, R.id.size_medium, R.id.size_large)

    private fun labelSizes() {
        findViewById<TextView>(R.id.size_title).text =
            if (losing) "How big a deficit?" else "How big a surplus?"
        val amounts = if (losing) DEFICITS else SURPLUSES
        listOf("Small", "Moderate", "Large").forEachIndexed { i, name ->
            findViewById<TextView>(sizeIds[i]).text =
                "$name: ${amounts[i]} kcal a day, about ${weekly(amounts[i].toDouble())} kg a week"
        }
        val range = if (losing) CUSTOM_DEFICIT else CUSTOM_SURPLUS
        findViewById<TextView>(R.id.size_help).text =
            "A custom amount can be ${range.start.show()} to ${range.endInclusive.show()} kcal a day." +
                if (losing) " Smaller deficits are usually easier to keep up." else ""
        showCustom()
    }

    private fun showCustom() {
        findViewById<View>(R.id.custom_box).visibility =
            if (checked(R.id.size) == R.id.size_custom) View.VISIBLE else View.GONE
    }

    /** Rough weekly weight change, counting about 7700 kcal per kg. */
    private fun weekly(dailyKcal: Double) = ((dailyKcal * 7 / 7700 * 100).roundToInt() / 100.0).toString()

    /** The chosen deficit or surplus in kcal. Null when the size question was skipped. */
    private fun chosenSize(): Double? {
        val i = sizeIds.indexOf(checked(R.id.size))
        return if (i >= 0) (if (losing) DEFICITS else SURPLUSES)[i].toDouble() else value(R.id.custom_kcal)
    }

    private fun wantedAim() = when (checked(R.id.aim)) {
        R.id.lose -> Aim.LOSE
        R.id.gain -> Aim.GAIN
        else -> Aim.MAINTAIN
    }

    /** Maintaining, including when a deficit is not allowed, needs no size. */
    private fun asksSize() = allowedAim(body(), wantedAim()) != Aim.MAINTAIN

    private fun goBack() {
        if (pages.displayedChild == 0) return finish()
        if (pages.displayedChild == pages.childCount - 1 && !asksSize()) pages.displayedChild = SIZE_PAGE - 1
        else pages.showPrevious()
        show()
    }

    private fun goNext() {
        val step = pages.displayedChild
        val ok = when (step) {
            0 -> picked(R.id.sex) and (inRange(R.id.age, AGES.first.toDouble()..AGES.last.toDouble(), whole = true))
            1 -> inRange(R.id.height, HEIGHTS_CM) and inRange(R.id.weight, WEIGHTS_KG)
            2 -> picked(R.id.activity)
            3 -> picked(R.id.aim)
            SIZE_PAGE -> picked(R.id.size) && (checked(R.id.size) != R.id.size_custom ||
                inRange(R.id.custom_kcal, if (losing) CUSTOM_DEFICIT else CUSTOM_SURPLUS))
            else -> return save()
        }
        if (!ok) return
        val skip = step == SIZE_PAGE - 1 && !asksSize()
        if (step == SIZE_PAGE || skip) calculate()
        if (skip) pages.displayedChild = SIZE_PAGE + 1 else pages.showNext()
        show()
    }

    private fun body() = Body(
        if (checked(R.id.sex) == R.id.male) Sex.MALE else Sex.FEMALE,
        value(R.id.age)!!.toInt(), value(R.id.height)!!, value(R.id.weight)!!,
    )

    private fun calculate() {
        val activity = when (checked(R.id.activity)) {
            R.id.sedentary -> Activity.SEDENTARY
            R.id.light -> Activity.LIGHT
            R.id.moderate -> Activity.MODERATE
            else -> Activity.VERY
        }
        val plan = plan(body(), activity, wantedAim(), if (asksSize()) chosenSize() else null)
        val difference = plan.goal.kcal - plan.maintenanceKcal
        findViewById<TextView>(R.id.summary).text = listOfNotNull(
            "Estimated BMR: ${plan.bmr.whole()} kcal a day. " +
                "Estimated maintenance: ${plan.maintenanceKcal.whole()} kcal a day (Mifflin-St Jeor equation).",
            if (plan.aim == Aim.MAINTAIN) null
            else "Daily ${if (difference < 0) "deficit" else "surplus"}: ${abs(difference).whole()} kcal, " +
                "about ${weekly(abs(difference))} kg a week. Real change will vary.",
            plan.note,
            if (plan.aim != Aim.LOSE) null
            else "Your daily target is the calories below. It goes higher when what you burn (BMR × 1.2 + exercise " +
                "+ steps − ${chosenSize()!!.whole()} kcal, with limits) is above it. " +
                "If you change them, your target stays fixed at your number.",
        ).joinToString("\n\n")
        val g = plan.goal
        calculatedKcal = g.kcal.show()
        results.zip(listOf(g.kcal, g.protein, g.carbs, g.fat)).forEach { (field, v) -> field.setText(v.show()) }
    }

    private fun save() {
        val values = results.map { field ->
            parseAmount(field.text.toString())?.takeIf { it > 0 }
                .also { if (it == null) field.error = "Enter more than 0" }
        }
        if (values.any { it == null }) return
        val store = Store(this)
        store.goal = Macros(values[0]!!, values[1]!!, values[2]!!, values[3]!!)
        store.body = body()
        val untouched = results[0].text.toString() == calculatedKcal
        store.deficit =
            if (untouched && allowedAim(body(), wantedAim()) == Aim.LOSE) chosenSize() else null
        // A new setup starts without the old trend adjustment.
        if (store.correction != 0.0) store.setCorrection(0.0)
        store.setWeight(LocalDate.now().toString(), value(R.id.weight))
        Toast.makeText(this, "Targets saved", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun edit(id: Int) = findViewById<EditText>(id)
    private fun value(id: Int) = parseAmount(edit(id).text.toString())
    private fun checked(id: Int) = findViewById<RadioGroup>(id).checkedRadioButtonId

    private fun picked(id: Int): Boolean {
        val ok = checked(id) != -1
        if (!ok) Toast.makeText(this, "Pick an option to continue", Toast.LENGTH_SHORT).show()
        return ok
    }

    private fun inRange(id: Int, range: ClosedFloatingPointRange<Double>, whole: Boolean = false): Boolean {
        val v = value(id)
        val ok = v != null && v in range && (!whole || v % 1.0 == 0.0)
        edit(id).error = if (ok) null else "Enter ${range.start.show()} to ${range.endInclusive.show()}"
        return ok
    }
}
