package fr.taskdiary

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var rec: SpeechRecognizer? = null
    private var wantVoice = false
    private var loaded = false

    private fun prefs() = getSharedPreferences("td", Context.MODE_PRIVATE)
    private fun js(code: String) = runOnUiThread { web.evaluateJavascript(code, null) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        Reminders.scheduleNext(this)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) { loaded = true; applyTheme(); fireVoice() }
        }
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun readIntent(i: Intent?) {
        if (i?.action == "fr.taskdiary.VOICE") wantVoice = true
    }

    private fun fireVoice() {
        if (wantVoice && loaded) {
            wantVoice = false
            js("window.startVoice && window.startVoice()")
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
        fireVoice()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme()
    }

    override fun onDestroy() {
        rec?.destroy()
        super.onDestroy()
    }

    private fun applyTheme() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        js("document.documentElement.setAttribute('data-theme','" + (if (dark) "dark" else "light") + "')")
    }

    inner class Bridge {
        @JavascriptInterface fun load(): String = prefs().getString("tasks", "[]") ?: "[]"

        @JavascriptInterface fun save(j: String) {
            prefs().edit().putString("tasks", j).apply()
            TodayWidget.refresh(this@MainActivity)
            WeekWidget.refresh(this@MainActivity)
            Reminders.scheduleNext(this@MainActivity)
        }

        @JavascriptInterface fun loadLists(): String = prefs().getString("lists", "[]") ?: "[]"
        @JavascriptInterface fun saveLists(j: String) { prefs().edit().putString("lists", j).apply() }

        @JavascriptInterface fun share(text: String) {
            runOnUiThread {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "text/plain"
                i.putExtra(Intent.EXTRA_SUBJECT, "Sauvegarde TaskDiary")
                i.putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(i, "Sauvegarder mes données"))
            }
        }

        @JavascriptInterface fun askNotif() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
                }
            }
        }

        @JavascriptInterface fun setKey(k: String) { prefs().edit().putString("key", k.trim()).apply() }
        @JavascriptInterface fun listen() { runOnUiThread { listenNow() } }
        @JavascriptInterface fun stopListen() { runOnUiThread { rec?.stopListening() } }
        @JavascriptInterface fun ask(id: Int, body: String) { Thread { callApi(id, body) }.start() }
    }

    private fun callApi(id: Int, body: String) {
        var ok = false
        var out = ""
        try {
            val key = prefs().getString("key", "") ?: ""
            if (key.isEmpty()) {
                out = "nokey"
            } else {
                val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 15000
                c.readTimeout = 60000
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.setRequestProperty("x-api-key", key)
                c.setRequestProperty("anthropic-version", "2023-06-01")
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                val txt = stream?.bufferedReader()?.readText() ?: ""
                if (code in 200..299) {
                    val arr = JSONObject(txt).getJSONArray("content")
                    val sb = StringBuilder()
                    for (i in 0 until arr.length()) {
                        val p = arr.getJSONObject(i)
                        if (p.optString("type") == "text") sb.append(p.getString("text"))
                    }
                    ok = true
                    out = sb.toString()
                } else {
                    out = if (code == 401) "clé API refusée (401), colle-la à nouveau" else "erreur $code"
                }
            }
        } catch (e: Exception) {
            out = "connexion impossible"
        }
        js("window.onAsk($id,$ok," + JSONObject.quote(out) + ")")
    }

    private fun listenNow() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("window.onVoiceEnd(99)"); return }
        rec?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onError(e: Int) { js("window.onVoiceEnd($e)") }
            override fun onResults(res: Bundle?) { push(res, true) }
            override fun onPartialResults(res: Bundle?) { push(res, false) }
            private fun push(res: Bundle?, fin: Boolean) {
                val t = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                if (t.isNotEmpty() || fin) js("window.onVoice(" + JSONObject.quote(t) + ",$fin)")
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        r.startListening(i)
        rec = r
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 1) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listenNow() else js("window.onVoiceEnd(9)")
    }
}
