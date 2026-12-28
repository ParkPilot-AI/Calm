package com.parkpilot.calm.data

import org.json.JSONArray
import org.json.JSONObject

data class Clip(
    val title: String,
    val videoUrl: String,
    val durationMs: Long,
    /** Ceiling (0..1), so a bright clip does not light the room more than its neighbours. */
    val brightness: Float,
    /** Below 1 plays in slow motion. Half speed stays smooth for 60 fps footage. */
    val speed: Float,
    val credit: String,
)

data class Track(
    val url: String,
    /** Evens out recordings made at different levels. */
    val gain: Float,
    val credit: String,
)

/** Everything in aquarium.json: the film, and the two layers of sound over it. */
data class Aquarium(val clips: List<Clip>, val water: List<Track>, val whales: List<Track>) {

    val urls: Set<String> get() = (clips.map { it.videoUrl } + (water + whales).map { it.url }).toSet()

    companion object {
        fun parse(json: String): Aquarium {
            val root = JSONObject(json)
            val aquarium = Aquarium(
                clips = root.getJSONArray("clips").map { o ->
                    Clip(
                        title = o.getString("title"),
                        videoUrl = o.getString("video").requireHttps(),
                        durationMs = o.getLong("durationMs"),
                        brightness = o.optDouble("brightness", 1.0).toFloat().coerceIn(0.1f, 1f),
                        speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 1f),
                        credit = o.getString("credit"),
                    )
                },
                water = root.getJSONArray("water").map(::track),
                whales = root.getJSONArray("whales").map(::track),
            )
            require(aquarium.clips.isNotEmpty()) { "aquarium.json contains no clips" }
            require(aquarium.clips.distinctBy { it.videoUrl }.size == aquarium.clips.size) { "A clip is listed twice" }
            return aquarium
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
