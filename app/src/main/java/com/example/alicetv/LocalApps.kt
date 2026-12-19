package com.example.alicetv

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri

object LocalApps {

    private val KNOWN_TEMPLATES: Map<String, String> = mapOf(
        "ru.kinopoisk.tv" to "https://www.kinopoisk.ru/index.php?kp_query=%s",
        "ru.kinopoisk" to "https://www.kinopoisk.ru/index.php?kp_query=%s",
        "ru.ivi.client" to "https://www.ivi.ru/search/?q=%s",
        "ru.okko.tv" to "https://okko.tv/search/%s",
        "ru.rt.video.app.tv" to "https://wink.ru/search?query=%s",
        "com.google.android.youtube.tv" to "https://www.youtube.com/results?search_query=%s",
        "com.google.android.youtube" to "https://www.youtube.com/results?search_query=%s"
    )

    private fun isStreaming(pkg: String?): Boolean {
        if (pkg == null) return false
        val l = pkg.lowercase()
        return l.contains("kinopoisk") || l.contains("ivi") || l.contains("okko") ||
                l.contains("wink") || l.contains("youtube") || l.contains("kion") ||
                l.contains("premier") || l.contains("start") || l.contains("lampa") ||
                l.contains("forkplayer") || l.contains("num")
    }

    fun getInstalledSources(context: Context): List<AppSource> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, String>() // package -> label

        val intents = listOf(
            Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        )
        for (q in intents) {
            val list = pm.queryIntentActivities(q, 0)
            for (info in list) {
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName) continue
                val label = info.loadLabel(pm).toString()
                if (!found.containsKey(pkg)) found[pkg] = label
            }
        }

        val sources = found.map { (pkg, label) ->
            val template = KNOWN_TEMPLATES[pkg]
            val badge = when {
                pkg.contains("kinopoisk") -> "KP"
                pkg.contains("ivi") -> "ivi"
                pkg.contains("okko") -> "OK"
                pkg.contains("wink") -> "W"
                pkg.contains("youtube") -> "YT"
                else -> label.take(3).uppercase()
            }
            AppSource(label, pkg, badge, template)
        }.sortedWith(
            compareBy({ !isStreaming(it.packageName) }, { it.name.lowercase() })
        ).toMutableList()

        // Добавляем онлайн-поиск через браузер (Кинопоиск)
        sources.add(AppSource("Онлайн-поиск (Кинопоиск)", null, "WEB", null))
        return sources
    }

    fun openMovieInSource(context: Context, source: AppSource, movie: Movie): Boolean {
        val pkg = source.packageName
        val title = movie.title
        val encodedTitle = Uri.encode(title)
        val fullQuery = if (movie.year.isNotEmpty()) "$title ${movie.year}" else title
        val encodedFull = Uri.encode(fullQuery)
        val kpId = movie.kinopoiskId

        // 0) Онлайн-поиск в браузере
        if (pkg == null) {
            return try {
                val url = MovieCatalogProvider.buildKinopoiskWebUrl(fullQuery)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        // 1) Специальные схемы для известных приложений
        val candidateIntents = mutableListOf<Intent>()

        when {
            pkg.contains("kinopoisk") -> {
                if (!kpId.isNullOrEmpty()) {
                    candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("kinopoisk://film/$kpId")))
                    candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("kinopoisk://series/$kpId")))
                    candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kinopoisk.ru/film/$kpId/")))
                }
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("kinopoisk://search?query=$encodedTitle")))
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kinopoisk.ru/index.php?kp_query=$encodedTitle")))
            }
            pkg.contains("youtube") -> {
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=$encodedTitle")))
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encodedTitle")))
            }
            pkg.contains("ivi") -> {
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("ivi://search/?q=$encodedTitle")))
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.ivi.ru/search/?q=$encodedTitle")))
            }
            pkg.contains("okko") -> {
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("okko://search?query=$encodedTitle")))
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://okko.tv/search/$encodedTitle")))
            }
            pkg.contains("wink") -> {
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("wink://search?query=$encodedTitle")))
                candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse("https://wink.ru/search?query=$encodedTitle")))
            }
        }

        // Для всех приложений пробуем ACTION_SEARCH
        candidateIntents.add(
            Intent(Intent.ACTION_SEARCH).apply {
                putExtra(SearchManager.QUERY, title)
            }
        )

        // Пробуем deep link из шаблона (если есть)
        source.urlTemplate?.let { template ->
            val url = template.format(encodedTitle)
            candidateIntents.add(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }

        // Пробуем открыть веб-поиск Кинопоиска через это же приложение (если оно перехватывает)
        candidateIntents.add(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kinopoisk.ru/index.php?kp_query=$encodedTitle"))
        )

        for (intent in candidateIntents) {
            try {
                intent.setPackage(pkg)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {
            }
        }

        // Если ничего не сработало — просто открываем приложение
        try {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true
            }
        } catch (_: Exception) {
        }

        return false
    }
}
