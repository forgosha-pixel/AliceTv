package com.example.alicetv

import android.Manifest
import android.content.Context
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
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var btnVoice: MaterialButton
    private lateinit var tvHeard: TextView
    private lateinit var tvHint: TextView
    private lateinit var rvProviders: RecyclerView
    private lateinit var resultsContainer: LinearLayout

    private var model: Model? = null
    private var isModelReady = false

    private var installedProviders: List<TvProvider> = emptyList()
    private val selectedPackages = mutableSetOf<String>()

    private val handler = Handler(Looper.getMainLooper())
    private var isRecording = false
    private var audioRecord: AudioRecord? = null

    companion object {
        private const val TAG = "AliceTv"
        private const val SAMPLE_RATE = 16000
        private const val RECORD_MS = 6000L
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

        // Загружаем список установленных приложений
        installedProviders = SearchProviders.getInstalledProviders(this)

        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val saved = prefs.getStringSet("selected_packages", null)
        if (saved != null) {
            selectedPackages.addAll(saved)
            // Удаляем те, которых больше нет
            val installedPkgs = installedProviders.map { it.packageName }.toSet()
            selectedPackages.retainAll(installedPkgs)
        } else {
            // по умолчанию отмечаем приложения, поддерживающие поиск
            installedProviders.filter { SearchProviders.supportsSearch(it) }
                .forEach { selectedPackages.add(it.packageName) }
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
            installedProviders,
            selectedPackages
        ) {
            saveSelectedProviders()
        }
        rvProviders.adapter = adapter
    }

    private fun saveSelectedProviders() {
        getSharedPreferences("tv_prefs", MODE_PRIVATE).edit()
            .putStringSet("selected_packages", selectedPackages)
            .apply()
    }

    private fun initModel() {
        thread {
            try {
                val modelDir = File(filesDir, MODEL_FOLDER_NAME)
                if (!modelDir.exists() || modelDir.listFiles().isNullOrEmpty()) {
                    runOnUiThread { tvHint.text = "Копирование модели из APK..." }
                    copyModelFromAssets(modelDir)
                }
                runOnUiThread { tvHint.text = "Загрузка модели..." }
                model = Model(modelDir.absolutePath)
                isModelReady = true
                runOnUiThread { tvHint.text = "Готово! Нажмите ОК и скажите название фильма" }
            } catch (e: Exception) {
                Log.e(TAG, "Model init error", e)
                runOnUiThread { tvHint.text = "Ошибка загрузки модели: ${e.message}" }
            }
        }
    }

    private fun copyModelFromAssets(targetDir: File) {
        copyAssetFolder(MODEL_FOLDER_NAME, targetDir)
    }

    private fun copyAssetFolder(assetPath: String, targetDir: File) {
        val children = assets.list(assetPath)
        if (children == null || children.isEmpty()) {
            // Это файл
            targetDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(targetDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            targetDir.mkdirs()
            for (child in children) {
                copyAssetFolder("$assetPath/$child", File(targetDir, child))
            }
        }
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

        val thread = Thread {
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
        }
        thread.start()
    }

    private fun handleRecognizedText(text: String) {
        val normalized = text.lowercase().trim()

        // 1) Если это название приложения — запускаем его
        if (tryLaunchAppByVoice(normalized)) return

        // 2) Иначе показываем результаты поиска по выбранным приложениям
        showSearchResults(normalized)
    }

    private fun tryLaunchAppByVoice(voice: String): Boolean {
        for (p in installedProviders) {
            val label = p.name.lowercase()
            if (label.isNotEmpty() && (voice.contains(label) || label.contains(voice))) {
                val launch = packageManager.getLaunchIntentForPackage(p.packageName)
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

        val chosen = installedProviders.filter { selectedPackages.contains(it.packageName) }
        if (chosen.isEmpty()) {
            tvHint.text = "Отметьте галочками приложения в списке выше, где искать фильмы."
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
            val label = if (SearchProviders.supportsSearch(p)) p.name else "${p.name} (только откроет)"
            val btn = MaterialButton(this).apply {
                text = label
                textSize = 16f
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
