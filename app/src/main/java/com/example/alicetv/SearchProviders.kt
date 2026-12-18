
package com.example.alicetv

import android.content.Context
import android.content.Intent
import android.app.SearchManager
import android.net.Uri

data class TvProvider(
    val id: String,
    val name: String,
    val packageName: String,
    val urlTemplate: String
)

object SearchProviders {
    val ALL = listOf(
        TvProvider("kinopoisk", "Кинопоиск", "ru.kinopoisk.tv",
            "https://www.kinopoisk.ru/index.php?kp_query=%s"),
        TvProvider("ivi", "ivi", "ru.ivi.client",
            "https://www.ivi.ru/search/?q=%s"),
        TvProvider("okko", "Okko", "ru.okko.tv",
            "https://okko.tv/search/%s"),
        TvProvider("wink", "Wink", "ru.rt.video.app.tv",
            "https://wink.ru/search?query=%s"),
        TvProvider("youtube", "YouTube", "com.google.android.youtube.tv",
            "https://www.youtube.com/results?search_query=%s"),
        TvProvider("youtube_mobile", "YouTube (mobile)", "com.google.android.youtube",
            "https://www.youtube.com/results?search_query=%s")
    )

    fun isInstalled(context: Context, pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openSearch(context: Context, provider: TvProvider, query: String): Boolean {
        val encoded = Uri.encode(query)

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

        try {
            val url = provider.urlTemplate.format(encoded)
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
            val url = provider.urlTemplate.format(encoded)
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
            return true
        } catch (_: Exception) {}

        return false
    }
}
