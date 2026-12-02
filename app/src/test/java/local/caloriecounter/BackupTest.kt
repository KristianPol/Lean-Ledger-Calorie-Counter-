package local.caloriecounter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    private val entry = Entry(1, "2026-12-01", "Lunch", "Rice", 100.0, Macros(130.0, 3.0, 28.0, 0.5))
    private val data = mapOf<String, Any?>(
        "entries" to "[${entry.toJson()}]", "waterGoal" to 2500, "fastStart" to 123456789012L,
        "daySettings" to """{"2026-11-30":${DaySettings(entry.macros, 500.0, null, 80.0).toJson()}}""",
    )

    @Test fun newRecordsAreChecked() {
        val workout = Workout(1, "2026-12-01", "Pull", listOf(Lift("Row", listOf(WorkSet(60.0, 8)))))
        val values = mapOf<String, Any?>(
            "workouts" to "[${workout.toJson()}]", "measurements" to """{"2026-12-01":{"waist":80}}""",
            "countTef" to "false",
        )
        assertEquals(values, read(backup(values = values)))
        for (bad in listOf("workouts" to "[{}]", "measurements" to """{"d":{"waist":"x"}}""", "countTef" to "maybe")) {
            assertThrows(Exception::class.java) { read(backup(values = mapOf(bad))) }
        }
    }

    private fun backup(photos: List<File> = emptyList(), values: Map<String, Any?> = data) =
        ByteArrayOutputStream().also { writeBackup(it, values, photos) }.toByteArray()

    private fun read(bytes: ByteArray, into: File = folder.newFolder()) = readBackup(ByteArrayInputStream(bytes), into)

    @Test fun roundTripWithPhotos() {
        val photo = folder.newFile("2026-12-01.img").apply { writeBytes(ByteArray(5000) { it.toByte() }) }
        val out = folder.newFolder()
        assertEquals(data, read(backup(listOf(photo)), out))
        assertArrayEquals(photo.readBytes(), File(out, photo.name).readBytes())
    }

    @Test fun rejectsBadFiles() {
        assertThrows(Exception::class.java) { read("not a zip".toByteArray()) }
        val photo = folder.newFile("2026-12-02.img").apply { writeBytes(ByteArray(100_000) { it.toByte() }) }
        val whole = backup(listOf(photo))
        assertThrows(Exception::class.java) { read(whole.copyOf(whole.size / 2)) }
        assertThrows(Exception::class.java) { read(backup(values = mapOf("entries" to "[{}]"))) }
        assertThrows(Exception::class.java) { read(backup(values = mapOf("waterGoal" to "lots"))) }
    }

    @Test fun rejectsPathsOutsideThePhotoFolder() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("photos/../../evil")); it.write(1) }
        assertThrows(IllegalArgumentException::class.java) { read(out.toByteArray()) }
    }
}
