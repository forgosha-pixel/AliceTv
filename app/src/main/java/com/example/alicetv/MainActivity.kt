package com.example.alicetv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var btnVoice: MaterialButton
    private lateinit var tvHeard: TextView
    private lateinit var tvHint: TextView
    private lateinit var rvProviders: RecyclerView
    private lateinit var resultsContainer: LinearLayout

    private var installedProviders: List<TvProvider> = emptyList()
    private val selectedPackages = mutableSetOf<String>()

    companion object {
        private const val REQ_SPEECH = 200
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

        installedProviders = SearchProviders.getInstalledProviders(this)

        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val saved = prefs.getStringSet("selected_packages", null)
        if (saved != null) {
            selectedPackages.addAll(saved)
            val installedPkgs = installedProviders.map { it.packageName }.toSet()
            selectedPackages.retainAll(installedPkgs)
        } else {
            installedProviders.filter { SearchProviders.supportsSearch(it) }
                .forEach { selectedPackages.add(it.packageName) }
        }

        setupProvidersList()

        btnVoice.setOnClickListener { startVoiceSearch() }
        btnVoice.requestFocus()

        if (installedProviders.isEmpty()) {
            tvHint.text = "Установленные приложения не найдены"
        }
    }

    private fun setupProvidersList() {
        val adapter = ProviderAdapter(this, installedProviders, selectedPackages) {
            saveSelectedProviders()
        }
        rvProviders.adapter = adapter
    }

    private fun saveSelectedProviders() {
        getSharedPreferences("tv_prefs", MODE_PRIVATE).edit()
            .putStringSet("selected_packages", selectedPackages).apply()
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Назовите фильм или приложение")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "На этом ТВ не найден системный распознаватель речи",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка запуска голосового ввода: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == Activity.RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = results?.firstOrNull()
            if (!text.isNullOrBlank()) {
                tvHeard.text = "Вы сказали: $text"
                handleRecognizedText(text)
            } else {
                tvHeard.text = "Не расслышал"
            }
        }
    }

    private fun handleRecognizedText(text: String) {
        val normalized = text.lowercase().trim()
        if (tryLaunchAppByVoice(normalized)) return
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
            btnVoice.requestFocus()
            return
        }

        var firstButton: MaterialButton? = null

        for (p in chosen) {
            val label = if (SearchProviders.supportsSearch(p)) p.name else "${p.name} (откроет)"
            val btn = MaterialButton(this).apply {
                text = "$label: «$query»"
                textSize = 16f
                setTextColor(ContextCompat.getColorStateList(context, R.color.btn_text))
                backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_tint)
                strokeColor = ContextCompat.getColorStateList(context, R.color.stroke_color)
                strokeWidth = 2
                cornerRadius = 16
                isFocusable = true
                isFocusableInTouchMode = true
                setOnClickListener {
                    val ok = SearchProviders.openSearch(this@MainActivity, p, query)
                    if (!ok) {
                        Toast.makeText(
                            this@MainActivity,
                            "Не удалось открыть ${p.name}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            resultsContainer.addView(btn)
            if (firstButton == null) firstButton = btn
        }

        firstButton?.requestFocus()
    }
}
