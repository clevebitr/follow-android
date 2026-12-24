package dev.follow.music.ui.link

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import dev.follow.music.core.LAN_LINK_PIN_LENGTH
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.cancelIncomingLinkRequest
import dev.follow.music.ui.state.cancelOutgoingLinkRequest
import dev.follow.music.ui.state.submitIncomingLinkCode
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 局域网互联配对面板。
 *
 * 收到他人请求时显示配对码输入框；本机发起请求时显示生成的 6 位配对码，
 * 由对方在其设备上输入。请求超过有效期后自动关闭。
 */
@Composable
fun LinkPairDialog(state: FollowAppState) {
    val incoming = state.incomingLinkRequests.firstOrNull()
    if (incoming != null) {
        var code by remember(incoming.requestId) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { state.cancelIncomingLinkRequest(incoming.requestId) },
            title = { Text("局域网互联请求") },
            text = {
                Column {
                    Text(
                        text = "${incoming.fromName}（${incoming.fromPlatform.ifBlank { "未知平台" }}）请求与本机互联。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "请输入对方设备上显示的 $LAN_LINK_PIN_LENGTH 位配对码：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { value ->
                            code = value.filter { it.isDigit() }.take(LAN_LINK_PIN_LENGTH)
                        },
                        singleLine = true,
                        label = { Text("配对码") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier,
                    )
                    val error = state.linkPairError
                    if (!error.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { state.submitIncomingLinkCode(incoming.requestId, code) },
                    enabled = code.length == LAN_LINK_PIN_LENGTH,
                ) { Text("确认配对") }
            },
            dismissButton = {
                TextButton(onClick = { state.cancelIncomingLinkRequest(incoming.requestId) }) { Text("拒绝") }
            },
        )
        return
    }

    val outgoing = state.outgoingLinkRequest ?: return
    AlertDialog(
        onDismissRequest = { state.cancelOutgoingLinkRequest() },
        title = { Text("等待对方确认") },
        text = {
            Column {
                Text(
                    text = "已向 ${outgoing.peerName} 发起互联请求。请在对方设备的互联面板中输入下面的配对码：",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = outgoing.code,
                    style = FollowTypeEmphasized.displaySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "配对码 2 分钟内有效。配对成功后双方会生成同一个互联密钥。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val error = state.linkPairError
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.cancelOutgoingLinkRequest() }) { Text("取消") }
        },
    )
}
