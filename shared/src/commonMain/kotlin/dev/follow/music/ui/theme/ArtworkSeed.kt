package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 从封面图取一个种子色，供 M3 动态配色生成整套色板。
 *
 * 取色需要解码图片，属于平台能力；取不到时回落到品牌色，保证界面永远有可用配色。
 */
@Composable
expect fun rememberArtworkSeedColor(url: String?, fallback: Color = DefaultSeedColor): Color
