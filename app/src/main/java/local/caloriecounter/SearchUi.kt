package local.caloriecounter

import android.content.res.ColorStateList
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.R as MaterialR

// Building blocks shared by the food and exercise search screens.

/** Rounded search box. [onType] runs on every change, [onSearch] on the keyboard's search key. */
fun MainActivity.searchBox(hint: String, onType: (String) -> Unit, onSearch: () -> Unit = {}): Input {
    val input = field(hint)
    input.layout.apply {
        isHintEnabled = false
        val round = px(R.dimen.row) / 2f
        setBoxCornerRadii(round, round, round, round)
        setStartIconDrawable(R.drawable.ic_search)
        endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
    }
    input.edit.apply {
        this.hint = hint
        minHeight = px(R.dimen.row)
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        doAfterTextChanged { onType(input.string) }
        setOnEditorActionListener { _, _, _ -> onSearch(); true }
    }
    return input
}

/** A horizontally scrolling row of large shortcut buttons with an icon above the label. */
fun MainActivity.tiles(vararg actions: Triple<String, Int, () -> Unit>): View {
    val row = LinearLayout(this)
    for ((label, icon, onClick) in actions) {
        val tile = button(label, MaterialR.attr.materialButtonTonalStyle, onClick = onClick).apply {
            setIconResource(icon)
            iconGravity = MaterialButton.ICON_GRAVITY_TOP
            iconSize = px(R.dimen.tile_icon)
        }
        row.addView(tile, LinearLayout.LayoutParams(px(R.dimen.tile_width), px(R.dimen.tile_height))
            .apply { marginEnd = px(R.dimen.space_s) })
    }
    return HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    }
}

/** One result as its own card with a round + button. */
fun MainActivity.resultCard(
    box: LinearLayout, name: String, detail: String, onOpen: () -> Unit, onAdd: () -> Unit,
    onEdit: (() -> Unit)? = null,
    /** With [onStar], shows a star that is filled for a favourite. */
    starred: Boolean = false, onStar: (() -> Unit)? = null,
) {
    val labels = column(R.dimen.space_xs).apply {
        addView(text(name).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        addView(muted(detail))
    }
    val row = hrow(labels to weighted())
    onEdit?.let { row.addView(link("Edit", "Edit $name", it), wrap()) }
    onStar?.let {
        val description = if (starred) "Remove $name from favourites" else "Add $name to favourites"
        row.addView(iconButton(if (starred) R.drawable.ic_star else R.drawable.ic_star_outline, description, it).apply {
            iconTint = ColorStateList.valueOf(getColor(if (starred) R.color.protein else R.color.on_surface_variant))
        }, wrap())
    }
    row.addView(iconButton(R.drawable.ic_add, "Add $name", onAdd).apply {
        iconTint = ColorStateList.valueOf(getColor(R.color.primary))
        backgroundTintList = ColorStateList.valueOf(getColor(R.color.background))
    }, wrap())
    row.setPadding(px(R.dimen.space_s), px(R.dimen.space_s), px(R.dimen.space_s), px(R.dimen.space_s))
    box.addView(MaterialCardView(this).apply {
        setCardBackgroundColor(getColor(R.color.surface))
        radius = px(R.dimen.corner).toFloat()
        strokeWidth = 0
        isFocusable = true
        setOnClickListener { onOpen() }
        addView(row)
    }, spaced(bottom = R.dimen.space_s))
}

/** "History" with a button that switches between most recent and most frequent. */
fun MainActivity.historyHeader(box: LinearLayout, frequent: Boolean, toggle: () -> Unit) {
    box.addView(hrow(
        heading("History") to weighted(),
        outlined(if (frequent) "Most frequent" else "Most recent", toggle).apply {
            contentDescription = "Sort history. Now: $text"
        } to wrap(),
    ), spaced(top = R.dimen.space_s, bottom = R.dimen.space_s))
}

fun MainActivity.section(box: LinearLayout, title: String) =
    box.addView(heading(title), spaced(top = R.dimen.space_s, bottom = R.dimen.space_s))

fun MainActivity.plainColumn() = column().apply { setPadding(0, 0, 0, 0) }

// ---- Exercise search ----

fun MainActivity.exerciseBrowser(day: String) {
    val screen = screen("Add exercise")
    val content = plainColumn()
    var query = ""
    var frequent = false

    fun show() {
        content.removeAllViews()
        val past = ranked(
            history(store.allExercises(), { it.name }, { it.id }, frequent).filter { matches(it.name, query) }, query,
        ) { it.name }.take(20)
        val sports = ranked(SPORTS.filter { matches(it.name, query) }, query) { it.name }

        fun recommended() {
            if (sports.isEmpty()) return
            section(content, "Recommended")
            val weight = store.weights().firstOrNull()?.second
            sports.forEach { sport ->
                val detail = weight?.let { "about ${burned(sport.met, it, 30.0).whole()} kcal in 30 min" }
                    ?: "Log your weight to get estimates"
                val open = { exerciseDialog(day, sport = sport, onSaved = screen::close) }
                resultCard(content, sport.name, detail, open, open)
            }
        }
        fun past() {
            if (past.isEmpty()) return
            historyHeader(content, frequent) { frequent = !frequent; show() }
            past.forEach { old ->
                resultCard(content, old.name, "${old.kcal.whole()} kcal",
                    onOpen = { exerciseDialog(day, template = old, onSaved = screen::close) },
                    onAdd = {
                        val copy = old.copy(id = newId(), date = day)
                        store.saveExercise(copy)
                        render()
                        val twice = store.steps(day) > 0 && countsAsSteps(copy.name)
                        undoBar(screen.body,
                            if (twice) "Added ${copy.name}. Your steps may already include it." else "Added ${copy.name}") {
                            store.deleteExercise(copy.id)
                            render()
                        }
                    })
            }
        }
        // Your own exercises come first once you have some.
        past()
        recommended()
        if (past.isEmpty() && sports.isEmpty()) content.addView(muted("No match. Use Enter by hand."))
    }

    screen.body.addView(searchBox("Search for an exercise", { query = it; show() }).layout, spaced())
    screen.body.addView(tiles(Triple("Enter by hand", R.drawable.ic_edit) {
        exerciseDialog(day, suggestedName = query, onSaved = screen::close)
    }), spaced(top = R.dimen.space_m, bottom = R.dimen.space_s))
    screen.body.addView(content, spaced())
    show()
}
