package local.caloriecounter

import android.text.InputType
import android.widget.LinearLayout

/** A free-text note for one day, for things like how you felt or why the day was different. */
fun MainActivity.noteCard(box: LinearLayout, day: String) {
    val note = store.note(day)
    box.addView(heading("Note"))
    box.addView(
        if (note.isEmpty()) muted("Nothing written for this day.") else text(note),
        spaced(top = R.dimen.space_xs),
    )
    box.addView(link(if (note.isEmpty()) "+ Add note" else "Edit note") {
        val input = field("Note", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        input.edit.isSingleLine = false
        input.edit.minLines = 3
        input.edit.setText(note)
        form("Note for $day", listOf(input.layout), "Save",
            onDelete = if (note.isEmpty()) null else ({ store.setNote(day, ""); render() })) {
            if (input.string.length > 2000) { input.edit.error = "At most 2000 characters"; return@form false }
            store.setNote(day, input.string)
            render()
            true
        }
    }, spaced())
}
