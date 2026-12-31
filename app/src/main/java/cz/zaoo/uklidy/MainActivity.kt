package cz.zaoo.uklidy

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : Activity() {

    companion object {
        const val APP_URL = "https://3dz.cz/uklidy/"
        const val APP_HOST = "3dz.cz"
        const val APP_PATH = "/uklidy"
        const val PICK_FILE = 41
    }

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        web.addJavascriptInterface(Bridge(), "UklidyAndroid")
        web.webViewClient = Klient()
        web.webChromeClient = Chrome()

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl(APP_URL)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() { super.onResume(); web.onResume() }
    override fun onPause() { web.onPause(); super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    private fun jeAppka(uri: Uri): Boolean =
        uri.scheme == "https" && uri.host == APP_HOST && (uri.path ?: "").startsWith(APP_PATH)

    private inner class Klient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (jeAppka(uri)) return false
            // cokoliv jiného (odkazy ven, tel:, mailto:) otevře telefon
            try { startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (e: Exception) {}
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) ukazBezInternetu()
        }
    }

    private fun ukazBezInternetu() {
        val html = """
            <!doctype html><html lang="cs"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              body{margin:0;font-family:sans-serif;background:#eef2f0;color:#17201d;display:flex;
                   align-items:center;justify-content:center;min-height:100vh;text-align:center;padding:24px;box-sizing:border-box}
              h1{font-size:24px;margin:0 0 10px} p{color:#56625d;font-size:16px;line-height:1.5;margin:0 0 22px}
              button{border:0;border-radius:14px;background:#0f766e;color:#fff;font-size:17px;font-weight:700;padding:15px 30px}
            </style></head><body><div>
              <h1>Nejde se připojit</h1>
              <p>Appku je potřeba poprvé otevřít s internetem.<br>Potom už funguje i bez něj.</p>
              <button onclick="location.href='$APP_URL'">Zkusit znovu</button>
            </div></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL(APP_URL, html, "text/html", "utf-8", APP_URL)
    }

    private inner class Chrome : WebChromeClient() {
        // výběr souboru pro „Načíst zálohu“
        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = callback
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            return try {
                startActivityForResult(Intent.createChooser(intent, "Vyber zálohu"), PICK_FILE)
                true
            } catch (e: Exception) {
                fileCallback = null
                false
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_FILE) {
            val uri = data?.data
            fileCallback?.onReceiveValue(if (resultCode == RESULT_OK && uri != null) arrayOf(uri) else null)
            fileCallback = null
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun bezpecneJmeno(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "soubor" }

    private fun sdilej(file: File, mime: String, text: String, titulek: String) {
        val uri = FileProvider.getUriForFile(this, "cz.zaoo.uklidy.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, titulek))
    }

    inner class Bridge {
        @JavascriptInterface
        fun deviceId(): String =
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "neznamy"

        @JavascriptInterface
        fun copy(text: String) {
            runOnUiThread {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Moje úklidy", text))
            }
        }

        // Uloží soubor do složky Stažené soubory (Download)
        @JavascriptInterface
        fun saveFile(name: String, mime: String, b64: String): String {
            return try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val jmeno = bezpecneJmeno(name)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, jmeno)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return "Telefon nedovolil soubor vytvořit."
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: return "Telefon nedovolil soubor zapsat."
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Uloženo do Stažených souborů: $jmeno", Toast.LENGTH_LONG).show()
                    }
                } else {
                    // starší Android: uložit k appce a nabídnout, kam ho dát
                    val dir = getExternalFilesDir(null) ?: filesDir
                    val f = File(dir, jmeno)
                    f.writeBytes(bytes)
                    runOnUiThread { sdilej(f, mime, "", "Uložit nebo poslat") }
                }
                "ok"
            } catch (e: Exception) {
                e.message ?: "neznámá chyba"
            }
        }

        // Pošle soubor přes WhatsApp, e-mail…
        @JavascriptInterface
        fun shareFile(name: String, mime: String, b64: String, text: String): String {
            return try {
                val dir = File(cacheDir, "sdilene").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, bezpecneJmeno(name))
                f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
                runOnUiThread { sdilej(f, mime, text, "Poslat fakturu") }
                "ok"
            } catch (e: Exception) {
                e.message ?: "neznámá chyba"
            }
        }
    }
}
