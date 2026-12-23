package dev.follow.music.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.follow.music.core.BilibiliAccount
import dev.follow.music.net.BilibiliAuth
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.QrCodeImage
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.applyBilibiliAccount
import dev.follow.music.ui.state.logoutBilibili
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import kotlinx.coroutines.delay

private val BilibiliHelp = HelpContent(
    title = "哔哩哔哩账号说明",
    paragraphs = listOf(
        "扫码登录后，解析音轨的请求会携带账号凭据，可获取更高音质（192K 与 Hi-Res 档位）。",
        "凭据只保存在本机的应用数据目录，仅附加到哔哩哔哩域名的请求，不写入运行日志。",
        "退出登录会立即清除本机保存的凭据，之后恢复匿名音质。",
    ),
)

/** 哔哩哔哩账号设置分组：展示登录状态、扫码登录与退出登录。 */
@Composable
internal fun BilibiliGroup(state: FollowAppState) {
    val account = state.bilibiliAccount
    var loginVisible by remember { mutableStateOf(false) }

    ListSection("哔哩哔哩账号", help = BilibiliHelp) {
        if (account.isLoggedIn) {
            ListSectionItem(
                title = account.userName.ifBlank { "已登录" },
                detail = "已登录 · 解析音轨时携带账号凭据，可获取更高音质",
                icon = Icons.Rounded.AccountCircle,
                divider = true,
                trailing = {
                    TextButton(onClick = { state.logoutBilibili() }) { Text("退出登录") }
                },
            )
        }
        ListSectionItem(
            title = if (account.isLoggedIn) "重新扫码登录" else "扫码登录",
            detail = if (account.isLoggedIn) null else "登录后可获取更高音质；凭据仅保存在本机",
            icon = Icons.Rounded.Login,
            onClick = { loginVisible = true },
        )
    }

    if (loginVisible) {
        BilibiliLoginSheet(state = state, onDismiss = { loginVisible = false })
    }
}

/** 登录过程中的界面状态。 */
private sealed interface LoginStatus {
    data object Loading : LoginStatus
    data object Waiting : LoginStatus
    data object Scanned : LoginStatus
    data object Expired : LoginStatus
    data class Failed(val message: String) : LoginStatus
}

/**
 * 扫码登录弹层。
 *
 * 打开时生成二维码并每两秒轮询一次；确认成功后保存账号并关闭弹层，
 * 二维码过期或请求失败时提供刷新入口。
 */
@Composable
internal fun BilibiliLoginSheet(
    state: FollowAppState,
    onDismiss: () -> Unit,
) {
    var qr by remember { mutableStateOf<BilibiliAuth.QrLogin?>(null) }
    var status by remember { mutableStateOf<LoginStatus>(LoginStatus.Loading) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        status = LoginStatus.Loading
        qr = null
        val generated = runCatching { BilibiliAuth.generateQr() }.getOrElse { error ->
            status = LoginStatus.Failed(error.message ?: "无法获取登录二维码")
            return@LaunchedEffect
        }
        qr = generated
        status = LoginStatus.Waiting
        while (true) {
            delay(2_000L)
            val result = runCatching { BilibiliAuth.pollQr(generated.key) }
                .getOrElse { error -> BilibiliAuth.QrPoll.Failed(error.message ?: "登录状态查询失败") }
            when (result) {
                is BilibiliAuth.QrPoll.Waiting -> status = LoginStatus.Waiting
                is BilibiliAuth.QrPoll.Scanned -> status = LoginStatus.Scanned
                is BilibiliAuth.QrPoll.Expired -> {
                    status = LoginStatus.Expired
                    return@LaunchedEffect
                }
                is BilibiliAuth.QrPoll.Failed -> {
                    status = LoginStatus.Failed(result.message)
                    return@LaunchedEffect
                }
                is BilibiliAuth.QrPoll.Confirmed -> {
                    val account = BilibiliAuth.fetchAccount(result.cookie)
                        ?: BilibiliAccount(cookie = result.cookie, userId = result.userId)
                    state.applyBilibiliAccount(account)
                    onDismiss()
                    return@LaunchedEffect
                }
            }
        }
    }

    FollowSheet(
        onDismiss = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(horizontalPadding = 20.dp, bottomPadding = 24.dp) {
            Text(
                text = "哔哩哔哩登录",
                style = FollowTypeEmphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(232.dp)
                    .clip(RoundedCornerShape(FollowRadius.large))
                    .background(Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val current = qr
                if (current != null) {
                    QrCodeImage(
                        text = current.url,
                        modifier = Modifier.fillMaxSize(),
                        foreground = Color.Black,
                        background = Color.White,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = when (val current = status) {
                    LoginStatus.Loading -> "正在获取登录二维码…"
                    LoginStatus.Waiting -> "请使用哔哩哔哩客户端扫码登录"
                    LoginStatus.Scanned -> "已扫码，请在手机上确认登录"
                    LoginStatus.Expired -> "二维码已过期，请刷新"
                    is LoginStatus.Failed -> current.message
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (status is LoginStatus.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (status is LoginStatus.Expired || status is LoginStatus.Failed) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { attempt += 1 },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("刷新二维码") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "登录后解析音轨时会携带账号凭据，可获取更高音质；凭据只保存在本机，不会写入日志。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text("取消") }
        }
    }
}
