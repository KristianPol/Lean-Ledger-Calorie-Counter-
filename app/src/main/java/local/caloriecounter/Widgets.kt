package local.caloriecounter

import android.content.Context
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

// View builders shared by every screen.

fun Context.px(id: Int) = resources.getDimensionPixelSize(id)

fun Context.spaced(bottom: Int? = null, top: Int? = null) = LinearLayout.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
).also { params ->
    bottom?.let { params.bottomMargin = px(it) }
    top?.let { params.topMargin = px(it) }
}

/** Equal-width cell in a horizontal row. */
fun weighted() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

fun Context.column(padding: Int = R.dimen.space_m) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val p = px(padding)
    setPadding(p, p, p, p)
}

fun Context.hrow(vararg views: Pair<View, LinearLayout.LayoutParams>) = LinearLayout(this).apply {
    gravity = android.view.Gravity.CENTER_VERTICAL
    views.forEach { addView(it.first, it.second) }
}

fun wrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

fun Context.divider() = View(this).apply {
    setBackgroundColor(getColor(R.color.track))
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2)
}

fun Context.card(parent: LinearLayout, fill: (LinearLayout) -> Unit) {
    val view = LayoutInflater.from(this).inflate(R.layout.view_card, parent, false)
    fill(view.findViewById(R.id.body))
    parent.addView(view)
}

fun Context.listRow(title: String, subtitle: String?, value: String, onClick: (() -> Unit)? = null): View {
    val view = LayoutInflater.from(this).inflate(R.layout.view_row, null, false)
    view.findViewById<TextView>(R.id.title).text = title
    view.findViewById<TextView>(R.id.subtitle).apply {
        text = subtitle
        visibility = if (subtitle == null) View.GONE else View.VISIBLE
    }
    view.findViewById<TextView>(R.id.value).text = value
    if (onClick != null) view.setOnClickListener { onClick() }
    else {
        view.background = null
        view.isFocusable = false
    }
    return view
}

fun Context.text(value: String, appearance: Int = MaterialR.attr.textAppearanceBodyLarge) = TextView(this).apply {
    val out = android.util.TypedValue()
    context.theme.resolveAttribute(appearance, out, true)
    setTextAppearance(out.resourceId)
    setTextColor(context.getColor(R.color.on_surface))
    text = value
}

fun Context.muted(value: String) = text(value, MaterialR.attr.textAppearanceBodyMedium).apply {
    setTextColor(context.getColor(R.color.on_surface_variant))
}

// Material 3 Expressive: headings use the emphasized (heavier) type styles.
fun Context.heading(value: String) = text(value).apply {
    setTextAppearance(MaterialR.style.TextAppearance_Material3_TitleMedium_Emphasized)
    setTextColor(context.getColor(R.color.on_surface))
    ViewCompat.setAccessibilityHeading(this, true)
}

fun Context.title(value: String) = text(value).apply {
    setTextAppearance(MaterialR.style.TextAppearance_Material3_HeadlineSmall_Emphasized)
    setTextColor(context.getColor(R.color.on_surface))
    ViewCompat.setAccessibilityHeading(this, true)
}

fun TextView.centered() = apply { gravity = android.view.Gravity.CENTER }

fun Context.button(
    label: String, style: Int = MaterialR.attr.materialButtonStyle,
    description: String? = null, onClick: () -> Unit,
) = MaterialButton(this, null, style).apply {
    text = label
    isAllCaps = false
    contentDescription = description
    // Taller buttons. The corner radius comes from the Expressive style, which morphs the shape on press.
    minHeight = px(R.dimen.button_height)
    setOnClickListener { onClick() }
}

fun Context.outlined(label: String, onClick: () -> Unit) =
    button(label, MaterialR.attr.materialButtonOutlinedStyle, onClick = onClick)

fun Context.link(label: String, description: String? = null, onClick: () -> Unit) =
    button(label, androidx.appcompat.R.attr.borderlessButtonStyle, description, onClick).apply {
        gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        setPadding(0, paddingTop, 0, paddingBottom)
    }

fun Context.iconButton(icon: Int, description: String, onClick: () -> Unit) =
    MaterialButton(this, null, MaterialR.attr.materialIconButtonStyle).apply {
        setIconResource(icon)
        contentDescription = description
        minWidth = px(R.dimen.touch)
        minHeight = px(R.dimen.touch)
        setOnClickListener { onClick() }
    }

class Input(val layout: TextInputLayout, val edit: EditText) {
    val string get() = edit.text.toString().trim()
}

fun Context.field(label: String, type: Int = InputType.TYPE_CLASS_TEXT): Input {
    val layout = TextInputLayout(this, null, MaterialR.attr.textInputOutlinedStyle)
    val edit = TextInputEditText(layout.context).apply {
        inputType = type
        isSingleLine = true
    }
    layout.hint = label
    layout.addView(edit)
    return Input(layout, edit)
}

// A "." only keypad would block comma locales, so allow both and validate in parseAmount.
fun Context.number(label: String, value: Double? = null) =
    field(label, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).also { input ->
        input.edit.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        value?.let { input.edit.setText(it.show()) }
    }

/** The number in the field, or null with an error shown. Must be above zero when [positive]. */
fun Input.amount(positive: Boolean = false): Double? {
    val value = parseAmount(string)?.takeIf { !positive || it > 0 }
    if (value == null) edit.error = if (positive) "Enter more than 0" else "Enter a number"
    return value
}

fun Context.chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit = {}) = ChipGroup(this).apply {
    isSingleSelection = true
    isSelectionRequired = true
    chipSpacingHorizontal = px(R.dimen.space_s)
    val ids = labels.map { label ->
        Chip(context).apply {
            id = View.generateViewId()
            text = label
            isCheckable = true
            setEnsureMinTouchTargetSize(true)
        }.also(::addView).id
    }
    check(ids[selected])
    setOnCheckedStateChangeListener { _, checked ->
        checked.firstOrNull()?.let { onPick(ids.indexOf(it)) }
    }
}

/** A dialog that stays open until onOk returns true, so invalid input is not lost. */
fun Context.form(
    title: String, views: List<View>, ok: String, onDelete: (() -> Unit)? = null,
    deleteLabel: String = "Delete", onOk: () -> Boolean,
) {
    val box = column(R.dimen.space_s)
    box.setPadding(px(R.dimen.space_l), 0, px(R.dimen.space_l), 0)
    views.forEach { box.addView(it, spaced(top = R.dimen.space_s)) }
    val builder = MaterialAlertDialogBuilder(this).setTitle(title)
        .setView(ScrollView(this).apply { addView(box) })
        .setPositiveButton(ok, null).setNegativeButton("Cancel", null)
    // The neutral button sits apart from Cancel and Save, which avoids mis-taps.
    onDelete?.let { delete -> builder.setNeutralButton(deleteLabel) { _, _ -> delete() } }
    val dialog = builder.show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (onOk()) dialog.dismiss() }
}

fun Context.confirm(message: String, action: String = "Delete", onYes: () -> Unit) {
    MaterialAlertDialogBuilder(this).setMessage(message)
        .setPositiveButton(action) { _, _ -> onYes() }
        .setNegativeButton("Keep", null).show()
}

class Screen(val dialog: ComponentDialog, val body: LinearLayout) {
    fun close() = dialog.dismiss()
}

/** A full-screen page with a close button, a title and an optional main action pinned at the bottom. */
fun Context.screen(
    title: String, action: String? = null, header: View? = null, onAction: (Screen) -> Unit = {},
): Screen {
    val dialog = ComponentDialog(this, R.style.AppTheme)
    val body = column()
    val screen = Screen(dialog, body)
    val root = column().apply {
        setPadding(0, 0, 0, 0)
        setBackgroundColor(getColor(R.color.background))
        addView(hrow(
            iconButton(R.drawable.ic_close, "Close") { dialog.onBackPressedDispatcher.onBackPressed() } to wrap(),
            (header ?: title(title)) to weighted(),
        ).apply {
            setBackgroundColor(getColor(R.color.surface_container))
            setPadding(px(R.dimen.space_xs), px(R.dimen.space_s), px(R.dimen.space_m), px(R.dimen.space_s))
        })
        addView(
            ScrollView(context).apply { addView(body) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        if (action != null) addView(column(R.dimen.space_s).apply {
            addView(button(action) { onAction(screen) }, spaced())
        })
    }
    dialog.setContentView(root)
    dialog.window!!.apply {
        WindowCompat.setDecorFitsSystemWindows(this, false)
        setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundDrawableResource(R.color.background)
    }
    root.padForSystemBars()
    dialog.show()
    return screen
}

/** A message with an Undo button, shown at the bottom of [view]'s window. */
fun undoBar(view: View, message: String, undo: () -> Unit) {
    Snackbar.make(view, message, Snackbar.LENGTH_LONG).setAction("Undo") { undo() }.show()
}

fun Context.themeColor(view: View, attr: Int) = MaterialColors.getColor(view, attr)

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

/** Whole numbers without decimals, otherwise one decimal, always with a dot. */
fun Double.show(): String {
    val tenths = (this * 10).roundToInt()
    return if (tenths % 10 == 0) (tenths / 10).toString() else (tenths / 10.0).toString()
}

fun Double.whole() = roundToInt().toString()

/** Text of the checked chip in a single-selection group. */
fun ChipGroup.selected() = findViewById<Chip>(checkedChipId).text.toString()
