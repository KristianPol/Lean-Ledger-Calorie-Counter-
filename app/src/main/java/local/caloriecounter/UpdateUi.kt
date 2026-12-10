package local.caloriecounter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File
import kotlin.math.abs

private fun MainActivity.installedVersion() =
    packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

private fun MainActivity.installedCode() = packageManager.getPackageInfo(packageName, 0).longVersionCode

// Device-only settings, kept apart from the data so that backups never carry them.
private fun MainActivity.updatePrefs() = getSharedPreferences("update", Context.MODE_PRIVATE)

/** The newer release found by the last check, or null. */
private fun MainActivity.foundRelease(): Release? {
    val p = updatePrefs()
    val tag = p.getString("tag", null) ?: return null
    if (!p.getBoolean("auto", true) || !isNewer(tag, installedVersion())) return null
    return Release(tag, p.getString("url", null) ?: return null, p.getLong("size", 0))
}

private var checking = false
private const val HOUR_MS = 60 * 60 * 1000L

/** Asks GitHub for a newer release, at most once an hour, unless switched off. [found] runs when there is one. */
fun MainActivity.autoCheckForUpdate(found: () -> Unit) {
    val p = updatePrefs()
    val now = System.currentTimeMillis()
    // A new key: "checked" held a date string in older versions. abs() so a clock set back cannot block checks.
    if (checking || !p.getBoolean("auto", true) || abs(now - p.getLong("checkedAt", 0)) < HOUR_MS) return
    checking = true
    // Saved before asking, so a failed or rate-limited check also waits an hour.
    p.edit().putLong("checkedAt", now).apply()
    background({ latestRelease() }) { result ->
        checking = false
        result.onSuccess { release ->
            p.edit().putString("tag", release?.tag)
                .putString("url", release?.url).putLong("size", release?.size ?: 0).apply()
            if (foundRelease() != null) found()
        }
    }
}

/** A card for Home when an update is waiting. Null when there is none. */
fun MainActivity.updateBanner(): ((LinearLayout) -> Unit)? {
    val release = foundRelease() ?: return null
    return { box ->
        box.addView(heading("Update available"))
        val status = muted("Version ${release.tag.removePrefix("v")} is ready to download.")
        box.addView(status, spaced(top = R.dimen.space_xs))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(actions, spaced(top = R.dimen.space_s))
        actions.addView(button("Download and install") { install(release, status, actions) })
    }
}

fun MainActivity.updateCard(box: LinearLayout, showHeading: Boolean = true) {
    if (showHeading) box.addView(heading("App updates"))
    box.addView(muted("Installed version: ${installedVersion()}"), spaced(top = R.dimen.space_xs))
    val status: TextView = muted("Checks GitHub for a newer version. Nothing about you is sent.")
    box.addView(status, spaced(top = R.dimen.space_s))
    val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    box.addView(actions, spaced(top = R.dimen.space_s))

    fun offer(release: Release) {
        actions.removeAllViews()
        status.text = "Version ${release.tag.removePrefix("v")} is available" +
            if (release.size > 0) " (${release.size / 1_000_000} MB)." else "."
        actions.addView(button("Download and install") { install(release, status, actions) })
    }

    fun check() {
        actions.removeAllViews()
        status.text = "Checking…"
        background({ latestRelease() }) { result ->
            result.onSuccess { release ->
                if (release != null && isNewer(release.tag, installedVersion())) offer(release)
                else status.text = "You have the latest version."
            }.onFailure { status.text = "Could not check. Is the phone online?" }
            if (actions.childCount == 0) actions.addView(outlined("Check again") { check() })
        }
    }
    actions.addView(button("Check for updates") { check() })
    box.addView(MaterialSwitch(this).apply {
        text = "Check automatically every hour"
        isChecked = updatePrefs().getBoolean("auto", true)
        setOnCheckedChangeListener { _, on -> updatePrefs().edit().putBoolean("auto", on).apply() }
    }, spaced(top = R.dimen.space_s))
    box.addView(link("What's new") {
        startActivity(Intent(this, LegalActivity::class.java).putExtra(LegalActivity.FILE, LegalActivity.CHANGELOG))
    }, spaced())
}

private fun MainActivity.install(release: Release, status: TextView, actions: LinearLayout) {
    // Android asks once per app before it lets it install packages.
    if (!packageManager.canRequestPackageInstalls()) {
        toast("Allow LeanLedger to install apps, then come back and tap again.")
        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        return
    }
    val file = File(cacheDir, "update/LeanLedger.apk")
    actions.removeAllViews()
    status.text = "Downloading…"
    background({
        downloadApk(release, file)
        // Only an update of this app is handed to the installer. Android also checks the signing key.
        val info = packageManager.getPackageArchiveInfo(file.path, 0)
        require(info != null && info.packageName == packageName && info.longVersionCode > installedCode()) {
            "The downloaded file is not a newer version of this app."
        }
    }) { result ->
        result.onSuccess {
            status.text = "Opening the installer…"
            val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
            startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            file.delete()
            status.text = it.message ?: "The update failed."
            actions.addView(button("Try again") { install(release, status, actions) })
        }
    }
}
