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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import io.github.bancott.deepport.ui.chat.DsInputBar
import io.github.bancott.deepport.ui.chat.InputUiState
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PERMISSION_LABELS = listOf("只读", "工作区写入", "完全访问")
private val PERMISSION_PRESETS = listOf("read-only", "workspace-write", "danger-full-access")

@Composable
fun DshModeOverlay(onExit: () -> Unit) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDrawer by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedCwd by remember { mutableStateOf<String?>(null) }
    var showPresets by remember { mutableStateOf(false) }
    var presetOptions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var presetId by remember { mutableStateOf<String?>(null) }
    var presetLabel by remember { mutableStateOf("Agent 模式") }
    var streamText by remember { mutableStateOf("") }
    var streamThink by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var workspaces by remember { mutableStateOf<List<DshRepository.Workspace>>(emptyList()) }
    var current by remember { mutableStateOf<DshRepository.Session?>(null) }
    var messages by remember { mutableStateOf<List<DshRepository.Message>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var permissionIndex by remember { mutableStateOf(1) }
    var showModels by remember { mutableStateOf(false) }
    var modelOptions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val listState = rememberLazyListState()

    fun loadList() {
        loading = true
        scope.launch {
            DshRepository.load(context)
                .onSuccess { workspaces = it; error = null }
                .onFailure { error = it.message }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (workspaces.isEmpty() && !loading) loadList()
    }
    LaunchedEffect(workspaces) {
        if (selectedCwd == null && workspaces.isNotEmpty()) selectedCwd = workspaces.first().path
    }

    fun open(session: DshRepository.Session) {
        current = session
        messages = emptyList()
        streamText = ""
        streamThink = ""
        scope.launch {
            DshRepository.follow(context, session.id).onSuccess { messages = it }
        }
    }

    fun poll(sessionId: String) {
        scope.launch {
            var last = -1
            repeat(150) {
                withContext(Dispatchers.IO) {
                    DshRepository.messages(context, sessionId).onSuccess { messages = it }
                }
                if (messages.size == last) {
                    repeat(2) { delay(600) }
                    if (messages.size == last) return@launch
                }
                last = messages.size
                delay(400)
            }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || sending) return
        input = ""
        sending = true
        streamText = ""
        streamThink = ""
        scope.launch {
            var session = current
            if (session == null) {
                val cwd = selectedCwd ?: workspaces.firstOrNull()?.path
                if (cwd == null) {
                    DshRepository.load(context)
                        .onSuccess { workspaces = it }
                        .onFailure { error = it.message }
                    sending = false
                    return@launch
                }
                val created = DshRepository.createSession(context, cwd)
                created.onFailure { error = it.message; sending = false; return@launch }
                val id = created.getOrThrow()
                session = DshRepository.Session(
                    id = id,
                    title = text.take(20),
                    cwd = cwd,
                    running = true,
                    updatedAt = System.currentTimeMillis(),
                )
                current = session
                presetId?.let { pid ->
                    DshRepository.selectPreset(context, session.id, pid).onFailure { error = it.message }
                }
            }
            messages = messages + DshRepository.Message("user", text, "")
            DshRepository.send(context, session.id, text).onFailure { error = it.message }
            withContext(Dispatchers.IO) {
                DshRepository.messages(context, session.id).onSuccess { messages = it }
            }
            sending = false
            poll(session.id)
        }
    }

    // 订阅 bridge 事件：当前会话有活动时立即刷新消息（比定时轮询更接近实时）
    DisposableEffect(current?.id) {
        val sessionId = current?.id
        if (sessionId == null) {
            io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.eventListener = null
        } else {
            var lastRefresh = 0L
            io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.eventListener = { json ->
                runCatching {
                    val payload = org.json.JSONObject(json)
                        .optJSONObject("data")
                        ?.optJSONObject("payload")
                    val type = payload?.optString("type").orEmpty()
                    if (payload != null && payload.optString("sessionId") == sessionId) {
                        when (type) {
                            "session/event" -> {
                                val event = payload.optJSONObject("event")
                                val eventType = event?.optString("type").orEmpty()
                                if (eventType == "assistant/chunk") {
                                    val chunk = event?.optJSONObject("data")?.optJSONObject("chunk")
                                    val deltaType = chunk?.optString("type").orEmpty()
                                    val text = chunk?.optString("text").orEmpty()
                                    when (deltaType) {
                                        "text-delta" -> streamText += text
                                        "reasoning-delta" -> streamThink += text
                                    }
                                }
                                if (eventType == "turn/end") {
                                    streamText = ""
                                    streamThink = ""
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            DshRepository.messages(context, sessionId).onSuccess { messages = it }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // 兜底：会话有活动但没收到增量时，限频刷新
                    val now = System.currentTimeMillis()
                    if (now - lastRefresh > 1500) {
                        lastRefresh = now
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                io.github.bancott.deepport.data.dsh.remote.DshRepository
                                    .messages(context, sessionId)
                                    .onSuccess { messages = it }
                            }
                        }
                    }
                }
            }
        }
        onDispose {
            io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.eventListener = null
        }
    }

    fun cyclePermission() {
        permissionIndex = (permissionIndex + 1) % PERMISSION_LABELS.size
        val session = current ?: return
        scope.launch {
            DshRepository.selectPermission(context, session.id, PERMISSION_PRESETS[permissionIndex])
                .onFailure { error = it.message }
        }
    }

    fun openModelPicker() {
        val session = current ?: return
        scope.launch {
            DshRepository.models(context, session.id).onSuccess { json ->
                val root = org.json.JSONObject(json)
                val providers = root.optJSONArray("providers") ?: root.optJSONArray("items")
                val out = ArrayList<Pair<String, String>>()
                if (providers != null) {
                    for (i in 0 until providers.length()) {
                        val provider = providers.optJSONObject(i) ?: continue
                        val pid = provider.optString("id").ifBlank { provider.optString("provider") }
                        val models = provider.optJSONArray("models") ?: continue
                        for (j in 0 until models.length()) {
                            val m = models.optJSONObject(j) ?: continue
                            val mid = m.optString("id").ifBlank { m.optString("model") }
                            val name = m.optString("name").ifBlank { mid }
                            if (mid.isNotBlank()) out += pid to (mid + "|" + name)
                        }
                    }
                }
                modelOptions = out
                showModels = true
            }.onFailure { error = it.message }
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
        DshTopBar(
            title = current?.title ?: "DSH 远程",
            onMenuClick = {
                if (current != null) {
                    current = null
                    messages = emptyList()
                } else {
                    showDrawer = true
                }
            },
            menuDescription = if (current != null) "返回" else "会话列表",
            menuIcon = {
                if (current != null) {
                    SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
                } else {
                    Text("≡", style = DsText.body.copy(fontSize = 22.sp), color = colors.textPrimary)
                }
            },
        )
        if (current != null) {
            // 对话中：消息 + 底部输入
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.height(8.dp)) }
                items(messages) { message -> DshMessageBubble(message) }
                if (streamText.isNotBlank() || streamThink.isNotBlank()) {
                    item {
                        DshMessageBubble(
                            DshRepository.Message(
                                role = "assistant",
                                text = streamText,
                                thinking = streamThink,
                            ),
                        )
                    }
                }
                if (sending) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp).padding(2.dp),
                                color = colors.primary,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
            }
            // 底部信息行：轮数 / 消息数（后续换成 token 用量）
            val stats = buildString {
                append("${current?.turns ?: 0} 轮")
                val tokens = current?.tokens ?: 0L
                val window = current?.contextWindow ?: 0L
                if (tokens > 0) {
                    append(" · 上下文 ")
                    append(formatTokens(tokens))
                    if (window > 0) {
                        append(" / ")
                        append(formatTokens(window))
                        append("（")
                        append((tokens * 100 / window).toInt().coerceIn(0, 100))
                        append("%）")
                    }
                }
                if (!current?.model.isNullOrBlank()) {
                    append(" · ")
                    append(current?.model)
                }
            }
            Text(
                text = stats,
                style = DsText.caption.copy(fontSize = 12.sp),
                color = colors.textTertiary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )
            DsInputBar(
                state = InputUiState(text = input, deepThinking = false, smartSearch = false),
                generating = sending,
                modifier = Modifier.padding(vertical = 8.dp),
                onTextChange = { input = it },
                onSend = { send() },
                onStop = {
                    current?.let { session ->
                        scope.launch { DshRepository.cancel(context, session.id) }
                    }
                    sending = false
                },
                dshMode = true,
                permissionLabel = PERMISSION_LABELS[permissionIndex],
                onPermissionClick = { cyclePermission() },
                modelInitial = ((current?.model ?: "").ifBlank { "默" }).take(1).uppercase(),
                onModelClick = { openModelPicker() },
            )
        } else {
            // 空态：工作区/模式在上，输入栏居中
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EmptyChip(
                        text = selectedCwd?.substringAfterLast('\\')?.ifBlank { null } ?: "选择工作区",
                        onClick = { showDrawer = true },
                    )
                    EmptyChip(
                        text = presetLabel,
                        onClick = {
                            scope.launch {
                                DshRepository.presets(context).onSuccess { json ->
                                    val root = org.json.JSONObject(json)
                                    val arr = root.optJSONArray("items")
                                        ?: root.optJSONArray("presets")
                                        ?: org.json.JSONArray(json)
                                    val out = ArrayList<Pair<String, String>>()
                                    for (i in 0 until arr.length()) {
                                        val o = arr.optJSONObject(i) ?: continue
                                        val id = o.optString("id").ifBlank { o.optString("name") }
                                        val name = o.optString("name").ifBlank { id }
                                        if (id.isNotBlank()) out += id to name
                                    }
                                    presetOptions = out
                                    showPresets = true
                                }.onFailure { error = it.message }
                            }
                        },
                    )
                }
                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        style = DsText.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "探索未至之地",
                            style = DsText.h1.copy(fontSize = 20.sp),
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            EmptyChip(
                                text = (selectedCwd?.substringAfterLast('\\')?.ifBlank { null } ?: "选择工作区"),
                                onClick = { showDrawer = true },
                            )
                            EmptyChip(
                                text = presetLabel,
                                onClick = {
                                    scope.launch {
                                        DshRepository.presets(context).onSuccess { json ->
                                            val root = org.json.JSONObject(json)
                                            val arr = root.optJSONArray("items")
                                                ?: root.optJSONArray("presets")
                                                ?: org.json.JSONArray(json)
                                            val out = ArrayList<Pair<String, String>>()
                                            for (i in 0 until arr.length()) {
                                                val o = arr.optJSONObject(i) ?: continue
                                                val id = o.optString("id").ifBlank { o.optString("name") }
                                                val name = o.optString("name").ifBlank { id }
                                                if (id.isNotBlank()) out += id to name
                                            }
                                            presetOptions = out
                                            showPresets = true
                                        }.onFailure { error = it.message }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        DsInputBar(
                            state = InputUiState(text = input, deepThinking = false, smartSearch = false),
                            generating = sending,
                            onTextChange = { input = it },
                            onSend = { send() },
                            onStop = {
                                current?.let { session ->
                                    scope.launch { DshRepository.cancel(context, session.id) }
                                }
                                sending = false
                            },
                            dshMode = true,
                            permissionLabel = PERMISSION_LABELS[permissionIndex],
                            onPermissionClick = { cyclePermission() },
                            modelInitial = ((current?.model ?: "").ifBlank { "默" }).take(1).uppercase(),
                            onModelClick = { openModelPicker() },
                        )
                    }
                }
            }
        }
    }

    if (showModels) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showModels = false },
            title = { Text("选择模型", color = colors.textPrimary) },
            text = {
                LazyColumn(Modifier.height(320.dp)) {
                    items(modelOptions) { (provider, modelInfo) ->
                        val modelId = modelInfo.substringBefore('|')
                        val modelName = modelInfo.substringAfter('|')
                        Text(
                            text = modelName,
                            style = DsText.body.copy(fontSize = 15.sp),
                            color = colors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showModels = false
                                    val session = current ?: return@clickable
                                    scope.launch {
                                        DshRepository.selectModel(context, session.id, provider, modelId, null)
                                            .onSuccess { current = session.copy(model = modelName) }
                                            .onFailure { error = it.message }
                                    }
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModels = false }) { Text("关闭") }
            },
        )
    }

    if (showDrawer) {
        DshSidebarDialog(
            workspaces = workspaces,
            loading = loading,
            error = error,
            expanded = expanded,
            onToggleWorkspace = { path ->
                expanded = if (path in expanded) expanded - path else expanded + path
            },
            onOpenSession = { session ->
                showDrawer = false
                open(session)
            },
            onDismiss = { showDrawer = false },
        )
    }

    if (showPresets) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showPresets = false },
            title = { Text("选择模式", color = colors.textPrimary) },
            text = {
                LazyColumn(Modifier.height(300.dp)) {
                    items(presetOptions) { (id, name) ->
                        Text(
                            text = name,
                            style = DsText.body.copy(fontSize = 15.sp),
                            color = colors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showPresets = false
                                    presetId = id
                                    presetLabel = name
                                    current?.let { session ->
                                        scope.launch {
                                            DshRepository.selectPreset(context, session.id, id)
                                                .onFailure { error = it.message }
                                        }
                                    }
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPresets = false }) { Text("关闭") }
            },
        )
    }
}

private fun formatTokens(value: Long): String = when {
    value >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format(java.util.Locale.US, "%.0fK", value / 1_000.0)
    else -> value.toString()
}

@Composable
private fun EmptyChip(text: String, onClick: () -> Unit) {
    val colors = DsTheme.colors
    Row(
        Modifier
            .background(colors.surface1, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, style = DsText.caption.copy(fontSize = 13.sp), color = colors.textPrimary)
    }
}
