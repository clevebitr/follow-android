package dev.follow.music.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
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
import dev.follow.music.core.floatingLyricsOffsets
import dev.follow.music.data.AppearanceStore
import dev.follow.music.ui.floating.FloatingLyricsCanvas
import dev.follow.music.ui.floating.FloatingLyricsLockBadge
import dev.follow.music.ui.floating.FloatingLyricsLockHint
import dev.follow.music.ui.floating.FloatingLyricsLockMetrics
import dev.follow.music.ui.floating.PanelOvershootRoom
import dev.follow.music.ui.theme.FollowTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// 锁屏下不可显示，服务内需自带生命周期宿主
// agents see: .agents/memories/codes/overlay-FloatingLyricsWindowHost.md#悬浮窗口的几条硬约束
/**
 * 悬浮歌词的窗口宿主。
 *
 * 把 Compose 内容挂进 `TYPE_APPLICATION_OVERLAY` 窗口并处理拖动手势。
 * 位置分数、最大宽度等与业务无关的窗口参数都在这里，服务只负责推送样式、歌词与透明度。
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
    private val playbackActive = mutableStateOf(false)
    private val clockTick = mutableLongStateOf(0L)
    private val positionOf: () -> Long = {
        // 读取 clockTick，使暂停时服务上报的新位置也能触发画布重绘。
        clockTick.longValue
        clockPosition()
    }

    /** 锁图标的显示状态：默认隐藏，点击浮层后显示。 */
    private val lockHint = mutableStateOf(FloatingLyricsLockHint.Hidden)

    private var hostView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null

    /** 窗口是否正在被拖动；拖动期间跳过按位置分数的重新定位。 */
    private var draggingWindow = false
    private val lifecycleOwner = OverlayLifecycleOwner()

    /** 播放时钟由服务注入，浮层只读取并绘制。 */
    var clockPosition: () -> Long = { 0L }

    /** 播放进度（0..1），供胶囊边缘描边使用，由服务注入。 */
    var progressOf: () -> Float = { 0f }

    /**
     * 接收内容上报的尺寸，并把窗口尺寸与位置写入同一份参数。
     *
     * 上报的是整篇歌词的最大排版尺寸，播放期间不变；
     * 尺寸与位置一起下发，避免换歌时宽度已变而位置仍是旧值。
     */
    private fun onContentSize(widthPx: Int, heightPx: Int) {
        val view = hostView ?: return
        val layoutParams = params ?: return

        val (lockSize, gutter) = lockMetricsPx()
        val windowWidth = (widthPx + gutter).coerceAtLeast(1)
        val windowHeight = maxOf(heightPx, lockSize).coerceAtLeast(1)

        // 窗口尺寸未变时直接返回，避免每次回调都重新查询屏幕度量。
        if (layoutParams.width == windowWidth && layoutParams.height == windowHeight) return

        val (screenWidth, screenHeight) = screenSize()
        val offsets = floatingLyricsOffsets(
            placement = settings.value.placement,
            screenWidthPx = screenWidth,
            screenHeightPx = screenHeight,
            windowWidthPx = windowWidth,
            windowHeightPx = windowHeight,
        )

        layoutParams.width = windowWidth
        layoutParams.height = windowHeight
        layoutParams.x = offsets.x
        layoutParams.y = offsets.y
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /** 按当前字号计算小锁的直径与预留槽宽度（px）。 */
    private fun lockMetricsPx(): Pair<Int, Int> {
        val density = windowContext.resources.displayMetrics.density
        val size = FloatingLyricsLockMetrics.sizeFor(settings.value.style.textSizeSp).value * density
        val gutter = FloatingLyricsLockMetrics.gutterFor(settings.value.style.textSizeSp).value * density
        return size.roundToInt() to gutter.roundToInt()
    }

    /** 屏幕宽高（px），用于把位置分数换算为窗口坐标。 */
    private fun screenSize(): Pair<Int, Int> {
        val metrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics
        } else {
            null
        }
        val fromMetrics = metrics?.let { it.bounds.width() to it.bounds.height() }
        if (fromMetrics != null && fromMetrics.first > 0 && fromMetrics.second > 0) return fromMetrics

        // 窗口上下文度量可能返回 0，此时改用资源度量，否则窗口宽度为 0 而无法显示。
        val dm = windowContext.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    /** 添加窗口；窗口已存在时只更新样式设置。 */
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
                // 以系统屏幕宽度作为上限，避免自行计算的窗口度量返回 0 时窗口不可见。
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                val hint = lockHint.value
                LaunchedEffect(hint) {
                    val stayMs = when (hint) {
                        FloatingLyricsLockHint.Hidden -> return@LaunchedEffect
                        FloatingLyricsLockHint.Touched -> FloatingLyricsLockMetrics.VisibleMs
                        FloatingLyricsLockHint.Locked -> FloatingLyricsLockMetrics.LockedMs
                    }
                    delay(stayMs)
                    lockHint.value = FloatingLyricsLockHint.Hidden
                }
                FollowTheme(appearance = appearance) {
                    val density = LocalDensity.current
                    val playing = playbackActive.value
                    val lockSize = FloatingLyricsLockMetrics.sizeFor(current.style.textSizeSp)
                    // 内容最大宽度按样式里的上限计算，容器再放宽以容纳弹簧动画的过冲。
                    val styleMaxWidth = ((screenWidthDp * current.style.maxWidthFraction).dp -
                        (lockSize + FloatingLyricsLockMetrics.Gap)).coerceAtLeast(1.dp)
                    val maxContentWidth = styleMaxWidth + PanelOvershootRoom
                    val maxContentWidthPx = with(density) { styleMaxWidth.roundToPx() }
                    // 小锁固定在浮层右侧并竖直居中，出现或消失都不改变歌词块尺寸，
                    // 避免歌词位置短暂跳动。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.widthIn(max = maxContentWidth)) {
                            FloatingLyricsCanvas(
                                lines = lyrics.value,
                                style = current.style,
                                positionProvider = positionOf,
                                progressProvider = progressOf,
                                isPlaying = playing,
                                onWindowSizeRequested = ::onContentSize,
                                maxContentWidthPx = maxContentWidthPx,
                            )
                        }
                        Box(
                            modifier = Modifier.size(lockSize + FloatingLyricsLockMetrics.Gap),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            if (hint != FloatingLyricsLockHint.Hidden) {
                                FloatingLyricsLockBadge(hint = hint, size = lockSize)
                            }
                        }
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
            windowFlags(settings.value.locked),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // 位置由本类按分数计算，因此关闭系统自动附加的系统栏 inset。
                setFitInsetsTypes(0)
            }
        }

        // 添加窗口时还没有内容尺寸，先按宽高为 0 计算起始位置，
        // 首帧组合后会通过 `onContentSize` 写入真实尺寸与位置。
        val (screenWidth, screenHeight) = screenSize()
        val initial = floatingLyricsOffsets(
            placement = settings.value.placement,
            screenWidthPx = screenWidth,
            screenHeightPx = screenHeight,
            windowWidthPx = 0,
            windowHeightPx = 0,
        )
        layoutParams.x = initial.x
        layoutParams.y = initial.y

        runCatching { windowManager.addView(view, layoutParams) }
            .onFailure { error ->
                dev.follow.music.core.AppLog.stack("floating", "addView 失败（权限或窗口类型被拒）", error)
                lifecycleOwner.destroy()
                throw error
            }
        hostView = view
        params = layoutParams

        // 换歌、改字号、转屏都会改变窗口尺寸，中心分数不变时左上角需要重新计算。
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeWindow() }

        view.post {
            dev.follow.music.core.AppLog.info(
                "floating",
                "窗口已添加：${view.width}x${view.height}，位置 ${layoutParams.x},${layoutParams.y}",
            )
            placeWindow()
        }
    }

    /** 更新样式或锁定状态，只触发 Compose 重组，不重建窗口。 */
    fun update(settingsValue: FloatingLyricsSettings) {
        val lockedChanged = settings.value.locked != settingsValue.locked
        settings.value = settingsValue
        placeWindow()
        applyTouchable(settingsValue.locked)
        if (lockedChanged) {
            // 锁定时先显示一次「已锁」提示，此时窗口已不接收触摸，只能靠它反馈。
            lockHint.value = if (settingsValue.locked) {
                FloatingLyricsLockHint.Locked
            } else {
                FloatingLyricsLockHint.Hidden
            }
        }
    }

    /** 窗口标志位：锁定后设为点击穿透，浮层不再拦截触摸。 */
    private fun windowFlags(locked: Boolean): Int {
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return if (locked) base or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else base
    }

    private fun applyTouchable(locked: Boolean) {
        val view = hostView ?: return
        val layoutParams = params ?: return
        val flags = windowFlags(locked)
        if (layoutParams.flags == flags) return
        layoutParams.flags = flags
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /**
     * 按当前屏幕与窗口尺寸重新计算位置。
     *
     * 尺寸尚未测量时跳过，由布局回调再触发；
     * 拖动期间也跳过，因为 `settings.placement` 仍是拖动前的值，
     * 此时重新定位会把窗口拉回原位，并在松手时保存错误的位置。
     */
    private fun placeWindow() {
        if (draggingWindow) return

        val view = hostView ?: return
        val layoutParams = params ?: return
        // 宽高优先取窗口参数中的值，因为 `view` 可能尚未按新尺寸完成布局。
        val windowWidth = layoutParams.width.takeIf { it > 0 } ?: view.width
        val windowHeight = layoutParams.height.takeIf { it > 0 } ?: view.height
        if (windowWidth <= 0 || windowHeight <= 0) return

        val (screenWidth, screenHeight) = screenSize()
        val offsets = floatingLyricsOffsets(
            placement = settings.value.placement,
            screenWidthPx = screenWidth,
            screenHeightPx = screenHeight,
            windowWidthPx = windowWidth,
            windowHeightPx = windowHeight,
        )
        if (layoutParams.x == offsets.x && layoutParams.y == offsets.y) return

        layoutParams.x = offsets.x
        layoutParams.y = offsets.y
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    fun setLyrics(lines: List<LyricLine>) {
        if (lyrics.value === lines) return
        lyrics.value = lines
    }

    /** 时钟上报时递增状态，使暂停时的外部跳转也能触发重绘。 */
    fun onClockReported() {
        clockTick.longValue += 1L
    }

    /** 播放时钟是否运行；暂停时画布停止逐帧循环，减少后台绘制。 */
    fun setPlaybackActive(active: Boolean) {
        if (playbackActive.value != active) playbackActive.value = active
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
     * 处理拖动、点击与双击手势。
     *
     * 浮层内没有真实控件，手势都在窗口这一层判定：
     * 移动超过阈值视为拖动，单击显示锁图标，点击锁图标请求锁定，双击收起窗口。
     * 坐标使用 `rawX` 与 `rawY`，因为拖动会移动窗口，局部坐标会随窗口一起变化。
     */
    private inner class TouchHandler(
        private val view: View,
    ) : View.OnTouchListener {

        private var downX = 0f
        private var downY = 0f
        private var originX = 0
        private var originY = 0
        private var dragging = false
        private var tappedLock = false
        private var lastTapAt = 0L

        /** 待生效的单击任务；延后到双击判定窗口之后执行，避免单击时提前显示锁图标。 */
        private var pendingTap: Runnable? = null

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val layoutParams = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    originX = layoutParams.x
                    originY = layoutParams.y
                    dragging = false
                    draggingWindow = false
                    tappedLock = lockHint.value == FloatingLyricsLockHint.Touched &&
                        lockBounds().contains(event.x, event.y)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && abs(dx) + abs(dy) > touchSlop) {
                        dragging = true
                        draggingWindow = true
                        // 拖动开始时取消待生效的单击，避免锁图标在拖动中出现，
                        // 也避免松手后的下次点击被当作双击。
                        cancelPendingTap()
                        lastTapAt = 0L
                    }
                    if (dragging) {
                        layoutParams.x = originX + dx.toInt()
                        layoutParams.y = originY + dy.toInt()
                        runCatching { windowManager.updateViewLayout(view, layoutParams) }
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    draggingWindow = false
                    when {
                        dragging -> {
                            // 按原始坐标重新计算松手位置，不读取当前 params，
                            // 避免 params 在拖动期间被修改后保存错误位置。
                            val upX = originX + (event.rawX - downX).toInt()
                            val upY = originY + (event.rawY - downY).toInt()
                            if (layoutParams.x != upX || layoutParams.y != upY) {
                                layoutParams.x = upX
                                layoutParams.y = upY
                                runCatching { windowManager.updateViewLayout(view, layoutParams) }
                            }
                            savePosition(layoutParams)
                        }

                        tappedLock -> onLockRequest?.invoke()
                        else -> handleTap()
                    }
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    draggingWindow = false
                    dragging = false
                    cancelPendingTap()
                    lastTapAt = 0L
                    return true
                }
            }
            return false
        }

        private val touchSlop = android.view.ViewConfiguration.get(windowContext).scaledTouchSlop

        /** 区分单击与双击：单击延后到双击判定窗口结束后生效。 */
        private fun handleTap() {
            val now = SystemClock.uptimeMillis()
            if (now - lastTapAt < DoubleTapMs) {
                cancelPendingTap()
                lastTapAt = 0L
                onDoubleTap?.invoke()
                return
            }

            lastTapAt = now
            val runnable = Runnable {
                pendingTap = null
                // 锁定时窗口已设为点击穿透，这里再判断一次以防万一。
                if (!settings.value.locked) lockHint.value = FloatingLyricsLockHint.Touched
            }
            pendingTap = runnable
            view.postDelayed(runnable, DoubleTapMs)
        }

        private fun cancelPendingTap() {
            pendingTap?.let { view.removeCallbacks(it) }
            pendingTap = null
        }

        /** 锁图标的触摸区域：位于浮层右侧竖直居中处，并向外扩展一圈，便于点击小图标。 */
        private fun lockBounds(): RectF {
            val density = windowContext.resources.displayMetrics.density
            val size = FloatingLyricsLockMetrics.sizeFor(settings.value.style.textSizeSp).value * density
            val margin = FloatingLyricsLockMetrics.TouchMargin.value * density
            val right = view.width.toFloat()
            val centerY = view.height / 2f
            val half = size / 2f + margin
            return RectF(right - size - margin, centerY - half, right, centerY + half)
        }

        /** 把窗口中心换算为屏幕分数，使转屏与分屏后仍保持相对位置。 */
        private fun savePosition(layoutParams: WindowManager.LayoutParams) {
            val (width, height) = screenSize()
            if (width <= 0 || height <= 0) return
            val viewWidth = view.width.takeIf { it > 0 } ?: 1
            val viewHeight = view.height.takeIf { it > 0 } ?: 1
            val centerX = layoutParams.x + viewWidth / 2f
            val centerY = layoutParams.y + viewHeight / 2f

            val placement = FloatingLyricsPlacement(
                xFraction = (centerX / width).coerceIn(0f, 1f),
                yFraction = (centerY / height).coerceIn(0f, 1f),
            )
            // 同步更新宿主内的位置分数，避免后续 update 用旧值把窗口移回原处。
            settings.value = settings.value.copy(placement = placement)
            onPlacementChanged?.invoke(placement)
            dev.follow.music.core.AppLog.info(
                "floating",
                "拖动落位：${layoutParams.x},${layoutParams.y}（${viewWidth}x$viewHeight）",
            )
            // 拖动期间不限制范围，松手后按规则把窗口移回屏幕内，保证显示位置与保存位置一致。
            placeWindow()
        }
    }

    /** 位置变化回调，由服务写入设置文件，供下次启动使用。 */
    var onPlacementChanged: ((FloatingLyricsPlacement) -> Unit)? = null

    /** 双击回调，由服务隐藏窗口并更新通知。 */
    var onDoubleTap: (() -> Unit)? = null

    /** 锁图标被点击的回调，由服务保存设置并推回新状态。 */
    var onLockRequest: (() -> Unit)? = null

    private companion object {
        const val DoubleTapMs = 280L
    }
}

/**
 * 浮层 Compose 内容使用的生命周期宿主。
 *
 * ComposeView 需要 LifecycleOwner 与 SavedStateRegistryOwner，
 * 服务中没有现成实现，这里提供最小实现：附加后进入 RESUMED，移除时置为 DESTROYED。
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
