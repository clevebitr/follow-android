package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 播放队列的推进模式。 */
@Serializable
enum class QueueMode(val label: String) {
    /** 只播来源队列，播到末尾按循环模式停止或重播。 */
    Normal("常规"),

    /** 来源队列播完后，按当前曲目与收听口味持续追加推荐批次。 */
    Smart("智能推荐"),

    /** 队尾始终维持待播余量，按最少播放与口味加权无限轮换曲库。 */
    Infinite("无限"),

    /** 电台模式：按口味与当前曲目生成推荐批次，并用新引擎持续补作。 */
    Radio("电台"),
}
