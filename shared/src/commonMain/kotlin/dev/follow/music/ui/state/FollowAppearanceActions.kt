package dev.follow.music.ui.state

import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.MusicRhythm
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.FloatingLyricsStore
import dev.follow.music.data.OnboardingState
import dev.follow.music.data.OnboardingStore
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
/** 完成或跳过引导：关闭浮层、记录已完成并回到曲库。 */
fun FollowAppState.finishOnboarding() {
    onboardingVisible = false
    if (!onboardingCompleted) {
        onboardingCompleted = true
        OnboardingStore.save(OnboardingState(completed = true))
    }
    navigateTo(Screen.Library)
}

/** 在设置中重新查看引导：只打开浮层，不改变完成状态。 */
fun FollowAppState.reopenOnboarding() {
    onboardingVisible = true
}

// ---------------------------------------------------------------- 音频处理

/** 调整音频参数时只更新内存与运行时，不逐帧写入文件。 */
fun FollowAppState.previewAudioSettings(settings: AudioProcessingSettings) {
    if (audioSettings == settings) return
    audioSettings = settings
    AudioProcessingRuntime.update(settings)
}

/** 松手或切换开关后保存到文件。 */
fun FollowAppState.commitAudioSettings() {
    AudioSettingsStore.save(audioSettings)
}

fun FollowAppState.setNormalizeEnabled(enabled: Boolean) {
    applyAudioSettings(audioSettings.copy(normalizeEnabled = enabled))
}

fun FollowAppState.setCrossfadeEnabled(enabled: Boolean) {
    applyAudioSettings(audioSettings.copy(crossfadeEnabled = enabled))
}

private fun FollowAppState.applyAudioSettings(settings: AudioProcessingSettings) {
    previewAudioSettings(settings)
    commitAudioSettings()
}

// ---------------------------------------------------------------- 外观

fun FollowAppState.selectThemeMode(mode: ThemeMode) {
    if (appearance.themeMode == mode) return
    updateAppearance(appearance.copy(themeMode = mode))
}

/** 拖动外观滑杆时只修改内存，松手后才写入文件。 */
fun FollowAppState.previewAppearance(settings: AppearanceSettings) {
    if (appearance == settings) return
    appearance = settings
    syncMusicRhythm(settings)
}

fun FollowAppState.commitAppearance() {
    AppearanceStore.save(appearance)
}

fun FollowAppState.setPanelRhythmEnabled(enabled: Boolean) {
    updateAppearance(appearance.copy(panelRhythmEnabled = enabled))
}

fun FollowAppState.setBackdropRhythmEnabled(enabled: Boolean) {
    if (appearance.backdropRhythmEnabled == enabled) return
    updateAppearance(appearance.copy(backdropRhythmEnabled = enabled))
}

fun FollowAppState.selectColorSource(source: ColorSource) {
    if (appearance.colorSource == source) return
    updateAppearance(appearance.copy(colorSource = source))
}

// ---------------------------------------------------------------- 悬浮歌词

fun FollowAppState.setFloatingLyricsEnabled(enabled: Boolean) {
    if (floatingLyrics.enabled == enabled) return
    updateFloatingLyrics(floatingLyrics.copy(enabled = enabled))
}

/**
 * 设置悬浮歌词位置锁定。
 *
 * 锁定后浮层不接收触摸，解锁入口只有这里和通知栏，
 * 因此该开关必须始终可点击，不能随浮层运行状态禁用。
 */
fun FollowAppState.setFloatingLyricsLocked(locked: Boolean) {
    if (floatingLyrics.locked == locked) return
    updateFloatingLyrics(floatingLyrics.copy(locked = locked))
}

/** 拖动滑杆时只修改内存中的样式，避免每帧写入文件。 */
fun FollowAppState.previewFloatingLyricsStyle(style: FloatingLyricsStyle) {
    floatingLyrics = floatingLyrics.copy(style = style)
}

/** 松手或选择选项后保存到文件，并通知浮层重新读取。 */
fun FollowAppState.commitFloatingLyricsStyle() {
    updateFloatingLyrics(floatingLyrics)
}

fun FollowAppState.updateFloatingLyricsStyle(style: FloatingLyricsStyle) {
    floatingLyrics = floatingLyrics.copy(style = style)
    updateFloatingLyrics(floatingLyrics)
}

/** 从磁盘重新读取：在通知栏关闭浮层后，界面开关要同步为关闭。 */
fun FollowAppState.refreshFloatingLyrics() {
    floatingLyrics = FloatingLyricsStore.load()
}

fun FollowAppState.resetFloatingLyricsStyle() {
    updateFloatingLyrics(floatingLyrics.copy(style = FloatingLyricsStyle()))
}

fun FollowAppState.openFloatingLyricsStyle() {
    navigateTo(Screen.FloatingLyrics)
}

private fun FollowAppState.updateFloatingLyrics(settings: FloatingLyricsSettings) {
    floatingLyrics = settings
    FloatingLyricsStore.save(settings)
    // 浮层运行时立即生效；未运行时只保存设置。
    FloatingLyricsHost.refresh()
}

fun FollowAppState.selectPreset(preset: PresetPalette) {
    if (appearance.preset == preset && appearance.colorSource == ColorSource.Preset) return
    updateAppearance(appearance.copy(preset = preset, colorSource = ColorSource.Preset))
}

fun FollowAppState.selectBackdrop(style: BackdropStyle) {
    if (appearance.backdrop == style) return
    updateAppearance(appearance.copy(backdrop = style))
}

private fun FollowAppState.updateAppearance(settings: AppearanceSettings) {
    appearance = settings
    syncMusicRhythm(settings)
    AppearanceStore.save(settings)
}

/** 面板律动与背景光晕律动都关闭时停止音频分析，避免无谓消耗。 */
private fun FollowAppState.syncMusicRhythm(settings: AppearanceSettings) {
    MusicRhythm.setAnalysisEnabled(settings.rhythmAnalysisEnabled)
}
