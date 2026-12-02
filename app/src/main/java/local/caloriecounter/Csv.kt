package local.caloriecounter

// Diary as a CSV file. Plain functions, so they can be unit tested.

/** One cell, quoted when needed. A text starting with = + - @ gets a leading ' so a spreadsheet cannot run it as a formula. */
fun csvCell(value: String?): String {
    var s = value.orEmpty()
    if (s.isNotEmpty() && s[0] in "=+-@\t\r") s = "'$s"
    return if (s.any { it in "\",\n\r" }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}

private fun number(v: Double) = ((v * 10).let { Math.round(it) } / 10.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }

fun diaryCsv(entries: List<Entry>): String {
    val header = listOf("date", "meal", "name", "grams", "kcal", "protein_g", "carbs_g", "fat_g").joinToString(",")
    val rows = entries.sortedWith(compareBy<Entry> { it.date }.thenBy { it.id }).map { e ->
        listOf(
            csvCell(e.date), csvCell(e.meal), csvCell(e.name), e.grams?.let(::number).orEmpty(),
            number(e.macros.kcal), number(e.macros.protein), number(e.macros.carbs), number(e.macros.fat),
        ).joinToString(",")
    }
    return (listOf(header) + rows).joinToString("\r\n") + "\r\n"
}
