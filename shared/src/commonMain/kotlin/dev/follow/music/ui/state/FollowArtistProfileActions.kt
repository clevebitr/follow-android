package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.ArtistNames
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.net.ArtistProfiles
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
