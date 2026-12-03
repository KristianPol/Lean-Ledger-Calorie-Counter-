package local.caloriecounter

import android.widget.Button
import android.text.InputType
import java.time.LocalDate
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.tabs.TabLayout
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlin.math.abs
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

// Everything that adds or edits food: the add menu, search, nutrition page, my foods, meals and recipes.

/**
 * Where a picked food goes: the diary, or the ingredient list of a meal being built.
 * [date] and [meal] are blank for ingredients, which also hides the meal picker.
 */
class Target(
    val date: String, var meal: String, val forDiary: Boolean,
    /** Takes back an entry that was just added. */
    val remove: (Long) -> Unit,
    val add: (Entry) -> Unit,
)

fun MainActivity.diaryTarget(date: String, meal: String) =
    Target(date, meal, true, remove = { store.delete(it); render() }) { store.save(it); render() }

fun MainActivity.addMenu(target: Target) {
    val sheet = BottomSheetDialog(this)
    val box = column(R.dimen.space_l)
    box.addView(heading(if (target.forDiary) "Log to ${target.meal}" else "Add ingredient"))
    fun tile(label: String, action: () -> Unit) =
        button(label, MaterialR.attr.materialButtonTonalStyle) { sheet.dismiss(); action() }.apply {
            minHeight = px(R.dimen.mini_ring)
        }
    fun gap() = weighted().apply { marginStart = px(R.dimen.space_xs); marginEnd = px(R.dimen.space_xs) }
    box.addView(hrow(
        tile("Search food") { foodBrowser(target) } to gap(),
        tile("Scan barcode") { scan(target) } to gap(),
    ), spaced(top = R.dimen.space_m))
    box.addView(hrow(
        tile("Quick add") { quickAdd(target) } to gap(),
        tile("Type barcode") { typeBarcode(target) } to gap(),
    ), spaced(top = R.dimen.space_s))
    if (target.forDiary) box.addView(hrow(
        tile("Add exercise") { exerciseBrowser(target.date) } to gap(),
        tile("Workout log") { workoutLog() } to gap(),
    ), spaced(top = R.dimen.space_s))
    sheet.setContentView(box)
    sheet.behavior.skipCollapsed = true
    sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    sheet.show()
}

/** Food search with recommendations and history, plus the user's own meals, recipes and foods. */
fun MainActivity.foodBrowser(target: Target) {
    val labels = if (target.forDiary) listOf("All", "My Meals", "My Recipes", "My Foods") else listOf("All", "My Foods")
    // In the diary the title is a menu for choosing the meal.
    val header = if (target.forDiary) button("${target.meal} ▾", androidx.appcompat.R.attr.borderlessButtonStyle) {}
        .apply { textSize = 20f; contentDescription = "Meal: ${target.meal}. Change meal" } else null
    val screen = screen(if (target.forDiary) target.meal else "Add ingredient", header = header)
    val tabs = TabLayout(this).apply { tabMode = TabLayout.MODE_SCROLLABLE }
    val content = plainColumn()
    var tab = 0
    var query = ""
    var frequent = false
    var online: List<Food>? = null
    var status = ""
    var request = 0
    lateinit var show: () -> Unit

    fun search() {
        if (query.isEmpty() || labels[tab] != "All") return
        val mine = ++request
        online = null
        status = "Searching online…"
        show()
        val asked = query
        val cache = store.foodCache
        background({
            distinctFoods(FoodApi.search(asked)).also { found -> cache.add(found.map { SavedFood(it) }) }
        }) { result ->
            if (mine != request || !screen.dialog.isShowing) return@background
            // A stable sort: equally good matches keep the order the food service chose.
            online = result.getOrNull()?.let { ranked(it, asked) { food -> food.name } }
            status = when {
                result.isFailure -> "Online search failed. Saved foods that match are still listed above."
                online!!.isEmpty() -> "No online matches. Try other words, or create it in My Foods."
                else -> ""
            }
            show()
        }
    }

    show = {
        content.removeAllViews()
        when (labels[tab]) {
            "All" -> {
                content.addView(tiles(
                    Triple("Scan a barcode", R.drawable.ic_barcode) { scan(target, screen::close) },
                    Triple("Quick add", R.drawable.ic_edit) { quickAdd(target) },
                    Triple("Type barcode", R.drawable.ic_keyboard) { typeBarcode(target) },
                ), spaced(bottom = R.dimen.space_s))
                allFoods(content, target, screen, query, frequent, { frequent = !frequent; show() }) { show() }
                if (query.isNotEmpty()) {
                    content.addView(button("Search online for “$query”") { search() }, spaced(top = R.dimen.space_s))
                    if (status.isNotEmpty()) content.addView(muted(status), spaced(top = R.dimen.space_s))
                    online?.takeIf { it.isNotEmpty() }?.let { foods ->
                        section(content, "Online results")
                        foods.forEach { food -> foodCard(content, target, food, screen, { show() }) }
                    }
                }
            }
            "My Foods" -> myFoods(content, target, screen, query) { show() }
            "My Meals" -> mealList(content, target, screen, query, recipes = false) { show() }
            else -> mealList(content, target, screen, query, recipes = true) { show() }
        }
    }

    val box = searchBox("Search for a food", { typed ->
        query = typed
        // Online results belong to the old text.
        request++
        online = null
        status = ""
        show()
    }, ::search)

    header?.setOnClickListener { view ->
        PopupMenu(this, view).apply {
            MEALS.forEach { menu.add(it) }
            setOnMenuItemClickListener {
                target.meal = it.title.toString()
                header.text = "${target.meal} ▾"
                header.contentDescription = "Meal: ${target.meal}. Change meal"
                show()
                true
            }
        }.show()
    }

    screen.body.addView(box.layout, spaced())
    screen.body.addView(tabs, spaced(bottom = R.dimen.space_m))
    screen.body.addView(content, spaced())
    labels.forEach { tabs.addTab(tabs.newTab().setText(it)) }
    tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
        override fun onTabSelected(selected: TabLayout.Tab) { tab = selected.position; show() }
        override fun onTabUnselected(selected: TabLayout.Tab) {}
        override fun onTabReselected(selected: TabLayout.Tab) {}
    })
    show()
}

/** Recommendations and history. While typing, also matches from your own foods and the common foods. */
private fun MainActivity.allFoods(
    box: LinearLayout, target: Target, screen: Screen, query: String, frequent: Boolean, toggle: () -> Unit,
    refresh: () -> Unit,
) {
    val entries = store.allEntries()
    val favourites = store.favourites()
    // Favourites have their own section, so they are not listed a second time below.
    val pinned = favourites.map { it.name.lowercase() }.toSet()
    val shownFavourites = ranked(favourites.filter { matches(it.name, query) }, query) { it.name }
    if (shownFavourites.isNotEmpty()) {
        section(box, "Favourites")
        shownFavourites.forEach { pastCard(box, target, it, screen, refresh) }
    }
    val past = ranked(
        history(entries, { it.name }, { it.id }, frequent)
            .filter { matches(it.name, query) && it.name.lowercase() !in pinned },
        query,
    ) { it.name }.take(25)

    // What you usually eat at this meal, topped up with common foods.
    val usual = history(entries.filter { it.meal == target.meal }, { it.name }, { it.id }, frequent = true)
        .filter { it.name.lowercase() !in pinned }.take(3)
    val taken = (usual + past).map { it.name.lowercase() }.toSet()
    val ideas = if (query.isEmpty()) commonFoods(target.meal)
        .filter { it.name.lowercase() !in usual.map { e -> e.name.lowercase() } && it.name.lowercase() !in pinned }
        .take(4 - usual.size)
    else ranked(
        (store.customFoods().map { it.food } + COMMON_FOODS)
            .filter { matches(it.name, query) && it.name.lowercase() !in taken && it.name.lowercase() !in pinned },
        query,
    ) { it.name }

    fun recommendations() {
        val shownUsual = if (query.isEmpty()) usual else emptyList()
        if (shownUsual.isEmpty() && ideas.isEmpty()) return
        section(box, when {
            query.isNotEmpty() -> "Suggestions"
            target.meal.isEmpty() -> "Recommended"
            else -> "Recommended for ${target.meal}"
        })
        shownUsual.forEach { pastCard(box, target, it, screen, refresh) }
        ideas.forEach { foodCard(box, target, it, screen, refresh) }
    }
    fun pastList() {
        if (past.isEmpty()) return
        historyHeader(box, frequent, toggle)
        past.forEach { pastCard(box, target, it, screen, refresh) }
    }
    // While typing, what you ate before is the best match.
    if (query.isEmpty()) { recommendations(); pastList() } else { pastList(); recommendations() }

    // Foods from earlier online searches work without internet.
    if (query.length >= 2) {
        val listed = taken + pinned + ideas.map { it.name.lowercase() }
        val offline = ranked(
            store.foodCache.all().map { it.food }
                .filter { matches(it.name, query) && it.name.lowercase() !in listed },
            query,
        ) { it.name }.take(15)
        if (offline.isNotEmpty()) {
            section(box, "Saved from earlier searches")
            offline.forEach { foodCard(box, target, it, screen, refresh) }
        }
    }
}

/** Adds right away and offers to take it back. */
private fun MainActivity.quickLog(target: Target, entry: Entry, screen: Screen) {
    target.add(entry)
    val message = if (target.forDiary) "Added ${entry.name} to ${entry.meal}" else "Added ${entry.name}"
    undoBar(screen.body, message) { target.remove(entry.id) }
}

/** A food from history. + logs the same amount again, tapping the card lets you change it. */
private fun MainActivity.pastCard(
    box: LinearLayout, target: Target, old: Entry, screen: Screen, refresh: () -> Unit,
) {
    val add = { quickLog(target, old.copy(id = newId(), date = target.date, meal = target.meal), screen) }
    val grams = old.grams
    val detail = "${old.macros.kcal.whole()} kcal" + (grams?.let { ", ${it.show()} g" } ?: "")
    val starred = store.favourites().any { it.name.equals(old.name, ignoreCase = true) }
    resultCard(box, old.name, detail, onAdd = add, starred = starred,
        onStar = { store.toggleFavourite(old); refresh() }, onOpen = {
        if (grams == null || grams <= 0) add()
        else {
            val per100 = 100 / grams
            val food = Food(old.name, old.macros * per100, old.servingGrams, old.extra.scaled(per100))
            foodDetail(target, food, onDone = screen::close)
        }
    })
}

/** + logs one serving, or 100 g when the food has no serving size. */
private fun MainActivity.foodCard(
    box: LinearLayout, target: Target, food: Food, screen: Screen, refresh: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    val serving = food.servingGrams?.takeIf { it > 0 }
    val grams = serving ?: 100.0
    val f = grams / 100
    val amount = if (serving != null) "1 serving (${grams.show()} g)" else "100 g"
    fun entry() = Entry(
        newId(), target.date, target.meal, food.name, grams, food.per100 * f, serving, food.extra.scaled(f),
    )
    resultCard(box, food.name, "${(food.per100.kcal * f).whole()} kcal, $amount",
        starred = store.favourites().any { it.name.equals(food.name, ignoreCase = true) },
        onStar = { store.toggleFavourite(entry()); refresh() },
        onOpen = { foodDetail(target, food, onDone = screen::close) },
        onAdd = { quickLog(target, entry(), screen) },
        onEdit = onEdit)
}

private fun MainActivity.myFoods(
    box: LinearLayout, target: Target, screen: Screen, query: String, refresh: () -> Unit,
) {
    box.addView(button("Create a food") { editCustomFood(null, refresh) }, spaced(bottom = R.dimen.space_m))
    val all = store.customFoods()
    val foods = ranked(all.filter { matches(it.food.name, query) }, query) { it.food.name }
    if (foods.isEmpty()) box.addView(muted(
        if (all.isEmpty()) "Foods you create are saved here for reuse." else "None of your foods match.",
    ))
    foods.forEach { custom ->
        foodCard(box, target, custom.food, screen, refresh) { editCustomFood(custom, refresh) }
    }
}

private fun MainActivity.editCustomFood(existing: CustomFood?, onSaved: () -> Unit) {
    val food = existing?.food
    val serving = food?.servingGrams
    val perServing = food?.let { it.per100 * (serving!! / 100) }
    val name = field("Food name").also { it.edit.setText(food?.name.orEmpty()) }
    val size = number("Serving size in g or ml", serving)
    val macros = listOf(
        number("Calories (kcal)", perServing?.kcal), number("Protein (g)", perServing?.protein),
        number("Carbs (g)", perServing?.carbs), number("Fat (g)", perServing?.fat),
    )
    // Optional nutrients: blank stays unknown.
    val optional = NUTRIENTS.filter { it.key in setOf("saturated-fat", "fiber", "sugars", "sodium") }.map { n ->
        val stored = food?.extra?.get(n.key)?.let { it * serving!! / 100 * n.perGram }
        n to number("${n.label} (${n.unit}), optional", stored)
    }
    val views = listOf<View>(name.layout, size.layout, muted("Nutrition for one serving")) +
        macros.map { it.layout } + optional.map { it.second.layout }
    form(
        if (existing == null) "Create a food" else "Edit food", views, "Save",
        onDelete = existing?.let { e ->
            { confirm("Delete ${e.food.name}? Diary entries stay.") { store.deleteCustomFood(e.id); onSaved() } }
        },
    ) {
        if (name.string.isEmpty()) name.edit.error = "Enter a name"
        val grams = size.amount(positive = true)
        val kcal = macros[0].amount()
        val rest = macros.drop(1).map { if (it.string.isEmpty()) 0.0 else it.amount() }
        val extras = optional.filter { it.second.string.isNotEmpty() }.map { it.first to it.second.amount() }
        val ok = name.string.isNotEmpty() && grams != null && kcal != null &&
            rest.all { it != null } && extras.all { it.second != null }
        if (ok) {
            val to100 = 100 / grams!!
            // Keep nutrients that this form does not show.
            val hidden = food?.extra.orEmpty().filterKeys { key -> optional.none { it.first.key == key } }
            val extra = hidden + extras.associate { (n, v) -> n.key to v!! / n.perGram * to100 }
            val macro = Macros(kcal!!, rest[0]!!, rest[1]!!, rest[2]!!) * to100
            store.saveCustomFood(CustomFood(existing?.id ?: newId(), Food(name.string, macro, grams, extra)))
            onSaved()
        }
        ok
    }
}

// ---- Copy a meal ----

/** Copies the foods of an earlier meal into [meal] on [date]. */
fun MainActivity.copyMeal(date: String, meal: String, anchor: View) {
    val sources = mealsToCopy(store.allEntries(), date, meal)
    if (sources.isEmpty()) return toast("There is no earlier meal to copy yet.")
    val labels = sources.map {
        "${it.date}, ${it.meal}: ${total(it.items).kcal.whole()} kcal\n" + it.items.joinToString { item -> item.name }
    }
    MaterialAlertDialogBuilder(this).setTitle("Copy to $meal")
        .setItems(labels.toTypedArray()) { _, picked ->
            val copies = sources[picked].items.map { it.copy(id = newId(), date = date, meal = meal) }
            copies.forEach(store::save)
            render()
            undoBar(anchor, "Copied ${copies.size} ${if (copies.size == 1) "food" else "foods"} to $meal") {
                copies.forEach { store.delete(it.id) }
                render()
            }
        }
        .setNegativeButton("Cancel", null).show()
}

/** Logs a copy of one entry on other days, from a week back to a week ahead. */
fun MainActivity.copyToDays(e: Entry) {
    val first = LocalDate.parse(e.date)
    val days = (-7L..7L).filter { it != 0L }.map { first.plusDays(it) }
    val picked = BooleanArray(days.size)
    MaterialAlertDialogBuilder(this).setTitle("Copy ${e.name} to")
        .setMultiChoiceItems(days.map { "$it, ${it.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())}" }
            .toTypedArray(), picked) { _, i, on -> picked[i] = on }
        .setPositiveButton("Copy") { _, _ ->
            val copies = days.filterIndexed { i, _ -> picked[i] }.map { e.copy(id = newId(), date = it.toString()) }
            copies.forEach(store::save)
            render()
            if (copies.isNotEmpty()) toast("Copied to ${copies.size} ${if (copies.size == 1) "day" else "days"}.")
        }
        .setNegativeButton("Cancel", null).show()
}

// ---- Saved meals and recipes ----

private fun MainActivity.mealList(
    box: LinearLayout, target: Target, screen: Screen, query: String, recipes: Boolean, refresh: () -> Unit,
) {
    box.addView(
        button(if (recipes) "Create a recipe" else "Create a meal") { mealBuilder(null, recipes, onSaved = refresh) },
        spaced(bottom = R.dimen.space_m),
    )
    val all = store.savedMeals().filter { it.isRecipe == recipes }
    val meals = ranked(all.filter { matches(it.name, query) }, query) { it.name }
    if (meals.isEmpty()) box.addView(muted(when {
        all.isNotEmpty() -> "Nothing matches."
        recipes -> "A recipe combines ingredients and logs by serving."
        else -> "A saved meal logs several foods at once. You can also save one from the diary."
    }))
    meals.forEach { meal ->
        val kcal = if (recipes) meal.oneServing().macros.kcal else total(meal.items).kcal
        val info = if (recipes) "per serving, makes ${meal.recipeServings!!.show()}" else "${meal.items.size} foods"
        val open = {
            if (recipes) recipeDetail(target, meal, screen::close) else logMeal(target, meal, screen::close)
        }
        resultCard(box, meal.name, "${kcal.whole()} kcal, $info", open, open) {
            mealBuilder(meal, recipes, onSaved = refresh)
        }
    }
}

private fun MainActivity.logMeal(target: Target, meal: SavedMeal, onDone: () -> Unit) {
    val picker = chips(MEALS, MEALS.indexOf(target.meal).coerceAtLeast(0))
    val times = number("How many times this meal", 1.0)
    val items = meal.items.joinToString("\n") { "${it.name}: ${it.macros.kcal.whole()} kcal" }
    form(meal.name, listOf(muted(items), times.layout, picker), "Log") {
        val factor = times.amount(positive = true)
        if (factor != null) {
            meal.items.forEach {
                target.add(it.scaled(factor).copy(id = newId(), date = target.date, meal = picker.selected()))
            }
            onDone()
        }
        factor != null
    }
}

private fun MainActivity.recipeDetail(target: Target, recipe: SavedMeal, onDone: () -> Unit) {
    val one = recipe.oneServing()
    val grams = one.grams
    if (grams != null && grams > 0) {
        // With a known weight, a recipe behaves like any food measured in servings.
        val per100 = 100 / grams
        foodDetail(
            target, Food(recipe.name, one.macros * per100, grams, one.extra.scaled(per100)),
            startInServings = true, onDone = onDone,
        )
    } else {
        // Ingredients without a weight: log a number of servings directly.
        val picker = chips(MEALS, MEALS.indexOf(target.meal).coerceAtLeast(0))
        val count = number("Number of servings", 1.0)
        form(recipe.name, listOf(muted("${one.macros.kcal.whole()} kcal per serving"), count.layout, picker), "Log") {
            val n = count.amount(positive = true)
            if (n != null) {
                target.add(one.scaled(n).copy(id = newId(), date = target.date, meal = picker.selected()))
                onDone()
            }
            n != null
        }
    }
}

/** Create or edit a meal (or a recipe). [start] pre-fills the items of a new one. */
fun MainActivity.mealBuilder(
    existing: SavedMeal?, recipe: Boolean, start: List<Entry> = emptyList(), onSaved: () -> Unit = {},
) {
    val items = (existing?.items ?: start).toMutableList()
    val kind = if (recipe) "recipe" else "meal"
    val name = field("Name of the $kind").also { it.edit.setText(existing?.name.orEmpty()) }
    val servings = number("Number of servings it makes", existing?.recipeServings ?: 1.0)
    val summary = heading("")
    val list = column().apply { setPadding(0, 0, 0, 0) }

    val page = screen(if (existing == null) "New $kind" else "Edit $kind", "Save $kind") { page ->
        if (name.string.isEmpty()) name.edit.error = "Enter a name"
        val count = if (recipe) servings.amount(positive = true) else null
        if (items.isEmpty()) toast("Add at least one food")
        if (name.string.isNotEmpty() && items.isNotEmpty() && (!recipe || count != null)) {
            store.saveMeal(SavedMeal(existing?.id ?: newId(), name.string, count, items.toList()))
            toast("Saved")
            page.close()
            onSaved()
        }
    }

    fun refresh() {
        val sum = total(items)
        summary.text = "Total: ${sum.kcal.whole()} kcal · C ${sum.carbs.show()} g · F ${sum.fat.show()} g · P ${sum.protein.show()} g"
        list.removeAllViews()
        if (items.isEmpty()) list.addView(muted("No foods added yet."))
        items.forEach { item ->
            list.addView(listRow(item.name, item.grams?.let { "${it.show()} g" } ?: "Entered by hand", item.macros.kcal.whole()) {
                confirm("Remove ${item.name}?", "Remove") { items.removeAll { it.id == item.id }; refresh() }
            })
        }
    }
    card(page.body) { box ->
        box.addView(name.layout, spaced())
        if (recipe) box.addView(servings.layout, spaced(top = R.dimen.space_s))
    }
    card(page.body) { box ->
        box.addView(summary)
        box.addView(muted("Tap a food to remove it."), spaced(bottom = R.dimen.space_s))
        box.addView(list, spaced())
        box.addView(outlined("Add a food") {
            addMenu(Target("", "", false, remove = { id -> items.removeAll { it.id == id }; refresh() }) { items.add(it); refresh() })
        }, spaced(top = R.dimen.space_s))
    }
    val startName = name.string
    val startServings = servings.string
    // Leaving with unsaved changes asks first.
    page.dialog.onBackPressedDispatcher.addCallback(page.dialog, object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val unchanged = items == existing?.items.orEmpty() && name.string == startName && servings.string == startServings
            if (unchanged) page.close()
            else confirm("Discard your changes to this $kind?", "Discard") { page.close() }
        }
    })
    refresh()
}

// ---- Barcode ----

fun MainActivity.scan(target: Target, onDone: () -> Unit = {}) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(
        Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
    ).build()
    GmsBarcodeScanning.getClient(this, options).startScan()
        .addOnSuccessListener { code -> code.rawValue?.let { lookUp(target, it, onDone) } }
        .addOnFailureListener {
            toast("Scanner unavailable. Type the barcode instead.")
            typeBarcode(target)
        }
}

private fun MainActivity.typeBarcode(target: Target) {
    val input = field("Barcode digits", InputType.TYPE_CLASS_NUMBER)
    form("Type barcode", listOf(input.layout), "Look up") {
        val ok = input.string.matches(Regex("\\d{6,14}"))
        if (ok) lookUp(target, input.string) else input.edit.error = "Enter 6 to 14 digits"
        ok
    }
}

private fun MainActivity.lookUp(target: Target, code: String, onDone: () -> Unit = {}) {
    if (!code.matches(Regex("\\d{6,14}"))) return toast("That is not a product barcode.")
    toast("Looking up $code…")
    val cache = store.foodCache
    background({
        // Ask online first, so corrected product data wins. The saved copy covers having no connection.
        runCatching { FoodApi.barcode(code) }
            .onSuccess { found -> if (found != null) cache.add(listOf(SavedFood(found, code))) }
            .getOrElse { cache.barcode(code) ?: throw it }
    }) { result ->
        result.onSuccess {
            if (it == null) toast("No nutrition data for $code. Use Quick add or create the food.")
            else foodDetail(target, it, onDone = onDone)
        }.onFailure { toast("Lookup failed. Check your connection.") }
    }
}

// ---- Nutrition page ----

/** Full-screen nutrition page. Logs a new food, or edits [existing] when given. */
fun MainActivity.foodDetail(
    target: Target, food: Food, existing: Entry? = null,
    startInServings: Boolean = false, onDone: () -> Unit = {},
) {
    val serving = food.servingGrams?.takeIf { it > 0 }
    var inServings = serving != null && (startInServings || existing == null)
    val startGrams = existing?.grams ?: serving ?: 100.0
    // The text exactly as first shown in each unit, to tell "unchanged" apart from rounding.
    var shownGrams = startGrams
    var shownText = (if (inServings) startGrams / serving!! else startGrams).show()
    val amountInput = number(if (inServings) "Number of servings" else "Amount in g or ml")
    amountInput.edit.setText(shownText)
    val meals = chips(MEALS, MEALS.indexOf(target.meal).coerceAtLeast(0))

    fun grams(): Double? {
        if (amountInput.string == shownText) return shownGrams
        return parseAmount(amountInput.string)?.let { if (inServings) it * serving!! else it }?.takeIf { it > 0 }
    }

    val title = when {
        existing != null -> "Edit food"
        target.forDiary -> "Add food"
        else -> "Add ingredient"
    }
    val page = screen(title, if (existing == null) "Add" else "Save") { page ->
        val amount = grams()
        if (amount == null) amountInput.edit.error = "Enter more than 0"
        else {
            val meal = if (target.forDiary) meals.selected() else ""
            if (existing == null) {
                val f = amount / 100
                target.add(Entry(newId(), target.date, meal, food.name, amount, food.per100 * f, serving, food.extra.scaled(f)))
            } else {
                // Keep the stored values when the amount was not changed.
                val scaled = if (abs(amount - existing.grams!!) < 1e-9) existing else existing.withGrams(amount)
                target.add(scaled.copy(meal = meal))
            }
            page.close()
            onDone()
        }
    }

    val facts = column().apply { setPadding(0, 0, 0, 0) }
    fun refresh() {
        facts.removeAllViews()
        val g = grams() ?: 0.0
        val macros = food.per100 * (g / 100)
        card(facts) { macroSummary(it, macros) }
        val day = if (target.date.isEmpty()) java.time.LocalDate.now() else java.time.LocalDate.parse(target.date)
        store.targetFor(day)?.goal?.let { goal -> card(facts) { goalShare(it, macros, goal) } }
        card(facts) { nutritionFacts(it, macros, food.extra.scaled(g / 100)) }
    }

    card(page.body) { box ->
        box.addView(title(food.name))
        if (target.forDiary) {
            box.addView(muted("Meal"), spaced(top = R.dimen.space_m))
            box.addView(meals, spaced())
        }
        box.addView(muted("Serving size"), spaced(top = R.dimen.space_s))
        if (serving != null) {
            box.addView(chips(listOf("1 serving (${serving.show()} g)", "1 g or ml"), if (inServings) 0 else 1) { picked ->
                val current = grams()
                inServings = picked == 0
                amountInput.layout.hint = if (inServings) "Number of servings" else "Amount in g or ml"
                if (current != null) {
                    shownGrams = current
                    shownText = (if (inServings) current / serving else current).show()
                    amountInput.edit.setText(shownText)
                }
                refresh()
            }, spaced())
        } else box.addView(text("1 g or ml"))
        box.addView(amountInput.layout, spaced(top = R.dimen.space_s))
        if (existing != null) box.addView(link("Copy to other days") { copyToDays(existing) }, spaced(top = R.dimen.space_s))
        if (existing != null) box.addView(link("Delete from diary") {
            confirm("Delete ${existing.name}?") { store.delete(existing.id); render(); page.close() }
        }, spaced(top = R.dimen.space_s))
    }
    page.body.addView(facts, spaced())
    amountInput.edit.doAfterTextChanged { refresh() }
    refresh()
}

/** Share of calories from carbs, fat and protein (4, 9 and 4 kcal per gram). */
private fun MainActivity.macroSummary(box: LinearLayout, m: Macros) {
    val parts = listOf(
        Triple("Carbs", m.carbs, R.color.carbs to 4.0),
        Triple("Fat", m.fat, R.color.fat to 9.0),
        Triple("Protein", m.protein, R.color.protein to 4.0),
    )
    val energy = parts.sumOf { it.second * it.third.second }
    val size = px(R.dimen.donut)
    val donut = FrameLayout(this).apply {
        addView(
            DonutView(context, parts.map { (it.second * it.third.second).toFloat() to getColor(it.third.first) }),
            FrameLayout.LayoutParams(size, size),
        )
        addView(text("${m.kcal.whole()}\nkcal", MaterialR.attr.textAppearanceTitleLarge).centered(),
            FrameLayout.LayoutParams(size, size))
    }
    val row = hrow(donut to wrap())
    parts.forEach { (name, grams, style) ->
        val share = if (energy > 0) (grams * style.second / energy * 100).roundToInt() else 0
        row.addView(column(R.dimen.space_xs).apply {
            addView(text("$share%", MaterialR.attr.textAppearanceBodyMedium).centered().apply {
                setTextColor(getColor(style.first))
            }, spaced())
            addView(text("${grams.show()} g", MaterialR.attr.textAppearanceTitleMedium).centered(), spaced())
            addView(muted(name).centered(), spaced())
        }, weighted())
    }
    box.addView(row, spaced())
}

private fun MainActivity.goalShare(box: LinearLayout, m: Macros, goal: Macros) {
    box.addView(heading("Share of the day's targets"))
    val row = hrow()
    listOf(
        Triple("Calories", m.kcal to goal.kcal, R.color.primary),
        Triple("Carbs", m.carbs to goal.carbs, R.color.carbs),
        Triple("Fat", m.fat to goal.fat, R.color.fat),
        Triple("Protein", m.protein to goal.protein, R.color.protein),
    ).forEach { (name, values, color) ->
        val percent = if (values.second > 0) (values.first / values.second * 100).roundToInt() else 0
        row.addView(column(R.dimen.space_xs).apply {
            addView(text("$percent%", MaterialR.attr.textAppearanceTitleSmall))
            addView(LinearProgressIndicator(context).apply {
                max = 100
                progress = percent.coerceIn(0, 100)
                setIndicatorColor(getColor(color))
                trackColor = getColor(R.color.track)
                waveAmplitude = px(R.dimen.bar_wave)
                setWavelength(px(R.dimen.bar_wavelength))
                trackThickness = px(R.dimen.bar)
                contentDescription = name
            }, spaced())
            addView(muted(name))
        }, weighted())
    }
    box.addView(row, spaced(top = R.dimen.space_s))
}

/** The nutrient table. Unknown values show a dash. Keys in [partial] are marked as incomplete totals. */
fun MainActivity.nutritionFacts(box: LinearLayout, m: Macros, extra: Extras, partial: Set<String> = emptySet()) {
    box.addView(heading("Nutrition facts"))
    fun line(label: String, value: String, sub: Boolean = false) {
        val row = listRow(label, null, value)
        row.minimumHeight = 0
        if (sub) row.setPadding(px(R.dimen.space_m), row.paddingTop, 0, row.paddingBottom)
        box.addView(row, spaced())
        box.addView(divider())
    }
    fun extraLine(n: Nutrient) {
        val v = extra[n.key]?.times(n.perGram)
        val mark = if (n.key in partial) "+" else ""
        line(n.label, if (v == null) "—" else "${v.show()}$mark ${n.unit}", n.sub)
    }
    val byKey = NUTRIENTS.associateBy { it.key }
    fun group(vararg keys: String) = keys.forEach { extraLine(byKey.getValue(it)) }
    line("Calories", "${m.kcal.whole()} kcal")
    line("Total fat", "${m.fat.show()} g")
    group("saturated-fat", "polyunsaturated-fat", "monounsaturated-fat", "trans-fat", "cholesterol", "sodium", "potassium")
    line("Total carbohydrate", "${m.carbs.show()} g")
    group("fiber", "sugars", "added-sugars")
    line("Protein", "${m.protein.show()} g")
    box.addView(text("Vitamins", MaterialR.attr.textAppearanceTitleSmall), spaced(top = R.dimen.space_m))
    group("vitamin-a", "vitamin-c", "vitamin-d", "vitamin-e", "vitamin-k", "vitamin-b1", "vitamin-b2", "vitamin-pp",
        "vitamin-b6", "vitamin-b9", "vitamin-b12")
    box.addView(text("Minerals", MaterialR.attr.textAppearanceTitleSmall), spaced(top = R.dimen.space_m))
    group("calcium", "iron", "magnesium", "zinc", "phosphorus")
    box.addView(muted(
        "— means no data." + if (partial.isNotEmpty()) " + means some foods have no data, so the real total may be higher." else "",
    ), spaced(top = R.dimen.space_s))
}

// ---- Quick add and editing ----

fun MainActivity.quickAdd(target: Target, existing: Entry? = null) {
    val name = field("Name (optional)")
    existing?.let { name.edit.setText(it.name) }
    val m = existing?.macros
    val numbers = listOf(
        number("Calories (kcal)", m?.kcal), number("Protein (g)", m?.protein),
        number("Carbs (g)", m?.carbs), number("Fat (g)", m?.fat),
    )
    val meals = chips(MEALS, MEALS.indexOf(target.meal).coerceAtLeast(0))
    // Optional nutrients, folded away until asked for. Blank stays unknown.
    val more = NUTRIENTS.map { n ->
        val stored = existing?.extra?.get(n.key)?.let { it * n.perGram }
        n to number("${n.label} (${n.unit})", stored)
    }
    val initial = more.associate { (n, input) -> n.key to input.string }
    val section = column(R.dimen.space_xs).apply {
        setPadding(0, 0, 0, 0)
        more.forEach { addView(it.second.layout, spaced(top = R.dimen.space_s)) }
        visibility = View.GONE
    }
    lateinit var toggle: Button
    toggle = link("More nutrients (optional) ▾") {
        val open = section.visibility != View.VISIBLE
        section.visibility = if (open) View.VISIBLE else View.GONE
        toggle.text = "More nutrients (optional) ${if (open) "▴" else "▾"}"
    } as Button
    val views = listOf<View>(name.layout) + numbers.map { it.layout } +
        (if (target.forDiary) listOf(meals) else emptyList()) + listOf(toggle, section)
    form(
        if (existing == null) "Quick add" else "Edit quick add", views,
        if (existing == null) "Add" else "Save",
        onDelete = existing?.let { e -> { confirm("Delete ${e.name}?") { store.delete(e.id); render() } } },
    ) {
        val kcal = numbers[0].amount()
        // Blank macros count as 0; anything typed must be a valid number.
        val rest = numbers.drop(1).map { if (it.string.isEmpty()) 0.0 else it.amount() }
        val extras = more.filter { it.second.string.isNotEmpty() }.map { (n, input) ->
            // An untouched field keeps the stored value, without the rounding of the text.
            val kept = existing?.extra?.get(n.key)?.takeIf { input.string == initial[n.key] }
            n.key to (kept ?: input.amount()?.div(n.perGram))
        }
        val ok = kcal != null && rest.all { it != null } && extras.all { it.second != null }
        if (!ok && extras.any { it.second == null }) section.visibility = View.VISIBLE
        if (ok) {
            val macros = Macros(kcal!!, rest[0]!!, rest[1]!!, rest[2]!!)
            target.add(Entry(
                existing?.id ?: newId(), target.date, if (target.forDiary) meals.selected() else "",
                name.string.ifEmpty { "Quick add" }, null, macros,
                extra = extras.associate { it.first to it.second!! },
            ))
        }
        ok
    }
}

fun MainActivity.editEntry(e: Entry) {
    val target = diaryTarget(e.date, e.meal)
    val grams = e.grams
    if (grams == null || grams <= 0) return quickAdd(target, e)
    val per100 = 100 / grams
    foodDetail(target, Food(e.name, e.macros * per100, e.servingGrams, e.extra.scaled(per100)), existing = e)
}
