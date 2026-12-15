package dev.follow.music

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.WindowWidthClass
import dev.follow.music.ui.theme.windowSizeOf
import kotlin.test.Test
import kotlin.test.assertEquals

/** 窗口断点令牌：宽度档位、限宽上限与随之变化的列数。 */
class WindowSizeTest {

    @Test
    fun phoneKeepsFullWidthAndTwoColumns() {
        val phone = windowSizeOf(DpSize(392.dp, 850.dp))

        assertEquals(WindowWidthClass.Compact, phone.widthClass)
        // 上限大于可用宽度时令牌应退化成铺满，页面不必写手机分支。
        assertEquals(392.dp, phone.contentMaxWidth)
        assertEquals(392.dp, phone.barsMaxWidth)
        assertEquals(2, phone.statsColumns)
        assertEquals(104.dp, phone.libraryTileMinSize)
        assertEquals(392.dp, phone.playerMaxWidth)
        // 850 * 0.6 = 510，仍在上限内。
        assertEquals(510.dp, phone.sheetListMaxHeight)
    }

    @Test
    fun tabletCapsWidthAndAddsColumn() {
        val tablet = windowSizeOf(DpSize(1280.dp, 800.dp))

        assertEquals(WindowWidthClass.Expanded, tablet.widthClass)
        assertEquals(840.dp, tablet.contentMaxWidth)
        assertEquals(560.dp, tablet.barsMaxWidth)
        assertEquals(640.dp, tablet.sheetMaxWidth)
        assertEquals(3, tablet.statsColumns)
        assertEquals(136.dp, tablet.libraryTileMinSize)
        // 播放页比分区页更窄：歌词单行再宽眼睛就跟不上。
        assertEquals(680.dp, tablet.playerMaxWidth)
        // 弹层列表取窗口高度的六成（800 * 0.6 = 480），并夹在 240～520dp。
        assertEquals(480.dp, tablet.sheetListMaxHeight)
    }

    @Test
    fun mediumUsesFullWidthUntilTheCap() {
        val unfolded = windowSizeOf(DpSize(673.dp, 841.dp))

        assertEquals(WindowWidthClass.Medium, unfolded.widthClass)
        assertEquals(673.dp, unfolded.contentMaxWidth)
        assertEquals(124.dp, unfolded.libraryTileMinSize)
    }

    @Test
    fun unspecifiedSizeFallsBackToPhoneDefaults() {
        val unknown = windowSizeOf(DpSize.Unspecified)

        assertEquals(WindowWidthClass.Compact, unknown.widthClass)
        assertEquals(360.dp, unknown.width)
    }
}
