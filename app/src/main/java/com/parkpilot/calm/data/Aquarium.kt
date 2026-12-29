package com.parkpilot.calm.data

import org.json.JSONArray
import org.json.JSONObject

/** A view within the film, and where it starts. */
data class Chapter(val title: String, val startMs: Long)

/** One long video whose last frame flows into its first. */
data class Film(
    val videoUrl: String,
    val durationMs: Long,
    val fps: Int,
    /** Ceiling (0..1), for footage that is too bright for a dark bedroom. */
    val brightness: Float,
    val credit: String,
    val chapters: List<Chapter>,
) {
    fun chapterAt(positionMs: Long): Int = chapters.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)
}

data class Track(
    val url: String,
    /** Evens out recordings made at different levels. */
    val gain: Float,
    val credit: String,
)

/** Everything in aquarium.json: the film, and the two layers of sound over it. */
data class Aquarium(val film: Film, val water: List<Track>, val whales: List<Track>) {

    val urls: Set<String> get() = (water + whales).map { it.url }.toSet() + film.videoUrl

    companion object {
        fun parse(json: String): Aquarium {
            val root = JSONObject(json)
            val film = root.getJSONObject("film")
            return Aquarium(
                film = Film(
                    videoUrl = film.getString("video").requireHttps(),
                    durationMs = film.getLong("durationMs"),
                    fps = film.getInt("fps"),
                    brightness = film.optDouble("brightness", 1.0).toFloat().coerceIn(0.1f, 1f),
                    credit = film.getString("credit"),
                    chapters = film.getJSONArray("chapters").map { Chapter(it.getString("title"), it.getLong("startMs")) },
                ),
                water = root.getJSONArray("water").map(::track),
                whales = root.getJSONArray("whales").map(::track),
            ).also {
                val starts = it.film.chapters.map(Chapter::startMs)
                require(starts.firstOrNull() == 0L && starts == starts.sorted()) { "Chapters must start at 0 and be in order" }
                require(starts.last() < it.film.durationMs) { "A chapter starts after the film ends" }
            }
        }

        private fun track(o: JSONObject) = Track(
            url = o.getString("audio").requireHttps(),
            gain = o.optDouble("gain", 1.0).toFloat().coerceIn(0f, 1f),
            credit = o.getString("credit"),
        )

        private fun <T> JSONArray.map(transform: (JSONObject) -> T) = List(length()) { transform(getJSONObject(it)) }

        private fun String.requireHttps() = also { require(startsWith("https://")) { "Not an HTTPS URL: $it" } }
    }
}
