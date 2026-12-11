package uz.ai.englishtutor

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var webView: WebView
    private var tts: TextToSpeech? = null
    private var currentLocale: Locale = Locale.US
    private var speechRecognizer: SpeechRecognizer? = null
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private data class PendingFile(val filename: String, val content: String, val mimeType: String)
    private var pendingLegacySave: PendingFile? = null

    companion object {
        private const val MAX_EXPORT_CHARS = 5_000_000
        private const val ASSET_PREFIX = "file:///android_asset/"
    }

    private val requestMicPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchNativeSpeech()
        } else {
            notifyJsSpeechError("Mikrofon ruxsati berilmadi.")
        }
    }

    private val requestStoragePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingLegacySave
        pendingLegacySave = null
        if (granted && pending != null) {
            writeLegacyDownload(pending.filename, pending.content)
        } else if (pending != null) {
            Toast.makeText(this, "Faylni saqlash uchun xotira ruxsati kerak.", Toast.LENGTH_LONG).show()
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val results = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
        }

        webView.addJavascriptInterface(AndroidAppBridge(), "AndroidBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                if (url.startsWith(ASSET_PREFIX)) {
                    return false
                }
                if (url.startsWith("https://")) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {}
                }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                return try {
                    val acceptTypes = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() } ?: emptyList()
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = if (acceptTypes.any { it.startsWith("image/") }) "image/*" else "*/*"
                    }
                    val chooser = Intent.createChooser(intent, "Fayl yoki rasm tanlang")
                    fileChooserLauncher.launch(chooser)
                    true
                } catch (e: Exception) {
                    fileUploadCallback = null
                    false
                }
            }
        }

        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun sanitizeFilename(rawName: String): String {
        val base = File(rawName).name.trim()
        val cleaned = base.replace(Regex("[^a-zA-Z0-9._-]"), "_").trimStart('.')
        return cleaned.ifEmpty { "EnglishTutor_export.txt" }.take(100)
    }

    inner class AndroidAppBridge {
        @JavascriptInterface
        fun setAccent(langTag: String) {
            runOnUiThread {
                currentLocale = if (langTag == "en-GB") Locale.UK else Locale.US
                tts?.language = currentLocale
            }
        }

        @JavascriptInterface
        fun speak(text: String, rate: Float) {
            runOnUiThread {
                tts?.language = currentLocale
                tts?.setSpeechRate(rate.coerceIn(0.4f, 1.5f))
                tts?.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, "tutor_tts")
            }
        }

        @JavascriptInterface
        fun speakWithAccent(text: String, rate: Float, langTag: String) {
            runOnUiThread {
                val targetLocale = if (langTag == "en-GB") Locale.UK else Locale.US
                currentLocale = targetLocale
                tts?.language = targetLocale
                tts?.setSpeechRate(rate.coerceIn(0.4f, 1.5f))
                tts?.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, "tutor_tts")
            }
        }

        @JavascriptInterface
        fun startListening() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    launchNativeSpeech()
                } else {
                    requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        @JavascriptInterface
        fun saveFile(filename: String, content: String, mimeType: String) {
            runOnUiThread {
                if (content.length > MAX_EXPORT_CHARS) {
                    Toast.makeText(this@MainActivity, "Fayl hajmi juda katta (maks. 5 MB).", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val safeName = sanitizeFilename(filename)
                val safeMime = mimeType.substringBefore(";").trim().ifEmpty { "application/octet-stream" }
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, safeMime)
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(content.toByteArray(Charsets.UTF_8))
                            }
                        }
                        Toast.makeText(this@MainActivity, "Saqlandi (Downloads): $safeName", Toast.LENGTH_LONG).show()
                    } else {
                        if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            writeLegacyDownload(safeName, content)
                        } else {
                            pendingLegacySave = PendingFile(safeName, content, safeMime)
                            requestStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Fayl saqlashda xatolik: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun writeLegacyDownload(filename: String, content: String) {
        try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).canonicalFile
            if (!dir.exists()) dir.mkdirs()
            val safeName = sanitizeFilename(filename)
            val targetFile = File(dir, safeName).canonicalFile
            if (!targetFile.path.startsWith(dir.path + File.separator)) {
                Toast.makeText(this, "Xavfsizlik: noto'g'ri fayl yo'li.", Toast.LENGTH_LONG).show()
                return
            }
            targetFile.writeText(content, Charsets.UTF_8)
            Toast.makeText(this, "Saqlandi (Downloads): $safeName", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Fayl saqlashda xatolik: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun evalJsSafely(script: String) {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                webView.evaluateJavascript(script, null)
            }
        }
    }

    private fun launchNativeSpeech() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            notifyJsSpeechError("Qurilmada Google Speech xizmati topilmadi.")
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    notifyJsSpeechError("Ovoz aniqlanmadi (kod: $error). Qayta urinib ko'ring.")
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull() ?: ""
                    val escaped = JSONObject.quote(text)
                    evalJsSafely("window.onNativeSpeechResult($escaped)")
                }
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (currentLocale == Locale.UK) "en-GB" else "en-US")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    private fun notifyJsSpeechError(msg: String) {
        val escaped = JSONObject.quote(msg)
        evalJsSafely("window.onNativeSpeechError($escaped)")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = currentLocale
        }
    }

    override fun onPause() {
        tts?.stop()
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {}
        webView.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        webView.destroy()
        super.onDestroy()
    }
}
