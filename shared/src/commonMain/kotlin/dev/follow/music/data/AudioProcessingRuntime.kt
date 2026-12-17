package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings

/**
 * 音频设置的跨层共享状态。
 *
 * 界面修改设置后调用 [update]；后台播放服务的音频处理器与交叉淡化直接读取 [settings]，
 * 因此不依赖界面与服务谁先启动。界面尚未创建时（媒体按键拉起、进程重建），服务用 [initialize]
 * 先从磁盘加载一次，避免按默认值播放。
 */
object AudioProcessingRuntime {

    @Volatile
    var settings: AudioProcessingSettings = AudioProcessingSettings()
        private set

    @Volatile
    private var initialized: Boolean = false

    fun initialize(load: () -> AudioProcessingSettings) {
        if (initialized) return
        update(load())
    }

    fun update(settings: AudioProcessingSettings) {
        this.settings = settings
        initialized = true
    }
}
