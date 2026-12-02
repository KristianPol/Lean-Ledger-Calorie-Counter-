package local.caloriecounter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun comparesVersions() {
        assertTrue(isNewer("v0.19", "0.18"))
        assertTrue(isNewer("0.20", "0.19"))
        assertTrue(isNewer("v1.0", "0.99"))
        assertTrue(isNewer("0.18.1", "0.18"))
        assertFalse(isNewer("v0.18", "0.18"))
        assertFalse(isNewer("0.2.0", "0.2"))
        assertFalse(isNewer("v0.17", "0.18"))
        assertFalse(isNewer("latest", "0.18"))
    }

    private fun release(url: String, name: String = "LeanLedger.apk") = JSONObject(
        """{"tag_name":"v0.19","assets":[{"name":"notes.txt","browser_download_url":"https://github.com/x/notes.txt"},
            {"name":"$name","size":1234,"browser_download_url":"$url"}]}""",
    )

    @Test fun readsTheApkAsset() {
        val r = parseRelease(release("https://github.com/o/r/releases/download/v0.19/LeanLedger.apk"))!!
        assertEquals(Release("v0.19", "https://github.com/o/r/releases/download/v0.19/LeanLedger.apk", 1234), r)
        assertNull(parseRelease(JSONObject("""{"tag_name":"v1","assets":[]}""")))
        assertNull(parseRelease(JSONObject("""{"message":"Not Found"}""")))
        assertNull(parseRelease(release("https://github.com/o/r/a.apk", name = "app.zip")))
    }

    @Test fun refusesOtherHostsAndPlainHttp() {
        assertNull(parseRelease(release("http://github.com/o/r/LeanLedger.apk")))
        assertNull(parseRelease(release("https://evil.example.com/LeanLedger.apk")))
        assertNull(parseRelease(release("https://github.com.evil.example/LeanLedger.apk")))
        assertTrue(parseRelease(release("https://objects.githubusercontent.com/x/LeanLedger.apk")) != null)
    }
}
