package com.example.feature.musicsports.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.musicsports.ads.MusicSportsAdController
import com.example.feature.musicsports.data.*
import com.example.feature.musicsports.playback.MusicPlaybackController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MusicSportsRootTab { MUSIC, SPORTS }
enum class MusicSubTab { HOME, EXPLORE, SEARCH, DOWNLOADED, LIBRARY }
enum class SportsSubTab { HOME, LIVE, UPCOMING, RESULTS, FAVORITES }

class MusicSportsViewModel(application: Application) : AndroidViewModel(application) {

    val repository = MusicSportsRepository(application)
    val playbackController = MusicPlaybackController.getInstance(application)
    val adController = MusicSportsAdController(application)
    val musicDownloadManager = com.example.feature.musicsports.data.MusicDownloadManager.getInstance(application)
    val downloadedMusicTracks = musicDownloadManager.downloadedTracks
    val musicDownloadStates = musicDownloadManager.downloadStates

    private val _rootTab = MutableStateFlow(MusicSportsRootTab.MUSIC)
    val rootTab: StateFlow<MusicSportsRootTab> = _rootTab.asStateFlow()

    private val _musicTab = MutableStateFlow(MusicSubTab.HOME)
    val musicTab: StateFlow<MusicSubTab> = _musicTab.asStateFlow()

    private val _sportsTab = MutableStateFlow(SportsSubTab.HOME)
    val sportsTab: StateFlow<SportsSubTab> = _sportsTab.asStateFlow()

    private val _config = MutableStateFlow(MusicSportsConfig())
    val config: StateFlow<MusicSportsConfig> = _config.asStateFlow()

    // Music States
    private val _musicHome = MutableStateFlow(MusicHomeData())
    val musicHome: StateFlow<MusicHomeData> = _musicHome.asStateFlow()

    private val _musicLoading = MutableStateFlow(false)
    val musicLoading: StateFlow<Boolean> = _musicLoading.asStateFlow()

    private val _musicOffline = MutableStateFlow(false)
    val musicOffline: StateFlow<Boolean> = _musicOffline.asStateFlow()

    private val _musicError = MutableStateFlow<String?>(null)
    val musicError: StateFlow<String?> = _musicError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val searchTracks: StateFlow<List<MusicTrack>> = _searchTracks.asStateFlow()

    private val _searchArtists = MutableStateFlow<List<MusicArtist>>(emptyList())
    val searchArtists: StateFlow<List<MusicArtist>> = _searchArtists.asStateFlow()

    private val _searchAlbums = MutableStateFlow<List<MusicAlbum>>(emptyList())
    val searchAlbums: StateFlow<List<MusicAlbum>> = _searchAlbums.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _likedTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val likedTracks: StateFlow<List<MusicTrack>> = _likedTracks.asStateFlow()

    private val _recentlyPlayed = MutableStateFlow<List<MusicTrack>>(emptyList())
    val recentlyPlayed: StateFlow<List<MusicTrack>> = _recentlyPlayed.asStateFlow()

    private val _localTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val localTracks: StateFlow<List<MusicTrack>> = _localTracks.asStateFlow()

    private val _currentLyrics = MutableStateFlow(MusicLyrics())
    val currentLyrics: StateFlow<MusicLyrics> = _currentLyrics.asStateFlow()

    // Detail overlays (Artist / Album / Playlist)
    private val _selectedArtistDetail = MutableStateFlow<Pair<MusicArtist, List<MusicTrack>>?>(null)
    val selectedArtistDetail: StateFlow<Pair<MusicArtist, List<MusicTrack>>?> = _selectedArtistDetail.asStateFlow()

    private val _selectedAlbumDetail = MutableStateFlow<Pair<MusicAlbum, List<MusicTrack>>?>(null)
    val selectedAlbumDetail: StateFlow<Pair<MusicAlbum, List<MusicTrack>>?> = _selectedAlbumDetail.asStateFlow()

    private val _selectedPlaylistDetail = MutableStateFlow<Pair<MusicPlaylist, List<MusicTrack>>?>(null)
    val selectedPlaylistDetail: StateFlow<Pair<MusicPlaylist, List<MusicTrack>>?> = _selectedPlaylistDetail.asStateFlow()

    private val _nowPlayingOpen = MutableStateFlow(false)
    val nowPlayingOpen: StateFlow<Boolean> = _nowPlayingOpen.asStateFlow()

    // Sports States
    private val _selectedSport = MutableStateFlow("All")
    val selectedSport: StateFlow<String> = _selectedSport.asStateFlow()

    private val _sportsHome = MutableStateFlow(SportsHomeData())
    val sportsHome: StateFlow<SportsHomeData> = _sportsHome.asStateFlow()

    private val _sportsLoading = MutableStateFlow(false)
    val sportsLoading: StateFlow<Boolean> = _sportsLoading.asStateFlow()

    private val _sportsOffline = MutableStateFlow(false)
    val sportsOffline: StateFlow<Boolean> = _sportsOffline.asStateFlow()

    private val _sportsError = MutableStateFlow<String?>(null)
    val sportsError: StateFlow<String?> = _sportsError.asStateFlow()

    private val _favoriteTeams = MutableStateFlow<List<SportsTeam>>(emptyList())
    val favoriteTeams: StateFlow<List<SportsTeam>> = _favoriteTeams.asStateFlow()

    private val _teamSearchResults = MutableStateFlow<List<SportsTeam>>(emptyList())
    val teamSearchResults: StateFlow<List<SportsTeam>> = _teamSearchResults.asStateFlow()

    private val _selectedMatchDetail = MutableStateFlow<MatchDetailData?>(null)
    val selectedMatchDetail: StateFlow<MatchDetailData?> = _selectedMatchDetail.asStateFlow()

    private val _selectedMatchVideo = MutableStateFlow<SportsVideoInfo?>(null)
    val selectedMatchVideo: StateFlow<SportsVideoInfo?> = _selectedMatchVideo.asStateFlow()

    private val _isSportsVideoPlaying = MutableStateFlow(false)
    val isSportsVideoPlaying: StateFlow<Boolean> = _isSportsVideoPlaying.asStateFlow()

    private val _reminders = MutableStateFlow<List<SportsReminder>>(emptyList())
    val reminders: StateFlow<List<SportsReminder>> = _reminders.asStateFlow()

    private val _notificationPrefs = MutableStateFlow(SportsNotificationPrefs())
    val notificationPrefs: StateFlow<SportsNotificationPrefs> = _notificationPrefs.asStateFlow()

    private val _selectedTeamDetail = MutableStateFlow<TeamDetailData?>(null)
    val selectedTeamDetail: StateFlow<TeamDetailData?> = _selectedTeamDetail.asStateFlow()

    private val _musicRewardMessage = MutableStateFlow<String?>(null)
    val musicRewardMessage: StateFlow<String?> = _musicRewardMessage.asStateFlow()

    private var searchJob: Job? = null
    private var musicHomeJob: Job? = null
    private var sportsHomeJob: Job? = null
    private var sportsAutoRefreshJob: Job? = null
    private var searchSeq: Long = 0L
    private val listeningSessionId = java.util.UUID.randomUUID().toString().take(12)
    private var activeListeningSeconds = 0
    private var rewardIntervalIndex = 1

    init {
        _likedTracks.value = repository.getLikedTracks()
        _favoriteTeams.value = repository.getFavoriteTeams()
        _reminders.value = repository.getReminders()
        _notificationPrefs.value = repository.getNotificationPrefs()
        refreshAll()
        startMusicRewardTracker()
        scheduleSportsAutoRefresh()
    }

    private fun startMusicRewardTracker() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val st = playbackController.state.value
                val track = st.currentTrack
                // Count ONLY genuine active playback (exclude paused, buffering, stopped, error)
                if (track != null && st.isPlaying && !st.isBuffering && st.error == null) {
                    activeListeningSeconds++
                    if (activeListeningSeconds >= 180) {
                        val secsToSend = activeListeningSeconds
                        val idxToSend = rewardIntervalIndex
                        activeListeningSeconds = 0
                        rewardIntervalIndex++
                        val (awarded, pts) = repository.submitMusicRewardHeartbeat(
                            sessionId = listeningSessionId,
                            trackId = track.id,
                            activeSeconds = secsToSend,
                            intervalIndex = idxToSend,
                        )
                        if (awarded && pts > 0) {
                            _musicRewardMessage.value = "+$pts PV Coins earned for listening!"
                        }
                    }
                }
            }
        }
    }

    fun clearMusicRewardMessage() { _musicRewardMessage.value = null }

    fun selectRootTab(tab: MusicSportsRootTab) { _rootTab.value = tab }
    fun selectMusicTab(tab: MusicSubTab) { _musicTab.value = tab }
    fun selectSportsTab(tab: SportsSubTab) { _sportsTab.value = tab }
    fun setNowPlayingOpen(open: Boolean) { _nowPlayingOpen.value = open }
    fun setSportsVideoPlaying(playing: Boolean) { _isSportsVideoPlaying.value = playing }

    fun refreshAll() {
        viewModelScope.launch {
            _config.value = repository.fetchConfig()
        }
        loadMusicHome()
        loadSportsHome()
    }

    fun loadMusicHome(force: Boolean = false) {
        if (!force && musicHomeJob?.isActive == true) return
        if (force) musicHomeJob?.cancel()
        musicHomeJob = viewModelScope.launch {
            val hasCurrentData = _musicHome.value.trending.isNotEmpty() || _musicHome.value.sections.isNotEmpty()
            if (!hasCurrentData || force) {
                _musicLoading.value = true
            }
            _musicError.value = null
            repository.fetchMusicHome().onSuccess { (data, offline) ->
                _musicHome.value = data
                _musicOffline.value = offline
                _musicError.value = null
            }.onFailure { err ->
                if (!hasCurrentData) {
                    _musicError.value = err.message ?: "Failed to load music."
                } else {
                    _musicOffline.value = true
                    if (force) {
                        _musicError.value = err.message ?: "Failed to refresh music."
                    }
                }
            }
            _musicLoading.value = false
        }
    }

    fun onMusicSearchChange(q: String) {
        _searchQuery.value = q
        searchJob?.cancel()
        val seq = ++searchSeq
        val trimmed = q.trim()
        if (trimmed.isEmpty()) {
            _searchLoading.value = false
            _searchTracks.value = emptyList()
            _searchArtists.value = emptyList()
            _searchAlbums.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(220L)
            if (seq != searchSeq) return@launch
            _searchLoading.value = true
            repository.searchMusic(trimmed).onSuccess { (t, a, al) ->
                if (seq == searchSeq) {
                    _searchTracks.value = t
                    _searchArtists.value = a
                    _searchAlbums.value = al
                }
            }
            if (seq == searchSeq) {
                _searchLoading.value = false
            }
        }
    }

    fun playTrackFromList(track: MusicTrack, list: List<MusicTrack>) {
        val localDownloaded = musicDownloadManager.getDownloadedTrack(track.id)?.toPlayableLocalTrack()
        if (localDownloaded == null && (
                track.playbackType == PlaybackCapabilityType.UNAVAILABLE ||
                    track.playbackType == PlaybackCapabilityType.SUBSCRIPTION_REQUIRED ||
                    track.playbackType == PlaybackCapabilityType.REGION_RESTRICTED
                )
        ) {
            return
        }
        viewModelScope.launch {
            val resolvedUrl = localDownloaded?.streamUrl
                ?: repository.resolveAuthorizedPlaybackUrl(track).getOrNull()
                ?: track.streamUrl
            if (resolvedUrl.isBlank()) return@launch
            val updatedList = list.map { item ->
                val dl = musicDownloadManager.getDownloadedTrack(item.id)?.toPlayableLocalTrack()
                when {
                    item.id == track.id -> item.copy(streamUrl = resolvedUrl)
                    dl != null -> dl
                    else -> item
                }
            }.filter { it.streamUrl.isNotBlank() }
            val startIdx = updatedList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            playbackController.playQueue(updatedList, startIdx)
            _nowPlayingOpen.value = true
            val rec = _recentlyPlayed.value.toMutableList()
            rec.removeAll { it.id == track.id }
            rec.add(0, localDownloaded ?: track)
            _recentlyPlayed.value = rec.take(25)

            if (localDownloaded == null && !track.id.startsWith("local_")) {
                val (_, lyrics) = repository.fetchTrackDetailsAndLyrics(track.id)
                _currentLyrics.value = lyrics
            } else {
                _currentLyrics.value = MusicLyrics()
            }
        }
    }

    fun playDownloadedTrack(
        entry: com.example.feature.musicsports.data.DownloadedMusicEntry,
        allEntries: List<com.example.feature.musicsports.data.DownloadedMusicEntry>
    ) {
        val playableList = allEntries.map { it.toPlayableLocalTrack() }
        val startIdx = playableList.indexOfFirst { it.id == entry.track.id }.coerceAtLeast(0)
        playbackController.playQueue(playableList, startIdx)
        _nowPlayingOpen.value = true
        _currentLyrics.value = MusicLyrics()
    }

    fun downloadMusicTrack(track: MusicTrack) {
        musicDownloadManager.downloadTrack(track)
    }

    fun pauseMusicDownload(trackId: String) {
        musicDownloadManager.pauseDownload(trackId)
    }

    fun resumeMusicDownload(track: MusicTrack) {
        musicDownloadManager.resumeDownload(track)
    }

    fun deleteDownloadedMusic(trackId: String) {
        viewModelScope.launch {
            musicDownloadManager.deleteDownloadedTrack(trackId)
        }
    }

    fun clearAllDownloadedMusic() {
        viewModelScope.launch {
            musicDownloadManager.clearAllDownloads()
        }
    }

    fun refreshLyricsForCurrentTrack() {
        val cur = playbackController.state.value.currentTrack ?: return
        if (cur.id.startsWith("local_")) {
            _currentLyrics.value = MusicLyrics()
            return
        }
        viewModelScope.launch {
            val (_, lyrics) = repository.fetchTrackDetailsAndLyrics(cur.id)
            _currentLyrics.value = lyrics
        }
    }

    fun toggleLike(track: MusicTrack) {
        _likedTracks.value = repository.toggleLikeTrack(track)
    }

    fun scanLocalMusic() {
        viewModelScope.launch {
            _localTracks.value = repository.loadLocalDeviceTracks()
        }
    }

    fun openArtist(artistId: String) {
        viewModelScope.launch {
            repository.fetchArtist(artistId).onSuccess { _selectedArtistDetail.value = it }
        }
    }

    fun openAlbum(albumId: String) {
        viewModelScope.launch {
            repository.fetchAlbum(albumId).onSuccess { _selectedAlbumDetail.value = it }
        }
    }

    fun openPlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.fetchPlaylist(playlistId).onSuccess { _selectedPlaylistDetail.value = it }
        }
    }

    fun closeMusicDetails() {
        _selectedArtistDetail.value = null
        _selectedAlbumDetail.value = null
        _selectedPlaylistDetail.value = null
    }

    // ==================== SPORTS ====================

    private fun scheduleSportsAutoRefresh() {
        sportsAutoRefreshJob?.cancel()
        sportsAutoRefreshJob = viewModelScope.launch {
            val delayMs = SportsFeedProcessor.nextRefreshDelayMs(_sportsHome.value)
            delay(delayMs)
            if (_rootTab.value == MusicSportsRootTab.SPORTS || _sportsHome.value.live.isNotEmpty() || _sportsHome.value.upcoming.isNotEmpty()) {
                loadSportsHome(sportFilter = _selectedSport.value, silent = true)
            } else {
                scheduleSportsAutoRefresh()
            }
        }
    }

    fun selectSport(sport: String) {
        _selectedSport.value = sport
        loadSportsHome(sportFilter = sport, silent = false)
    }

    fun loadSportsHome(sportFilter: String = _selectedSport.value, silent: Boolean = false) {
        if (silent && sportsHomeJob?.isActive == true) return
        if (!silent) sportsHomeJob?.cancel()
        sportsHomeJob = viewModelScope.launch {
            val hasData = _sportsHome.value.live.isNotEmpty() ||
                _sportsHome.value.upcoming.isNotEmpty() ||
                _sportsHome.value.results.isNotEmpty()
            if (!silent || !hasData) {
                _sportsLoading.value = true
            }
            _sportsError.value = null
            repository.fetchSportsHome(sportFilter).onSuccess { (data, offline) ->
                _sportsHome.value = data
                _sportsOffline.value = offline
                scheduleSportsAutoRefresh()
            }.onFailure { err ->
                if (!hasData) {
                    _sportsError.value = err.message ?: "Failed to load sports."
                }
                scheduleSportsAutoRefresh()
            }
            _sportsLoading.value = false
        }
    }

    fun searchTeams(query: String) {
        viewModelScope.launch {
            _teamSearchResults.value = repository.searchTeams(query)
        }
    }

    fun toggleFavoriteTeam(team: SportsTeam) {
        _favoriteTeams.value = repository.toggleFavoriteTeam(team)
    }

    fun openMatch(match: SportsMatch) {
        viewModelScope.launch {
            _selectedMatchDetail.value = MatchDetailData(match = match)
            _selectedMatchVideo.value = null
            launch {
                repository.fetchMatchDetails(match.id).onSuccess { _selectedMatchDetail.value = it }
            }
            launch {
                _selectedMatchVideo.value = repository.fetchMatchVideo(match.id)
            }
        }
    }

    fun closeMatch() {
        _selectedMatchDetail.value = null
        _selectedMatchVideo.value = null
        _isSportsVideoPlaying.value = false
    }

    fun toggleMatchReminder(match: SportsMatch) {
        val prefs = _notificationPrefs.value
        val current = _reminders.value.toMutableList()
        val existing = current.firstOrNull { it.matchId == match.id }
        val ctx = getApplication<Application>()
        if (existing != null) {
            current.removeAll { it.matchId == match.id }
            com.example.feature.musicsports.notifications.SportsReminderManager.cancelReminder(
                ctx,
                match.id,
                existing.remindBeforeMinutes
            )
        } else {
            val reminder = SportsReminder(
                matchId = match.id,
                title = "${match.homeTeam} vs ${match.awayTeam}",
                competition = match.competition,
                kickoffUtc = match.startTimeUtc,
                remindBeforeMinutes = prefs.defaultRemindMinutes,
                enabled = true,
            )
            current.add(0, reminder)
            if (prefs.enabled && prefs.remindersEnabled) {
                com.example.feature.musicsports.notifications.SportsReminderManager.scheduleReminder(ctx, reminder)
            }
        }
        _reminders.value = current
        repository.saveReminders(current)
    }

    fun updateNotificationPrefs(newPrefs: SportsNotificationPrefs) {
        _notificationPrefs.value = newPrefs
        repository.saveNotificationPrefs(newPrefs)
    }

    fun openTeam(teamId: String) {
        if (teamId.isBlank()) return
        viewModelScope.launch {
            repository.fetchTeamDetails(teamId).onSuccess {
                _selectedTeamDetail.value = it
            }
        }
    }

    fun closeTeam() {
        _selectedTeamDetail.value = null
    }
}
