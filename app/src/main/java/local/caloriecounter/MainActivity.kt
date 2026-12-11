package local.caloriecounter

import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import android.content.Intent
import android.health.connect.HealthPermissions
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.datepicker.MaterialDatePicker
import android.text.InputType
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.CircularProgressIndicator
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

private const val DATE_PICKER = "date"
private const val DAY_MS = 86_400_000L
private const val RECENT_WEIGHINS = 10

class MainActivity : AppCompatActivity() {
    lateinit var store: Store
        private set
    private lateinit var page: LinearLayout
    private lateinit var tabs: BottomNavigationView
    private var date: LocalDate = LocalDate.now()
    /** The day the app was last seen on, to leave an old diary day behind after midnight. */
    private var seenDay: LocalDate = LocalDate.now()

    /** Day waiting for the photo picker to return. Saved in case Android recreates the activity. */
    private var photoDay: String? = null
    private val pickPhoto = registerForActivityResult(PickVisualMedia()) { uri -> uri?.let(::savePhoto) }

    private val askForSteps = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) syncSteps(announce = true)
        else toast("No access to steps. You can allow it with Open Health Connect access.")
        render()
    }

    val askForNotifications = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) toast("Notifications allowed. Tap a reminder to set its time.")
        else toast("Reminders need notifications. You can allow them in the phone's app settings.")
    }

    private val saveBackup = registerForActivityResult(CreateDocument("application/zip")) { uri ->
        uri?.let(::exportBackup)
    }
    private val saveCsv = registerForActivityResult(CreateDocument("text/csv")) { uri -> uri?.let(::exportCsv) }
    private val pickBackup = registerForActivityResult(OpenDocument()) { uri -> uri?.let(::confirmRestore) }

    /** Back leaves another tab for Home before it leaves the app. */
    private val backToHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            tabs.selectedItemId = R.id.tab_dashboard
        }
    }

    private val swipes by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null || tabs.selectedItemId != R.id.tab_diary) return false
                // Only swipes that start above the bottom bar.
                val bar = IntArray(2).also(tabs::getLocationOnScreen)
                if (e1.rawY >= bar[1]) return false
                val step = swipeStep(e2.x - e1.x, e2.y - e1.y, px(R.dimen.swipe).toFloat())
                if (step == 0) return false
                date = date.plusDays(step.toLong())
                // A gentle slide, so the change of day is felt and not only seen.
                page.animate().alpha(0.2f)
                    .translationX(if (step > 0) px(R.dimen.swipe_slide).toFloat() else -px(R.dimen.swipe_slide).toFloat())
                    .setDuration(110)
                    .withEndAction {
                        page.alpha = 1f
                        page.translationX = 0f
                        render()
                    }.start()
                return true
            }
        })
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!swipes.onTouchEvent(event)) return super.dispatchTouchEvent(event)
        // A swipe must not also tap the row under the finger.
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        return true
    }

    // MaterialDatePicker works in UTC midnights.
    private fun onDatePicked(picker: MaterialDatePicker<Long>) {
        picker.addOnPositiveButtonClickListener {
            date = LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))
            render()
        }
    }

    private fun pickDate() {
        if (supportFragmentManager.findFragmentByTag(DATE_PICKER) != null) return
        val picker = MaterialDatePicker.Builder.datePicker().setSelection(date.toEpochDay() * DAY_MS).build()
        onDatePicked(picker)
        picker.show(supportFragmentManager, DATE_PICKER)
    }

    private fun connectSteps() {
        if (hasHealthConnect) askForSteps.launch(HealthPermissions.READ_STEPS)
    }

    override fun onCreate(state: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(state)
        store = Store(this)
        Reminders.schedule(this)
        state?.getString("date")?.let { date = LocalDate.parse(it) }
        state?.getString("seenDay")?.let { seenDay = LocalDate.parse(it) }
        photoDay = state?.getString("photoDay")
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.root).padForSystemBars()
        page = findViewById(R.id.page)
        tabs = findViewById(R.id.tabs)
        state?.getInt("tab")?.let { tabs.selectedItemId = it }
        onBackPressedDispatcher.addCallback(this, backToHome)
        // A date picker restored after a rotation has lost its listener.
        @Suppress("UNCHECKED_CAST")
        (supportFragmentManager.findFragmentByTag(DATE_PICKER) as? MaterialDatePicker<Long>)?.let(::onDatePicked)
        tabs.setOnItemSelectedListener {
            if (it.itemId == R.id.tab_add) {
                // The centre button opens a menu and keeps the current tab selected.
                val day = if (tabs.selectedItemId == R.id.tab_diary) date else LocalDate.now()
                addMenu(diaryTarget(day.toString(), mealForNow()))
                false
            } else {
                // Coming from another tab, the diary starts on today.
                if (it.itemId == R.id.tab_diary && tabs.selectedItemId != R.id.tab_diary) date = LocalDate.now()
                page.post { render(); findViewById<ScrollView>(R.id.scroll).scrollTo(0, 0) }
                true
            }
        }
        if (state == null && store.goal == null) startQuiz()
    }

    // Also picks up goals saved by the quiz.
    override fun onResume() {
        super.onResume()
        if (seenDay != LocalDate.now()) {
            seenDay = LocalDate.now()
            date = seenDay
        }
        render()
        syncSteps()
        autoCheckForUpdate { if (tabs.selectedItemId == R.id.tab_dashboard) render() }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("date", date.toString())
        out.putString("seenDay", seenDay.toString())
        out.putString("photoDay", photoDay)
        out.putInt("tab", tabs.selectedItemId)
    }

    private fun startQuiz() = startActivity(Intent(this, QuizActivity::class.java))

    private fun mealForNow() = when (LocalTime.now().hour) {
        in 4..10 -> MEALS[0]
        in 11..15 -> MEALS[1]
        in 16..21 -> MEALS[2]
        else -> MEALS[3]
    }

    fun render() {
        if (store.keepHistory()) toast("Your trend adjustment was removed, because the burn calculation changed.")
        page.removeAllViews()
        backToHome.isEnabled = tabs.selectedItemId != R.id.tab_dashboard
        when (tabs.selectedItemId) {
            R.id.tab_diary -> diaryTab()
            R.id.tab_progress -> progressTab()
            R.id.tab_more -> moreTab()
            else -> dashboardTab()
        }
    }

    fun <T> background(work: () -> T, done: (Result<T>) -> Unit) {
        Thread {
            val result = runCatching(work)
            runOnUiThread { if (!isFinishing && !isDestroyed) done(result) }
        }.start()
    }

    // ---- Home ----

    private fun dashboardTab() {
        val today = LocalDate.now()
        val todayEntries = store.entries(today.toString())
        val eaten = total(todayEntries)
        val net = store.netCarbs
        val target = store.targetFor(today)
        val goal = target?.goal
        // A calculated target already contains the burned calories. A fixed one gets them added.
        val calculated = target?.deficit != null
        val added = if (calculated) 0.0 else store.addedCalories(today.toString())
        page.addView(title("Today"), spaced(R.dimen.space_m))
        val logged = store.loggedDates()
        page.addView(weekRow(logged, today), spaced(R.dimen.space_s))
        val days = streak(logged, today)
        page.addView(muted(
            if (days == 0) "Log a food to start a streak."
            else "Logging streak: $days ${if (days == 1) "day" else "days"}",
        ).apply { if (days > 0) setTextColor(themeColor(this, MaterialR.attr.colorTertiary)) }, spaced(R.dimen.space_m))

        updateBanner()?.let { banner -> card(page) { banner(it) } }

        card(page) { box ->
            if (goal == null) {
                box.addView(heading("Calories"))
                box.addView(text("${eaten.kcal.whole()} kcal eaten"), spaced(top = R.dimen.space_m))
                box.addView(button("Set your targets") { startQuiz() }, spaced(top = R.dimen.space_s))
                return@card
            }
            val budget = goal.kcal + added
            val left = budget - eaten.kcal
            val numbers = column(R.dimen.space_xs).apply {
                setPadding(0, 0, 0, 0)
                addView(balanceNumber(left, today.toString()))
                addView(muted(if (left >= 0) "kcal left" else "kcal over"))
                addView(muted(equation(if (calculated) "Target" else "Goal", goal.kcal, eaten.kcal, added)),
                    spaced(top = R.dimen.space_s))
            }
            val side = px(R.dimen.ring)
            val colors = listOf(R.color.protein, R.color.carbs, R.color.fat, R.color.primary).map { getColor(it) }
            val ring = MacroRingView(this, ringStops(eaten, budget).zip(colors)).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            box.addView(hrow(numbers to weighted(), ring to LinearLayout.LayoutParams(side, side)))
            val details = { dayNutrition(todayEntries, goal) }
            (box.parent as View).setOnClickListener { details() }
            box.addView(link("Macros, vitamins and more") { details() }, spaced(top = R.dimen.space_s))
            if (calculated) box.addView(muted("The target goes higher on very active days."))
        }

        card(page) { breakdownCard(it, today, eaten) }

        if (goal != null) card(page) { box ->
            box.addView(heading("Macros"))
            val row = hrow()
            listOf(
                Triple(if (net) "Net carbs" else "Carbs", carbsOf(todayEntries, net) to goal.carbs, R.color.carbs),
                Triple("Fat", eaten.fat to goal.fat, R.color.fat),
                Triple("Protein", eaten.protein to goal.protein, R.color.protein),
            ).forEach { (name, v, color) ->
                val left = v.second - v.first
                row.addView(column(R.dimen.space_xs).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    addView(text(name, MaterialR.attr.textAppearanceTitleSmall)
                        .apply { setTextColor(getColor(color)) }.centered(), spaced())
                    addView(ring(R.dimen.mini_ring, R.dimen.mini_ring_width, v.first, v.second, color,
                        v.first.whole(), MaterialR.attr.textAppearanceTitleMedium),
                        wrap().apply { topMargin = px(R.dimen.space_xs); bottomMargin = px(R.dimen.space_xs) })
                    addView(muted("/${v.second.whole()} g").centered(), spaced())
                    addView(muted("${abs(left).whole()} g ${if (left >= 0) "left" else "over"}").centered(), spaced())
                }, weighted())
            }
            box.addView(row, spaced(top = R.dimen.space_m))
        }

        card(page) { stepsCard(it, today.toString(), ::connectSteps) }
        card(page) { waterCard(it, today.toString()) }
        card(page) { fastingCard(it, ::startQuiz) }

        val history = store.weights()
        if (history.isNotEmpty()) card(page) { box ->
            box.addView(heading("Weight"))
            box.addView(chart(history), chartParams())
        }
    }

    /** Monday to Sunday of this week: a filled circle with a check for each day with food logged. Tap opens the day. */
    private fun weekRow(logged: Set<String>, today: LocalDate): LinearLayout {
        val row = hrow()
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        for (i in 0L..6L) {
            val day = monday.plusDays(i)
            val done = day.toString() in logged
            val name = day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            row.addView(column(R.dimen.space_xs).apply {
                setPadding(0, 0, 0, 0)
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                contentDescription = "$name, ${if (done) "logged" else "not logged"}"
                isFocusable = true
                val ripple = android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
                foreground = getDrawable(ripple.resourceId)
                setOnClickListener {
                    // Selecting the tab resets the diary to today, so the day is set after it.
                    tabs.selectedItemId = R.id.tab_diary
                    date = day
                }
                addView(text(name.take(1), MaterialR.attr.textAppearanceTitleSmall).apply {
                    if (day == today) setTextColor(themeColor(this, androidx.appcompat.R.attr.colorPrimary))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }.centered(), spaced())
                addView(ImageView(context).apply {
                    val color = themeColor(this, androidx.appcompat.R.attr.colorPrimary)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (done) setColor(color)
                        else setStroke(px(R.dimen.week_stroke), if (day == today) color else getColor(R.color.track))
                    }
                    if (done) {
                        setImageResource(R.drawable.ic_check)
                        imageTintList = ColorStateList.valueOf(themeColor(this, MaterialR.attr.colorOnPrimary))
                        setPadding(px(R.dimen.space_xs), px(R.dimen.space_xs), px(R.dimen.space_xs), px(R.dimen.space_xs))
                    }
                }, LinearLayout.LayoutParams(px(R.dimen.week_circle), px(R.dimen.week_circle))
                    .apply { topMargin = px(R.dimen.space_xs) })
            }, weighted())
        }
        return row
    }

    /** Where the day's burned calories come from, and the target when it is calculated from them. */
    private fun breakdownCard(box: LinearLayout, day: LocalDate, eaten: Macros) {
        val key = day.toString()
        val exercise = store.exercises(key).sumOf { it.kcal }
        val walked = store.stepCalories(key)
        val digestion = tef(eaten)
        val settings = store.settingsFor(day)
        val body = settings.currentBody()

        fun line(label: String, detail: String?, value: String) {
            box.addView(listRow(label, detail, value).apply { minimumHeight = 0 }, spaced())
            box.addView(divider())
        }
        box.addView(heading("Energy breakdown"))
        box.addView(muted("Estimated calories burned"), spaced(bottom = R.dimen.space_xs))
        line("BMR", if (body == null) "Retake the quiz to see it" else "At rest, for a full day",
            body?.bmr?.whole() ?: "—")
        if (settings.sedentary && body != null) {
            line("Daily movement", "Standing, fidgeting and digestion (BMR × 0.2)", settings.dailyMovement(body).whole())
        }
        line("TEF", if (settings.countsTef) "Digesting the food logged" else "Shown only, not counted",
            digestion.whole())
        line("Exercise", "What you logged", exercise.whole())
        line("Steps", "${store.steps(key)} steps", walked.whole())
        if (body == null) return
        val adjustment = if (settings.usesBurn()) settings.correction else 0.0
        if (adjustment != 0.0) {
            line("Trend adjustment", "Approved from your weight trend", (if (adjustment > 0) "+" else "") + adjustment.whole())
        }
        val burnedTotal = body.bmr + settings.dailyMovement(body) + (if (settings.countsTef) digestion else 0.0) + exercise + walked + adjustment
        line("Total burned", null, burnedTotal.whole())
        line("Food eaten", null, eaten.kcal.whole())
        val target = store.targetFor(day)
        target?.deficit?.let { planned ->
            line(
                "Calorie target",
                if (target.typical) "Your usual day, from the quiz" else if (target.atMinimum) "Held at the minimum" else "Total burned − ${planned.whole()}",
                target.goal.kcal.whole(),
            )
        }
        // No deficit is shown to people the app never gives a deficit to, or for a day without food.
        if (allowedAim(body, Aim.LOSE) == Aim.MAINTAIN || eaten.kcal <= 0) return
        val difference = burnedTotal - eaten.kcal
        line(
            if (difference >= 0) "Deficit" else "Surplus",
            if (day == LocalDate.now()) "So far. The day is not over." else "Based on what was logged",
            abs(difference).whole(),
        )
    }

    private fun ring(
        size: Int, width: Int, value: Double, goal: Double, color: Int, label: String, appearance: Int,
    ) = FrameLayout(this).apply {
        val side = px(size)
        addView(CircularProgressIndicator(context).apply {
            indicatorSize = side
            // The default 4 dp inset shifts the ring away from the centred label.
            indicatorInset = 0
            trackThickness = px(width)
            trackColor = getColor(R.color.track)
            setIndicatorColor(
                if (value > goal) themeColor(this, androidx.appcompat.R.attr.colorError) else getColor(color),
            )
            max = goal.roundToInt().coerceAtLeast(1)
            progress = value.roundToInt().coerceIn(0, max)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(side, side))
        addView(text(label, appearance).centered(), FrameLayout.LayoutParams(side, side))
    }

    // ---- Diary ----

    private fun diaryTab() {
        val day = store.entries(date.toString())
        val target = store.targetFor(date)
        val goal = target?.goal
        val calculated = target?.deficit != null
        val eaten = total(day)
        val workouts = store.exercises(date.toString())
        val exercise = workouts.sumOf { it.kcal }

        page.addView(hrow(
            iconButton(R.drawable.ic_prev, "Previous day") { date = date.minusDays(1); render() } to wrap(),
            when (date) {
                LocalDate.now() -> "Today"
                LocalDate.now().minusDays(1) -> "Yesterday"
                else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            }.let { label ->
                link(label, "$label. Choose a date") { pickDate() }.apply { gravity = android.view.Gravity.CENTER }
            } to weighted(),
            iconButton(R.drawable.ic_next, "Next day") { date = date.plusDays(1); render() } to wrap(),
        ), spaced(R.dimen.space_s))

        val key = date.toString()
        val added = if (calculated) 0.0 else store.addedCalories(key)
        card(page) { box ->
            if (goal == null) {
                box.addView(heading("Calories left"))
                box.addView(muted("Set targets in More to see what remains."))
                return@card
            }
            val left = goal.kcal - eaten.kcal + added
            box.addView(balanceNumber(left, key))
            box.addView(muted(if (left >= 0) "kcal left" else "kcal over"))
            box.addView(muted(equation(if (calculated) "Target" else "Goal", goal.kcal, eaten.kcal, added)),
                spaced(top = R.dimen.space_s))
            if (day.isNotEmpty()) box.addView(muted("Each food shows its kcal, then what was left after it."),
                spaced(top = R.dimen.space_xs))
        }

        // Running balance: the day's budget minus each food in turn, meal by meal.
        var running = if (goal == null) null else goal.kcal + added
        val seen = LedgerMotion.seen(key, day.map { it.id })

        for (meal in MEALS) {
            val items = day.filter { it.meal == meal }
            card(page) { box ->
                // A meal goal is a percent of the day's calorie target.
                val share = store.mealShare(meal)
                val mealGoal = if (share > 0 && goal != null) goal.kcal * share / 100 else null
                val shown = when {
                    mealGoal != null -> "${total(items).kcal.whole()} / ${mealGoal.whole()}"
                    items.isEmpty() -> ""
                    else -> total(items).kcal.whole()
                }
                if (items.isEmpty()) {
                    // An empty meal is one row: its name, what it may hold, and the two ways to fill it.
                    val row = hrow(heading(meal) to weighted())
                    if (shown.isNotEmpty()) row.addView(muted(shown), wrap().apply { marginEnd = px(R.dimen.space_s) })
                    row.addView(link("Copy meal", "Copy an earlier meal to $meal") { copyMeal(date.toString(), meal, page) }
                        .apply { setPadding(0, paddingTop, px(R.dimen.space_s), paddingBottom) }, wrap())
                    row.addView(link("+ Add food", "Add food to $meal") { addMenu(diaryTarget(date.toString(), meal)) }, wrap())
                    box.addView(row, spaced())
                    return@card
                }
                box.addView(hrow(
                    heading(meal) to weighted(),
                    heading(shown).apply {
                        if (mealGoal != null && total(items).kcal > mealGoal)
                            setTextColor(themeColor(this, androidx.appcompat.R.attr.colorError))
                    } to wrap(),
                ), spaced())
                for (e in items) {
                    box.addView(divider())
                    val detail = e.grams?.let { "${it.show()} g · " } ?: ""
                    running = running?.minus(e.macros.kcal)
                    box.addView(ledgerRow(
                        e.name,
                        "${detail}${if (store.netCarbs) "Net C" else "C"} ${e.carbsShown(store.netCarbs).whole()} · F ${e.macros.fat.whole()} · P ${e.macros.protein.whole()}",
                        e.macros.kcal.whole(), running, fresh = e.id in seen,
                    ) { editEntry(e) }, spaced())
                }
                box.addView(divider())
                val actions = hrow(link("+ Add food", "Add food to $meal") {
                    addMenu(diaryTarget(date.toString(), meal))
                } to weighted())
                // page stays on screen when its contents are redrawn, so the Undo bar can attach to it.
                actions.addView(link("Copy meal", "Copy an earlier meal to $meal") {
                    copyMeal(date.toString(), meal, page)
                }.apply { setPadding(0, paddingTop, px(R.dimen.space_s), paddingBottom) }, wrap())
                if (items.isNotEmpty()) actions.addView(link("Save as meal", "Save $meal as a meal") {
                    // Saved items drop their date; each gets a new id.
                    mealBuilder(null, recipe = false, start = items.map { it.copy(id = newId(), date = "", meal = "") })
                }, wrap())
                box.addView(actions, spaced(top = R.dimen.space_xs))
            }
        }

        card(page) { breakdownCard(it, date, eaten) }
        card(page) { waterCard(it, date.toString()) }
        card(page) { diaryWorkoutCard(it, date.toString()) }
        card(page) { noteCard(it, date.toString()) }

        card(page) { box ->
            box.addView(hrow(
                heading("Exercise") to weighted(),
                heading(if (workouts.isEmpty()) "" else exercise.whole()) to wrap(),
            ), spaced())
            for (w in workouts) {
                box.addView(divider())
                box.addView(listRow(w.name, null, w.kcal.whole()) { exerciseDialog(w.date, w) }, spaced())
            }
            if (store.steps(date.toString()) > 0 && workouts.any { countsAsSteps(it.name) }) {
                box.addView(muted(STEPS_WARNING).apply {
                    setTextColor(themeColor(this, androidx.appcompat.R.attr.colorError))
                }, spaced(top = R.dimen.space_s))
            }
            box.addView(divider())
            box.addView(link("+ Add exercise") { exerciseBrowser(date.toString()) }, spaced(top = R.dimen.space_xs))
        }

        page.addView(outlined("Nutrition") { dayNutrition(day, goal) }, spaced(R.dimen.space_m))
        page.addView(outlined("Share diary") { shareDiary() }, spaced(R.dimen.space_m))
    }

    /**
     * Edits [current], or adds a new exercise, optionally pre-filled from an old one or a recommendation.
     * For a recommendation, typing the minutes fills in an estimate that can still be changed.
     */
    fun exerciseDialog(
        day: String, current: Exercise? = null, template: Exercise? = null, sport: Sport? = null,
        suggestedName: String = "", onSaved: () -> Unit = {},
    ) {
        val filled = current ?: template
        val name = field("Exercise, for example Running")
        name.edit.setText(filled?.name ?: sport?.name ?: suggestedName)
        val kcal = number("Calories burned (kcal)", filled?.kcal)
        val views = mutableListOf<View>(name.layout)
        val weight = store.weights().firstOrNull()?.second
        if (sport != null && weight != null) {
            val minutes = number("Minutes")
            minutes.edit.doAfterTextChanged {
                val time = parseAmount(minutes.string)
                kcal.edit.setText(time?.let { burned(sport.met, weight, it).whole() }.orEmpty())
            }
            views.add(minutes.layout)
            views.add(muted("Estimate from your last logged weight, without resting calories. You can change it."))
        }
        views.add(kcal.layout)
        val warning = muted(STEPS_WARNING).apply {
            setTextColor(themeColor(this, androidx.appcompat.R.attr.colorError))
        }
        fun checkSteps() {
            warning.visibility =
                if (store.steps(day) > 0 && countsAsSteps(name.string)) View.VISIBLE else View.GONE
        }
        name.edit.doAfterTextChanged { checkSteps() }
        checkSteps()
        views.add(warning)
        form(
            if (current == null) "Add exercise" else "Edit exercise", views, "Save",
            onDelete = current?.let { { store.deleteExercise(it.id); render() } },
        ) {
            val spent = kcal.amount(positive = true)
            if (spent != null) {
                store.saveExercise(Exercise(current?.id ?: newId(), day, name.string.ifEmpty { "Exercise" }, spent))
                render()
                onSaved()
            }
            spent != null
        }
    }

    private fun dayNutrition(day: List<Entry>, goal: Macros?) {
        val screen = screen("Nutrition")
        val eaten = total(day)
        if (goal != null) card(screen.body) { box ->
            box.addView(heading("Eaten and target"))
            listOf(
                Triple("Calories (kcal)", eaten.kcal, goal.kcal),
                Triple(if (store.netCarbs) "Net carbs (g)" else "Carbs (g)", carbsOf(day, store.netCarbs), goal.carbs),
                Triple("Fat (g)", eaten.fat, goal.fat), Triple("Protein (g)", eaten.protein, goal.protein),
            ).forEach { (label, value, target) ->
                val left = target - value
                // Share of the day's energy: 4 kcal per gram of protein and carbs, 9 per gram of fat.
                val perGram = when { label.startsWith("Protein") -> 4; label.startsWith("Fat") -> 9
                    label.startsWith("Calories") -> 0; else -> 4 }
                val share = if (perGram == 0 || eaten.kcal <= 0) "" else
                    " · ${(value * perGram / eaten.kcal * 100).whole()}% of calories"
                box.addView(listRow(label, "${abs(left).whole()} ${if (left >= 0) "left" else "over"}$share",
                    "${value.whole()} / ${target.whole()}"), spaced())
            }
        }
        // A nutrient total is incomplete when only some of the foods report it.
        val sums = mutableMapOf<String, Double>()
        day.forEach { e -> e.extra.forEach { (k, v) -> sums.merge(k, v, Double::plus) } }
        val partial = sums.keys.filter { key -> day.any { key !in it.extra } }.toSet()
        card(screen.body) { nutritionFacts(it, eaten, sums, partial) }
    }

    // ---- Progress ----

    /** The weigh-ins in [shown], with the trend worked out from [all] so a short range does not restart it. */
    private fun chart(shown: List<Pair<String, Double>>, all: List<Pair<String, Double>> = shown): LineChartView {
        val points = shown.map { LocalDate.parse(it.first) to it.second }
        val dates = points.map { it.first }.toSet()
        val trend = weightTrend(all.map { LocalDate.parse(it.first) to it.second }).filter { it.first in dates }
        return LineChartView(this, points, trend)
    }

    private fun chartParams() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(R.dimen.chart))
        .apply { topMargin = px(R.dimen.space_m) }

    private fun progressTab() {
        page.addView(title("Progress"), spaced(R.dimen.space_m))
        val history = store.weights()
        var days = 90L
        card(page) { box ->
            box.addView(heading("Weight (kg)"))
            if (history.isEmpty()) box.addView(muted("No weigh-ins yet."))
            else {
                val (latestDay, latest) = history.first()
                box.addView(text("${latest.show()} kg", MaterialR.attr.textAppearanceHeadlineMedium))
                val change = latest - history.last().second
                box.addView(muted(
                    "Last logged $latestDay" + if (history.size > 1)
                        "\n${if (change > 0) "+" else ""}${change.show()} kg since ${history.last().first}" else "",
                ))
                val smoothed = weightTrend(history.map { LocalDate.parse(it.first) to it.second }).last().second
                box.addView(muted("Trend: ${smoothed.show()} kg. The line is the trend, the dots are weigh-ins."),
                    spaced(top = R.dimen.space_s))
                val holder = column().apply { setPadding(0, 0, 0, 0) }
                fun draw() {
                    holder.removeAllViews()
                    val from = LocalDate.now().minusDays(days).toString()
                    val shown = history.filter { days == 0L || it.first >= from }
                    if (shown.isEmpty()) holder.addView(muted("No weigh-ins in this period."), spaced(top = R.dimen.space_m))
                    else holder.addView(chart(shown, history), chartParams())
                }
                val ranges = listOf(30L, 90L, 365L, 0L)
                box.addView(chips(listOf("1 month", "3 months", "1 year", "All"), 1) { days = ranges[it]; draw() },
                    spaced(top = R.dimen.space_s))
                box.addView(holder, spaced())
                draw()
            }
            box.addView(button("Log weight") { weightDialog(LocalDate.now().toString()) }, spaced(top = R.dimen.space_m))
        }
        card(page) { strengthCard(it) }
        card(page) { weekCard(it) }
        card(page) { estimateCard(it) }
        card(page) { measurementsCard(it) }
        card(page) { photoCompareCard(it) }
        if (history.isNotEmpty()) card(page) { box ->
            box.addView(heading("Entries"))
            val rows = column().apply { setPadding(0, 0, 0, 0) }
            fun fill(shown: List<Pair<String, Double>>) {
                rows.removeAllViews()
                for ((day, kg) in shown) {
                    val hasPhoto = store.photo(day).exists()
                    rows.addView(listRow(day, if (hasPhoto) "Has a photo" else null, "${kg.show()} kg") { weightEntry(day, kg) }, spaced())
                    rows.addView(divider())
                }
            }
            fill(history.take(RECENT_WEIGHINS))
            box.addView(rows, spaced())
            if (history.size > RECENT_WEIGHINS) {
                lateinit var more: View
                more = link("Show all ${history.size}") { fill(history); more.visibility = View.GONE }
                box.addView(more, spaced())
            }
        }
    }

    private fun weightEntry(day: String, kg: Double) {
        val screen = screen(day)
        card(screen.body) { box ->
            box.addView(title("${kg.show()} kg"))
            box.addView(button("Change weight") { screen.close(); weightDialog(day) }, spaced(top = R.dimen.space_m))
            val photo = store.photo(day)
            box.addView(outlined(if (photo.exists()) "Replace photo" else "Add progress photo") {
                screen.close()
                choosePhoto(day)
            }, spaced(top = R.dimen.space_s))
            if (photo.exists()) {
                val view = ImageView(this).apply {
                    adjustViewBounds = true
                    contentDescription = "Progress photo for $day"
                }
                box.addView(view, spaced(top = R.dimen.space_m))
                loadPhoto(photo, view)
                box.addView(link("Remove photo") {
                    confirm("Remove this photo?", "Remove") { photo.delete(); screen.close(); render() }
                }, spaced(top = R.dimen.space_s))
            }
        }
    }

    /** Decodes at a reduced size off the main thread. ImageDecoder also applies the camera rotation. */
    fun loadPhoto(file: File, view: ImageView) {
        val limit = px(R.dimen.photo) * 2
        background({
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                var sample = 1
                while (maxOf(info.size.width, info.size.height) / sample > limit) sample *= 2
                decoder.setTargetSampleSize(sample)
            }
        }) { result -> result.onSuccess(view::setImageBitmap).onFailure { toast("Could not open the photo.") } }
    }

    private fun choosePhoto(day: String) {
        photoDay = day
        pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    /** Copies the picked image into private app storage. */
    private fun savePhoto(uri: Uri) {
        val day = photoDay ?: return
        val target = store.photo(day)
        background({
            val temp = File(target.path + ".tmp")
            try {
                contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use(input::copyTo) }
                check(temp.renameTo(target))
            } finally {
                temp.delete()
            }
        }) { result ->
            result.onSuccess { toast("Photo saved") }.onFailure { toast("Could not save the photo.") }
            render()
        }
    }

    private fun weightDialog(day: String) {
        val current = store.weights().firstOrNull { it.first == day }?.second
        val input = number("Weight in kg", current)
        form(
            "Weight on $day", listOf(input.layout), "Save",
            onDelete = current?.let {
                { confirm("Delete the weigh-in for $day and its photo?") { store.setWeight(day, null); render() } }
            },
        ) {
            val kg = input.amount(positive = true)
            if (kg != null) {
                store.setWeight(day, kg)
                render()
            }
            kg != null
        }
    }

    // ---- More: goals ----

    private fun describe(g: Macros) =
        "${g.kcal.whole()} kcal · C ${g.carbs.whole()} g · F ${g.fat.whole()} g · P ${g.protein.whole()} g"

    /** Sections that fold shut. The set keeps the open ones open through a re-render. */
    private val openSections = mutableSetOf<String>()

    /** A section with a header row; the body stays hidden until the header is tapped. */
    private fun fold(parent: LinearLayout, title: String, key: String, body: (LinearLayout) -> Unit) {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val chevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_next)
            setColorFilter(themeColor(page, MaterialR.attr.colorOnSurfaceVariant))
        }
        val head = hrow(heading(title) to weighted(), chevron to wrap())
        head.setOnClickListener {
            val open = content.visibility == View.GONE
            content.visibility = if (open) View.VISIBLE else View.GONE
            chevron.rotation = if (open) 90f else 0f
            if (open) openSections.add(key) else openSections.remove(key)
        }
        card(parent) { box ->
            box.addView(head)
            box.addView(content)
            body(content)
            content.visibility = if (openSections.contains(key)) View.VISIBLE else View.GONE
        }
    }

    private fun moreTab() {
        page.addView(title("More"), spaced(R.dimen.space_m))
        fold(page, "Daily targets", "targets") { box ->
            val g = store.goal
            box.addView(muted(g?.let(::describe) ?: "No targets yet."), spaced(top = R.dimen.space_xs))
            val chosen = store.deficit
            if (g != null) box.addView(muted(
                if (chosen != null) "Calories change daily: BMR × 1.2 + exercise + steps − ${chosen.whole()}, " +
                    "with limits. The numbers above set protein and the fat to carbs ratio. Editing targets makes them fixed."
                else "Fixed target. Burned calories are added to it. For a target based on what you burn, " +
                    "retake the quiz and choose weight loss.",
            ), spaced(top = R.dimen.space_s))
            box.addView(button(if (g == null) "Take the quiz" else "Retake the quiz") { startQuiz() },
                spaced(top = R.dimen.space_m))
            box.addView(outlined("Edit targets") {
                editGoal("Every-day targets (fixed)", store.goal) {
                    store.goal = it
                    store.deficit = null
                }
            }, spaced(top = R.dimen.space_s))
        }
        fold(page, "Display and meal goals", "display") { box ->
            box.addView(MaterialSwitch(this).apply {
                text = "Show net carbs (carbs minus fibre)"
                isChecked = store.netCarbs
                minHeight = px(R.dimen.touch)
                setOnCheckedChangeListener { _, on -> store.netCarbs = on; render() }
            }, spaced(top = R.dimen.space_s))
            box.addView(muted("Foods without a fibre value count all their carbs. Your carb target is not changed."), spaced())
            val shares = MEALS.associateWith { store.mealShare(it) }
            box.addView(muted(
                if (shares.values.all { it == 0 }) "No meal goals. Give each meal a share of the day's calories."
                else shares.filterValues { it > 0 }.entries.joinToString(" · ") { "${it.key} ${it.value}%" },
            ), spaced(top = R.dimen.space_s))
            box.addView(outlined("Edit meal goals") { editMealGoals() }, spaced(top = R.dimen.space_s))
        }
        fold(page, "Reminders", "reminders") { box -> remindersCard(box, showHeading = false) }
        fold(page, "Targets by weekday", "weekday") { box ->
            val custom = DayOfWeek.values().filter { store.weekdayGoal(it.value) != null }
            box.addView(muted(
                if (custom.isEmpty()) "Every day uses the daily targets."
                else "Custom: " + custom.joinToString { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) },
            ), spaced(top = R.dimen.space_xs))
            box.addView(outlined("Edit weekday targets") { weekdayTargets() }, spaced(top = R.dimen.space_s))
        }
        fold(page, "Backup and restore", "backup") { box ->
            backupCard(
                box,
                export = { saveBackup.launch("leanledger-backup-${LocalDate.now()}.zip") },
                // Some file apps label ZIP files differently, so any file can be picked. It is checked before use.
                import = { pickBackup.launch(arrayOf("*/*")) },
                csv = { saveCsv.launch("leanledger-diary-${LocalDate.now()}.csv") },
                showHeading = false,
            )
        }
        fold(page, "App updates", "updates") { box -> updateCard(box, showHeading = false) }
        fold(page, "Legal and privacy", "legal") { box -> legalCard(box, showHeading = false) }
        fold(page, "About your data", "about") { box ->
            box.addView(muted(
                "Your diary, steps and photos are stored by the app on this phone and are not sent to the food service. " +
                    "Android backup may copy app data if it is turned on. " +
                    "Food data: Open Food Facts (openfoodfacts.org), ODbL. Entries are community-made, so check them.",
            ), spaced(top = R.dimen.space_s))
        }
    }

    private fun weekdayTargets() {
        val screen = screen("Targets by weekday")
        fun fill() {
            screen.body.removeAllViews()
            card(screen.body) { box ->
                box.addView(muted("Tap a day to give it different targets. The quiz does not change these."))
                for (day in DayOfWeek.values()) {
                    val own = store.weekdayGoal(day.value)
                    val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    box.addView(listRow(name, own?.let(::describe) ?: "Uses daily targets", if (own == null) "" else "Custom") {
                        editGoal(
                            "$name targets", own ?: store.goal,
                            onReset = if (own == null) null else ({ store.setWeekdayGoal(day.value, null); render(); fill() }),
                        ) { store.setWeekdayGoal(day.value, it); fill() }
                    }, spaced())
                    box.addView(divider())
                }
            }
        }
        fill()
    }

    /** Each meal gets a percent of the day's calorie target. The shares may not add up to more than 100. */
    private fun editMealGoals() {
        val inputs = MEALS.associateWith { meal ->
            field("$meal (% of calories)", InputType.TYPE_CLASS_NUMBER).also { i ->
                store.mealShare(meal).takeIf { it > 0 }?.let { i.edit.setText(it.toString()) }
            }
        }
        form("Meal goals", inputs.values.map { it.layout }, "Save") {
            val shares = inputs.mapValues { (_, input) ->
                if (input.string.isEmpty()) 0 else input.string.toIntOrNull()?.takeIf { it in 0..100 }
            }
            val bad = inputs.entries.firstOrNull { shares[it.key] == null }
            if (bad != null) { bad.value.edit.error = "0 to 100"; return@form false }
            val sum = shares.values.sumOf { it ?: 0 }
            if (sum > 100) { inputs.values.first().edit.error = "Shares add up to $sum%. At most 100."; return@form false }
            store.setMealShares(shares.mapValues { it.value ?: 0 })
            render()
            true
        }
    }

    /** Targets entered in grams, or as percentages of calories. */
    private fun editGoal(heading: String, current: Macros?, onReset: (() -> Unit)? = null, onSave: (Macros) -> Unit) {
        var percent = false
        val kcal = number("Calories (kcal)", current?.kcal)
        val grams = listOf(current?.carbs, current?.fat, current?.protein)
        val names = listOf("Carbs", "Fat", "Protein")
        val inputs = names.mapIndexed { i, name -> number("$name (g)", grams[i]) }
        val unit = chips(listOf("Grams", "Percent of calories"), 0) { picked ->
            percent = picked == 1
            val energy = parseAmount(kcal.string)?.takeIf { it > 0 }
            inputs.forEachIndexed { i, input ->
                val perGram = if (i == 1) 9 else 4
                val value = parseAmount(input.string)
                input.layout.hint = "${names[i]} (${if (percent) "%" else "g"})"
                input.edit.setText(
                    if (value == null || energy == null) ""
                    else if (percent) (value * perGram / energy * 100).whole()
                    else (energy * value / 100 / perGram).whole(),
                )
            }
        }
        val views = listOf<View>(kcal.layout, unit) + inputs.map { it.layout }
        form(
            heading, views, "Save",
            onDelete = onReset, deleteLabel = "Use daily targets",
        ) {
            val energy = kcal.amount(positive = true)
            val values = inputs.map { it.amount() }
            if (energy == null || values.any { it == null }) return@form false
            if (percent && abs(values.sumOf { it!! } - 100) > 1) {
                toast("The three percentages must add up to 100. Now: ${values.sumOf { it!! }.show()}")
                return@form false
            }
            val (carbs, fat, protein) = values.map { it!! }
            onSave(if (percent) fromPercent(energy, protein, carbs, fat) else Macros(energy, protein, carbs, fat))
            render()
            true
        }
    }
}
