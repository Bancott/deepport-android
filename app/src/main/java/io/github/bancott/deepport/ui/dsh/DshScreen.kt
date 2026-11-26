package io.github.bancott.deepport.ui.dsh

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.bancott.deepport.data.dsh.DshClient
import io.github.bancott.deepport.data.dsh.DshEvent
import io.github.bancott.deepport.data.dsh.DshMessage
import io.github.bancott.deepport.data.dsh.DshSession
import io.github.bancott.deepport.ui.chat.DsInputBar
import io.github.bancott.deepport.ui.chat.InputUiState
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import io.github.bancott.deepport.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * P0 的 DSH 远程页：顶栏 / 输入栏复用，中间消息区是 WebView。
 * 连接参数先放在页面上（host / port / token），跑通后再收进设置。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DshScreen(
    client: DshClient,
    onExitDsh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    var host by remember { mutableStateOf("192.168.1.100") }
    var port by remember { mutableStateOf("17890") }
    var token by remember { mutableStateOf("123456") }
    var connected by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var sessions by remember { mutableStateOf<List<DshSession>>(emptyList()) }
    var current by remember { mutableStateOf<DshSession?>(null) }
    var showSessions by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(InputUiState()) }
    var generating by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<DshMessage>() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var webReady by remember { mutableStateOf(false) }

    fun pushToWeb() {
        if (!webReady) return
        val arr = JSONArray()
        messages.forEach { m ->
            arr.put(JSONObject().put("role", m.role).put("text", m.text).put("thinking", m.thinking))
        }
        webView?.evaluateJavascript(
            "window.setDshMessages(${JSONObject.quote(arr.toString())})",
            null,
        )
    }

    LaunchedEffect(client) {
        client.events.collect { ev ->
            when (ev) {
                is DshEvent.Sessions -> {
                    sessions = ev.items
                    if (current == null) showSessions = true
                }
                is DshEvent.Delta -> {
                    val last = messages.lastOrNull()
                    if (last != null && last.role == "assistant") {
                        if (ev.thinking) last.thinking += ev.text else last.text += ev.text
                        pushToWeb()
                    }
                }
                is DshEvent.TurnEnd -> {
                    generating = false
                    messages.lastOrNull()?.status = "done"
                }
                is DshEvent.Permission -> {
                    // P0：先自动拒绝，避免 Agent 卡住；P1 换成弹窗
                    client.respondPermission(ev.requestId, false)
                    messages.add(DshMessage("sys-${ev.requestId}", "assistant", text = "（已拒绝一次工具授权：${ev.title}）"))
                    pushToWeb()
                }
                is DshEvent.Error -> {
                    generating = false
                    messages.add(DshMessage("err-${messages.size}", "assistant", text = "连接错误：${ev.message}"))
                    pushToWeb()
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding(),
    ) {
        DeepSeekTopBar(
            title = if (connected) (current?.cwd?.substringAfterLast('\\') ?: "DSH") else "连接 DSH",
            onMenuClick = onExitDsh,
            menuDescription = "返回 DeepSeek",
            menuContent = {
                SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 20.dp)
            },
        ) {
            if (connected) {
                CircleIconButton(
                    contentDescription = "选择会话",
                    onClick = { showSessions = true },
                ) {
                    SvgIcon(R.drawable.ic_checklist_outline_16, tint = colors.textPrimary, size = 20.dp)
                }
            }
        }

        if (!connected) {
            Column(Modifier.padding(20.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("电脑地址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("端口") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("令牌") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(colors.primary, RoundedCornerShape(14.dp))
                        .clickable(enabled = !connecting) {
                            connecting = true
                            // IPv6 地址允许写成 [2001:...]，socket 里不能带方括号
                            val cleanHost = host.trim().removePrefix("[").removeSuffix("]")
                            val result = client.connect(cleanHost, port.toIntOrNull() ?: 17890, token.trim())
                            connecting = false
                            connected = result.isSuccess
                            if (!connected) {
                                messages.add(
                                    DshMessage("err", "assistant", text = "连接失败：${result.exceptionOrNull()?.message}"),
                                )
                                pushToWeb()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (connecting) "连接中…" else "连接",
                        style = DsText.button,
                        color = colors.onPrimary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (host.contains(":")) {
                        "IPv6 直连：手机用流量（5G）即可，端口 17890；电脑上先运行 relay"
                    } else {
                        "电脑上先运行：node dsh-bridge/relay.mjs --port 17890 --token " + token
                    },
                    style = DsText.caption.copy(fontSize = 12.sp),
                    color = colors.textSecondary,
                )
            }
        } else {
            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(colors.bg.toArgb())
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = true
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onReady() {
                                    webReady = true
                                    webView?.post { pushToWeb() }
                                }
                            },
                            "AndroidHost",
                        )
                        webViewClient = object : WebViewClient() {}
                        loadUrl("file:///android_asset/web/dsh.html")
                        webView = this
                    }
                },
            )

            DsInputBar(
                state = input,
                generating = generating,
                onTextChange = { input = input.copy(text = it) },
                onSend = {
                    val text = input.text.trim()
                    if (text.isEmpty()) return@DsInputBar
                    input = input.copy(text = "")
                    messages.add(DshMessage("u-${messages.size}", "user", text = text))
                    messages.add(DshMessage("a-${messages.size}", "assistant", status = "streaming"))
                    generating = true
                    pushToWeb()
                    client.prompt(text)
                },
                onStop = {
                    client.cancel()
                    generating = false
                },
                onCancelEdit = {},
                onToggleDeepThinking = {},
                onToggleSmartSearch = {},
                onAttachClick = {},
                onRemoveAttachment = {},
                onToggleMode = {},
                onDismissTranscribedNotice = {},
                onVoiceStart = {},
                onVoiceCancelChange = {},
                onVoiceEnd = {},
            )
        }
    }

    if (showSessions) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showSessions = false },
            containerColor = colors.dialog,
        ) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "远程会话",
                    style = DsText.h2.copy(fontSize = 17.sp),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(20.dp),
                )
                sessions.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSessions = false
                                current = s
                                messages.clear()
                                pushToWeb()
                                client.openSession(s) {}
                            }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = s.cwd.substringAfterLast('\\').ifBlank { s.cwd },
                                style = DsText.body,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = s.id.take(18),
                                style = DsText.caption.copy(fontSize = 12.sp),
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
