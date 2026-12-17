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
    private val playbackActive = mutableStateOf(false)
    private val clockTick = mutableLongStateOf(0L)
    private val positionOf: () -> Long = {
        // 读一下时钟信号：暂停时服务上报新位置就靠它让画布重绘。
        clockTick.longValue
        clockPosition()
    }

    /** 锁图标此刻要不要画：平时隐藏，点一下浮层才浮出来。 */
    private val lockHint = mutableStateOf(FloatingLyricsLockHint.Hidden)

    private var hostView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null

    /** 手指是否正在拖窗口：拖动期间不允许任何按分数的重摆插手。 */
    private var draggingWindow = false
    private val lifecycleOwner = OverlayLifecycleOwner()

    /** 播放时钟由服务注入：浮层只负责把它画出来。 */
    var clockPosition: () -> Long = { 0L }

    /** 播放进度（0..1），胶囊边缘那圈描边用它；同样由服务注入。 */
    var progressOf: () -> Float = { 0f }

    /**
     * 内容报上来的尺寸：窗口的尺寸与位置一次写进同一份参数。
     *
     * 报的是整篇歌词的最大排版，播放期间不会再变；尺寸与位置仍然一起下发，
     * 免得换歌那一帧出现「宽是新的、位置是旧的」。
     */
    private fun onContentSize(widthPx: Int, heightPx: Int) {
        val view = hostView ?: return
        val layoutParams = params ?: return

        val (lockSize, gutter) = lockMetricsPx()
        val windowWidth = (widthPx + gutter).coerceAtLeast(1)
        val windowHeight = maxOf(heightPx, lockSize).coerceAtLeast(1)

        // 文稿尺寸与锁定槽宽没变时无需重算屏幕度量与分数偏移；
        // 画布每次换行重组都会回调这里，跳过可避免无谓的 WindowManager 查询。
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

    /** 小锁的直径与它占的空槽宽度（px），按当前字号的样式算。 */
    private fun lockMetricsPx(): Pair<Int, Int> {
        val density = windowContext.resources.displayMetrics.density
        val size = FloatingLyricsLockMetrics.sizeFor(settings.value.style.textSizeSp).value * density
        val gutter = FloatingLyricsLockMetrics.gutterFor(settings.value.style.textSizeSp).value * density
        return size.roundToInt() to gutter.roundToInt()
    }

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

    /** 添加窗口；已在显示时只更新样式内容。 */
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
                    // 版心宽度按样式里的上限算；容器再宽一点，留给弹簧过冲。
                    val styleMaxWidth = ((screenWidthDp * current.style.maxWidthFraction).dp -
                        (lockSize + FloatingLyricsLockMetrics.Gap)).coerceAtLeast(1.dp)
                    val maxContentWidth = styleMaxWidth + PanelOvershootRoom
                    val maxContentWidthPx = with(density) { styleMaxWidth.roundToPx() }
                    // 小锁位于浮层右侧、竖直居中，像感叹号的那个点：位置固定，
                    // 出现与消失都不会改变歌词块的宽度，歌词也就不会跟着短暂跳动。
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
                // 自己按分数摆位置，不让系统再附加一层系统栏 inset。
                setFitInsetsTypes(0)
            }
        }

        // 添加窗口时还没有内容尺寸，先按宽高为 0 算个起始位置；
        // 首帧组合会通过 `onContentSize` 把真实尺寸与位置写进来。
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

        // 换歌、改字号、转屏都会改窗口尺寸：中心分数不变，左上角必须跟着重算。
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeWindow() }

        view.post {
            dev.follow.music.core.AppLog.info(
                "floating",
                "窗口已添加：${view.width}x${view.height}，位置 ${layoutParams.x},${layoutParams.y}",
            )
            placeWindow()
        }
    }

    /** 样式或锁定变化：改状态让 Compose 增量重组，不重建窗口。 */
    fun update(settingsValue: FloatingLyricsSettings) {
        val lockedChanged = settings.value.locked != settingsValue.locked
        settings.value = settingsValue
        placeWindow()
        applyTouchable(settingsValue.locked)
        if (lockedChanged) {
            // 锁定时先亮一下「已锁」再消失：此时窗口已经不接收触摸，全靠这一下反馈。
            lockHint.value = if (settingsValue.locked) {
                FloatingLyricsLockHint.Locked
            } else {
                FloatingLyricsLockHint.Hidden
            }
        }
    }

    /** 窗口标志位：锁定后改成点击穿透，浮层彻底不拦桌面上的触摸。 */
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
     * 按当前屏幕与窗口实际尺寸重新定位一次。
     *
     * 尺寸还没量出来时不定位，留给布局回调：按 0 算出来的位置一定是错的。
     * 拖动期间一律不重新定位：此时窗口坐标由拖动控制，而 `settings.placement` 还是拖动前的旧分数，
     * 一次重摆（换歌、改字号、转屏广播）就会把窗口拉回原位，松手再存下的也就是那个被拉回的位置。
     */
    private fun placeWindow() {
        if (draggingWindow) return

        val view = hostView ?: return
        val layoutParams = params ?: return
        // 宽高以参数里的为准：尺寸由我们显式给，`view` 可能还没按新尺寸布完。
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

    /** 时钟上报后推进一个信号，暂停时也能让重绘跟上外部跳转。 */
    fun onClockReported() {
        clockTick.longValue += 1L
    }

    /** 播放时钟是否在走；暂停时画布停掉逐帧循环，减少后台绘制开销。 */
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
     * 拖动、点击与双击。
     *
     * 浮层里没有真正的控件，所以全在窗口这一层判定：
     * 拖超过阈值算拖动位置，点一下浮出锁图标，点锁图标锁住位置，双击收起窗口。
     * 坐标用 `rawX/rawY`：拖动会把窗口自己挪走，局部坐标跟着窗口走，用量会原地打转。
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

        /** 待生效的单击：要先等过双击窗口，否则每次点一下都会先闪一下锁图标。 */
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
                        // 拖动开始就把待生效的单击撤掉：否则锁图标会在拖动途中出现，
                        // 松手后紧接的一下点击也会被误当成双击。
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
                            // 松手位置按原始坐标重算，不读当前 params：
                            // 拖动途中若有谁改过 params，存下的就是那个错位。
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

        /** 单击与双击的区分：单击延后到双击窗口之外再生效。 */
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
                // 锁定时窗口已点击穿透，这里的判断只是双保险。
                if (!settings.value.locked) lockHint.value = FloatingLyricsLockHint.Touched
            }
            pendingTap = runnable
            view.postDelayed(runnable, DoubleTapMs)
        }

        private fun cancelPendingTap() {
            pendingTap?.let { view.removeCallbacks(it) }
            pendingTap = null
        }

        /** 锁图标的热区：浮层右侧竖直居中那一小块，往外扩一圈；图标小，按不准就等于点不到。 */
        private fun lockBounds(): RectF {
            val density = windowContext.resources.displayMetrics.density
            val size = FloatingLyricsLockMetrics.sizeFor(settings.value.style.textSizeSp).value * density
            val margin = FloatingLyricsLockMetrics.TouchMargin.value * density
            val right = view.width.toFloat()
            val centerY = view.height / 2f
            val half = size / 2f + margin
            return RectF(right - size - margin, centerY - half, right, centerY + half)
        }

        /** 位置按窗口中心换算成屏幕分数，转屏与分屏后仍然落在相对位置。 */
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
            // 宿主自己也记住新位置：否则之后一次 update 会拿旧分数把窗口挪回原处。
            settings.value = settings.value.copy(placement = placement)
            onPlacementChanged?.invoke(placement)
            dev.follow.music.core.AppLog.info(
                "floating",
                "拖动落位：${layoutParams.x},${layoutParams.y}（${viewWidth}x$viewHeight）",
            )
            // 拖动过程中不设限；松手后按钳制规则收回屏幕内，看到的位置就是保存到文件的位置。
            placeWindow()
        }
    }

    /** 位置变化回调：服务写回设置文件，下次启动沿用新位置。 */
    var onPlacementChanged: ((FloatingLyricsPlacement) -> Unit)? = null

    /** 双击回调：服务负责隐藏窗口并更新通知。 */
    var onDoubleTap: (() -> Unit)? = null

    /** 锁图标被点：服务负责保存到文件，再把新设置推回来。 */
    var onLockRequest: (() -> Unit)? = null

    private companion object {
        const val DoubleTapMs = 280L
    }
}

/**
 * 浮层 Compose 内容的生命周期宿主。
 *
 * ComposeView 需要一个 LifecycleOwner 与 SavedStateRegistryOwner 才能跑起来，
 * 服务里没有现成的，这里给一个最小实现：附加后即进入 RESUMED，移除即 DESTROYED。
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
