package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.ArtistNames
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.matchLocalTrack
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.net.ArtistProfiles
import dev.follow.music.net.NeteaseCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 获取歌手头像与简介，优先使用会话内缓存和磁盘缓存。 */
fun FollowAppState.loadArtistProfile(artistName: String) {
    // 接口按单个艺人检索，整串「A/B/C」无法搜到，因此取第一位作者。
    val name = ArtistNames.primary(artistName)
    if (name.isEmpty()) return
    if (artistProfile.artistName == name && (artistProfile.loading || artistProfile.profile != null)) return

    val token = ++profileRequestToken
    artistProfileCache[name]?.let { cached ->
        artistProfile = ArtistProfileState(artistName = name, profile = cached)
        return
    }

    artistProfile = ArtistProfileState(artistName = name, loading = true)
    scope.launch {
        // 目录缓存的读写都在后台执行，回到主线程时再校验请求编号。
        val cached = withContext(Dispatchers.Default) {
            RemoteCatalogStore.loadArtistProfileByName(name)
        }
        if (token != profileRequestToken) return@launch
        if (cached != null) {
            artistProfileCache[name] = cached.profile
            artistProfile = ArtistProfileState(artistName = name, profile = cached.profile)
            if (RemoteCatalogStore.isFresh(cached.fetchedAtMs)) return@launch
        }

        val hadCache = cached != null
        runCatching { ArtistProfiles.fetch(name) }
            .onSuccess { profile ->
                if (token != profileRequestToken) return@onSuccess
                if (profile == null) {
                    if (!hadCache) {
                        artistProfile = ArtistProfileState(artistName = name, failure = "没有找到这位歌手的资料")
                    }
                    return@onSuccess
                }
                artistProfileCache[name] = profile
                withContext(Dispatchers.Default) {
                    RemoteCatalogStore.saveArtistProfile(profile)
                    RemoteCatalogStore.saveArtistProfileByName(profile)
                }
                if (token != profileRequestToken) return@onSuccess
                artistProfile = ArtistProfileState(artistName = name, profile = profile)
            }
            .onFailure { error ->
                if (token != profileRequestToken) return@onFailure
                AppLog.warn("artist", "歌手资料获取失败：$name / ${error.message}")
                if (!hadCache) {
                    artistProfile = ArtistProfileState(
                        artistName = name,
                        failure = error.message?.takeIf { it.isNotBlank() } ?: "歌手资料获取失败",
                    )
                }
            }
    }
}

// ---------------------------------------------------------------- 艺术家与专辑详情

/** 打开艺术家详情层；已有 id 时直接用它，否则按名字解析。 */
fun FollowAppState.openArtist(name: String, artistId: Long? = null) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    pushDetail(DetailPage.Artist(clean, artistId))
}

/** 打开专辑详情页；本地曲目只有专辑名时传入空 id，进入后再按名称解析。 */
fun FollowAppState.openAlbum(albumId: Long? = null, name: String, artist: String = "") {
    if (albumId == null && name.isBlank()) return
    pushDetail(DetailPage.Album(name = name.trim(), artist = artist.trim(), albumId = albumId))
}

/** 点击整块入口时，有多位艺人则打开选择面板，只有一位则直接打开。 */
fun FollowAppState.openArtistPicker(artists: List<ArtistRef>) {
    val cleaned = artists.filter { it.name.isNotBlank() }
    when (cleaned.size) {
        0 -> return
        1 -> {
            openArtist(cleaned[0].name, cleaned[0].id)
            return
        }
    }
    artistPicker = ArtistPickerState(visible = true, artists = cleaned)
}

fun FollowAppState.dismissArtistPicker() {
    artistPicker = ArtistPickerState()
}

fun FollowAppState.pickArtist(artist: ArtistRef) {
    artistPicker = ArtistPickerState()
    openArtist(artist.name, artist.id)
}

/** 关闭最上层的详情页；返回 false 表示详情层已空。 */
fun FollowAppState.popDetail(): Boolean {
    if (detailStack.isEmpty()) return false
    detailToken += 1
    detailStack = detailStack.dropLast(1)
    // 栈为空时不清空详情数据：退出动画期间仍需绘制上一页，下次打开会重新覆盖。
    when (val top = detailStack.lastOrNull()) {
        null -> Unit
        is DetailPage.Artist -> loadArtistDetail(top)
        is DetailPage.Album -> loadAlbumDetail(top)
    }
    return true
}

/** 刷新最上层详情页，忽略缓存有效期重新请求。 */
fun FollowAppState.refreshTopDetail() {
    when (val top = detailStack.lastOrNull()) {
        is DetailPage.Artist -> loadArtistDetail(top, forceRefresh = true)
        is DetailPage.Album -> loadAlbumDetail(top, forceRefresh = true)
        null -> Unit
    }
}

fun FollowAppState.loadMoreArtistAlbums() {
    val state = artistDetail
    val artistId = state.artistId ?: return
    if (state.loadingMoreAlbums || !state.albumsHasMore) return
    val token = detailToken
    scope.launch { fetchArtistAlbums(artistId, offset = state.albums.size, replace = false, token = token) }
}

fun FollowAppState.loadMoreArtistSongs() {
    val state = artistDetail
    val artistId = state.artistId ?: return
    if (state.loadingMoreSongs || !state.songsHasMore) return
    val token = detailToken
    scope.launch { fetchArtistSongs(artistId, offset = state.songs.size, replace = false, token = token) }
}

/** 用本地曲库中的曲目播放远程歌曲；找不到时提示需要数据来源，不自动抓取音频。 */
fun FollowAppState.playRemoteSong(song: RemoteSong) {
    val matched = matchLocalTrack(library.tracks, song)
    if (matched == null) {
        notify("需要数据来源：先在曲库导入《${song.title}》的链接")
        return
    }
    play(matched)
}

private fun FollowAppState.pushDetail(page: DetailPage) {
    detailStack = detailStack + page
    when (page) {
        is DetailPage.Artist -> loadArtistDetail(page)
        is DetailPage.Album -> loadAlbumDetail(page)
    }
}

private fun FollowAppState.isCurrentDetail(page: DetailPage, token: Long): Boolean =
    token == detailToken && detailStack.lastOrNull() == page

private fun FollowAppState.loadArtistDetail(page: DetailPage.Artist, forceRefresh: Boolean = false) {
    detailToken += 1
    val token = detailToken
    artistDetail = if (forceRefresh) {
        artistDetail.copy(refreshing = true)
    } else {
        ArtistDetailState(name = page.name, artistId = page.artistId)
    }
    scope.launch { runArtistDetailLoad(page, forceRefresh, token) }
}

private suspend fun FollowAppState.runArtistDetailLoad(page: DetailPage.Artist, forceRefresh: Boolean, token: Long) {
    if (!isCurrentDetail(page, token)) return
    val name = page.name
    var id = page.artistId
    val cachedByName = if (id == null) {
        withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistProfileByName(name) }
    } else {
        null
    }
    if (id == null) id = cachedByName?.profile?.artistId

    val cachedProfile = (id?.let { artistId ->
        withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistProfile(artistId) }
    }) ?: cachedByName
    val cachedAlbums = id?.let { artistId ->
        withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistAlbums(artistId) }
    }
    val cachedSongs = id?.let { artistId ->
        withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistSongs(artistId) }
    }
    if (cachedProfile != null || cachedAlbums != null || cachedSongs != null) {
        artistDetail = artistDetail.copy(
            artistId = id ?: artistDetail.artistId,
            profile = cachedProfile?.profile ?: artistDetail.profile,
            albums = cachedAlbums?.albums ?: artistDetail.albums,
            albumsHasMore = cachedAlbums?.hasMore ?: artistDetail.albumsHasMore,
            songs = cachedSongs?.songs ?: artistDetail.songs,
            songsTotal = cachedSongs?.total ?: artistDetail.songsTotal,
            songsHasMore = cachedSongs?.hasMore ?: artistDetail.songsHasMore,
        )
    }

    val profileFresh = !forceRefresh && cachedProfile?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
    val albumsFresh = !forceRefresh && cachedAlbums?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
    val songsFresh = !forceRefresh && cachedSongs?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
    if (id != null && profileFresh && albumsFresh && songsFresh) {
        if (isCurrentDetail(page, token)) artistDetail = artistDetail.copy(refreshing = false)
        return
    }

    if (id == null || !profileFresh) {
        if (isCurrentDetail(page, token)) {
            artistDetail = artistDetail.copy(profileLoading = true, profileFailure = null)
        }
        val fetched = runCatching {
            if (id != null) ArtistProfiles.fetchById(id, name) else ArtistProfiles.fetch(name)
        }
        val profile = fetched.getOrNull()
        if (!isCurrentDetail(page, token)) return
        if (profile != null) {
            id = profile.artistId ?: id
            artistProfileCache[profile.name] = profile
            withContext(Dispatchers.Default) {
                RemoteCatalogStore.saveArtistProfile(profile)
                RemoteCatalogStore.saveArtistProfileByName(profile)
            }
            artistDetail = artistDetail.copy(
                artistId = id,
                profile = profile,
                profileLoading = false,
                profileFailure = null,
            )
        } else {
            val message = fetched.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                ?: "没有找到这位歌手的资料"
            AppLog.warn("artist", "艺术家详情拉取失败：$name / $message")
            artistDetail = artistDetail.copy(
                artistId = id,
                profileLoading = false,
                profileFailure = if (artistDetail.profile != null) null else message,
            )
            if (id == null) {
                artistDetail = artistDetail.copy(refreshing = false)
                return
            }
        }
    }

    val artistId = id ?: run {
        if (isCurrentDetail(page, token)) {
            artistDetail = artistDetail.copy(refreshing = false, profileLoading = false)
        }
        return
    }
    if (!albumsFresh) fetchArtistAlbums(artistId, offset = 0, replace = true, token = token)
    if (!songsFresh) fetchArtistSongs(artistId, offset = 0, replace = true, token = token)
    if (isCurrentDetail(page, token)) artistDetail = artistDetail.copy(refreshing = false)
}

private suspend fun FollowAppState.fetchArtistAlbums(artistId: Long, offset: Int, replace: Boolean, token: Long) {
    if (!isCurrentArtistLoad(artistId, token)) return
    if (replace) {
        artistDetail = artistDetail.copy(albumsLoading = true, albumsFailure = null, loadingMoreAlbums = false)
    } else {
        if (artistDetail.loadingMoreAlbums) return
        artistDetail = artistDetail.copy(loadingMoreAlbums = true, albumsFailure = null)
    }

    runCatching { NeteaseCatalog.albums(artistId, offset) }
        .onSuccess { page ->
            if (!isCurrentArtistLoad(artistId, token)) return
            val merged = ((if (replace) emptyList() else artistDetail.albums) + page.items)
                .distinctBy { it.id }
            withContext(Dispatchers.Default) {
                RemoteCatalogStore.saveArtistAlbums(artistId, merged, page.hasMore)
            }
            artistDetail = artistDetail.copy(
                albums = merged,
                albumsHasMore = page.hasMore,
                albumsLoading = false,
                loadingMoreAlbums = false,
                albumsFailure = null,
            )
        }
        .onFailure { error ->
            if (!isCurrentArtistLoad(artistId, token)) return
            val message = error.message?.takeIf { it.isNotBlank() } ?: "专辑列表拉取失败"
            AppLog.warn("artist", "歌手专辑拉取失败：$artistId / $message")
            // 首次拉取且有旧缓存时不提示错误；翻页失败要显示错误，
            // 避免滚动到底部时自动重试形成循环。
            val keepStaleSilently = replace && artistDetail.albums.isNotEmpty()
            artistDetail = artistDetail.copy(
                albumsLoading = false,
                loadingMoreAlbums = false,
                albumsFailure = if (keepStaleSilently) null else message,
            )
        }
}

private suspend fun FollowAppState.fetchArtistSongs(artistId: Long, offset: Int, replace: Boolean, token: Long) {
    if (!isCurrentArtistLoad(artistId, token)) return
    if (replace) {
        artistDetail = artistDetail.copy(songsLoading = true, songsFailure = null, loadingMoreSongs = false)
    } else {
        if (artistDetail.loadingMoreSongs) return
        artistDetail = artistDetail.copy(loadingMoreSongs = true, songsFailure = null)
    }

    runCatching { NeteaseCatalog.songs(artistId, offset) }
        .onSuccess { page ->
            if (!isCurrentArtistLoad(artistId, token)) return
            val merged = ((if (replace) emptyList() else artistDetail.songs) + page.items)
                .distinctBy { it.id }
            withContext(Dispatchers.Default) {
                RemoteCatalogStore.saveArtistSongs(artistId, merged, page.total, page.hasMore)
            }
            artistDetail = artistDetail.copy(
                songs = merged,
                songsTotal = page.total,
                songsHasMore = page.hasMore,
                songsLoading = false,
                loadingMoreSongs = false,
                songsFailure = null,
            )
        }
        .onFailure { error ->
            if (!isCurrentArtistLoad(artistId, token)) return
            val message = error.message?.takeIf { it.isNotBlank() } ?: "歌曲列表拉取失败"
            AppLog.warn("artist", "歌手歌曲拉取失败：$artistId / $message")
            val keepStaleSilently = replace && artistDetail.songs.isNotEmpty()
            artistDetail = artistDetail.copy(
                songsLoading = false,
                loadingMoreSongs = false,
                songsFailure = if (keepStaleSilently) null else message,
            )
        }
}

private fun FollowAppState.isCurrentArtistLoad(artistId: Long, token: Long): Boolean =
    token == detailToken && artistDetail.artistId == artistId

private fun FollowAppState.loadAlbumDetail(page: DetailPage.Album, forceRefresh: Boolean = false) {
    detailToken += 1
    val token = detailToken
    albumDetail = if (forceRefresh) {
        albumDetail.copy(refreshing = true)
    } else {
        AlbumDetailState(name = page.name, artist = page.artist, albumId = page.albumId)
    }
    scope.launch { runAlbumDetailLoad(page, forceRefresh, token) }
}

private suspend fun FollowAppState.runAlbumDetailLoad(page: DetailPage.Album, forceRefresh: Boolean, token: Long) {
    if (!isCurrentDetail(page, token)) return
    var id = page.albumId
    if (id == null) {
        id = withContext(Dispatchers.Default) {
            RemoteCatalogStore.loadAlbumId(page.artist, page.name)?.id
        }
        if (id == null) {
            if (isCurrentDetail(page, token)) {
                albumDetail = albumDetail.copy(loading = true, failure = null)
            }
            val resolvedResult = runCatching {
                NeteaseCatalog.resolveAlbumId(page.artist, page.name)
            }
            val resolved = resolvedResult.getOrNull()
            if (!isCurrentDetail(page, token)) return
            if (resolved == null) {
                val message = resolvedResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: "没有找到这张专辑"
                albumDetail = albumDetail.copy(loading = false, refreshing = false, failure = message)
                return
            }
            withContext(Dispatchers.Default) {
                RemoteCatalogStore.saveAlbumId(page.artist, page.name, resolved)
            }
            id = resolved
        }
    }
    val albumId = id

    val cached = withContext(Dispatchers.Default) { RemoteCatalogStore.loadAlbum(albumId) }
    if (cached != null) {
        if (isCurrentDetail(page, token)) {
            albumDetail = albumDetail.copy(
                albumId = albumId,
                detail = cached.album,
                loading = false,
                failure = null,
            )
        }
        if (!forceRefresh && RemoteCatalogStore.isFresh(cached.fetchedAtMs)) {
            if (isCurrentDetail(page, token)) albumDetail = albumDetail.copy(refreshing = false)
            return
        }
    } else if (isCurrentDetail(page, token)) {
        albumDetail = albumDetail.copy(albumId = albumId, loading = true, failure = null)
    }

    runCatching { NeteaseCatalog.album(albumId) }
        .onSuccess { detail ->
            if (!isCurrentDetail(page, token)) return
            withContext(Dispatchers.Default) { RemoteCatalogStore.saveAlbum(detail) }
            albumDetail = albumDetail.copy(
                albumId = albumId,
                detail = detail,
                loading = false,
                refreshing = false,
                failure = null,
            )
        }
        .onFailure { error ->
            if (!isCurrentDetail(page, token)) return
            val message = error.message?.takeIf { it.isNotBlank() } ?: "专辑详情拉取失败"
            AppLog.warn("album", "专辑详情拉取失败：$albumId / $message")
            albumDetail = albumDetail.copy(
                albumId = albumId,
                loading = false,
                refreshing = false,
                failure = if (albumDetail.detail != null) null else message,
            )
        }
}
