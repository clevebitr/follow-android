package dev.follow.music.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 悬浮歌词的展示常数。
 *
 * 这些数值不暴露为设置项，集中定义在此处供设置页、画布与文档共用。
 * 取值参照 spicy-lyrics-mobile 的单行样式：同一颜色只区分亮度，
 * 已唱部分较亮，未唱部分较暗。
 */
object FloatingLyricsTone {
    /** 未唱部分的亮度，需要足够暗以突出正在唱的词。 */
    const val Unsung = 0.30f

    /** 已唱部分的亮度，接近不透明，与未唱部分区分开。 */
    const val Sung = 0.95f

    /** 空态文案的亮度，比未唱部分更高，避免「暂无歌词」难以看清。 */
    const val Empty = 0.72f
}

/**
 * 换行与点亮动画的时值。
 *
 * 新行从 0.98 缩放至 1.0 并自下而上滑入，旧行上移淡出，效果取自参考项目。
 * 时值与缓动放在 `core` 中，便于用单元测试约束。
 */
object FloatingLyricsMotion {
    /** 换行滚动的总时长，新行从下方升高一行，旧行同步向上移出一行。 */
    const val LineEnterMs = 300f

    /** 新行起始时的缩放值，从 0.98 放大到 1。 */
    const val LineEnterScale = 0.98f

    /** 单词开始时的上浮高度（em）；0.0588em 在 26sp 下约为一两像素。 */
    const val WordLiftEm = 0.0588f

    /** 上浮达到该比例后视为到位，剩余位移不足十分之一像素，不再计算。 */
    const val WordLiftSettled = 0.9f

    /** 上浮量小于该比例的单词不绘制，减少一次裁剪与重绘。 */
    const val WordLiftVisible = 0.005f

    /** 没有逐字时间轴的行从行首开始整行点亮所需的时长。 */
    const val LineLightMs = 300L

    /** 点亮边缘的软边宽度，按字号比例计算，字号越大软边越宽。 */
    const val SweepFeatherEm = 0.22f

    /** 与参考项目一致的 cubic-bezier(0.4, 0.1, 0, 1) 缓动，先快后慢。 */
    fun lineEase(t: Float): Float = cubicBezierEase(t.coerceIn(0f, 1f), 0.4f, 0.1f, 0f, 1f)

    /** 单词上浮的弹簧参数，略有欠阻尼，到位时有轻微回弹。 */
    private const val LiftOmega = 5f
    private const val LiftDamping = 0.93f

    /**
     * 单词开始后经过 [elapsedMs] 毫秒时的上浮量（0..1）。
     *
     * 返回值从 0 逐渐趋于 1 并保持，
     * 因此已唱的词比未唱的词略高。
     */
    fun wordLift(elapsedMs: Float): Float {
        if (elapsedMs <= 0f) return 0f
        val t = elapsedMs / 1000f
        val decay = exp(-LiftDamping * LiftOmega * t)
        if (decay < 1e-4f) return 1f
        val omega = LiftOmega * sqrt(1f - LiftDamping * LiftDamping)
        return 1f - decay * (cos(omega * t) + (LiftDamping * LiftOmega / omega) * sin(omega * t))
    }

    /**
     * 三次贝塞尔缓动：先在 x 轴上反解参数，再计算 y 值。
     *
     * `core` 不依赖 Compose，因此这里用牛顿迭代实现，便于单元测试。
     */
    internal fun cubicBezierEase(t: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f

        // x(u) 在区间内单调，可用牛顿迭代求解 u 使 x(u) 等于 t。
        var u = t
        repeat(BezierIterations) {
            val x = bezier(u, x1, x2)
            val slope = bezierSlope(u, x1, x2)
            if (slope <= 0f) return@repeat
            u = (u - (x - t) / slope).coerceIn(0f, 1f)
        }
        return bezier(u, y1, y2)
    }

    /** 计算控制点为 (0,0)、(x1,y1)、(x2,y2)、(1,1) 的三次贝塞尔曲线在 u 处的值。 */
    private fun bezier(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }

    /** 计算同一条三次贝塞尔曲线在 u 处的导数。 */
    private fun bezierSlope(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * p1 + 6f * inv * u * (p2 - p1) + 3f * u * u * (1f - p2)
    }

    private const val BezierIterations = 6
}

/**
 * 整行点亮的进度（0..1），仅用于没有逐字时间轴的行。
 *
 * 行内缺少词级时间时无法确定唱到第几个字，按水平比例计算会偏离实际，
 * 因此整行一起点亮：从行首起在 `LineLightMs` 内完成。
 */
fun lineLightProgress(positionMs: Long, line: LyricLine): Float {
    if (positionMs < line.startMs) return 0f
    val elapsed = (positionMs - line.startMs).toFloat()
    return (elapsed / FloatingLyricsMotion.LineLightMs).coerceIn(0f, 1f)
}

/**
 * 预扩窗口宽度的提前量：在当前句结束前这段时间开始按下一句的宽度扩展窗口。
 *
 * 换行时才测量下一句会使窗口来不及变宽，长句会被面板边缘裁剪。
 * 提前量取句长的三分之一，并限制在 280..700ms 之间，
 * 下限需大于宽度动画本身的时长（240ms），避免短句的下一句尚未扩展完成就开始播放。
 */
fun preExpandLeadMs(line: LyricLine): Long {
    val duration = line.endMs - line.startMs
    if (duration <= 0L) return 0L
    return (duration / 3).coerceIn(PreExpandMinMs, PreExpandMaxMs)
}

/** 预扩提前量的最小与最大值；下限需大于宽度动画完成所需时间。 */
private const val PreExpandMinMs = 280L
private const val PreExpandMaxMs = 700L

/** 样式参数的分组，设置页按分组分节展示。 */
enum class FloatingLyricsStyleSection(val title: String) {
    Text("文字"),
    Panel("底板与尺寸"),
}

/**
 * 一个可调参数的完整定义。
 *
 * 包含范围、步长、展示文案以及读写方式：设置页负责排版，画布负责取值。
 */
data class FloatingLyricsSlider(
    val section: FloatingLyricsStyleSection,
    val label: String,
    val min: Float,
    val max: Float,
    val step: Float,
    val display: (Float) -> String,
    val read: (FloatingLyricsStyle) -> Float,
    val write: (FloatingLyricsStyle, Float) -> FloatingLyricsStyle,
) {
    /** Compose Slider 的档位数，即两端点之间的刻度数量。 */
    val steps: Int get() = (((max - min) / step).toInt() - 1).coerceAtLeast(0)
}

/** 一组预设样式，只替换样式参数，不影响位置与锁定状态。 */
data class FloatingLyricsPreset(
    val label: String,
    val style: FloatingLyricsStyle,
)

/** 悬浮歌词样式参数与预设的统一来源，供设置页与画布共用。 */
object FloatingLyricsStyleSpec {

    val sliders: List<FloatingLyricsSlider> = listOf(
        FloatingLyricsSlider(
            section = FloatingLyricsStyleSection.Text,
            label = "字号",
            min = 16f,
            max = 40f,
            step = 2f,
            display = { "${it.toInt()} sp" },
            read = { it.textSizeSp },
            write = { style, value -> style.copy(textSizeSp = value) },
        ),
        FloatingLyricsSlider(
            section = FloatingLyricsStyleSection.Panel,
            label = "底板不透明度",
            min = 0f,
            max = 1f,
            step = 0.05f,
            display = { "${(it * 100).toInt()}%" },
            read = { it.backgroundAlpha },
            write = { style, value -> style.copy(backgroundAlpha = value) },
        ),
        FloatingLyricsSlider(
            section = FloatingLyricsStyleSection.Panel,
            label = "圆角",
            min = 0f,
            max = 40f,
            step = 2f,
            display = { "${it.toInt()} dp" },
            read = { it.cornerRadiusDp },
            write = { style, value -> style.copy(cornerRadiusDp = value) },
        ),
        FloatingLyricsSlider(
            section = FloatingLyricsStyleSection.Panel,
            label = "内边距",
            min = 4f,
            max = 32f,
            step = 2f,
            display = { "${it.toInt()} dp" },
            read = { it.horizontalPaddingDp },
            // 纵向内边距取横向的 0.55 倍，单行文字上下不需要与左右相同的留白。
            write = { style, value ->
                style.copy(horizontalPaddingDp = value, verticalPaddingDp = value * 0.55f)
            },
        ),
        FloatingLyricsSlider(
            section = FloatingLyricsStyleSection.Panel,
            label = "最大宽度",
            min = 0.4f,
            max = 1f,
            step = 0.05f,
            display = { "${(it * 100).toInt()}%" },
            read = { it.maxWidthFraction },
            write = { style, value -> style.copy(maxWidthFraction = value) },
        ),
    )

    /**
     * 可选字重。
     *
     * 只列出系统字体实际提供的档位；例如系统字体（尤其是中文 Noto CJK）不支持 600
     * 时会回落到 Medium，显示效果偏细。
     */
    val weights: List<Pair<Int, String>> = listOf(
        400 to "常规",
        500 to "中黑",
        700 to "粗体",
    )

    val presets: List<FloatingLyricsPreset> = listOf(
        FloatingLyricsPreset("默认", FloatingLyricsStyle()),
        FloatingLyricsPreset(
            "无底板",
            FloatingLyricsStyle(textSizeSp = 24f, backgroundAlpha = 0f),
        ),
        FloatingLyricsPreset(
            "大字高对比",
            FloatingLyricsStyle(
                textSizeSp = 34f,
                backgroundArgb = 0xFF000000,
                backgroundAlpha = 0.52f,
                cornerRadiusDp = 28f,
                maxWidthFraction = 0.96f,
            ),
        ),
    )

    fun slidersIn(section: FloatingLyricsStyleSection): List<FloatingLyricsSlider> =
        sliders.filter { it.section == section }

    /**
     * 把存档中的字重归到最近的可用档位，距离相同时取更粗的一侧。
     *
     * 旧数据可能保存了 600 等系统字体不支持的档位，需要读取时转换。
     */
    fun normalizedWeight(weight: Int): Int =
        weights.map { it.first }.minWithOrNull(compareBy({ abs(it - weight) }, { -it })) ?: weight
}
