package local.caloriecounter

import android.net.Uri
import android.widget.LinearLayout
import java.io.File
import java.time.LocalDate

fun MainActivity.backupCard(box: LinearLayout, export: () -> Unit, import: () -> Unit, csv: () -> Unit, showHeading: Boolean = true) {
    if (showHeading) box.addView(heading("Backup and restore"))
    box.addView(muted(
        "Saves your diary, settings and progress photos in one file. The file is not encrypted, so keep it private. " +
            "A copy that stays only on this phone is lost with the phone.",
    ), spaced(top = R.dimen.space_xs))
    box.addView(muted(store.lastBackup?.let { "Last backup: $it" } ?: "No backup made yet."),
        spaced(top = R.dimen.space_s))
    box.addView(button("Export backup", onClick = export), spaced(top = R.dimen.space_s))
    box.addView(outlined("Restore from backup", import), spaced(top = R.dimen.space_s))
    box.addView(outlined("Export diary as CSV", csv), spaced(top = R.dimen.space_s))
    if (store.safetyCopy.exists()) box.addView(link("Undo last restore") {
        confirm("Go back to the data you had just before the last restore? Changes made since then are lost.", "Undo") {
            restore { store.safetyCopy.inputStream() }
        }
    }, spaced())
}

fun MainActivity.exportBackup(uri: Uri) {
    // Taken on the main thread, so the file matches one moment.
    val data = store.snapshot()
    val photos = store.photos()
    background({
        // "wt" truncates, in case an existing file was picked.
        contentResolver.openOutputStream(uri, "wt")!!.use { writeBackup(it, data, photos) }
        // Read it back, so a broken file is reported now and not on the day it is needed.
        val check = File(cacheDir, "backup-check")
        try {
            contentResolver.openInputStream(uri)!!.use { readBackup(it, check) }
        } finally {
            check.deleteRecursively()
        }
    }) { result ->
        result.onSuccess {
            store.lastBackup = LocalDate.now().toString()
            toast("Backup saved and checked.")
            render()
        }.onFailure { toast("Backup failed. Do not rely on that file. Try another folder.") }
    }
}

fun MainActivity.confirmRestore(uri: Uri) = confirm(
    "Replace everything in the app with this backup? Your current diary, settings and photos are replaced. " +
        "A safety copy is kept so you can undo this.",
    "Replace",
) { restore { contentResolver.openInputStream(uri)!! } }

/** Checks the whole file first, then saves a safety copy, then replaces the data. */
private fun MainActivity.restore(open: () -> java.io.InputStream) {
    val current = store.snapshot()
    val photos = store.photos()
    toast("Checking the backup…")
    background({
        val staging = store.newStagingDir()
        val data = open().use { readBackup(it, staging) }
        val temp = File(store.safetyCopy.path + ".tmp")
        temp.outputStream().use { writeBackup(it, current, photos) }
        data to (staging to temp)
    }) { result ->
        result.onSuccess { (data, files) ->
            val (staging, safety) = files
            // The safety copy is put in place first, so it exists whenever data has been replaced.
            if (safety.renameTo(store.safetyCopy) && store.replaceAll(data, staging)) {
                toast("Backup restored.")
                // A fresh start makes sure nothing old stays in memory.
                recreate()
            } else toast("Restore failed. Your data was not changed.")
        }.onFailure { toast("Could not restore: ${it.message ?: "the file cannot be read."} Nothing was changed.") }
    }
}

fun MainActivity.exportCsv(uri: Uri) {
    val text = diaryCsv(store.allEntries())
    background({ contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }) { result ->
        result.onSuccess { toast("Diary saved as CSV.") }.onFailure { toast("Could not save the file.") }
    }
}
