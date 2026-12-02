package local.caloriecounter

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import java.time.LocalDate

// The workout log, the exercise picker and the personal records.

private fun Workout.summary() =
    "${lifts.size} ${if (lifts.size == 1) "exercise" else "exercises"}, $setCount sets, ${volume.whole()} kg lifted"

private fun WorkSet.label() = if (kg > 0) "${kg.show()} kg × $reps" else "$reps reps"

private fun List<WorkSet>.label() = joinToString { it.label() }

private fun MainActivity.workoutCards(box: LinearLayout, list: List<Workout>, changed: () -> Unit) {
    list.forEach { w ->
        val open = { workoutEditor(w, changed) }
        resultCard(box, w.name, "${w.date}: ${w.summary()}", onOpen = open, onAdd = {
            // Same exercises for today, without sets: "last time" then shows what to beat.
            val copy = Workout(newId(), LocalDate.now().toString(), w.name, w.lifts.map { Lift(it.name, emptyList()) })
            store.saveWorkout(copy)
            changed()
            workoutEditor(copy, changed)
        })
    }
}

private fun MainActivity.startWorkout(day: String, changed: () -> Unit) {
    // Nothing is saved until the first exercise is added.
    workoutEditor(Workout(newId(), day, "Workout", emptyList()), changed)
}

/** Shown on the Diary for one day. */
fun MainActivity.diaryWorkoutCard(box: LinearLayout, day: String) {
    box.addView(heading("Workouts"))
    store.workouts().filter { it.date == day }.forEach { w ->
        box.addView(divider())
        box.addView(listRow(w.name, w.summary(), "") { workoutEditor(w, ::render) }, spaced())
    }
    box.addView(divider())
    box.addView(link("+ Start workout") { startWorkout(day, ::render) }, spaced(top = R.dimen.space_xs))
    box.addView(muted("Workouts add no calories. Log calories burned under Exercise."), spaced())
}

/** Shown on Progress. */
fun MainActivity.strengthCard(box: LinearLayout) {
    box.addView(heading("Strength"))
    val count = store.workouts().size
    box.addView(muted(if (count == 0) "No workouts logged yet." else "$count workouts logged."),
        spaced(top = R.dimen.space_xs))
    box.addView(button("Workout log") { workoutLog() }, spaced(top = R.dimen.space_s))
    box.addView(outlined("Personal records") { recordsScreen() }, spaced(top = R.dimen.space_s))
}

fun MainActivity.workoutLog() {
    val screen = screen("Workout log")
    val content = plainColumn()
    var query = ""
    fun show() {
        content.removeAllViews()
        val all = store.workouts().sortedWith(compareByDescending<Workout> { it.date }.thenByDescending { it.id })
        val shown = all.filter { w -> matches(w.name + " " + w.lifts.joinToString(" ") { it.name }, query) }.take(100)
        if (shown.isEmpty()) content.addView(muted(
            if (all.isEmpty()) "Start your first workout." else "No workout matches.",
        ))
        else {
            content.addView(muted("Tap to open. + repeats it today."), spaced(bottom = R.dimen.space_s))
            workoutCards(content, shown) { show(); render() }
        }
    }
    screen.body.addView(searchBox("Search workouts and exercises", { query = it; show() }).layout, spaced())
    screen.body.addView(button("Start workout") {
        startWorkout(LocalDate.now().toString()) { show(); render() }
    }, spaced(top = R.dimen.space_m, bottom = R.dimen.space_m))
    screen.body.addView(content, spaced())
    show()
}

/** One workout. Every change is saved at once. */
private fun MainActivity.workoutEditor(start: Workout, changed: () -> Unit) {
    var workout = start
    val screen = screen("${start.date} workout")
    val content = plainColumn()
    lateinit var show: () -> Unit

    fun update(next: Workout) {
        workout = next
        // A workout without exercises is not kept.
        if (next.lifts.isEmpty()) store.deleteWorkout(next.id) else store.saveWorkout(next)
        show()
        changed()
    }
    fun replaceLift(i: Int, lift: Lift) = update(workout.copy(lifts = workout.lifts.toMutableList().also { it[i] = lift }))

    fun setDialog(i: Int, index: Int?, suggestion: WorkSet?) {
        val lift = workout.lifts[i]
        val kg = number("Weight in kg (0 for body weight)", suggestion?.kg)
        val reps = field("Reps", InputType.TYPE_CLASS_NUMBER)
        suggestion?.let { reps.edit.setText(it.reps.toString()) }
        form(
            if (index == null) "Add set" else "Edit set", listOf(kg.layout, reps.layout), "Save",
            onDelete = index?.let { at ->
                { replaceLift(i, lift.copy(sets = lift.sets.filterIndexed { n, _ -> n != at })) }
            },
        ) {
            val weight = kg.amount()?.takeIf { it in MAX_SET_KG }
            if (weight == null) kg.edit.error = "Enter 0 to 1000"
            val count = parseAmount(reps.string)?.takeIf { it in MAX_SET_REPS && it % 1.0 == 0.0 }
            if (count == null) reps.edit.error = "Enter 1 to 1000"
            if (weight != null && count != null) {
                val set = WorkSet(weight, count.toInt())
                val sets = if (index == null) lift.sets + set
                    else lift.sets.toMutableList().also { it[index] = set }
                replaceLift(i, lift.copy(sets = sets))
            }
            weight != null && count != null
        }
    }

    show = {
        content.removeAllViews()
        val all = store.workouts()
        card(content) { box ->
            box.addView(heading(workout.name))
            box.addView(muted(workout.summary()))
            if (workout.lifts.isNotEmpty()) box.addView(link("Rename workout") {
                val name = field("Workout name, for example Push day").also { it.edit.setText(workout.name) }
                form("Rename workout", listOf(name.layout), "Save") {
                    update(workout.copy(name = name.string.ifEmpty { "Workout" }))
                    true
                }
            }, spaced())
        }
        workout.lifts.forEachIndexed { i, lift ->
            card(content) { box ->
                box.addView(heading(lift.name))
                val before = lastTime(all, lift.name, workout)
                box.addView(muted(before?.let { "Last time (${it.date}): ${it.sets.label()}" } ?: "No earlier sets."))
                lift.sets.forEachIndexed { n, set ->
                    box.addView(listRow("Set ${n + 1}", null, set.label()) { setDialog(i, n, set) }, spaced())
                    box.addView(divider())
                }
                // Start from the previous set, or from the same set last time.
                box.addView(button("+ Add set") {
                    setDialog(i, null, lift.sets.lastOrNull() ?: before?.sets?.getOrNull(0))
                }, spaced(top = R.dimen.space_s))
                box.addView(link("Remove exercise", "Remove ${lift.name}") {
                    confirm("Remove ${lift.name} and its sets from this workout?", "Remove") {
                        update(workout.copy(lifts = workout.lifts.filterIndexed { n, _ -> n != i }))
                    }
                }, spaced())
            }
        }
        content.addView(button("Add exercise") {
            liftPicker { name -> update(workout.copy(lifts = workout.lifts + Lift(name, emptyList()))) }
        }, spaced(bottom = R.dimen.space_s))
        if (workout.lifts.isNotEmpty()) content.addView(outlined("Delete workout") {
            confirm("Delete this workout?") { store.deleteWorkout(workout.id); changed(); screen.close() }
        }, spaced())
    }
    screen.body.addView(content, spaced())
    show()
}

/** Picks an exercise, in the same style as the other searches. */
private fun MainActivity.liftPicker(onPick: (String) -> Unit) {
    val screen = screen("Choose exercise")
    val content = plainColumn()
    var query = ""
    fun pick(name: String) {
        screen.close()
        onPick(name)
    }
    fun show() {
        content.removeAllViews()
        val workouts = store.workouts()
        val mine = ranked(liftNames(workouts).filter { matches(it, query) }, query) { it }
        val known = mine.map(::searchKey).toSet()
        val ideas = ranked(COMMON_LIFTS.filter { matches(it, query) && searchKey(it) !in known }, query) { it }
        if (mine.isNotEmpty()) {
            section(content, "History")
            mine.forEach { name ->
                val last = sessions(workouts, name).last()
                resultCard(content, name, "${last.date}: ${last.sets.label()}", { pick(name) }, { pick(name) })
            }
        }
        if (ideas.isNotEmpty()) {
            section(content, "Recommended")
            ideas.forEach { name -> resultCard(content, name, "Strength exercise", { pick(name) }, { pick(name) }) }
        }
        if (query.isNotEmpty() && (mine + ideas).none { searchKey(it) == searchKey(query) }) {
            content.addView(button("Add “$query” as a new exercise") { pick(query) }, spaced(top = R.dimen.space_s))
        }
    }
    screen.body.addView(searchBox("Search or type an exercise", { query = it; show() }).layout, spaced())
    screen.body.addView(content, spaced(top = R.dimen.space_m))
    show()
}

fun MainActivity.recordsScreen() {
    val screen = screen("Personal records")
    val content = plainColumn()
    var query = ""
    fun show() {
        content.removeAllViews()
        val workouts = store.workouts()
        val names = ranked(liftNames(workouts).filter { matches(it, query) }, query) { it }
        if (names.isEmpty()) content.addView(muted("Records appear after you log sets in a workout."))
        names.forEach { name ->
            val best = records(workouts, name)!!
            val detail = "Best set: ${best.heaviest.label()}" +
                (best.bestOneRepMax?.let { ", estimated 1-rep max ${it.whole()} kg" } ?: "")
            card(content) { box -> box.addView(listRow(name, detail, "") { liftDetail(name) }, spaced()) }
        }
    }
    screen.body.addView(searchBox("Search your exercises", { query = it; show() }).layout, spaced())
    screen.body.addView(content, spaced(top = R.dimen.space_m))
    show()
}

private fun MainActivity.liftDetail(name: String) {
    val workouts = store.workouts()
    val best = records(workouts, name) ?: return
    val screen = screen(name)
    // Without any added weight, progress is measured in reps.
    val bodyWeight = best.heaviest.kg <= 0
    val points = progress(workouts, name, reps = bodyWeight)
    card(screen.body) { box ->
        box.addView(heading("Records"))
        fun line(label: String, value: String) {
            box.addView(listRow(label, null, value).apply { minimumHeight = 0 }, spaced())
            box.addView(divider())
        }
        if (bodyWeight) line("Most reps in a set", "${best.mostReps}")
        else {
            line("Heaviest set", best.heaviest.label())
            line("Estimated 1-rep max", best.bestOneRepMax?.let { "${it.whole()} kg" } ?: "—")
            line("Most weight moved in a workout", "${best.bestVolume.whole()} kg")
        }
        line("Times done", "${best.times}")
        if (!bodyWeight) box.addView(muted(
            "The 1-rep max is an estimate from sets of 1 to 12 reps. Do not try it without proper warm-up and help.",
        ), spaced(top = R.dimen.space_s))
    }
    if (points.isNotEmpty()) card(screen.body) { box ->
        val unit = if (bodyWeight) "reps" else "kg"
        box.addView(heading(if (bodyWeight) "Most reps by day" else "Estimated 1-rep max (kg) by day"))
        box.addView(LineChartView(this, points, what = "$name chart", unit = unit),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(R.dimen.chart)))
    }
    card(screen.body) { box ->
        box.addView(heading("History"))
        sessions(workouts, name).asReversed().take(50).forEach {
            box.addView(listRow(it.date, it.sets.label(), "").apply { minimumHeight = 0 }, spaced())
            box.addView(divider())
        }
    }
}
