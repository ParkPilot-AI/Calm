package com.parkpilot.calm.data

import org.json.JSONObject

/** Which built-in painting stands in for the scene on the home screen and while it downloads. */
enum class SceneArt { AQUARIUM, CAMPFIRE, THUNDERSTORM, FOREST_RAIN, FIREPLACE, OCEAN }

data class Scene(
    val id: String,
    val title: String,
    val subtitle: String,
    val art: SceneArt,
    val videoUrl: String,
    val videoDurationMs: Long,
    /** True when the file's last frame already flows into its first; false adds a dissolve at the loop point. */
    val seamless: Boolean,
    val audioUrl: String,
    /** Per-scene ceiling (0..1), so a bright clip is not brighter in the room than a dark one. */
    val brightness: Float,
    val credit: String,
)

object SceneCatalog {
    fun parse(json: String): List<Scene> {
        val array = JSONObject(json).getJSONArray("scenes")
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Scene(
                id = o.getString("id"),
                title = o.getString("title"),
                subtitle = o.optString("subtitle"),
                art = runCatching { SceneArt.valueOf(o.getString("art")) }.getOrDefault(SceneArt.OCEAN),
                videoUrl = o.getString("video").requireHttps(),
                videoDurationMs = o.getLong("videoDurationMs"),
                seamless = o.optBoolean("seamless", false),
                audioUrl = o.getString("audio").requireHttps(),
                brightness = o.optDouble("brightness", 1.0).toFloat().coerceIn(0.1f, 1f),
                credit = o.optString("credit"),
            )
        }.also { scenes ->
            require(scenes.isNotEmpty()) { "scenes.json contains no scenes" }
            require(scenes.map { it.id }.toSet().size == scenes.size) { "Scene ids must be unique" }
        }
    }

    private fun String.requireHttps() = also { require(startsWith("https://")) { "Not an HTTPS URL: $it" } }
}
