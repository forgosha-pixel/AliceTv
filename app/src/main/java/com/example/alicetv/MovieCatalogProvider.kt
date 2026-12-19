package com.example.alicetv

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object MovieCatalogProvider {

    fun search(query: String): List<Movie> {
        val fromKp = searchKinopoisk(query)
        if (fromKp.isNotEmpty()) return fromKp
        return searchItunes(query)
    }

    private fun searchKinopoisk(query: String): List<Movie> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urls = listOf(
            "https://www.kinopoisk.ru/index.php?kp_query=$encoded",
            "https://www.kinopoisk.ru/search/?text=$encoded"
        )
        for (urlStr in urls) {
            val html = fetchHtml(urlStr) ?: continue
            val result = mutableListOf<Movie>()
            parseKinopoiskHtml(html, result)
            if (result.isNotEmpty()) return result.distinctBy { it.kinopoiskId ?: it.title }.take(12)
        }
        return emptyList()
    }

    private fun fetchHtml(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 12000
            conn.readTimeout = 12000
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
            )
            conn.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9")
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            if (conn.responseCode !in 200..299) return null
            BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseKinopoiskHtml(html: String, out: MutableList<Movie>) {
        // 1) Пробуем вытащить JSON-состояние страницы (Next.js / __INITIAL_STATE__)
        val nextDataRegex = Regex(
            "<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",
            RegexOption.DOT_MATCHES_ALL
        )
        val initialRegex = Regex(
            "window\\.__INITIAL_STATE__\\s*=\\s*(\\{.*?\\});",
            RegexOption.DOT_MATCHES_ALL
        )

        val jsonStrings = listOfNotNull(
            nextDataRegex.find(html)?.groupValues?.getOrNull(1),
            initialRegex.find(html)?.groupValues?.getOrNull(1)
        )

        for (jsonStr in jsonStrings) {
            try {
                val root = JSONObject(jsonStr)
                collectMoviesFromJson(root, out)
                if (out.isNotEmpty()) return
            } catch (_: Exception) {
            }
        }

        // 2) Regex-fallback по HTML
        val filmIdRegex = Regex("\"filmId\":(\\d+)")
        val nameRuRegex = Regex("\"nameRu\":\"([^\"]+)\"")
        val posterRegex = Regex("\"posterUrl\":\"([^\"]+)\"")
        val yearRegex = Regex("\"year\":\"?(\\d{4})")

        val ids = filmIdRegex.findAll(html).map { it.groupValues[1] }.toList()
        val names = nameRuRegex.findAll(html).map { it.groupValues[1] }.toList()
        val posters = posterRegex.findAll(html).map { it.groupValues[1] }.toList()
        val years = yearRegex.findAll(html).map { it.groupValues[1] }.toList()

        val count = minOf(ids.size, names.size, posters.size, if (years.isEmpty()) ids.size else years.size)
        for (i in 0 until count) {
            out.add(
                Movie(
                    title = cleanHtml(names[i]),
                    year = years.getOrElse(i) { "" },
                    genre = "",
                    posterUrl = normalizePosterUrl(posters[i]),
                    kinopoiskId = ids[i]
                )
            )
        }
    }

    private fun collectMoviesFromJson(node: Any?, out: MutableList<Movie>) {
        when (node) {
            is JSONObject -> {
                val name = node.optString("nameRu").ifEmpty { node.optString("nameEn") }
                    .ifEmpty { node.optString("title") }.trim()
                val year = node.optString("year", node.optString("productionYear", "")).take(4)
                val poster = node.optString("posterUrl")
                    .ifEmpty { node.optString("posterUrlPreview") }
                    .ifEmpty { node.optString("imageUrl") }
                val id = node.optString("filmId").ifEmpty { node.optString("id") }

                if (name.isNotEmpty() && poster.isNotEmpty() && id.isNotEmpty()) {
                    val movie = Movie(
                        title = cleanHtml(name),
                        year = year,
                        genre = node.optString("genre", ""),
                        posterUrl = normalizePosterUrl(poster),
                        kinopoiskId = id
                    )
                    if (out.none { it.kinopoiskId == movie.kinopoiskId }) {
                        out.add(movie)
                    }
                }
                for (key in node.keys()) {
                    collectMoviesFromJson(node.opt(key), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectMoviesFromJson(node.opt(i), out)
                }
            }
        }
    }

    private fun cleanHtml(s: String): String {
        return s.replace(Regex("<[^>]+>"), "").replace("&quot;", "\"").trim()
    }

    private fun normalizePosterUrl(url: String): String {
        return when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> url.replaceFirst("http://", "https://")
            else -> url
        }
    }

    private fun searchItunes(query: String): List<Movie> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urlStr = "https://itunes.apple.com/search?term=$encoded&media=movie&country=us&lang=en_us&limit=10"
        val result = mutableListOf<Movie>()
        var conn: HttpURLConnection? = null
        try {
            val url = URL(urlStr)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            if (conn.responseCode !in 200..299) return emptyList()
            val reader = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8"))
            val sb = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) sb.append(line)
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
                var poster = obj.optString("artworkUrl100", "")
                if (poster.isNotEmpty()) {
                    poster = poster.replace("100x100bb", "600x800bb").replace("100x100", "600x800")
                }
                result.add(Movie(title, year, genre, poster, null))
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
