package dev.follow.music

import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.net.NetworkLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetworkLogTest {

    @Test
    fun target_strips_query_fragment_and_credentials() {
        val target = NetworkLog.target(
            "https://user:secret@upos-sz.bilivideo.com/upgcxcode/a.m4s?upsig=abc&token=xyz#frag",
        )

        assertEquals("https://upos-sz.bilivideo.com/upgcxcode/a.m4s", target)
    }

    @Test
    fun user_agent_stays_desktop_for_bilibili_audio_cdn() {
        assertFalse(FOLLOW_USER_AGENT.contains("Mobile"))
        assertTrue(FOLLOW_USER_AGENT.contains("Chrome/"))
    }
}
