package com.example.alicetv

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri

object LocalApps {

    val KNOWN_SOURCES = listOf(
        AppSource("Кинопоиск", "ru.kinopoisk.tv", "KP",
            "https://www.kinopoisk.ru/index.php?kp_query=%s"),
        AppSource("Кинопоиск", "ru.kinopoisk", "KP",
            "https://www.kinopoisk.ru/index.php?kp_query=%s"),
        AppSource("ivi", "ru.ivi.client", "ivi",
            "https://www.ivi.ru/search/?q=%s"),
        AppSource("Okko", "ru.okko.tv", "OK",
            "https://okko.tv/search/%s"),
        AppSource("Wink", "ru.rt.video.app.tv", "W",
            "https://wink.ru/search?query=%s"),
        AppSource("YouTube", "com.google.android.youtube.tv", "YT",
            "https://www.youtube.com/results?search_query=%s"),
        AppSource("YouTube", "com.google.android.youtube", "YT",
            "https://www.youtube.com/results?search_query=%s"),
        AppSource("Браузер", "com.android.chrome", "WEB", null),
        AppSource("Браузер", "org.mozilla.tv.firefox", "WEB", null)
    )

    fun getInstalledSources(context: Context): List<AppSource> {
        val pm = context.packageManager
        val result = mutableListOf<AppSource>()
        val usedPackages = mutableSetOf<String>()

        for (src in KNOWN_SOURCES) {
            // Пропускаем источники без пакета (на случай если такие появятся)
            val pkg = src.packageName ?: continue

            if (usedPackages.contains(pkg)) continue
            val installed = try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
            if (installed) {
                result.add(src)
                usedPackages.add(pkg)
            }
        }

        // Если ни одно известное приложение не найдено, добавляем онлайн-поиск
        if (result.isEmpty()) {
            result.add(AppSource("Онлайн-поиск", null, "WEB", null))
        }
        return result
    }

    fun openMovieInSource(context: Context, source: AppSource, query: String): Boolean {
        val pkg = source.packageName

        // 1) Если пакет не задан — открываем онлайн-поиск в браузере
        if (pkg == null) {
            return try {
                val url = MovieCatalogProvider.buildKinopoiskWebUrl(query)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        val encoded = Uri.encode(query)

        // 2) ACTION_SEARCH внутри приложения
        try {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(pkg)
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(searchIntent)
                return true
            }
        } catch (_: Exception) {}

        // 3) Deep link по шаблону
        val template = source.urlTemplate
        if (template != null) {
            try {
                val url = template.format(encoded)
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (viewIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(viewIntent)
                    return true
                }
            } catch (_: Exception) {}
        }

        // 4) Просто запускаем приложение
        try {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true
            }
        } catch (_: Exception) {}

        return false
    }
}
