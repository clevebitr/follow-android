package dev.follow.tv.core

import org.json.JSONArray
import org.json.JSONObject

/** TV 端本地存储使用的 JSON 编解码；与 Android 自带 org.json 配合，不引入额外依赖。 */
object TvJsonCodec {

    fun encodeLibrary(library: TvLibrary): String = JSONObject().apply {
        put("tracks", JSONArray().apply { library.tracks.forEach { put(trackToJson(it)) } })
        put("playlists", JSONArray().apply { library.playlists.forEach { put(playlistToJson(it)) } })
    }.toString()

    fun decodeLibrary(text: String): TvLibrary {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return TvLibrary()
        val tracks = root.optJSONArray("tracks").objects().mapNotNull(::trackFromJson)
        val playlists = root.optJSONArray("playlists").objects().mapNotNull(::playlistFromJson)
        return TvLibrary(tracks = tracks, playlists = playlists)
    }

    fun encodeSettings(settings: TvSettings): String = JSONObject().apply {
        put("receiveEnabled", settings.receiveEnabled)
        put("deviceId", settings.deviceId)
    }.toString()

    fun decodeSettings(text: String): TvSettings? = runCatching {
        val root = JSONObject(text)
        TvSettings(
            receiveEnabled = root.optBoolean("receiveEnabled", false),
            deviceId = root.optString("deviceId", ""),
        )
    }.getOrNull()

    fun encodeLyricDocument(document: TvLyricDocument): String = JSONObject().apply {
        put("sourceLabel", document.sourceLabel)
        put("lines", JSONArray().apply {
            document.lines.forEach { line ->
                put(JSONObject().apply {
                    put("startMs", line.startMs)
                    put("endMs", line.endMs)
                    put("text", line.text)
                    line.translation?.let { put("translation", it) }
                })
            }
        })
    }.toString()

    fun decodeLyricDocument(text: String): TvLyricDocument? = runCatching {
        val root = JSONObject(text)
        val lines = root.optJSONArray("lines").objects().map { obj ->
            TvLyricLine(
                startMs = obj.optLong("startMs", 0L),
                endMs = obj.optLong("endMs", 0L),
                text = obj.optString("text", ""),
                translation = obj.optString("translation", "").takeIf { it.isNotEmpty() },
            )
        }
        TvLyricDocument(lines = lines, sourceLabel = root.optString("sourceLabel", ""))
    }.getOrNull()

    private fun trackToJson(track: TvTrack): JSONObject = JSONObject().apply {
        put("id", track.id)
        track.bvid?.let { put("bvid", it) }
        put("pageUrl", track.pageUrl)
        put("title", track.title)
        put("artist", track.artist)
        put("album", track.album)
        track.coverUrl?.let { put("coverUrl", it) }
        put("durationMs", track.durationMs)
        put("addedAtMs", track.addedAtMs)
        track.localAudioPath?.let { put("localAudioPath", it) }
        put("pendingSource", track.pendingSource)
        track.lyricSource?.let { put("lyricSource", it) }
        put("lyricOffsetMs", track.lyricOffsetMs)
        put("genres", JSONArray().apply { track.genres.forEach { put(it) } })
        put("tags", JSONArray().apply { track.tags.forEach { put(it) } })
        put("bpm", track.bpm)
        put("language", track.language)
        put("musicMetadataFetched", track.musicMetadataFetched)
    }

    private fun trackFromJson(obj: JSONObject): TvTrack? {
        val id = obj.optString("id", "")
        if (id.isEmpty()) return null
        return TvTrack(
            id = id,
            bvid = obj.optString("bvid", "").takeIf { it.isNotEmpty() },
            pageUrl = obj.optString("pageUrl", ""),
            title = obj.optString("title", ""),
            artist = obj.optString("artist", ""),
            album = obj.optString("album", ""),
            coverUrl = obj.optString("coverUrl", "").takeIf { it.isNotEmpty() },
            durationMs = obj.optLong("durationMs", 0L),
            addedAtMs = obj.optLong("addedAtMs", 0L),
            localAudioPath = obj.optString("localAudioPath", "").takeIf { it.isNotEmpty() },
            pendingSource = obj.optBoolean("pendingSource", false),
            lyricSource = obj.optString("lyricSource", "").takeIf { it.isNotEmpty() },
            lyricOffsetMs = obj.optLong("lyricOffsetMs", 0L),
            genres = obj.optJSONArray("genres").stringList(),
            tags = obj.optJSONArray("tags").stringList(),
            bpm = obj.optInt("bpm", 0).coerceAtLeast(0),
            language = obj.optString("language", ""),
            musicMetadataFetched = obj.optBoolean("musicMetadataFetched", false),
        )
    }

    private fun playlistToJson(playlist: TvPlaylist): JSONObject = JSONObject().apply {
        put("id", playlist.id)
        put("name", playlist.name)
        put("trackIds", JSONArray().apply { playlist.trackIds.forEach { put(it) } })
        put("description", playlist.description)
        put("createdAtMs", playlist.createdAtMs)
    }

    private fun playlistFromJson(obj: JSONObject): TvPlaylist? {
        val id = obj.optString("id", "")
        if (id.isEmpty()) return null
        val ids = obj.optJSONArray("trackIds")
        val list = mutableListOf<String>()
        if (ids != null) {
            for (index in 0 until ids.length()) {
                val value = ids.optString(index, "")
                if (value.isNotEmpty()) list += value
            }
        }
        return TvPlaylist(
            id = id,
            name = obj.optString("name", ""),
            trackIds = list,
            description = obj.optString("description", ""),
            createdAtMs = obj.optLong("createdAtMs", 0L),
        )
    }

    private fun JSONArray?.stringList(): List<String> {
        if (this == null) return emptyList()
        val result = mutableListOf<String>()
        for (index in 0 until length()) {
            val value = optString(index, "")
            if (value.isNotEmpty()) result += value
        }
        return result
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val result = mutableListOf<JSONObject>()
        for (index in 0 until length()) {
            optJSONObject(index)?.let { result += it }
        }
        return result
    }
}
