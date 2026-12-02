package local.caloriecounter

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import java.io.File

private fun MainActivity.installedVersion() =
    packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

private fun MainActivity.installedCode() = packageManager.getPackageInfo(packageName, 0).longVersionCode

fun MainActivity.updateCard(box: LinearLayout) {
    box.addView(heading("App updates"))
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
