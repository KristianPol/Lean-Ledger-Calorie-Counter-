package local.caloriecounter

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// Self-update for the sideloaded APK: the newest GitHub release holds the APK. Plain functions, so they can be tested.

const val UPDATE_REPO = "KristianPol/Lean-Ledger-Calorie-Counter-"

data class Release(val tag: String, val url: String, val size: Long)

/** Version numbers in a tag like "v0.19" or "0.19.1", for comparing. */
private fun numbers(version: String) = Regex("""\d+""").findAll(version).map { it.value.toInt() }.toList()

/** True when [tag] is a higher version than [current]. Missing parts count as 0, so 0.2 equals 0.2.0. */
fun isNewer(tag: String, current: String): Boolean {
    val a = numbers(tag)
    val b = numbers(current)
    if (a.isEmpty()) return false
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

private fun trustedHost(url: String): Boolean {
    val u = runCatching { URL(url) }.getOrNull() ?: return false
    return u.protocol == "https" && (u.host == "github.com" || u.host.endsWith(".githubusercontent.com"))
}

/** The APK of a GitHub "latest release" answer. Null if there is none, or it is not served from GitHub over HTTPS. */
fun parseRelease(json: JSONObject): Release? {
    val tag = json.optString("tag_name").takeIf { it.isNotEmpty() } ?: return null
    val assets = json.optJSONArray("assets") ?: return null
    for (i in 0 until assets.length()) {
        val asset = assets.getJSONObject(i)
        val url = asset.optString("browser_download_url")
        if (asset.optString("name").endsWith(".apk", ignoreCase = true) && trustedHost(url)) {
            return Release(tag, url, asset.optLong("size"))
        }
    }
    return null
}

private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 10_000
    readTimeout = 30_000
    setRequestProperty("User-Agent", "LeanLedger-updater")
}

/** Blocking: never use on the main thread. Null when there is no release. */
fun latestRelease(): Release? {
    val c = open("https://api.github.com/repos/$UPDATE_REPO/releases/latest")
    c.setRequestProperty("Accept", "application/vnd.github+json")
    return try {
        if (c.responseCode == 404) null else parseRelease(JSONObject(c.inputStream.bufferedReader().use { it.readText() }))
    } finally {
        c.disconnect()
    }
}

/** Blocking. Downloads the APK into [target] and throws if it is not the size the release announced. */
fun downloadApk(release: Release, target: File) {
    target.parentFile!!.mkdirs()
    val c = open(release.url)
    try {
        require(c.responseCode == 200) { "Download failed (${c.responseCode})." }
        target.outputStream().use { out -> c.inputStream.use { it.copyTo(out) } }
    } finally {
        c.disconnect()
    }
    require(release.size <= 0 || target.length() == release.size) { "The download is incomplete." }
}
