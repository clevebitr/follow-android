package dev.follow.music.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 悬浮歌词的展示常数。
 *
 * 这些数字不暴露成设置项，但集中放在这里：设置页、画布与文档读同一份，
 * 调观感时不必在三个文件里各改一遍。取值参照 spicy-lyrics-mobile 的单行观感——
 * 同一个颜色只差亮度，唱到的部分亮、没唱到的很暗。
 */
object FloatingLyricsTone {
    /** 未唱部分的亮度：压得够暗，视线才落在正在唱的那几个字上。 */
    const val Unsung = 0.30f

    /** 已唱部分的亮度：接近不透明，与未唱部分拉开层次。 */
    const val Sung = 0.95f

    /** 空态文案的亮度：比未唱部分实一点，否则一句「暂无歌词」几乎看不见。 */
    const val Empty = 0.72f
}

/**
 * 换行与点亮的时值。
 *
 * 新行 0.98 → 1.0 缩放、自下而上滑入，旧行上移淡出，取参考项目的三段式；
 * 时值与缓动写在 `core` 里，是为了让时长这类纯数值也能被单测约束。
 */
object FloatingLyricsMotion {
    /** 换行滚动的总时长：新行从下方一整行高处升上来，旧行同步向上滚出一整行。 */
    const val LineEnterMs = 300f

    /** 新行到位的缩放：从 0.98 长满到 1，参考项目里行成为当前行也是这一下。 */
    const val LineEnterScale = 0.98f

    /** 单个词起始时上浮的高度（em）：0.0588em 在 26sp 下约一两像素，看着只是「抬了一下」。 */
    const val WordLiftEm = 0.0588f

    /** 上浮到这个比例就当已经到位：剩下的位移不到十分之一像素，不值得每帧再算一次。 */
    const val WordLiftSettled = 0.9f

    /** 上浮小于这个比例的词不动：省掉一次裁剪与重画。 */
    const val WordLiftVisible = 0.005f

    /** 没有逐字时间轴的行，从行首起用这么久整行亮满。 */
    const val LineLightMs = 300L

    /** 擦色软边的宽度，按字号比例算：字号越大边越宽。 */
    const val SweepFeatherEm = 0.22f

    /** 参考项目用的 cubic-bezier(0.4, 0.1, 0, 1)：先快后慢，收尾不留尾巴。 */
    fun lineEase(t: Float): Float = cubicBezierEase(t.coerceIn(0f, 1f), 0.4f, 0.1f, 0f, 1f)

    /** 词上浮的弹簧：稍微欠阻尼，到位时轻轻回弹一下。 */
    private const val LiftOmega = 5f
    private const val LiftDamping = 0.93f

    /**
     * 词起始后 [elapsedMs] 毫秒的上浮量（0..1）。
     *
     * 与参考项目一致：唱到的词抬起来后停在高处，整行唱完才放回去，
     * 因此一行里唱过的字会比没唱到的略高，视线顺着唱到的地方走。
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
     * 三次贝塞尔缓动：先按 x 轴反解参数，再取 y。
     *
     * Compose 的 `CubicBezierEasing` 也能算，但 `core` 不依赖 Compose，
     * 二十行牛顿迭代就够用，还能单测。
     */
    internal fun cubicBezierEase(t: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f

        // 曲线两端的切线与 x 轴平行时 x(u) 单调，直接用牛顿迭代求 u。
        var u = t
        repeat(BezierIterations) {
            val x = bezier(u, x1, x2)
            val slope = bezierSlope(u, x1, x2)
            if (slope <= 0f) return@repeat
            u = (u - (x - t) / slope).coerceIn(0f, 1f)
        }
        return bezier(u, y1, y2)
    }

    /** 控制点 (0,0)、(x1,y1)、(x2,y2)、(1,1) 的三次贝塞尔在 u 处的值。 */
    private fun bezier(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }

    /** 同一条曲线的导数。 */
    private fun bezierSlope(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * p1 + 6f * inv * u * (p2 - p1) + 3f * u * u * (1f - p2)
    }

    private const val BezierIterations = 6
}

/**
 * 整行点亮的进度（0..1），只服务没有逐字时间轴的行。
 *
 * 行内没有词级时间时推不出唱到第几个字，按水平比例猜会把整行切一半，
 * 所以整行一起亮：从行首起在 `LineLightMs` 内亮满，跳到行中间也直接是亮的。
 */
fun lineLightProgress(positionMs: Long, line: LyricLine): Float {
    if (positionMs < line.startMs) return 0f
    val elapsed = (positionMs - line.startMs).toFloat()
    return (elapsed / FloatingLyricsMotion.LineLightMs).coerceIn(0f, 1f)
}

/**
 * 预扩窗口宽度的提前量：从这一句还差这么久唱完时就按下一句的宽度开始扩。
 *
 * 换行那一刻才量下一句，窗口会来不及长宽，长句会被面板边缘裁掉一截，
 * 看起来像被挤压换行。按句长取三分之一，夹在 280..700ms：
 * 下限要大于宽度动画本身的时长（240ms），否则短句的下一句还没扩完就已经开唱了。
 */
fun preExpandLeadMs(line: LyricLine): Long {
    val duration = line.endMs - line.startMs
    if (duration <= 0L) return 0L
    return (duration / 3).coerceIn(PreExpandMinMs, PreExpandMaxMs)
}

/** 预扩的最小/最大提前量：下限要大于宽度弹簧的到位时间，否则还没扩完就换句了。 */
private const val PreExpandMinMs = 280L
private const val PreExpandMaxMs = 700L

/** 样式参数的分组，设置页按这个分节。 */
enum class FloatingLyricsStyleSection(val title: String) {
    Text("文字"),
    Panel("底板与尺寸"),
}

/**
 * 一个可调参数的全部定义。
 *
 * 范围、步长、展示文案与读写都在这里：设置页只负责排版，画布只负责取值。
 * 以前这些散在模型、限制表与设置页三处，改一步幅度要改三个地方，还容易对不上。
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
    /** Compose Slider 的档位数：两端点之间的刻度个数。 */
    val steps: Int get() = (((max - min) / step).toInt() - 1).coerceAtLeast(0)
}

/** 一套预设：换一整套样式，不碰位置与锁定。 */
data class FloatingLyricsPreset(
    val label: String,
    val style: FloatingLyricsStyle,
)

/** 悬浮歌词样式的参数表与预设，设置页与画布共用的唯一来源。 */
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
            // 纵向按横向的 0.55 走：一行字上下不需要和左右一样宽。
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
     * 只列系统字体真正带有的档位：写 600 时系统字体（尤其是中文 Noto CJK）
     * 没有这一档，会回落到 Medium，看起来就是「不够粗」。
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
     * 把历史存档里的字重收拢到真实存在的档位，距离相同时取更粗的一侧。
     *
     * 老版本默认写的是 600，而系统字体没有这一档，读盘时落到 500 就会显得细。
     */
    fun normalizedWeight(weight: Int): Int =
        weights.map { it.first }.minWithOrNull(compareBy({ abs(it - weight) }, { -it })) ?: weight
}
