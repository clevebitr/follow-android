package dev.follow.music.data

import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable

/** 新手引导的完成状态；只保存一个布尔值，单独存为一个文件，便于直接清空引导记录。 */
@Serializable
data class OnboardingState(
    val completed: Boolean = false,
)

private const val ONBOARDING_FILE = "onboarding.json"

object OnboardingStore {

    fun load(): OnboardingState {
        val text = LocalFiles.read(ONBOARDING_FILE) ?: return OnboardingState()
        return runCatching { FollowJson.decodeFromString<OnboardingState>(text) }
            .getOrDefault(OnboardingState())
    }

    fun save(state: OnboardingState) {
        LocalFiles.writeAtomic(
            ONBOARDING_FILE,
            FollowJson.encodeToString(OnboardingState.serializer(), state),
        )
    }
}
