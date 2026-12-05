package com.fujimusic.player.model

data class Track(
    val id: String,
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val folderName: String,
    val lrcUriString: String? = null,
    val artCachePath: String? = null,
    val initialChar: String = "♪",
    val colorIndex: Int = 0,
    val isFavorite: Boolean = false
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

enum class PlayMode {
    SEQUENTIAL,
    SINGLE_LOOP
}

enum class LibraryFilter(val label: String) {
    ALL("全部"),
    FOLDERS("文件夹"),
    FAVORITES("收藏")
}

enum class SortOrder(val label: String) {
    IMPORTED("默认顺序"),
    TITLE("按歌名"),
    ARTIST("按歌手"),
    DURATION("按时长")
}
