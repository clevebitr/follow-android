package dev.follow.music.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Material 3 Expressive 排版标度：display / headline / title / body / label 各三档，共 15 个基线样式。
 *
 * emphasized 变体只调整字重与字距，字号和行高与基线样式一致（Material 2025-05 规范）。
 * Google Sans Flex 未开源，字族使用 [FontFamily.Default]，由系统提供；中文回落到系统的 Noto Sans CJK 字体。
 */
val FollowFontFamily: FontFamily = FontFamily.Default

private const val TRACK_DISPLAY_LARGE = -0.2f
private const val TRACK_TITLE_MEDIUM = 0.2f
private const val TRACK_TITLE_SMALL = 0.1f
private const val TRACK_BODY_LARGE = 0.5f
private const val TRACK_BODY_MEDIUM = 0.2f
private const val TRACK_BODY_SMALL = 0.4f
private const val TRACK_LABEL_MEDIUM = 0.5f
private const val TRACK_LABEL_SMALL = 0.5f

private fun style(
    size: Int,
    lineHeight: Int,
    tracking: Float,
    weight: FontWeight,
) = TextStyle(
    fontFamily = FollowFontFamily,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    fontWeight = weight,
)

/** 基线排版样式，供 [FollowTypography] 提供给 MaterialTheme。 */
object FollowTypeBaseline {
    val displayLarge = style(57, 64, TRACK_DISPLAY_LARGE, FontWeight.Normal)
    val displayMedium = style(45, 52, 0f, FontWeight.Normal)
    val displaySmall = style(36, 44, 0f, FontWeight.Normal)

    val headlineLarge = style(32, 40, 0f, FontWeight.Normal)
    val headlineMedium = style(28, 36, 0f, FontWeight.Normal)
    val headlineSmall = style(24, 32, 0f, FontWeight.Normal)

    val titleLarge = style(22, 28, 0f, FontWeight.Normal)
    val titleMedium = style(16, 24, TRACK_TITLE_MEDIUM, FontWeight.Medium)
    val titleSmall = style(14, 20, TRACK_TITLE_SMALL, FontWeight.Medium)

    val bodyLarge = style(16, 24, TRACK_BODY_LARGE, FontWeight.Normal)
    val bodyMedium = style(14, 20, TRACK_BODY_MEDIUM, FontWeight.Normal)
    val bodySmall = style(12, 16, TRACK_BODY_SMALL, FontWeight.Normal)

    val labelLarge = style(14, 20, TRACK_TITLE_SMALL, FontWeight.Medium)
    val labelMedium = style(12, 16, TRACK_LABEL_MEDIUM, FontWeight.Medium)
    val labelSmall = style(11, 16, TRACK_LABEL_SMALL, FontWeight.Medium)
}

/**
 * emphasized 排版样式：display、headline、title-large 与 body 的字重从 Regular 提高到 Medium，
 * title-medium、title-small 与所有 label 的字重从 Medium 提高到 Bold。
 */
object FollowTypeEmphasized {
    val displayLarge = style(57, 64, 0f, FontWeight.Medium)
    val displayMedium = style(45, 52, 0f, FontWeight.Medium)
    val displaySmall = style(36, 44, 0f, FontWeight.Medium)

    val headlineLarge = style(32, 40, 0f, FontWeight.Medium)
    val headlineMedium = style(28, 36, 0f, FontWeight.Medium)
    val headlineSmall = style(24, 32, 0f, FontWeight.Medium)

    val titleLarge = style(22, 28, 0f, FontWeight.Medium)
    val titleMedium = style(16, 24, 0.15f, FontWeight.Bold)
    val titleSmall = style(14, 20, TRACK_TITLE_SMALL, FontWeight.Bold)

    val bodyLarge = style(16, 24, 0.15f, FontWeight.Medium)
    val bodyMedium = style(14, 20, 0.25f, FontWeight.Medium)
    val bodySmall = style(12, 16, TRACK_BODY_SMALL, FontWeight.Medium)

    val labelLarge = style(14, 20, TRACK_TITLE_SMALL, FontWeight.Bold)
    val labelMedium = style(12, 16, TRACK_LABEL_MEDIUM, FontWeight.Bold)
    val labelSmall = style(11, 16, TRACK_LABEL_SMALL, FontWeight.Bold)
}

val FollowTypography = Typography(
    displayLarge = FollowTypeBaseline.displayLarge,
    displayMedium = FollowTypeBaseline.displayMedium,
    displaySmall = FollowTypeBaseline.displaySmall,
    headlineLarge = FollowTypeBaseline.headlineLarge,
    headlineMedium = FollowTypeBaseline.headlineMedium,
    headlineSmall = FollowTypeBaseline.headlineSmall,
    titleLarge = FollowTypeBaseline.titleLarge,
    titleMedium = FollowTypeBaseline.titleMedium,
    titleSmall = FollowTypeBaseline.titleSmall,
    bodyLarge = FollowTypeBaseline.bodyLarge,
    bodyMedium = FollowTypeBaseline.bodyMedium,
    bodySmall = FollowTypeBaseline.bodySmall,
    labelLarge = FollowTypeBaseline.labelLarge,
    labelMedium = FollowTypeBaseline.labelMedium,
    labelSmall = FollowTypeBaseline.labelSmall,
)
