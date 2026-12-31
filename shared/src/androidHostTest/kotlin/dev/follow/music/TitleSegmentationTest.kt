package dev.follow.music

import dev.follow.music.core.fallbackSegmentWords
import dev.follow.music.ui.state.MatchToken
import dev.follow.music.ui.state.matchQueryFromSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 标题分词与检索词拼接测试：分隔符丢弃、中文词语切分、只拼接选中词。 */
class TitleSegmentationTest {

    @Test
    fun bracketsAndPunctuationAreDropped() {
        val tokens = fallbackSegmentWords("【4K】周杰伦 - 告白气球 (Live)")
        assertEquals(listOf("4K", "周杰伦", "告白", "气球", "Live"), tokens)
    }

    @Test
    fun latinWordsStayWhole() {
        assertEquals(listOf("Shape", "of", "You"), fallbackSegmentWords("Shape of You"))
        assertTrue(fallbackSegmentWords("   ").isEmpty())
    }

    @Test
    fun selectedTokensKeepOriginalOrder() {
        val tokens = listOf(
            MatchToken("周杰伦", fromArtist = true),
            MatchToken("告白"),
            MatchToken("气球"),
            MatchToken("Live"),
        )
        assertEquals("周杰伦 告白 气球", matchQueryFromSelection(tokens, setOf(2, 0, 1)))
        assertEquals("气球", matchQueryFromSelection(tokens, setOf(2)))
        assertEquals("", matchQueryFromSelection(tokens, emptySet()))
    }
}
