package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings

/**
 * 音频设置的跨层快照。
 *
 * 界面改完设置调用 [update]；后台播放服务的音频处理器与交叉淡化每块/每拍直接读 [settings]，
 * 因此不依赖进程里谁先启动。服务在界面尚未创建时（媒体按键拉起、进程重建）用 [initialize]
 * 先从磁盘加载一次，避免用默认值播放。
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
