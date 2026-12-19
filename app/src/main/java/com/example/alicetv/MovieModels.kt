package com.example.alicetv

data class Movie(
    val title: String,
    val year: String,
    val genre: String,
    val posterUrl: String,
    val kinopoiskId: String? = null
)

sealed class SearchRow {
    data class Header(val title: String) : SearchRow()
    data class Card(
        val sourceName: String,
        val sourceBadge: String,
        val sourcePackage: String?,
        val actionUrl: String?,
        val movie: Movie
    ) : SearchRow()
}

data class AppSource(
    val name: String,
    val packageName: String?,
    val badge: String,
    val urlTemplate: String? = null
)
