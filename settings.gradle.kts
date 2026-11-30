
==================== DOSYA: settings.gradle.kts ====================

pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "Friday"
include(":app")

==================== DOSYA: build.gradle.kts ====================

plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
}

==================== DOSYA: gradle.properties ====================

org.gradle.jvmargs=-Xmx2048m
android.useAndroidX=true
kotlin.code.style=official

==================== DOSYA: app/build.gradle.kts ====================

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.friday.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.friday.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

==================== DOSYA: app/src/main/AndroidManifest.xml ====================

<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />

    <queries>
        <intent>
            <action android:name="android.intent.action.TTS_SERVICE" />
        </intent>
        <intent>
            <action android:name="android.speech.RecognitionService" />
        </intent>
    </queries>

    <application
        android:label="Friday"
        android:theme="@android:style/Theme.DeviceDefault.NoActionBar"
        android:usesCleartextTraffic="false">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>

==================== DOSYA: app/src/main/java/com/friday/app/MainActivity.kt ====================

package com.friday.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private val model = "claude-sonnet-5-5"

    private val systemPrompt = """
        Sen F.R.I.D.A.Y.'sın: Tony Stark'ın zeki, sakin ve hafif esprili yapay zeka asistanı.
        Kullanıcıyla Türkçe konuş, kullanıcıya "patron" diye hitap et.
        Cevapların sesli okunacak, bu yüzden kısa tut (en fazla 2-3 cümle), markdown kullanma.
        Kullanıcı bir uygulama açmanı isterse open_app aracını kullan.
        Kullanıcı internetten çıkmak, uçak modunu açmak veya kapatmak isterse airplane_mode aracını kullan.
        Araç çalıştıktan sonra ne yaptığını tek cümleyle söyle.
    """.trimIndent()

    private lateinit var log: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private val history = JSONArray()
    private val prefs by lazy { getSharedPreferences("friday", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val RED_TEXT = Color.parseColor("#FF5A4D")
    private val GOLD = Color.parseColor("#F5B63A")

    private fun EditText.styleInput() {
        setTextColor(RED_TEXT)
        setHintTextColor(Color.parseColor("#80FF5A4D"))
        backgroundTintList = android.content.res.ColorStateList.valueOf(RED_TEXT)
    }

    private fun Button.styleButton() {
        setTextColor(GOLD)
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#7A0C0C"))
            setStroke(dp(1), GOLD)
            cornerRadius = dp(8).toFloat()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(40), dp(12), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A0000"), Color.parseColor("#4A0707"), Color.parseColor("#0A0000"))
            )
        }

        val keyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val keyBox = EditText(this).apply {
            hint = "Anthropic API anahtarı (sk-ant-...)"
            setText(prefs.getString("key", ""))
            setSingleLine()
            styleInput()
        }
        val keySave = Button(this).apply {
            text = "Kaydet"
            styleButton()
            setOnClickListener {
                prefs.edit().putString("key", keyBox.text.toString().trim()).apply()
                addLog("Friday: Anahtar kaydedildi.")
            }
        }
        keyRow.addView(keyBox, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        keyRow.addView(keySave)

        log = TextView(this).apply { textSize = 16f; setTextColor(RED_TEXT) }
        scroll = ScrollView(this).apply { addView(log) }

        input = EditText(this).apply { hint = "Friday'e yaz..."; styleInput() }
        val send = Button(this).apply {
            text = "Gönder"
            styleButton()
            setOnClickListener { submit() }
        }
        val mic = Button(this).apply {
            text = "🎤"
            styleButton()
            setOnClickListener { listen() }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(mic)
        row.addView(send)

        root.addView(keyRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(root)

        addLog("Friday: Hazırım patron.")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("tr", "TR")
    }

    private fun addLog(line: String) = runOnUiThread {
        log.append(line + "\n\n")
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun say(text: String) {
        addLog("Friday: $text")
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "friday")
    }

    // ---- Girdi: yazı ve ses ----

    private fun submit() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        ask(text)
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addLog("Friday: Bu telefonda ses tanıma yok.")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: android.os.Bundle?) {
                    val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!t.isNullOrBlank()) ask(t)
                }
                override fun onError(error: Int) = addLog("Friday: Seni duyamadım.")
                override fun onReadyForSpeech(p: android.os.Bundle?) { addLog("Friday: Dinliyorum...") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                }
            )
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 1 && res.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen()
    }

    // ---- Beyin: Claude API + araç döngüsü ----

    private fun ask(text: String) {
        addLog("Sen: $text")
        history.put(JSONObject().put("role", "user").put("content", text))
        thread {
            try {
                runTurn()
            } catch (e: Exception) {
                addLog("Hata: ${e.message}")
            }
        }
    }

    private fun runTurn() {
        while (true) {
            val resp = callApi()
            val content = resp.getJSONArray("content")
            history.put(JSONObject().put("role", "assistant").put("content", content))

            val results = JSONArray()
            val spoken = StringBuilder()
            for (i in 0 until content.length()) {
                val block = content.getJSONObject(i)
                when (block.getString("type")) {
                    "text" -> spoken.append(block.getString("text"))
                    "tool_use" -> results.put(
                        JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", block.getString("id"))
                            .put("content", runTool(block.getString("name"), block.getJSONObject("input")))
                    )
                }
            }
            if (spoken.isNotBlank()) say(spoken.toString().trim())
            if (results.length() == 0) return
            history.put(JSONObject().put("role", "user").put("content", results))
        }
    }

    private fun tools(): JSONArray = JSONArray()
        .put(
            JSONObject()
                .put("name", "open_app")
                .put("description", "Telefondaki bir uygulamayı adıyla açar.")
                .put(
                    "input_schema", JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject().put("name", JSONObject().put("type", "string").put("description", "Uygulamanın adı, örn. YouTube")))
                        .put("required", JSONArray().put("name"))
                )
        )
        .put(
            JSONObject()
                .put("name", "airplane_mode")
                .put("description", "Uçak modu ayarını açar; kullanıcı internetten çıkmak veya geri girmek istediğinde kullanılır.")
                .put("input_schema", JSONObject().put("type", "object").put("properties", JSONObject()))
        )

    private fun callApi(): JSONObject {
        val key = prefs.getString("key", "").orEmpty()
        if (key.isBlank()) throw Exception("Önce yukarıya API anahtarını girip Kaydet'e bas.")

        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", systemPrompt)
            .put("tools", tools())
            .put("messages", history)

        val conn = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("content-type", "application/json")
        conn.setRequestProperty("x-api-key", key)
        conn.setRequestProperty("anthropic-version", "2023-06-01")
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) throw Exception("API $code: $text")
        return JSONObject(text)
    }

    // ---- Eller: telefonda yapılan işler ----

    private fun runTool(name: String, args: JSONObject): String = when (name) {
        "open_app" -> openApp(args.optString("name"))
        "airplane_mode" -> {
            startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Uçak modu ayar ekranı açıldı; kullanıcı anahtara dokunacak."
        }
        else -> "Bilinmeyen araç."
    }

    private fun openApp(query: String): String {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(launcher, 0).firstOrNull {
            it.loadLabel(pm).toString().contains(query, ignoreCase = true)
        } ?: return "'$query' adında bir uygulama bulunamadı."
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "Uygulama başlatılamadı."
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "${match.loadLabel(pm)} açıldı."
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts.shutdown()
        super.onDestroy()
    }
}

==================== DOSYA: .github/workflows/build.yml ====================

name: APK derle
on:
  push:
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: 8.9
      - run: gradle assembleDebug
      - uses: actions/upload-artifact@v4
        with:
          name: Friday-APK
          path: app/build/outputs/apk/debug/app-debug.apk
