package com.example.alicetv

import android.net.Uri
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object MovieCatalogProvider {

    fun search(query: String): List<Movie> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urlStr = "https://itunes.apple.com/search?term=$encoded&media=movie&country=ru&lang=ru_ru&limit=12"
        val result = mutableListOf<Movie>()

        var conn: HttpURLConnection? = null
        try {
            val url = URL(urlStr)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.requestMethod = "GET"

            if (conn.responseCode !in 200..299) return emptyList()

            val reader = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8"))
            val sb = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                sb.append(line)
            }
            reader.close()

            val root = JSONObject(sb.toString())
            val results = root.optJSONArray("results") ?: return emptyList()

            for (i in 0 until results.length()) {
                val obj = results.getJSONObject(i)
                val title = obj.optString("trackName", "").trim()
                if (title.isEmpty()) continue

                val releaseDate = obj.optString("releaseDate", "")
                val year = if (releaseDate.length >= 4) releaseDate.substring(0, 4) else ""

                val genre = obj.optString("primaryGenreName", "")
                val price = obj.optString("trackPrice", "")
                val genreLine = buildString {
                    if (year.isNotEmpty()) append(year)
                    if (genre.isNotEmpty()) {
                        if (isNotEmpty()) append(" • ")
                        append(genre)
                    }
                    if (price.isNotEmpty() && price != "0" && price != "0.00") {
                        if (isNotEmpty()) append(" • ")
                        append("$price \$")
                    }
                }

                var poster = obj.optString("artworkUrl100", "")
                if (poster.isNotEmpty()) {
                    poster = poster.replace("100x100bb", "600x800bb")
                        .replace("100x100", "600x800")
                }

                result.add(Movie(title, year, genreLine, poster))
            }
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }

        return result
    }

    fun buildKinopoiskWebUrl(query: String): String {
        return "https://www.kinopoisk.ru/index.php?kp_query=${Uri.encode(query)}"
    }
}
