package com.example.alicetv

import android.content.Context
import android.content.Intent
import android.app.SearchManager
import android.net.Uri

data class TvProvider(
    val packageName: String,
    val name: String,
    val urlTemplate: String? = null
)

object SearchProviders {

    // Шаблоны URL для известных приложений. Для остальных — null.
    private val KNOWN_TEMPLATES: Map<String, String> = mapOf(
        "ru.kinopoisk.tv" to "https://www.kinopoisk.ru/index.php?kp_query=%s",
        "ru.kinopoisk" to "https://www.kinopoisk.ru/index.php?kp_query=%s",
        "ru.ivi.client" to "https://www.ivi.ru/search/?q=%s",
        "ru.okko.tv" to "https://okko.tv/search/%s",
        "ru.rt.video.app.tv" to "https://wink.ru/search?query=%s",
        "com.google.android.youtube.tv" to "https://www.youtube.com/results?search_query=%s",
        "com.google.android.youtube" to "https://www.youtube.com/results?search_query=%s"
    )

    /** Возвращает все установленные приложения с иконкой в лаунчере (включая ТВ). */
    fun getInstalledProviders(context: Context): List<TvProvider> {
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

        return found.map { (pkg, label) ->
            TvProvider(pkg, label, KNOWN_TEMPLATES[pkg])
        }.sortedBy { it.name.lowercase() }
    }

    /** Пытается открыть поиск по запросу в указанном приложении. */
    fun openSearch(context: Context, provider: TvProvider, query: String): Boolean {
        val encoded = Uri.encode(query)

        // 1) Стандартный ACTION_SEARCH (поддерживается многими приложениями)
        try {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(provider.packageName)
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(searchIntent)
                return true
            }
        } catch (_: Exception) {}

        // 2) Deep link по известному шаблону
        val template = provider.urlTemplate
        if (template != null) {
            try {
                val url = template.format(encoded)
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(provider.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (viewIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(viewIntent)
                    return true
                }
            } catch (_: Exception) {}

            try {
                val url = template.format(encoded)
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(viewIntent)
                return true
            } catch (_: Exception) {}
        }

        // 3) Просто запускаем приложение (если поиск не поддерживается)
        try {
            val launch = context.packageManager.getLaunchIntentForPackage(provider.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true
            }
        } catch (_: Exception) {}

        return false
    }

    /** Поддерживает ли приложение поиск по названию (а не только запуск). */
    fun supportsSearch(provider: TvProvider): Boolean = provider.urlTemplate != null
}
