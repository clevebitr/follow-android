package dev.follow.music

import dev.follow.music.data.OnboardingState
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** 新手引导状态：缺文件或旧内容时默认未看过，完成后能完整往返。 */
class OnboardingStateTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun defaultsToNotCompleted() {
        assertEquals(false, OnboardingState().completed)
    }

    @Test
    fun completedRoundTrips() {
        val state = OnboardingState(completed = true)
        val text = json.encodeToString(OnboardingState.serializer(), state)
        assertEquals(state, json.decodeFromString(OnboardingState.serializer(), text))
    }
}
