package com.fujimusic.player.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.fujimusic.player.data.MusicRepository
import com.fujimusic.player.model.LibraryFilter
import com.fujimusic.player.model.LyricLine
import com.fujimusic.player.model.PlayMode
import com.fujimusic.player.model.SortOrder
import com.fujimusic.player.model.Track
import com.fujimusic.player.player.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class SleepTimerOption(val label: String, val minutes: Int) {
    OFF("关闭", 0),
    MIN_15("15 分钟", 15),
    MIN_30("30 分钟", 30),
    MIN_60("60 分钟", 60),
    END_OF_TRACK("播完本曲", -1)
}

data class PlayerUiState(
    val tracks: List<Track> = emptyList(),
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val selectedFolder: String? = null,
    val searchQuery: String = "",
    val sortOrder: SortOrder = SortOrder.IMPORTED,
    val currentQueue: List<Track> = emptyList(),
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val lyrics: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    val lyricOffsetMs: Long = 0L,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepRemainingMs: Long = 0L,
    val lockScreenEnabled: Boolean = false,
    val isImporting: Boolean = false,
    val statusMessage: String? = null
) {
    val folders: List<String>
        get() = tracks.map { it.folderName }.distinct().sorted()

    val displayedTracks: List<Track>
        get() {
            val filteredByTab = when (activeFilter) {
                LibraryFilter.ALL -> tracks
                LibraryFilter.FAVORITES -> tracks.filter { it.isFavorite }
                LibraryFilter.FOLDERS -> {
                    if (selectedFolder.isNullOrBlank()) tracks
                    else tracks.filter { it.folderName == selectedFolder }
                }
            }
            val query = searchQuery.trim()
            val filteredByQuery = if (query.isEmpty()) {
                filteredByTab
            } else {
                filteredByTab.filter { t ->
                    t.title.contains(query, ignoreCase = true) ||
                        t.artist.contains(query, ignoreCase = true) ||
                        t.album.contains(query, ignoreCase = true) ||
                        t.folderName.contains(query, ignoreCase = true)
                }
            }
            return when (sortOrder) {
                SortOrder.IMPORTED -> filteredByQuery
                SortOrder.TITLE -> filteredByQuery.sortedBy { it.title.lowercase() }
                SortOrder.ARTIST -> filteredByQuery.sortedBy { it.artist.lowercase() }
                SortOrder.DURATION -> filteredByQuery.sortedByDescending { it.durationMs }
            }
        }
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository(application)
    private val _uiState = MutableStateFlow(
        PlayerUiState(
            playMode = repository.loadPlayMode(),
            sortOrder = repository.loadSortOrder(),
            lockScreenEnabled = repository.isLockScreenEnabled()
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var lyricsJob: Job? = null
    private var fadeJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var pendingResumePositionMs: Long = 0L
    private var lastSavedTickMs: Long = 0L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startProgressTicker()
            } else {
                stopProgressTicker()
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = mediaController ?: return
            val dur = player.duration.takeIf { it > 0L }
                ?: _uiState.value.currentTrack?.durationMs
                ?: 0L
            _uiState.update {
                it.copy(
                    durationMs = dur,
                    currentPositionMs = player.currentPosition.coerceAtLeast(0L)
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Stop cleanly after current track if SleepTimerOption.END_OF_TRACK was armed
            if (_uiState.value.sleepTimerOption == SleepTimerOption.END_OF_TRACK &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            ) {
                mediaController?.pause()
                mediaController?.volume = 1f
                _uiState.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepRemainingMs = 0L,
                        isPlaying = false,
                        statusMessage = "本曲已播完，定时关闭已生效"
                    )
                }
                return
            }

            val id = mediaItem?.mediaId ?: return
            val track = _uiState.value.currentQueue.find { it.id == id }
                ?: _uiState.value.tracks.find { it.id == id }
            if (track != null) {
                val player = mediaController
                val dur = player?.duration?.takeIf { it > 0L } ?: track.durationMs
                val savedOffset = repository.loadLyricOffsetMs(track.id)
                _uiState.update {
                    it.copy(
                        currentTrack = track,
                        durationMs = dur,
                        currentPositionMs = 0L,
                        lyrics = emptyList(),
                        activeLyricIndex = -1,
                        lyricOffsetMs = savedOffset
                    )
                }
                repository.saveLastPlayback(track.id, 0L)
                loadLyricsFor(track, 0L)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "该音频文件可能已移动或失效，可长按移除或在菜单中清理失效项"
                )
            }
        }
    }

    init {
        connectMediaController()
        viewModelScope.launch {
            val saved = repository.loadLibrary()
            val lastState = repository.loadLastPlayback()
            val restoredTrack = lastState?.let { ls -> saved.find { it.id == ls.trackId } }
            val restoredPos = if (restoredTrack != null) {
                lastState.positionMs.coerceIn(0L, restoredTrack.durationMs.coerceAtLeast(0L))
            } else {
                0L
            }
            val savedOffset = restoredTrack?.let { repository.loadLyricOffsetMs(it.id) } ?: 0L
            pendingResumePositionMs = restoredPos
            _uiState.update { state ->
                val shouldRestore = state.currentTrack == null && restoredTrack != null
                state.copy(
                    tracks = saved,
                    currentQueue = if (state.currentQueue.isEmpty()) saved else state.currentQueue,
                    currentTrack = if (shouldRestore) restoredTrack else state.currentTrack,
                    currentPositionMs = if (shouldRestore) restoredPos else state.currentPositionMs,
                    durationMs = if (shouldRestore) restoredTrack!!.durationMs else state.durationMs,
                    lyricOffsetMs = if (shouldRestore) savedOffset else state.lyricOffsetMs
                )
            }
            if (restoredTrack != null && _uiState.value.lyrics.isEmpty()) {
                loadLyricsFor(restoredTrack, restoredPos)
            }
        }
    }

    private fun connectMediaController() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    applyRepeatMode(controller, _uiState.value.playMode)
                    syncFromController(controller)
                } catch (_: Exception) {
                    // Retry naturally on user action
                }
            },
            ContextCompat.getMainExecutor(app)
        )
    }

    private fun syncFromController(controller: MediaController) {
        val currentId = controller.currentMediaItem?.mediaId
        val matched = currentId?.let { id -> _uiState.value.tracks.find { it.id == id } }
        if (matched != null) {
            val pos = controller.currentPosition.coerceAtLeast(0L)
            val savedOffset = repository.loadLyricOffsetMs(matched.id)
            _uiState.update {
                it.copy(
                    currentTrack = matched,
                    isPlaying = controller.isPlaying,
                    currentPositionMs = pos,
                    durationMs = controller.duration.takeIf { d -> d > 0L } ?: matched.durationMs,
                    lyricOffsetMs = savedOffset
                )
            }
            loadLyricsFor(matched, pos)
            if (controller.isPlaying) startProgressTicker()
        }
    }

    /**
     * Streaming folder import: emits tracks in small batches so large folders populate live.
     */
    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, statusMessage = null) }
            val imported = repository.importFolder(treeUri) { batch ->
                mergeBatchLive(batch)
            }
            finalizeImport(imported, sourceLabel = "文件夹")
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, statusMessage = null) }
            val imported = repository.importFiles(uris)
            mergeBatchLive(imported)
            finalizeImport(imported, sourceLabel = "音频文件")
        }
    }

    private fun mergeBatchLive(batch: List<Track>) {
        if (batch.isEmpty()) return
        val existingMap = _uiState.value.tracks.associateBy { it.id }.toMutableMap()
        for (track in batch) {
            val existing = existingMap[track.id]
            existingMap[track.id] = if (existing == null) {
                track
            } else {
                track.copy(
                    isFavorite = existing.isFavorite,
                    lrcUriString = track.lrcUriString ?: existing.lrcUriString,
                    artCachePath = track.artCachePath ?: existing.artCachePath
                )
            }
        }
        val merged = existingMap.values.toList()
        _uiState.update { state ->
            state.copy(
                tracks = merged,
                currentQueue = if (state.currentTrack == null) merged else state.currentQueue
            )
        }
    }

    private suspend fun finalizeImport(imported: List<Track>, sourceLabel: String) {
        if (imported.isEmpty()) {
            _uiState.update {
                it.copy(
                    isImporting = false,
                    statusMessage = "未在所选${sourceLabel}中找到可播放的音频"
                )
            }
            return
        }
        repository.saveLibrary(_uiState.value.tracks)
        val lrcMatchedCount = imported.count { it.lrcUriString != null }
        val msg = buildString {
            append("已同步 ${imported.size} 首音乐")
            if (lrcMatchedCount > 0) append("（匹配 $lrcMatchedCount 份歌词）")
        }
        _uiState.update { it.copy(isImporting = false, statusMessage = msg) }
    }

    fun attachLyricsToTrack(trackId: String, lrcUri: Uri) {
        viewModelScope.launch {
            repository.takePersistablePermission(lrcUri)
            val lrcStr = lrcUri.toString()
            val updatedTracks = _uiState.value.tracks.map {
                if (it.id == trackId) it.copy(lrcUriString = lrcStr) else it
            }
            val updatedQueue = _uiState.value.currentQueue.map {
                if (it.id == trackId) it.copy(lrcUriString = lrcStr) else it
            }
            val updatedCurrent = _uiState.value.currentTrack?.let {
                if (it.id == trackId) it.copy(lrcUriString = lrcStr) else it
            }
            repository.saveLibrary(updatedTracks)
            _uiState.update {
                it.copy(
                    tracks = updatedTracks,
                    currentQueue = updatedQueue,
                    currentTrack = updatedCurrent,
                    statusMessage = "已为曲目匹配本地歌词"
                )
            }
            if (updatedCurrent?.id == trackId) {
                loadLyricsFor(updatedCurrent, _uiState.value.currentPositionMs)
            }
        }
    }

    fun adjustLyricOffset(deltaMs: Long) {
        val current = _uiState.value.currentTrack ?: return
        val next = (_uiState.value.lyricOffsetMs + deltaMs).coerceIn(-15_000L, 15_000L)
        repository.saveLyricOffsetMs(current.id, next)
        _uiState.update { state ->
            state.copy(
                lyricOffsetMs = next,
                activeLyricIndex = findActiveLyricIndex(state.lyrics, state.currentPositionMs, next)
            )
        }
    }

    fun resetLyricOffset() {
        val current = _uiState.value.currentTrack ?: return
        repository.saveLyricOffsetMs(current.id, 0L)
        _uiState.update { state ->
            state.copy(
                lyricOffsetMs = 0L,
                activeLyricIndex = findActiveLyricIndex(state.lyrics, state.currentPositionMs, 0L)
            )
        }
    }

    /**
     * Sleep timer with 5-second smooth audio fade-out before pausing.
     */
    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        mediaController?.volume = 1f

        when (option) {
            SleepTimerOption.OFF -> {
                _uiState.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepRemainingMs = 0L,
                        statusMessage = "已关闭睡眠定时"
                    )
                }
            }
            SleepTimerOption.END_OF_TRACK -> {
                _uiState.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.END_OF_TRACK,
                        sleepRemainingMs = 0L,
                        statusMessage = "本首曲目播完后将自动停止"
                    )
                }
            }
            else -> {
                val totalMs = option.minutes * 60_000L
                val endTimeMs = System.currentTimeMillis() + totalMs
                _uiState.update {
                    it.copy(
                        sleepTimerOption = option,
                        sleepRemainingMs = totalMs,
                        statusMessage = "已开启 ${option.label}睡眠定时"
                    )
                }
                sleepTimerJob = viewModelScope.launch {
                    while (isActive) {
                        val rem = (endTimeMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        _uiState.update { it.copy(sleepRemainingMs = rem) }
                        if (rem <= 5_000L && rem > 0L) {
                            val vol = (rem / 5_000f).coerceIn(0.05f, 1f)
                            mediaController?.volume = vol
                        }
                        if (rem == 0L) {
                            mediaController?.pause()
                            mediaController?.volume = 1f
                            _uiState.update {
                                it.copy(
                                    sleepTimerOption = SleepTimerOption.OFF,
                                    sleepRemainingMs = 0L,
                                    isPlaying = false,
                                    statusMessage = "睡眠定时结束，已轻柔暂停播放"
                                )
                            }
                            break
                        }
                        delay(250L)
                    }
                }
            }
        }
    }

    fun cleanupInvalidTracks() {
        viewModelScope.launch {
            val all = _uiState.value.tracks
            if (all.isEmpty()) return@launch
            val invalidIds = repository.findInvalidTrackIds(all)
            if (invalidIds.isEmpty()) {
                _uiState.update { it.copy(statusMessage = "所有音频文件均可正常访问") }
                return@launch
            }
            val remaining = all.filterNot { it.id in invalidIds }
            repository.saveLibrary(remaining)
            val currentInvalid = _uiState.value.currentTrack?.id in invalidIds
            if (currentInvalid) {
                mediaController?.stop()
                mediaController?.clearMediaItems()
                repository.saveLastPlayback(null, 0L)
            }
            _uiState.update { state ->
                state.copy(
                    tracks = remaining,
                    currentQueue = state.currentQueue.filterNot { it.id in invalidIds },
                    currentTrack = if (currentInvalid) null else state.currentTrack,
                    isPlaying = if (currentInvalid) false else state.isPlaying,
                    lyrics = if (currentInvalid) emptyList() else state.lyrics,
                    activeLyricIndex = if (currentInvalid) -1 else state.activeLyricIndex,
                    statusMessage = "已清理 ${invalidIds.size} 首失效音频记录"
                )
            }
        }
    }

    fun setLockScreenEnabled(enabled: Boolean) {
        repository.setLockScreenEnabled(enabled)
        _uiState.update {
            it.copy(
                lockScreenEnabled = enabled,
                statusMessage = if (enabled) "已开启全屏锁屏，请在系统权限页允许锁屏显示与后台弹出" else "已关闭全屏锁屏"
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setFilter(filter: LibraryFilter) {
        _uiState.update { state ->
            val nextFolder = if (filter == LibraryFilter.FOLDERS) {
                state.selectedFolder ?: state.folders.firstOrNull()
            } else {
                null
            }
            state.copy(activeFilter = filter, selectedFolder = nextFolder)
        }
    }

    fun selectFolder(folderName: String?) {
        _uiState.update { it.copy(selectedFolder = folderName) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: SortOrder) {
        repository.saveSortOrder(order)
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun playTrackEnsurePlaying(track: Track, queue: List<Track> = _uiState.value.displayedTracks) {
        val controller = mediaController ?: return
        if (_uiState.value.currentTrack?.id == track.id && controller.mediaItemCount > 0) {
            if (!controller.isPlaying) {
                fadeInAndPlay(controller)
            }
            return
        }
        val startPos = if (_uiState.value.currentTrack?.id == track.id && pendingResumePositionMs > 0L) {
            val p = pendingResumePositionMs
            pendingResumePositionMs = 0L
            p
        } else {
            0L
        }
        startTrackInQueue(controller, track, queue, startPos)
    }

    fun playTrack(track: Track, queue: List<Track> = _uiState.value.displayedTracks) {
        val controller = mediaController ?: return
        if (_uiState.value.currentTrack?.id == track.id && controller.mediaItemCount > 0) {
            if (controller.isPlaying) fadeOutAndPause(controller) else fadeInAndPlay(controller)
            return
        }
        val startPos = if (_uiState.value.currentTrack?.id == track.id && pendingResumePositionMs > 0L) {
            val p = pendingResumePositionMs
            pendingResumePositionMs = 0L
            p
        } else {
            0L
        }
        startTrackInQueue(controller, track, queue, startPos)
    }

    private fun startTrackInQueue(
        controller: MediaController,
        track: Track,
        queue: List<Track>,
        startPositionMs: Long = 0L
    ) {
        fadeJob?.cancel()
        val effectiveQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        val mediaItems = effectiveQueue.map { buildMediaItem(it) }
        applyRepeatMode(controller, _uiState.value.playMode)
        controller.setMediaItems(mediaItems, targetIndex, startPositionMs)
        controller.prepare()
        fadeInAndPlay(controller)

        repository.saveLastPlayback(track.id, startPositionMs)
        val savedOffset = repository.loadLyricOffsetMs(track.id)

        _uiState.update {
            it.copy(
                currentQueue = effectiveQueue,
                currentTrack = track,
                isPlaying = true,
                currentPositionMs = startPositionMs,
                durationMs = track.durationMs,
                lyrics = emptyList(),
                activeLyricIndex = -1,
                lyricOffsetMs = savedOffset
            )
        }
        loadLyricsFor(track, startPositionMs)
        startProgressTicker()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        val current = _uiState.value.currentTrack
        if (current == null) {
            val first = _uiState.value.displayedTracks.firstOrNull() ?: _uiState.value.tracks.firstOrNull()
            if (first != null) playTrackEnsurePlaying(first)
            return
        }
        if (controller.isPlaying) {
            fadeOutAndPause(controller)
        } else {
            if (controller.mediaItemCount == 0) {
                val startPos = pendingResumePositionMs.coerceAtLeast(_uiState.value.currentPositionMs)
                pendingResumePositionMs = 0L
                startTrackInQueue(controller, current, _uiState.value.currentQueue, startPos)
            } else {
                fadeInAndPlay(controller)
            }
        }
    }

    /**
     * 150ms smooth audio fade-in to eliminate harsh start pops.
     */
    private fun fadeInAndPlay(controller: MediaController) {
        fadeJob?.cancel()
        fadeJob = viewModelScope.launch {
            controller.volume = 0f
            controller.play()
            val steps = 8
            for (i in 1..steps) {
                delay(18L)
                controller.volume = i.toFloat() / steps.toFloat()
            }
            controller.volume = 1f
        }
    }

    /**
     * 150ms smooth audio fade-out before pausing, then restores volume to 1f.
     */
    private fun fadeOutAndPause(controller: MediaController) {
        fadeJob?.cancel()
        fadeJob = viewModelScope.launch {
            val startVol = controller.volume.coerceIn(0.1f, 1f)
            val steps = 8
            for (i in (steps - 1) downTo 0) {
                controller.volume = startVol * (i.toFloat() / steps.toFloat())
                delay(18L)
            }
            controller.pause()
            controller.volume = 1f
        }
    }

    fun skipNext() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            val queue = _uiState.value.currentQueue
            val currentIdx = queue.indexOfFirst { it.id == _uiState.value.currentTrack?.id }
            val next = queue.getOrNull((currentIdx + 1) % queue.size.coerceAtLeast(1))
            if (next != null) startTrackInQueue(controller, next, queue)
            return
        }
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
            fadeInAndPlay(controller)
        } else if (controller.mediaItemCount > 0) {
            controller.seekTo(0, 0L)
            fadeInAndPlay(controller)
        }
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            val queue = _uiState.value.currentQueue
            val currentIdx = queue.indexOfFirst { it.id == _uiState.value.currentTrack?.id }
            if (queue.isNotEmpty()) {
                val prevIdx = if (currentIdx <= 0) queue.lastIndex else currentIdx - 1
                startTrackInQueue(controller, queue[prevIdx], queue)
            }
            return
        }
        if (controller.currentPosition > 3_500L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
            fadeInAndPlay(controller)
        } else if (controller.mediaItemCount > 0) {
            controller.seekTo(controller.mediaItemCount - 1, 0L)
            fadeInAndPlay(controller)
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val clamped = positionMs.coerceIn(0L, _uiState.value.durationMs.coerceAtLeast(1L))
        if (controller.mediaItemCount > 0) {
            controller.seekTo(clamped)
        } else {
            pendingResumePositionMs = clamped
        }
        _uiState.value.currentTrack?.let { repository.saveLastPlayback(it.id, clamped) }
        _uiState.update { state ->
            state.copy(
                currentPositionMs = clamped,
                activeLyricIndex = findActiveLyricIndex(state.lyrics, clamped, state.lyricOffsetMs)
            )
        }
    }

    fun togglePlayMode() {
        val nextMode = when (_uiState.value.playMode) {
            PlayMode.SEQUENTIAL -> PlayMode.SINGLE_LOOP
            PlayMode.SINGLE_LOOP -> PlayMode.SEQUENTIAL
        }
        repository.savePlayMode(nextMode)
        mediaController?.let { applyRepeatMode(it, nextMode) }
        val label = if (nextMode == PlayMode.SINGLE_LOOP) "单曲循环" else "顺序播放"
        _uiState.update {
            it.copy(
                playMode = nextMode,
                statusMessage = "已切换为$label"
            )
        }
    }

    fun toggleFavorite(trackId: String) {
        viewModelScope.launch {
            val updatedTracks = _uiState.value.tracks.map {
                if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it
            }
            val updatedQueue = _uiState.value.currentQueue.map {
                if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it
            }
            val updatedCurrent = _uiState.value.currentTrack?.let {
                if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it
            }
            repository.saveLibrary(updatedTracks)
            _uiState.update {
                it.copy(
                    tracks = updatedTracks,
                    currentQueue = updatedQueue,
                    currentTrack = updatedCurrent
                )
            }
        }
    }

    fun removeTrack(trackId: String) {
        viewModelScope.launch {
            val updated = _uiState.value.tracks.filterNot { it.id == trackId }
            repository.saveLibrary(updated)
            val isCurrent = _uiState.value.currentTrack?.id == trackId
            if (isCurrent) {
                mediaController?.stop()
                mediaController?.clearMediaItems()
                repository.saveLastPlayback(null, 0L)
            }
            _uiState.update { state ->
                state.copy(
                    tracks = updated,
                    currentQueue = state.currentQueue.filterNot { it.id == trackId },
                    currentTrack = if (isCurrent) null else state.currentTrack,
                    isPlaying = if (isCurrent) false else state.isPlaying,
                    lyrics = if (isCurrent) emptyList() else state.lyrics,
                    activeLyricIndex = if (isCurrent) -1 else state.activeLyricIndex,
                    statusMessage = "已从歌单移除"
                )
            }
        }
    }

    fun removeFolder(folderName: String) {
        viewModelScope.launch {
            val removedIds = _uiState.value.tracks
                .filter { it.folderName == folderName }
                .map { it.id }
                .toSet()
            if (removedIds.isEmpty()) return@launch
            val updated = _uiState.value.tracks.filterNot { it.id in removedIds }
            repository.saveLibrary(updated)
            val isCurrentRemoved = _uiState.value.currentTrack?.id in removedIds
            if (isCurrentRemoved) {
                mediaController?.stop()
                mediaController?.clearMediaItems()
                repository.saveLastPlayback(null, 0L)
            }
            val remainingFolders = updated.map { it.folderName }.distinct().sorted()
            val nextSelectedFolder = if (_uiState.value.selectedFolder == folderName) {
                remainingFolders.firstOrNull()
            } else {
                _uiState.value.selectedFolder
            }
            _uiState.update { state ->
                state.copy(
                    tracks = updated,
                    currentQueue = state.currentQueue.filterNot { it.id in removedIds },
                    currentTrack = if (isCurrentRemoved) null else state.currentTrack,
                    isPlaying = if (isCurrentRemoved) false else state.isPlaying,
                    lyrics = if (isCurrentRemoved) emptyList() else state.lyrics,
                    activeLyricIndex = if (isCurrentRemoved) -1 else state.activeLyricIndex,
                    selectedFolder = nextSelectedFolder,
                    statusMessage = "已清空「$folderName」歌单（${removedIds.size} 首）"
                )
            }
        }
    }

    fun clearLibrary() {
        viewModelScope.launch {
            sleepTimerJob?.cancel()
            mediaController?.stop()
            mediaController?.clearMediaItems()
            repository.saveLibrary(emptyList())
            repository.saveLastPlayback(null, 0L)
            _uiState.update {
                it.copy(
                    tracks = emptyList(),
                    currentQueue = emptyList(),
                    currentTrack = null,
                    isPlaying = false,
                    currentPositionMs = 0L,
                    durationMs = 0L,
                    lyrics = emptyList(),
                    activeLyricIndex = -1,
                    lyricOffsetMs = 0L,
                    sleepTimerOption = SleepTimerOption.OFF,
                    sleepRemainingMs = 0L,
                    selectedFolder = null,
                    searchQuery = "",
                    statusMessage = "已清空本地歌单"
                )
            }
        }
    }

    private fun loadLyricsFor(track: Track, initialPosMs: Long = _uiState.value.currentPositionMs) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val lines = repository.loadLyricsForTrack(track)
            if (_uiState.value.currentTrack?.id == track.id) {
                val pos = mediaController?.takeIf { it.mediaItemCount > 0 }?.currentPosition ?: initialPosMs
                val offset = _uiState.value.lyricOffsetMs
                _uiState.update {
                    it.copy(
                        lyrics = lines,
                        activeLyricIndex = findActiveLyricIndex(lines, pos, offset)
                    )
                }
            }
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && controller.isPlaying) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L }
                        ?: _uiState.value.durationMs
                    _uiState.update { state ->
                        state.copy(
                            currentPositionMs = pos,
                            durationMs = dur,
                            activeLyricIndex = findActiveLyricIndex(state.lyrics, pos, state.lyricOffsetMs)
                        )
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastSavedTickMs > 2500L) {
                        lastSavedTickMs = now
                        _uiState.value.currentTrack?.let { repository.saveLastPlayback(it.id, pos) }
                    }
                }
                delay(150L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun persistCurrentPosition() {
        val current = _uiState.value.currentTrack ?: return
        val pos = mediaController?.takeIf { it.mediaItemCount > 0 }?.currentPosition
            ?: _uiState.value.currentPositionMs
        repository.saveLastPlayback(current.id, pos)
    }

    private fun applyRepeatMode(controller: MediaController, mode: PlayMode) {
        controller.shuffleModeEnabled = false
        controller.repeatMode = when (mode) {
            PlayMode.SEQUENTIAL -> Player.REPEAT_MODE_ALL
            PlayMode.SINGLE_LOOP -> Player.REPEAT_MODE_ONE
        }
    }

    private fun buildMediaItem(track: Track): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)

        val artworkBytes = resolveSystemArtworkBytes(track)
        if (artworkBytes != null && artworkBytes.isNotEmpty()) {
            metadataBuilder.setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uriString))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private fun resolveSystemArtworkBytes(track: Track): ByteArray? {
        track.artCachePath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                runCatching { return file.readBytes() }
            }
        }
        return renderInitialCardBytes(track.initialChar, track.colorIndex)
    }

    private fun renderInitialCardBytes(initialChar: String, colorIndex: Int): ByteArray? {
        return try {
            val size = 256
            val bitmap = android.graphics.Bitmap.createBitmap(
                size,
                size,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(bitmap)
            val palettes = arrayOf(
                intArrayOf(0xFF8B6F5C.toInt(), 0xFF2A211D.toInt()),
                intArrayOf(0xFF4F667A.toInt(), 0xFF19222C.toInt()),
                intArrayOf(0xFF6B5B7B.toInt(), 0xFF211B29.toInt()),
                intArrayOf(0xFF4F6E5D.toInt(), 0xFF18241E.toInt()),
                intArrayOf(0xFF8E635A.toInt(), 0xFF2B1C19.toInt())
            )
            val choice = palettes[colorIndex.coerceIn(0, palettes.lastIndex)]
            val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    choice[0], choice[1],
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

            val sheenPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    size * 0.28f, size * 0.24f, size * 0.72f,
                    0x38FFFFFF, 0x00FFFFFF,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(size * 0.28f, size * 0.24f, size * 0.72f, sheenPaint)

            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xEBFFFFFF.toInt()
                textSize = size * 0.42f
                typeface = android.graphics.Typeface.create(
                    android.graphics.Typeface.SANS_SERIF,
                    android.graphics.Typeface.NORMAL
                )
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val fm = textPaint.fontMetrics
            val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(initialChar, size / 2f, baseline, textPaint)

            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            bitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun findActiveLyricIndex(
        lyrics: List<LyricLine>,
        positionMs: Long,
        offsetMs: Long = 0L
    ): Int {
        if (lyrics.isEmpty()) return -1
        val adjustedPos = positionMs + offsetMs
        var index = -1
        for (i in lyrics.indices) {
            if (lyrics[i].timeMs <= adjustedPos + 120L) {
                index = i
            } else {
                break
            }
        }
        return index
    }

    override fun onCleared() {
        persistCurrentPosition()
        sleepTimerJob?.cancel()
        fadeJob?.cancel()
        stopProgressTicker()
        lyricsJob?.cancel()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
