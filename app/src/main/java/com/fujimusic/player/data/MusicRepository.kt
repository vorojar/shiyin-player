package com.fujimusic.player.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.fujimusic.player.model.LyricLine
import com.fujimusic.player.model.PlayMode
import com.fujimusic.player.model.SortOrder
import com.fujimusic.player.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.abs

data class LastPlaybackState(
    val trackId: String,
    val positionMs: Long
)

class MusicRepository(private val context: Context) {

    private val libraryFile = File(context.filesDir, "fuji_library.json")
    private val artCacheDir = File(context.cacheDir, "album_art").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("fuji_music_prefs", Context.MODE_PRIVATE)

    companion object {
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma", "amr", "aiff"
        )
    }

    fun loadPlayMode(): PlayMode {
        val saved = prefs.getString("play_mode", PlayMode.SEQUENTIAL.name)
        return runCatching { PlayMode.valueOf(saved ?: PlayMode.SEQUENTIAL.name) }
            .getOrDefault(PlayMode.SEQUENTIAL)
    }

    fun savePlayMode(mode: PlayMode) {
        prefs.edit().putString("play_mode", mode.name).apply()
    }

    fun loadSortOrder(): SortOrder {
        val saved = prefs.getString("sort_order", SortOrder.IMPORTED.name)
        return runCatching { SortOrder.valueOf(saved ?: SortOrder.IMPORTED.name) }
            .getOrDefault(SortOrder.IMPORTED)
    }

    fun saveSortOrder(order: SortOrder) {
        prefs.edit().putString("sort_order", order.name).apply()
    }

    fun saveLastPlayback(trackId: String?, positionMs: Long) {
        prefs.edit().apply {
            if (trackId == null) {
                remove("last_track_id")
                remove("last_position_ms")
            } else {
                putString("last_track_id", trackId)
                putLong("last_position_ms", positionMs.coerceAtLeast(0L))
            }
        }.apply()
    }

    fun loadLastPlayback(): LastPlaybackState? {
        val id = prefs.getString("last_track_id", null)?.takeIf { it.isNotBlank() } ?: return null
        val pos = prefs.getLong("last_position_ms", 0L).coerceAtLeast(0L)
        return LastPlaybackState(id, pos)
    }

    fun loadLyricOffsetMs(trackId: String): Long {
        return prefs.getLong("lyric_offset_$trackId", 0L)
    }

    fun saveLyricOffsetMs(trackId: String, offsetMs: Long) {
        prefs.edit().putLong("lyric_offset_$trackId", offsetMs).apply()
    }

    fun isLockScreenEnabled(): Boolean {
        return prefs.getBoolean("lock_screen_enabled", false)
    }

    fun setLockScreenEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("lock_screen_enabled", enabled).apply()
    }

    fun takePersistablePermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some providers do not support persistable permissions; still readable during session
        }
    }

    suspend fun isUriAccessible(uriString: String): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uriString), "r")?.use {
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun findInvalidTrackIds(tracks: List<Track>): Set<String> = withContext(Dispatchers.IO) {
        tracks.filterNot { isUriAccessible(it.uriString) }.map { it.id }.toSet()
    }

    suspend fun loadLibrary(): List<Track> = withContext(Dispatchers.IO) {
        if (!libraryFile.exists()) return@withContext emptyList()
        try {
            val raw = libraryFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val result = mutableListOf<Track>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val artPath = obj.optString("artCachePath", "").ifBlank { null }
                val validArtPath = artPath?.takeIf { File(it).exists() }
                result.add(
                    Track(
                        id = obj.getString("id"),
                        uriString = obj.getString("uriString"),
                        title = obj.getString("title"),
                        artist = obj.optString("artist", "未知艺术家"),
                        album = obj.optString("album", ""),
                        durationMs = obj.optLong("durationMs", 0L),
                        folderName = obj.optString("folderName", "本地音乐"),
                        lrcUriString = obj.optString("lrcUriString", "").ifBlank { null },
                        artCachePath = validArtPath,
                        initialChar = obj.optString("initialChar", "♪"),
                        colorIndex = obj.optInt("colorIndex", 0),
                        isFavorite = obj.optBoolean("isFavorite", false)
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveLibrary(tracks: List<Track>) = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray()
            tracks.forEach { t ->
                val obj = JSONObject().apply {
                    put("id", t.id)
                    put("uriString", t.uriString)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("durationMs", t.durationMs)
                    put("folderName", t.folderName)
                    put("lrcUriString", t.lrcUriString ?: "")
                    put("artCachePath", t.artCachePath ?: "")
                    put("initialChar", t.initialChar)
                    put("colorIndex", t.colorIndex)
                    put("isFavorite", t.isFavorite)
                }
                arr.put(obj)
            }
            libraryFile.writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
            // Ignore write errors safely
        }
    }

    suspend fun importFolder(
        treeUri: Uri,
        onBatchReady: (suspend (List<Track>) -> Unit)? = null
    ): List<Track> = withContext(Dispatchers.IO) {
        takePersistablePermission(treeUri)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val rootName = rootDoc.name ?: "本地文件夹"

        val audioEntries = mutableListOf<Triple<DocumentFile, String, String>>()
        val lrcByDirAndName = mutableMapOf<Pair<String, String>, Uri>()
        val lrcByName = mutableMapOf<String, Uri>()

        fun scanDir(dir: DocumentFile, currentFolder: String, depth: Int) {
            if (depth > 6) return
            val children = try {
                dir.listFiles()
            } catch (_: Exception) {
                emptyArray()
            }
            val dirKey = dir.uri.toString()
            for (child in children) {
                if (child.isDirectory) {
                    scanDir(child, child.name ?: currentFolder, depth + 1)
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val base = name.substringBeforeLast('.').trim().lowercase()
                    when {
                        ext == "lrc" -> {
                            lrcByDirAndName[dirKey to base] = child.uri
                            lrcByName.putIfAbsent(base, child.uri)
                        }
                        ext in AUDIO_EXTENSIONS || (child.type?.startsWith("audio/") == true) -> {
                            audioEntries.add(Triple(child, currentFolder, dirKey))
                        }
                    }
                }
            }
        }

        scanDir(rootDoc, rootName, 0)

        val sorted = audioEntries.sortedBy { it.first.name?.lowercase() ?: "" }
        val allTracks = mutableListOf<Track>()
        val batch = mutableListOf<Track>()
        for ((doc, folder, dirKey) in sorted) {
            val fileName = doc.name ?: "未知音频"
            val baseName = fileName.substringBeforeLast('.').trim().lowercase()
            val matchedLrc = lrcByDirAndName[dirKey to baseName] ?: lrcByName[baseName]
            val track = extractTrack(
                uri = doc.uri,
                fallbackFileName = fileName,
                folderName = folder,
                lrcUri = matchedLrc
            )
            if (track != null) {
                allTracks.add(track)
                batch.add(track)
                if (batch.size >= 6 && onBatchReady != null) {
                    onBatchReady(batch.toList())
                    batch.clear()
                }
            }
        }
        if (batch.isNotEmpty() && onBatchReady != null) {
            onBatchReady(batch.toList())
        }
        allTracks
    }

    suspend fun importFiles(uris: List<Uri>): List<Track> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            takePersistablePermission(uri)
            val fileName = queryDisplayName(uri) ?: "本地音频"
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val mime = context.contentResolver.getType(uri) ?: ""
            if (ext !in AUDIO_EXTENSIONS && !mime.startsWith("audio/")) {
                return@mapNotNull null
            }
            extractTrack(
                uri = uri,
                fallbackFileName = fileName,
                folderName = "单曲导入",
                lrcUri = null
            )
        }
    }

    suspend fun loadLyricsForTrack(track: Track): List<LyricLine> = withContext(Dispatchers.IO) {
        track.lrcUriString?.let { lrcStr ->
            try {
                context.contentResolver.openInputStream(Uri.parse(lrcStr))?.use { stream ->
                    val bytes = stream.readBytes()
                    val text = LyricsParser.decodeBytesAuto(bytes)
                    val parsed = LyricsParser.parseLrcText(text, track.durationMs)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            } catch (_: Exception) {
                // Fall through to embedded lyrics check
            }
        }

        try {
            context.contentResolver.openInputStream(Uri.parse(track.uriString))?.use { stream ->
                val embedded = LyricsParser.extractEmbeddedLyrics(stream)
                if (!embedded.isNullOrBlank()) {
                    val parsed = LyricsParser.parseLrcText(embedded, track.durationMs)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
        } catch (_: Exception) {
            // No embedded lyrics
        }

        emptyList()
    }

    private fun extractTrack(
        uri: Uri,
        fallbackFileName: String,
        folderName: String,
        lrcUri: Uri?
    ): Track? {
        val cleanFallbackTitle = fallbackFileName.substringBeforeLast('.').ifBlank { fallbackFileName }
        var title = cleanFallbackTitle
        var artist = "未知艺术家"
        var album = ""
        var durationMs = 0L
        var artCachePath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { album = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val embeddedPic = retriever.embeddedPicture
            if (embeddedPic != null && embeddedPic.isNotEmpty()) {
                artCachePath = saveAlbumArtThumbnail(uri.toString(), embeddedPic)
            }
        } catch (_: Exception) {
            // Keep clean filename fallback
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val trackId = sha1Short(uri.toString())
        val initialChar = extractInitialChar(title)
        val colorIndex = abs((title + artist).hashCode()) % 5

        return Track(
            id = trackId,
            uriString = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            folderName = folderName,
            lrcUriString = lrcUri?.toString(),
            artCachePath = artCachePath,
            initialChar = initialChar,
            colorIndex = colorIndex,
            isFavorite = false
        )
    }

    private fun saveAlbumArtThumbnail(key: String, rawBytes: ByteArray): String? {
        return try {
            val outFile = File(artCacheDir, "${sha1Short(key)}.jpg")
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 720) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return null
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            bitmap.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun extractInitialChar(title: String): String {
        val cleaned = title.trim().replace(Regex("""^\d+[\s._-]+"""), "").trim()
        val source = cleaned.ifEmpty { title.trim() }
        for (ch in source) {
            if (Character.isLetter(ch)) {
                return ch.uppercaseChar().toString()
            }
        }
        for (ch in source) {
            if (Character.isLetterOrDigit(ch)) {
                return ch.uppercaseChar().toString()
            }
        }
        return source.firstOrNull()?.toString() ?: "♪"
    }

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }
}
