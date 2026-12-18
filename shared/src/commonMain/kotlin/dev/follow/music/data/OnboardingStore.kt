package dev.follow.music.data

import kotlinx.serialization.Serializable

/** 新手引导的完成状态；只保存一个布尔值，单独存为一个文件，便于直接清空引导记录。 */
@Serializable
data class OnboardingState(
    val completed: Boolean = false,
)

private const val ONBOARDING_KEY = "settings.onboarding"

/** 旧版保存设置的文件名，首次读取时导入数据库后删除。 */
private const val ONBOARDING_LEGACY_FILE = "onboarding.json"

object OnboardingStore {

    fun load(): OnboardingState =
        readDbJson(
            ONBOARDING_KEY,
            OnboardingState.serializer(),
            OnboardingState(),
            legacyFile = ONBOARDING_LEGACY_FILE,
        )

    fun save(state: OnboardingState) {
        writeDbJson(ONBOARDING_KEY, OnboardingState.serializer(), state)
    }
}
