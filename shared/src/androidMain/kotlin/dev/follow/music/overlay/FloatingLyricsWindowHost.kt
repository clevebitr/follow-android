package dev.follow.music.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.follow.music.core.FloatingLyricsPlacement
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.LyricLine
import dev.follow.music.data.AppearanceStore
import dev.follow.music.ui.floating.FloatingLyricsCanvas
import dev.follow.music.ui.theme.FollowTheme
import kotlin.math.abs

// 锁屏不可见；服务内 Compose 必须自带生命周期宿主
// agents see: .agents/memories/codes/overlay-FloatingLyricsWindowHost.md#悬浮窗口的几条硬约束
/**
 * 悬浮歌词的窗口宿主。
 *
 * 负责把 Compose 内容挂进 `TYPE_APPLICATION_OVERLAY` 窗口，并处理拖动手势。
 * 窗口参数与业务无关的部分（位置分数、最大宽度）都在这里，
 * 服务只往里推样式、歌词与透明度。
 */
class FloatingLyricsWindowHost(private val fallbackContext: Context) {

    private val windowContext: Context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val manager = fallbackContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        fallbackContext.createDisplayContext(manager.defaultDisplay)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    } else {
        fallbackContext
    }

    private val windowManager =
        windowContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val settings = mutableStateOf(FloatingLyricsSettings())
    private val lyrics = mutableStateOf<List<LyricLine>>(emptyList())
    private val positionOf: () -> Long = { clockPosition() }

    private var hostView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private val lifecycleOwner = OverlayLifecycleOwner()

    /** 播放时钟由服务注入：浮层只负责把它画出来。 */
    var clockPosition: () -> Long = { 0L }

    /** 屏幕宽高（px），用于把位置分数换算成窗口坐标。 */
    private fun screenSize(): Pair<Int, Int> {
        val metrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics
        } else {
            null
        }
        val fromMetrics = metrics?.let { it.bounds.width() to it.bounds.height() }
        if (fromMetrics != null && fromMetrics.first > 0 && fromMetrics.second > 0) return fromMetrics

        // 窗口上下文的度量偶尔给 0：退回资源度量，否则会算出 0 宽的窗口（窗口在、但看不见）。
        val dm = windowContext.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    /** 挂上窗口；已在显示时只更新样式内容。 */
    fun attach(settingsValue: FloatingLyricsSettings) {
        this.settings.value = settingsValue
        if (hostView != null) return

        val view = ComposeView(windowContext).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setContent {
                val current = settings.value
                val appearance = remember { AppearanceStore.load() }
                // 用系统的屏幕宽度做上限：不依赖自己算的窗口度量，避免拿到 0 时窗口不可见。
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                FollowTheme(appearance = appearance) {
                    Box(
                        modifier = Modifier.widthIn(
                            max = (screenWidthDp * current.style.maxWidthFraction).dp.coerceAtLeast(1.dp),
                        ),
                    ) {
                        FloatingLyricsCanvas(
                            lines = lyrics.value,
                            style = current.style,
                            positionProvider = positionOf,
                        )
                    }
                }
            }
        }

        view.setOnTouchListener(TouchHandler(view))
        lifecycleOwner.attach()

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // 自己按分数摆位置，不让系统再套一层系统栏 inset。
                setFitInsetsTypes(0)
            }
        }

        val (width, height) = screenSize()
        val placement = settings.value.placement
        layoutParams.x = ((placement.xFraction * width) - width / 2).toInt()
            .coerceIn(-width / 2, width / 2)
        layoutParams.y = ((placement.yFraction * height) - height / 2).toInt()
            .coerceIn(-height / 2, height / 2)

        runCatching { windowManager.addView(view, layoutParams) }
            .onFailure { error ->
                dev.follow.music.core.AppLog.stack("floating", "addView 失败（权限或窗口类型被拒）", error)
                lifecycleOwner.destroy()
                throw error
            }
        hostView = view
        params = layoutParams

        view.post {
            dev.follow.music.core.AppLog.info(
                "floating",
                "窗口已添加：${view.width}x${view.height}，位置 ${layoutParams.x},${layoutParams.y}",
            )
        }
    }

    /** 样式变化：直接改状态，让 Compose 增量重组，不重建窗口。 */
    fun update(settingsValue: FloatingLyricsSettings) {
        settings.value = settingsValue
        val layoutParams = params ?: return
        val (width, height) = screenSize()
        val placement = settingsValue.placement
        layoutParams.x = (placement.xFraction * width - width / 2f).toInt()
        layoutParams.y = (placement.yFraction * height - height / 2f).toInt()
        hostView?.let { runCatching { windowManager.updateViewLayout(it, layoutParams) } }
    }

    fun setLyrics(lines: List<LyricLine>) {
        if (lyrics.value === lines) return
        lyrics.value = lines
    }

    fun setAlpha(alpha: Float) {
        hostView?.alpha = alpha.coerceIn(0f, 1f)
    }

    fun currentAlpha(): Float = hostView?.alpha ?: 1f

    fun setVisible(visible: Boolean) {
        hostView?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun detach() {
        val view = hostView ?: return
        hostView = null
        params = null
        runCatching { windowManager.removeViewImmediate(view) }
        lifecycleOwner.destroy()
    }

    /**
     * 拖动与双击。
     *
     * 整块窗口都可以拖：浮层里没有可点的控件，所以不必区分点击目标；
     * 双击隐藏窗口，服务通知里可以直接再叫出来。
     */
    private inner class TouchHandler(
        private val view: View,
    ) : View.OnTouchListener {

        private var downX = 0f
        private var downY = 0f
        private var originX = 0
        private var originY = 0
        private var dragging = false
        private var lastTapAt = 0L

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val layoutParams = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    originX = layoutParams.x
                    originY = layoutParams.y
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && abs(dx) + abs(dy) > touchSlop) dragging = true
                    if (dragging) {
                        layoutParams.x = originX + dx.toInt()
                        layoutParams.y = originY + dy.toInt()
                        runCatching { windowManager.updateViewLayout(view, layoutParams) }
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        savePosition(layoutParams)
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastTapAt < DoubleTapMs) {
                            lastTapAt = 0L
                            onDoubleTap?.invoke()
                        } else {
                            lastTapAt = now
                        }
                    }
                    return true
                }
            }
            return false
        }

        private val touchSlop = android.view.ViewConfiguration.get(windowContext).scaledTouchSlop

        /** 位置按窗口中心换算成屏幕分数，转屏与分屏后仍然落在相对位置。 */
        private fun savePosition(layoutParams: WindowManager.LayoutParams) {
            val (width, height) = screenSize()
            val viewWidth = view.width.takeIf { it > 0 } ?: 1
            val viewHeight = view.height.takeIf { it > 0 } ?: 1
            val centerX = layoutParams.x + viewWidth / 2f
            val centerY = layoutParams.y + viewHeight / 2f

            val placement = FloatingLyricsPlacement(
                xFraction = (centerX / width).coerceIn(0f, 1f),
                yFraction = (centerY / height).coerceIn(0f, 1f),
            )
            onPlacementChanged?.invoke(placement)
        }
    }

    /** 位置变化回调：服务写回设置文件，下次启动沿用新位置。 */
    var onPlacementChanged: ((FloatingLyricsPlacement) -> Unit)? = null

    /** 双击回调：服务负责隐藏窗口并更新通知。 */
    var onDoubleTap: (() -> Unit)? = null

    private companion object {
        const val DoubleTapMs = 280L
    }
}

/**
 * 浮层 Compose 内容的生命周期宿主。
 *
 * ComposeView 需要一个 LifecycleOwner 与 SavedStateRegistryOwner 才能跑起来，
 * 服务里没有现成的，这里给一个最小实现：挂上即 RESUMED，移除即 DESTROYED。
 */
private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val registry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun attach() {
        savedStateController.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
