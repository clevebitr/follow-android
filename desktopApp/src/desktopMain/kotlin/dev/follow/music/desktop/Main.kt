package dev.follow.music.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.follow.music.core.AppLog
import dev.follow.music.data.LogSettingsStore
import dev.follow.music.platform.appBuildInfo
import dev.follow.music.platform.DesktopBuildConfig
import dev.follow.music.platform.DesktopShutdown
import dev.follow.music.platform.configureImageLoader
import dev.follow.music.ui.desktop.DesktopApp
import dev.follow.music.ui.desktop.DesktopFrameTicker
import dev.follow.music.ui.desktop.DesktopKeyDispatcher
import dev.follow.music.ui.desktop.DesktopTitleBar
import dev.follow.music.ui.desktop.FloatingLyricsDesktopHost
import dev.follow.music.ui.state.AppState
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Image
import javax.imageio.ImageIO

/** 窗口最小尺寸：左侧导航、内容区与展开后的播放面板同时显示时不至于挤坏布局。 */
private val MinWindowWidth = 1000.dp
private val MinWindowHeight = 660.dp

/** 默认初始尺寸；屏幕较小时按可用区域收缩。 */
private val DefaultWindowWidth = 1280.dp
private val DefaultWindowHeight = 820.dp

/** 仅 Windows 使用多尺寸窗口图标集与安装包 ICO，Linux 继续使用单一 PNG。 */
private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
private val WindowsIconSizes = listOf(16, 20, 24, 32, 40, 48, 64, 96, 128, 256)

/**
 * 桌面端入口：初始化共享层所需的平台配置后打开主窗口。
 */
fun main() {
    // 构建时写入的版本与构建类型在启动前同步到共享层，供日志、设置页与调试面板读取。
    DesktopBuildConfig.versionName = DesktopBuildInfo.VERSION_NAME
    DesktopBuildConfig.versionCode = DesktopBuildInfo.VERSION_CODE
    DesktopBuildConfig.isDebug = DesktopBuildInfo.IS_DEBUG
    DesktopBuildConfig.debugToolsEnabled = DesktopBuildInfo.DEBUG_TOOLS_ENABLED
    configureImageLoader()
    installCrashLogger()
    // 曲库与设置在进程入口就开始后台读取，首帧组合前通常已经拿到结果。
    AppState.preload()
    Thread(
        {
            // 启动日志放到后台线程，避免启动阶段占用主线程。
            runCatching {
                val info = appBuildInfo()
                AppLog.setEnabled(LogSettingsStore.load(info.isDebug).enabled)
                AppLog.info("app", "启动 ${info.versionName}（${info.versionCode}）")
            }
        },
        "startup-log",
    ).start()

    application {
        val density = LocalDensity.current
        val screenSize = remember(density) { availableScreenSize(density) }
        val initialSize = remember(screenSize) {
            DpSize(
                width = DefaultWindowWidth.coerceAtMost(screenSize.width).coerceAtLeast(MinWindowWidth),
                height = DefaultWindowHeight.coerceAtMost(screenSize.height).coerceAtLeast(MinWindowHeight),
            )
        }
        val windowState = rememberWindowState(
            size = initialSize,
            position = WindowPosition(Alignment.Center),
        )
        // 退出前释放播放器、写完日志并关闭数据库，避免数据丢失与进程残留。
        val closeApp: () -> Unit = {
            DesktopShutdown.run()
            exitApplication()
        }
        Window(
            onCloseRequest = closeApp,
            state = windowState,
            title = "Follow",
            icon = if (isWindows) painterResource("windows/icons/follow_logo_256.png") else painterResource("follow_logo.png"),
            undecorated = true,
            resizable = true,
            onKeyEvent = { event -> DesktopKeyDispatcher.dispatch(event) },
        ) {
            LaunchedEffect(window) {
                if (isWindows) {
                    val icons = withContext(Dispatchers.IO) { loadWindowsWindowIcons() }
                    if (icons.isNotEmpty()) window.iconImages = icons
                }
            }
            DesktopFrameTicker()
            // AWT 的最小尺寸以像素为单位，需要按当前屏幕密度从 dp 换算。
            val density = LocalDensity.current
            LaunchedEffect(density) {
                window.minimumSize = Dimension(
                    with(density) { MinWindowWidth.roundToPx() },
                    with(density) { MinWindowHeight.roundToPx() },
                )
            }
            DesktopApp(
                titleBar = {
                    DesktopTitleBar(
                        window = window,
                        windowState = windowState,
                        onCloseRequest = closeApp,
                    )
                },
            )
        }
        FloatingLyricsDesktopHost()
    }
}

/** 从 shared 资源读取 Windows 多尺寸窗口图标，供任务栏与高 DPI 缩放选择合适尺寸。 */
private fun loadWindowsWindowIcons(): List<Image> {
    val anchor = object {}
    return WindowsIconSizes.mapNotNull { size ->
        anchor.javaClass.getResourceAsStream("/windows/icons/follow_logo_$size.png")?.use { stream ->
            runCatching { ImageIO.read(stream) }.getOrNull()
        }
    }
}

/** 屏幕可用区域（去掉任务栏）的 92%，换算为 dp 后用于限制初始窗口尺寸。 */
private fun availableScreenSize(density: Density): DpSize {
    val bounds = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    }.getOrNull() ?: return DpSize(DefaultWindowWidth, DefaultWindowHeight)
    return with(density) {
        DpSize(
            width = (bounds.width * 0.92f).toDp(),
            height = (bounds.height * 0.92f).toDp(),
        )
    }
}

/** 未捕获异常写入运行日志后交回默认处理器，与 Android 入口保持一致。 */
private fun installCrashLogger() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching { AppLog.stack("crash", "未捕获异常（${thread.name}）", error) }
        previous?.uncaughtException(thread, error)
    }
}
