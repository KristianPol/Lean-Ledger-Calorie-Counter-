package local.caloriecounter

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    @Test fun cellsAreQuotedAndFormulasDefused() {
        assertEquals("\"Rice, \"\"white\"\"\"", csvCell("Rice, \"white\""))
        assertEquals("'=HYPERLINK(1)", csvCell("=HYPERLINK(1)"))
        assertEquals("", csvCell(null))
    }

    @Test fun diaryRows() {
        val e = Entry(1, "2026-12-01", "Lunch", "Rice", 100.0, Macros(130.0, 3.0, 28.0, 0.5))
        val lines = diaryCsv(listOf(e, e.copy(id = 2, grams = null, name = "-x"))).split("\r\n")
        assertEquals("date,meal,name,grams,kcal,protein_g,carbs_g,fat_g", lines[0])
        assertEquals("2026-12-01,Lunch,Rice,100,130,3,28,0.5", lines[1])
        assertEquals("2026-12-01,Lunch,'-x,,130,3,28,0.5", lines[2])
    }
}
