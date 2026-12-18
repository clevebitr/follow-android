package dev.follow.music.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.follow.music.data.LocalFiles
import dev.follow.music.net.FollowJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// 封面配色缓存到文件，冷启动不中途换色
// agents see: .agents/memories/codes/ui-Theme.md#封面配色的本地缓存
/** 封面取色结果的本地缓存，记录封面地址、种子色与背景色相。 */
@Serializable
private data class CachedArtworkPalette(
    val url: String = "",
    val seedArgb: Int = 0,
    val swatchesArgb: List<Int> = emptyList(),
)

// 封面配色缓存到内存与文件，冷启动不换色
// agents see: .agents/memories/codes/ui-Theme.md#封面配色的本地缓存
/**
 * 最近一次封面取色结果的内存与文件缓存。
 *
 * 冷启动首次组合即可拿到上次的配色，避免取色在展开过渡刚结束时完成、
 * 触发整套配色重算让整棵界面重组；后台取色结果与缓存一致时不再写状态。
 */
object ArtworkPaletteCache {

    private const val FILE = "artwork-palette.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var cached: CachedArtworkPalette? = null

    /** 在启动后台读取中调用，提前把缓存读入内存；重复调用只读一次。 */
    @Synchronized
    fun preload() {
        if (loaded) return
        cached = runCatching {
            LocalFiles.read(FILE)?.let { FollowJson.decodeFromString(CachedArtworkPalette.serializer(), it) }
        }.getOrNull()
        loaded = true
    }

    /** 返回指定封面的缓存配色；地址为空、不匹配或缓存不可用时返回 null。 */
    fun find(url: String?): ArtworkPalette? {
        if (url.isNullOrBlank()) return null
        preload()
        val record = cached?.takeIf { it.url == url } ?: return null
        return ArtworkPalette(
            seed = Color(record.seedArgb),
            swatches = record.swatchesArgb.map { Color(it) },
        )
    }

    /** 记录最新取色结果；内存立即更新，文件在后台写入。 */
    fun store(url: String, palette: ArtworkPalette) {
        if (url.isBlank()) return
        // 没有任何可用色相时多半是解码失败，不把回落配色写成缓存。
        if (palette.swatches.isEmpty()) return
        val record = CachedArtworkPalette(
            url = url,
            seedArgb = palette.seed.toArgb(),
            swatchesArgb = palette.swatches.map { it.toArgb() },
        )
        preload()
        if (cached == record) return
        cached = record
        scope.launch {
            runCatching {
                LocalFiles.writeAtomic(FILE, FollowJson.encodeToString(CachedArtworkPalette.serializer(), record))
            }
        }
    }
}
