package io.github.oks328.m3music.music

import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class LyricLine(val timeMs: Long, val text: String)
internal data class TrackLyrics(val lines: List<LyricLine>, val plain: String) {
    fun activeLine(positionMs: Long): Int {
        val next = lines.binarySearchBy(positionMs) { it.timeMs }
        return if (next >= 0) next else -next - 2
    }
}

private val timestamp = Regex("""\[(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?\]""")
private val offsetTag = Regex("""(?im)^\[offset:([+-]?\d+)\]""")

internal fun parseLyrics(synced: String, plain: String): TrackLyrics {
    val offset = offsetTag.find(synced)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val lines = synced.lineSequence().flatMap { row ->
        val tags = timestamp.findAll(row).takeWhile { match ->
            row.substring(0, match.range.first).replace(timestamp, "").isBlank()
        }.toList()
        val text = tags.lastOrNull()?.let { row.substring(it.range.last + 1).trim() }.orEmpty()
        tags.asSequence().map { match ->
            val (_, minutes, seconds, fraction) = match.groupValues
            val time = minutes.toLong() * 60_000 + seconds.toLong() * 1000 +
                fraction.padEnd(3, '0').toLong()
            LyricLine((time - offset).coerceAtLeast(0), text)
        }
    }.sortedBy { it.timeMs }.groupBy { it.timeMs }.map { (time, rows) ->
        LyricLine(time, rows.map { it.text }.distinct().joinToString("\n"))
    }
    return TrackLyrics(lines, plain.trim())
}

internal class LyricsRepository(private val directory: File, private val persistent: Boolean = false) {
    fun cached(track: Track): TrackLyrics? = runCatching {
        decode(JSONObject(cacheFile(track).readText()))
    }.getOrNull()

    fun restoreCached(track: Track, source: File): TrackLyrics? = runCatching {
        val previous = File(source, cacheFile(track).name)
        val raw = previous.readText()
        decode(JSONObject(raw))?.also { store(track, raw) }
    }.getOrNull()

    private fun store(track: Track, raw: String) {
        directory.mkdirs()
        val file = android.util.AtomicFile(cacheFile(track))
        synchronized(cacheWriteLock) {
            val stream = file.startWrite()
            try {
                stream.write(raw.encodeToByteArray())
                file.finishWrite(stream)
            } catch (failure: Throwable) {
                file.failWrite(stream)
                throw failure
            }
        }
    }

    suspend fun fetch(track: Track): TrackLyrics? {
        val query = base.newBuilder().addQueryParameter("track_name", track.title)
            .addQueryParameter("artist_name", track.artist)
        val duration = track.durationSeconds
        val exact = if (duration > 0) {
            val url = query.build().newBuilder().addPathSegment("get")
                .addQueryParameter("duration", duration.toString()).build()
            get(url)?.let(::JSONObject)
        } else null
        val match = exact ?: get(query.addPathSegment("search").build())?.let { body ->
            val results = JSONArray(body)
            (0 until results.length()).mapNotNull(results::optJSONObject)
                .filter {
                    it.optString("trackName").trim().equals(track.title.trim(), ignoreCase = true) &&
                        it.optString("artistName").trim().equals(track.artist.trim(), ignoreCase = true) &&
                        (duration <= 0 || abs(it.optDouble("duration") - duration) <= 3)
                }.minWithOrNull(compareBy<JSONObject>(
                    { it.optString("syncedLyrics", "").isBlank() },
                    { if (duration > 0) abs(it.optDouble("duration") - duration) else 0.0 },
                ))
        } ?: return null
        return decode(match)?.also {
            runCatching {
                store(track, match.toString())
                if (!persistent) directory.listFiles()?.sortedByDescending { file -> file.lastModified() }
                    ?.drop(200)?.forEach { file -> file.delete() }
            }
        }
    }

    private fun cacheFile(track: Track) = File(directory, java.util.UUID.nameUUIDFromBytes(
        track.id.toByteArray()).toString())

    private fun decode(json: JSONObject): TrackLyrics? {
        if (json.optBoolean("instrumental")) return null
        return parseLyrics(json.optString("syncedLyrics", ""), json.optString("plainLyrics", ""))
            .takeIf { it.lines.any { line -> line.text.isNotBlank() } || it.plain.isNotBlank() }
    }

    private suspend fun get(url: okhttp3.HttpUrl): String? = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(url)
            .header("User-Agent", "M3 MUSIC (https://github.com/oks328/M3-Music)").build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use {
                        when {
                            it.code == 404 -> null
                            !it.isSuccessful -> throw IOException("LRCLIB returned HTTP ${it.code}")
                            else -> it.body?.string()
                        }
                    }
                })
            }
        })
    }

    private companion object {
        val cacheWriteLock = Any()
        val base = "https://lrclib.net/api".toHttpUrl()
        val client = OkHttpClient.Builder().callTimeout(12, java.util.concurrent.TimeUnit.SECONDS).build()
    }
}
