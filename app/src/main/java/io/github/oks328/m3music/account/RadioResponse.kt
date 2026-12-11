package io.github.oks328.m3music.account

import io.github.oks328.m3music.music.Track
import org.json.JSONArray
import org.json.JSONObject

internal data class RadioPage(val tracks: List<Track>, val continuation: String?)

internal fun parseRadioPage(response: JSONObject): RadioPage {
    val panel = response.objects().firstNotNullOfOrNull { it.optJSONObject("playlistPanelRenderer") }
        ?: response.optJSONObject("continuationContents")?.optJSONObject("playlistPanelContinuation")
        ?: response
    val content = panel.optJSONArray("contents") ?: panel.optJSONArray("continuationItems")
    val rows = (content ?: response).objects()
    val tracks = rows.mapNotNull { it.optJSONObject("playlistPanelVideoRenderer") }.mapNotNull { row ->
        val id = row.optString("videoId")
        val title = row.optJSONObject("title").radioText()
        if (id.isBlank() || title.isBlank() || !row.optBoolean("isPlayable", true)) return@mapNotNull null
        val duration = row.optJSONObject("lengthText").radioText().split(':')
            .fold(0L) { seconds, part -> seconds * 60 + (part.toLongOrNull() ?: 0) }
        val thumbnails = row.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        Track(id, title, row.optJSONObject("shortBylineText").radioText(),
            thumbnails?.optJSONObject(thumbnails.length() - 1)?.optString("url")?.ifBlank { null }, duration)
    }.toList()
    val token = panel.objects().firstNotNullOfOrNull {
        it.optJSONObject("nextRadioContinuationData")?.optString("continuation")?.ifBlank { null }
            ?: it.optJSONObject("nextContinuationData")?.optString("continuation")?.ifBlank { null }
            ?: it.optJSONObject("continuationCommand")?.optString("token")?.ifBlank { null }
    }
    return RadioPage(tracks.distinctBy { it.id }, token)
}

private fun Any.objects(): Sequence<JSONObject> = sequence {
    when (val node = this@objects) {
        is JSONObject -> {
            yield(node)
            for (key in node.keys()) node.opt(key)?.let { yieldAll(it.objects()) }
        }
        is JSONArray -> for (index in 0 until node.length()) {
            node.opt(index)?.let { yieldAll(it.objects()) }
        }
    }
}

private fun JSONObject?.radioText(): String {
    if (this == null) return ""
    val runs = optJSONArray("runs") ?: return optString("simpleText")
    return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
}
