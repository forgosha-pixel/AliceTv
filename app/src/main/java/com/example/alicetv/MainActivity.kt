
package com.example.alicetv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var btnVoice: MaterialButton
    private lateinit var tvHeard: TextView
    private lateinit var tvHint: TextView
    private lateinit var rvProviders: RecyclerView
    private lateinit var resultsContainer: LinearLayout

    private var model: Model? = null
    private var isModelReady = false

    private val selectedProviders = mutableSetOf<String>()
    private val installedMap = mutableMapOf<String, Boolean>()

    private val handler = Handler(Looper.getMainLooper())
    private var isRecording = false
    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null

    companion object {
        private const val TAG = "AliceTv"
        private const val SAMPLE_RATE = 16000
        private const val RECORD_MS = 6000L
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
        private const val MODEL_FOLDER_NAME = "vosk-model-small-ru-0.22"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnVoice = findViewById(R.id.btnVoice)
        tvHeard = findViewById(R.id.tvHeard)
        tvHint = findViewById(R.id.tvHint)
        rvProviders = findViewById(R.id.rvProviders)
        resultsContainer = findViewById(R.id.resultsContainer)

        rvProviders.layoutManager = LinearLayoutManager(this)

        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val saved = prefs.getStringSet("providers", null)
        if (saved != null) {
            selectedProviders.addAll(saved)
        } else {
            SearchProviders.ALL.forEach { p ->
                if (SearchProviders.isInstalled(this, p.packageName)) {
                    selectedProviders.add(p.id)
                }
            }
        }

        SearchProviders.ALL.forEach { p ->
            installedMap[p.id] = SearchProviders.isInstalled(this, p.packageName)
        }

        setupProvidersList()

        btnVoice.setOnClickListener { startVoiceSearch() }
        btnVoice.requestFocus()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 100)
        } else {
            initModel()
        }
    }

    private fun setupProvidersList() {
        val adapter = ProviderAdapter(
            this,
            SearchProviders.ALL,
            installedMap,
            selectedProviders
        ) {
            saveSelectedProviders()
        }
        rvProviders.adapter = adapter
    }

    private fun saveSelectedProviders() {
        getSharedPreferences("tv_prefs", MODE_PRIVATE).edit()
            .putStringSet("providers", selectedProviders)
            .apply()
    }

    private fun initModel() {
        thread {
            try {
                val modelDir = File(filesDir, MODEL_FOLDER_NAME)
                if (!modelDir.exists() || modelDir.listFiles().isNullOrEmpty()) {
                    runOnUiThread { tvHint.text = "Скачивание модели Vosk (45 МБ)..." }
                    downloadAndUnzipModel(modelDir)
                }
                runOnUiThread { tvHint.text = "Загрузка модели..." }
                model = Model(modelDir.absolutePath)
                isModelReady = true
                runOnUiThread { tvHint.text = "Готово! Нажмите ОК и скажите название фильма" }
            } catch (e: Exception) {
                Log.e(TAG, "Model init error", e)
                runOnUiThread { tvHint.text = "Ошибка загрузки модели" }
            }
        }
    }

    private fun downloadAndUnzipModel(targetDir: File) {
        val zipFile = File(filesDir, "model.zip")
        val url = URL(MODEL_URL)
        val connection = url.openConnection() as HttpURLConnection
        connection.connect()
        val input = connection.inputStream
        val output = FileOutputStream(zipFile)
        input.copyTo(output)
        output.close()
        input.close()

        val zipInputStream = ZipInputStream(FileInputStream(zipFile))
        var entry = zipInputStream.nextEntry
        val buffer = ByteArray(8192)
        while (entry != null) {
            val fileName = entry.name
            if (!entry.isDirectory && fileName.contains("/")) {
                val newFileName = fileName.substringAfter("/")
                if (newFileName.isNotEmpty()) {
                    val newFile = File(targetDir, newFileName)
                    newFile.parentFile?.mkdirs()
                    val fileOutput = FileOutputStream(newFile)
                    var len: Int
                    while (zipInputStream.read(buffer).also { len = it } > 0) {
                        fileOutput.write(buffer, 0, len)
                    }
                    fileOutput.close()
                }
            }
            zipInputStream.closeEntry()
            entry = zipInputStream.nextEntry
        }
        zipInputStream.close()
        zipFile.delete()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOICE_ASSIST ||
            keyCode == KeyEvent.KEYCODE_SEARCH ||
            keyCode == KeyEvent.KEYCODE_MENU) {
            if (!isRecording) {
                startVoiceSearch()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun startVoiceSearch() {
        if (isRecording) return
        if (!isModelReady || model == null) {
            Toast.makeText(this, "Модель ещё загружается...", Toast.LENGTH_SHORT).show()
            return
        }

        isRecording = true
        tvHeard.text = "Слушаю..."
        resultsContainer.removeAllViews()
        btnVoice.isEnabled = false

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = maxOf(minBuf * 2, 8192)

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        audioRecord = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufSize)
            .build()

        val rec = Recognizer(model, SAMPLE_RATE.toFloat())
        audioRecord?.startRecording()

        recordingThread = Thread {
            val buffer = ByteArray(bufSize)
            val startTime = System.currentTimeMillis()
            var finalText = ""
            var partialText = ""

            while (System.currentTimeMillis() - startTime < RECORD_MS && isRecording) {
                val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                if (read > 0) {
                    try {
                        val isFinal = rec.acceptWaveForm(buffer, read)
                        val jsonText = if (isFinal) rec.result else rec.partialResult
                        val obj = JSONObject(jsonText)
                        val text = if (isFinal) obj.optString("text", "") else obj.optString("partial", "")
                        if (text.isNotEmpty()) {
                            partialText = text
                            runOnUiThread { tvHeard.text = "Слышу: $text" }
                        }
                        if (isFinal && obj.optString("text", "").isNotEmpty()) {
                            finalText = obj.optString("text", "")
                            break
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "rec error", e)
                    }
                }
            }

            try {
                audioRecord?.stop()
                audioRecord?.release()
            } catch (_: Exception) {}
            audioRecord = null
            isRecording = false

            val result = finalText.ifEmpty { partialText }.trim()
            runOnUiThread {
                btnVoice.isEnabled = true
                if (result.isEmpty()) {
                    tvHeard.text = "Не расслышал"
                } else {
                    tvHeard.text = "Вы сказали: $result"
                    handleRecognizedText(result)
                }
            }
        }.apply { start() }
    }

    private fun handleRecognizedText(text: String) {
        val normalized = text.lowercase().trim()

        val appLaunch = tryLaunchAppByVoice(normalized)
        if (appLaunch) return

        showSearchResults(normalized)
    }

    private fun tryLaunchAppByVoice(voice: String): Boolean {
        val mainIntent = Intent(Intent.ACTION_MAIN, null)
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(mainIntent, 0)
        for (info in apps) {
            val label = info.loadLabel(packageManager).toString().lowercase()
            if (label.isNotEmpty() && (voice.contains(label) || label.contains(voice))) {
                val pkg = info.activityInfo.packageName
                if (pkg == packageName) continue
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    return true
                }
            }
        }
        return false
    }

    private fun showSearchResults(query: String) {
        resultsContainer.removeAllViews()

        val chosen = SearchProviders.ALL.filter { selectedProviders.contains(it.id) && installedMap[it.id] == true }
        if (chosen.isEmpty()) {
            tvHint.text = "Не выбрано ни одного установленного приложения для поиска. Отметьте их в списке выше."
            return
        }

        val title = TextView(this).apply {
            text = "Искать «$query» в:"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 18f
            setPadding(0, 8, 24, 8)
        }
        resultsContainer.addView(title)

        for (p in chosen) {
            val btn = MaterialButton(this).apply {
                text = p.name
                textSize = 18f
                setTextColor(0xFF04101E.toInt())
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF38BDF8.toInt())
                cornerRadius = 16
                setOnClickListener {
                    val ok = SearchProviders.openSearch(this@MainActivity, p, query)
                    if (!ok) {
                        Toast.makeText(this@MainActivity, "Не удалось открыть ${p.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            resultsContainer.addView(btn)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            initModel()
        } else {
            Toast.makeText(this, "Нужно разрешение на микрофон", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRecording = false
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {}
        try { model?.close() } catch (_: Exception) {}
        model = null
    }
}
