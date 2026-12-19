package com.example.alicetv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var btnMic: MaterialButton
    private lateinit var etSearch: EditText
    private lateinit var btnSearch: MaterialButton
    private lateinit var btnSettings: MaterialButton
    private lateinit var tvStatus: TextView
    private lateinit var rvResults: RecyclerView

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var sources: List<AppSource> = emptyList()
    private val selectedPackages = mutableSetOf<String>()
    private var currentQuery: String = ""

    companion object {
        private const val REQ_SPEECH = 300
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnMic = findViewById(R.id.btnMic)
        etSearch = findViewById(R.id.etSearch)
        btnSearch = findViewById(R.id.btnSearch)
        btnSettings = findViewById(R.id.btnSettings)
        tvStatus = findViewById(R.id.tvStatus)
        rvResults = findViewById(R.id.rvResults)

        rvResults.layoutManager = LinearLayoutManager(this)

        loadSources()

        btnMic.setOnClickListener { startVoiceSearch() }
        btnSearch.setOnClickListener { performSearch(etSearch.text.toString()) }

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch(etSearch.text.toString())
                true
            } else false
        }

        btnSettings.setOnClickListener { showSourcesDialog() }

        btnMic.requestFocus()

        tvStatus.text = "Нажмите 🎤 и назовите фильм, или введите название"
    }

    private fun loadSources() {
        sources = LocalApps.getInstalledSources(this)
        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val saved = prefs.getStringSet("selected_packages", null)
        selectedPackages.clear()
        if (saved != null) {
            selectedPackages.addAll(saved)
        } else {
            sources.forEach {
                if (it.packageName != null) selectedPackages.add(it.packageName)
                else selectedPackages.add("ONLINE")
            }
        }
    }

    private fun showSourcesDialog() {
        val items = sources.map { it.name to (it.packageName ?: "ONLINE") }
        val names = items.map { it.first }.toTypedArray()
        val keys = items.map { it.second }
        val checked = keys.map { selectedPackages.contains(it) }.toBooleanArray()

        AlertDialog.Builder(this)
            .setTitle("Где искать фильмы")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                val key = keys[which]
                if (isChecked) selectedPackages.add(key) else selectedPackages.remove(key)
            }
            .setPositiveButton("Готово") { _, _ ->
                getSharedPreferences("tv_prefs", MODE_PRIVATE).edit()
                    .putStringSet("selected_packages", selectedPackages)
                    .apply()
                if (currentQuery.isNotEmpty()) performSearch(currentQuery)
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Назовите фильм")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Системный голосовой ввод не найден", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка голосового ввода: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == Activity.RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = results?.firstOrNull().orEmpty()
            if (text.isNotBlank()) {
                etSearch.setText(text)
                performSearch(text)
            } else {
                tvStatus.text = "Не расслышал, попробуйте снова"
            }
        }
    }

    private fun performSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            tvStatus.text = "Введите название фильма"
            return
        }
        currentQuery = query
        tvStatus.text = "Поиск «$query»..."
        rvResults.adapter = null

        executor.execute {
            val movies = MovieCatalogProvider.search(query)

            val rows = mutableListOf<SearchRow>()
            val activeSources = sources.filter { src ->
                val key = src.packageName ?: "ONLINE"
                selectedPackages.contains(key)
            }

            if (activeSources.isEmpty()) {
                mainHandler.post {
                    tvStatus.text = "Не выбрано ни одного источника. Нажмите ⚙"
                }
                return@execute
            }

            if (movies.isEmpty()) {
                // Если каталог не дал постеров, всё равно показываем кнопки поиска по источникам
                for (src in activeSources) {
                    rows.add(SearchRow.Header(src.name))
                    val fallbackMovie = Movie(query, "", "Поиск по названию", "")
                    rows.add(
                        SearchRow.Card(
                            sourceName = src.name,
                            sourceBadge = src.badge,
                            sourcePackage = src.packageName,
                            actionUrl = src.urlTemplate,
                            movie = fallbackMovie
                        )
                    )
                }
            } else {
                for (src in activeSources) {
                    rows.add(SearchRow.Header("${src.name} (${movies.size})"))
                    val limit = minOf(movies.size, 4)
                    for (i in 0 until limit) {
                        val m = movies[i]
                        rows.add(
                            SearchRow.Card(
                                sourceName = src.name,
                                sourceBadge = src.badge,
                                sourcePackage = src.packageName,
                                actionUrl = src.urlTemplate,
                                movie = m
                            )
                        )
                    }
                }
            }

            mainHandler.post {
                tvStatus.text = "Результаты по запросу «$query»"
                val adapter = MovieAdapter(rows) { card ->
                    val src = AppSource(
                        name = card.sourceName,
                        packageName = card.sourcePackage,
                        badge = card.sourceBadge,
                        urlTemplate = card.actionUrl
                    )
                    val queryForSource = if (card.movie.year.isNotEmpty())
                        "${card.movie.title} (${card.movie.year})"
                    else card.movie.title

                    val ok = LocalApps.openMovieInSource(this, src, queryForSource)
                    if (!ok) {
                        Toast.makeText(this, "Не удалось открыть ${card.sourceName}", Toast.LENGTH_SHORT).show()
                    }
                }
                rvResults.adapter = adapter
                if (rows.isNotEmpty()) {
                    rvResults.post { rvResults.requestFocus() }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == KeyEvent.KEYCODE_SEARCH) {
            startVoiceSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }
}
