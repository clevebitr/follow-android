package dev.follow.music.data

import kotlinx.serialization.Serializable

/** 新手引导的完成状态；只保存一个布尔值，单独存为一个文件，便于直接清空引导记录。 */
@Serializable
data class OnboardingState(
    val completed: Boolean = false,
)

private const val ONBOARDING_FILE = "onboarding.json"

object OnboardingStore {

    fun load(): OnboardingState =
        readJsonFile(ONBOARDING_FILE, OnboardingState.serializer(), OnboardingState())

    fun save(state: OnboardingState) {
        writeJsonFile(ONBOARDING_FILE, OnboardingState.serializer(), state)
    }
}
