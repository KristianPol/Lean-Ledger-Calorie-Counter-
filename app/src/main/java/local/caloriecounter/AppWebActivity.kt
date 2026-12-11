package local.caloriecounter

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * The installed app: the LeanLedger UI, bundled in the APK and served from an in-app https origin
 * so the browser APIs it relies on (modules, IndexedDB) work offline with no server.
 */
class AppWebActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermission: PermissionRequest? = null
    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        fileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        fileCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(state)
        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0F1115"))
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host != HOST) return null
                val path = url.path.orEmpty().trimStart('/').ifEmpty { "www/index.html" }
                return try {
                    WebResourceResponse(mime(path), null, assets.open(path))
                } catch (e: IOException) {
                    WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == HOST) return false
                // Anything outside the app (a policy link, an update) opens in the browser.
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
                return true
            }
        }
        setContentView(web)
        web.addJavascriptInterface(FileBridge(), "LeanLedgerAndroid")
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = params.acceptTypes.firstOrNull()?.takeIf { it.isNotBlank() } ?: "*/*"
                }
                return runCatching { pickFile.launch(intent); true }.getOrDefault(false)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                // The barcode scanner is user-initiated; grant it once the app holds the camera permission.
                if (checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    runCatching { request.grant(request.resources) }
                } else {
                    pendingPermission = request
                    requestPermissions(arrayOf(android.Manifest.permission.CAMERA), CAMERA_REQUEST)
                }
            }
        }
        web.loadUrl("https://$HOST/www/index.html")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // A sheet closes first; the day view or a tab is not a browser history entry.
                web.evaluateJavascript("(function(){var s=document.querySelector('.scrim'); if(s){s.dispatchEvent(new MouseEvent('click',{bubbles:true})); return 'closed';} return 'none';})()") { result ->
                    if (result == null || !result.contains("closed")) finish()
                }
            }
        })
    }

    /** Saves a backup, CSV or markdown export to Downloads/LeanLedger, since a WebView cannot download blobs. */
    inner class FileBridge {
        @JavascriptInterface
        fun saveFile(base64: String, name: String, mime: String) {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LeanLedger")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("No Downloads entry")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("No stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                runOnUiThread { Toast.makeText(this@AppWebActivity, "Saved to Downloads/LeanLedger", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@AppWebActivity, "Could not save the file", Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CAMERA_REQUEST) return
        val request = pendingPermission ?: return
        pendingPermission = null
        if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) runCatching { request.grant(request.resources) }
        else runCatching { request.deny() }
    }

    private fun mime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {        "html" -> "text/html"
        "js" -> "text/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "webmanifest" -> "application/manifest+json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "md" -> "text/markdown"
        "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }

    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val CAMERA_REQUEST = 42
    }
}
