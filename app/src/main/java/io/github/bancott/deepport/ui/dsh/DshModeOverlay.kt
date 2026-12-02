package io.github.bancott.deepport.ui.dsh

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DshModeOverlay(onExit: () -> Unit) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var workspaces by remember { mutableStateOf<List<DshRepository.Workspace>>(emptyList()) }
    var current by remember { mutableStateOf<DshRepository.Session?>(null) }
    var messages by remember { mutableStateOf<List<DshRepository.Message>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        DshRepository.load(context)
            .onSuccess { workspaces = it }
            .onFailure { error = it.message }
        loading = false
    }

    fun open(session: DshRepository.Session) {
        current = session
        messages = emptyList()
        scope.launch {
            DshRepository.messages(context, session.id)
                .onSuccess { messages = it }
                .onFailure { error = it.message }
        }
    }

    fun send() {
        val text = input.trim()
        val session = current ?: return
        if (text.isEmpty() || sending) return
        input = ""
        messages = messages + DshRepository.Message("user", text, "")
        sending = true
        scope.launch {
            DshRepository.send(context, session.id, text)
                .onFailure { error = it.message }
            withContext(Dispatchers.Main) {
                DshRepository.messages(context, session.id)
                    .onSuccess { messages = it }
                sending = false
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        DeepSeekTopBar(
            title = current?.title ?: "DSH 远程",
            onMenuClick = { if (current != null) current = null else onExit() },
            menuDescription = "返回",
        ) {
            CircleIconButton(
                contentDescription = "返回",
                onClick = { if (current != null) current = null else onExit() },
            ) {
                SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
            }
        }

        when {
            current != null -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item { Spacer(Modifier.height(8.dp)) }
                    items(messages) { message ->
                        val isUser = message.role == "user"
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                        ) {
                            Text(
                                text = if (isUser) message.text else buildString {
                                    if (message.thinking.isNotBlank()) append("（思考）").append('\n')
                                    append(message.text)
                                },
                                style = DsText.body.copy(fontSize = 15.sp),
                                color = colors.textPrimary,
                                modifier = Modifier
                                    .background(
                                        if (isUser) colors.primaryContainer else colors.surface1,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                    if (sending) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                                CircularProgressIndicator(
                                    modifier = Modifier.padding(8.dp),
                                    color = colors.primary,
                                    strokeWidth = 2.dp,
                                )
                            }
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("发消息…", style = DsText.caption) },
                        maxLines = 4,
                    )
                    TextButton(
                        enabled = input.isNotBlank() && !sending,
                        onClick = { send() },
                    ) { Text("发送") }
                }
            }
            loading -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = 120.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = colors.primary)
                Spacer(Modifier.height(12.dp))
                Text("正在连接 DSH…", style = DsText.caption, color = colors.textSecondary)
            }
            error != null -> Text(
                text = error.orEmpty(),
                style = DsText.caption.copy(fontSize = 14.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(20.dp),
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                workspaces.forEach { workspace ->
                    item(key = "w-${workspace.path}") {
                        Text(
                            text = workspace.path.substringAfterLast('\\').ifBlank { workspace.path },
                            style = DsText.caption.copy(fontSize = 13.sp),
                            color = colors.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                        )
                    }
                    items(workspace.sessions, key = { it.id }) { session ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { open(session) }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = session.title,
                                style = DsText.body.copy(fontSize = 15.sp),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (session.running) {
                                Text(
                                    text = "运行中",
                                    style = DsText.caption.copy(fontSize = 12.sp),
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
