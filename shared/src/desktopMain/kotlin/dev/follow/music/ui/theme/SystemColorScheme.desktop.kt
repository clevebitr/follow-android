package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 桌面端的系统动态取色：读取 Windows 强调色作为种子生成整套配色。
 *
 * 读不到强调色时返回 null，由主题回退到封面取色或预设方案。
 */
@Composable
actual fun systemColorScheme(isDark: Boolean): ColorScheme? {
    // 强调色需要查询注册表，放到后台线程读取，避免阻塞首帧组合。
    val seed by produceState<Color?>(null) {
        value = withContext(Dispatchers.IO) { WindowsAccent.seed() }
    }
    val resolved = seed ?: return null
    val scheme by produceState<ColorScheme?>(null, resolved, isDark) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                dynamicColorScheme(
                    seedColor = resolved,
                    isDark = isDark,
                    isAmoled = false,
                    style = PaletteStyle.TonalSpot,
                )
            }.getOrNull()
        }
    }
    return scheme
}

/** Windows 强调色：读取一次后缓存，供系统配色来源使用。 */
private object WindowsAccent {

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var cached: Color? = null

    @Synchronized
    fun seed(): Color? {
        if (loaded) return cached
        loaded = true
        cached = runCatching { readAccentColor() }.getOrNull()
        return cached
    }

    /** 优先读取 DWM 的 AccentColor（0xAABBGGRR），缺失时退回 ColorizationColor（0xAARRGGBB）。 */
    private fun readAccentColor(): Color? {
        val accent = queryDword(
            key = "HKCU\\Software\\Microsoft\\Windows\\DWM",
            value = "AccentColor",
        )
        if (accent != null) {
            val red = accent and 0xFF
            val green = (accent shr 8) and 0xFF
            val blue = (accent shr 16) and 0xFF
            return Color(red, green, blue)
        }
        val colorization = queryDword(
            key = "HKCU\\Software\\Microsoft\\Windows\\DWM",
            value = "ColorizationColor",
        ) ?: return null
        val red = (colorization shr 16) and 0xFF
        val green = (colorization shr 8) and 0xFF
        val blue = colorization and 0xFF
        return Color(red, green, blue)
    }

    private fun queryDword(key: String, value: String): Int? {
        val process = runCatching {
            ProcessBuilder("reg", "query", key, "/v", value)
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: return null
        val output = runCatching {
            process.inputStream.bufferedReader().use { it.readText() }
        }.getOrDefault("")
        runCatching { process.waitFor() }
        val match = Regex("""REG_DWORD\s+0x([0-9a-fA-F]+)""").find(output) ?: return null
        return match.groupValues[1].toLong(16).toInt()
    }
}
