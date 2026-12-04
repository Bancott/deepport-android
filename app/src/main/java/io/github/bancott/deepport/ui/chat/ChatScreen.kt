package io.github.bancott.deepport.ui.chat

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.ui.window.Popup
import io.github.bancott.deepport.ui.common.AppText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.chat.web.WebChatList
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.NewChatGlyph
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.common.SpeakerGlyph
import io.github.bancott.deepport.ui.common.SpeakerWaveGlyph
import io.github.bancott.deepport.ui.theme.DeepSeekTheme
import io.github.bancott.deepport.data.dsh.remote.DshConversationConfig
import io.github.bancott.deepport.ui.theme.DsDimen
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/**
 * 会话页（第一阶段：空态 + 顶栏 + 输入卡）。
 * 消息流、流式态、分支条在后续迭代补齐，本文件保持单一职责：
 * 只负责骨架与状态分发，不含业务逻辑。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit = {},
    menuDescription: String = "打开会话列表",
    /** 抽屉是否展开：展开时收起键盘与附件面板，避免输入栏顶起会话 */
    drawerOpen: Boolean = false,
    onNewChatClick: () -> Unit = {},
    onToggleSpeechOutput: () -> Unit = {},
    onToggleDsh: () -> Unit = {},
    onOpenModelSettings: () -> Unit = {},
    dshMode: Boolean = false,
    dshSelected: io.github.bancott.deepport.data.dsh.remote.DshRepository.Session? = null,
    dshNewChatTick: Int = 0,
    /** 朗读中再点顶栏按钮：立即停止朗读 */
    onStopSpeaking: () -> Unit = {},
    onTextChange: (String) -> Unit = {},
    onToggleDeepThinking: () -> Unit = {},
    onToggleSmartSearch: () -> Unit = {},
    onToggleInputMode: () -> Unit = {},
    onDismissTranscribedNotice: () -> Unit = {},
    onRemoveAttachment: (AttachmentUi) -> Unit = {},
    onPickCamera: () -> Unit = {},
    onPickGallery: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onSend: () -> Unit = {},
    onStop: () -> Unit = {},
    voiceRecording: Boolean = false,
    voiceCancel: Boolean = false,
    voiceLevels: List<Float> = emptyList(),
    onVoiceStart: () -> Unit = {},
    onVoiceCancelChange: (Boolean) -> Unit = {},
    onVoiceEnd: (Boolean) -> Unit = {},
    onToggleReasoning: (MessageUi) -> Unit = {},
    onCopyMessage: (MessageUi) -> Unit = {},
    onSpeakMessage: (MessageUi) -> Unit = {},
    /// 选区朗读：系统选择工具栏里的「朗读」，走 App 内置 TTS
    onSpeakSelection: (String, String?) -> Unit = { _, _ -> },
    /** 网页里右滑（代码块已到最左端时）请求打开历史 */
    /** 消息区手势与顶栏共用同一份进度 */
    drawerProgress: androidx.compose.runtime.MutableFloatState? = null,
    /** 抽屉行程（px）：手指位移换算成进度用 */
    drawerTravelPx: Float = 1f,
    /** 消息区松手结算（true=打开） */
    onDrawerSettle: (Boolean) -> Unit = {},
    /** 消息区开始拖动：取消正在跑的吸附动画 */
    onDrawerDragStart: () -> Unit = {},
    /** 自增一次 = 清掉网页里的选区（朗读读完） */
    clearSelectionTick: Int = 0,
    onShareMessage: (MessageUi) -> Unit = {},
    onRegenerate: (MessageUi) -> Unit = {},
    /** 终止后「继续生成」：从停止处接着写 */
    onContinueMessage: (MessageUi) -> Unit = {},
    onRetryMessage: (MessageUi) -> Unit = {},
    onEditMessage: (MessageUi) -> Unit = {},
    onOpenSource: (String) -> Unit = {},
    onBranchPrev: (MessageUi) -> Unit = {},
    onBranchNext: (MessageUi) -> Unit = {},
    onCancelEdit: () -> Unit = {},
) {
    val colors = DsTheme.colors
    val focusManager = LocalFocusManager.current
    // 键盘弹起时：免责声明保持占位（避免收起时整页回跳），
    // 由输入栏自己把这 27dp 抵掉，保证栏底始终贴着键盘上沿 + 8dp。
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val disclaimerBlockPx = with(density) { DisclaimerBlockHeight.toPx() }

    // 居中的轻提示（新对话重复点击 / 朗读开关）
    var toastText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(1600)
            toastText = null
        }
    }
    var scrollToTopTick by remember { mutableIntStateOf(0) }
    // 附件面板：点「+」展开，键盘弹起 / 发出消息后自动收起
    var attachOpen by remember { mutableStateOf(false) }
    var sourcesSheet by remember { mutableStateOf<List<SourceItem>?>(null) }
    // 用户消息长按菜单：消息 + 长按点在消息区里的位置（CSS px）
    var userMenu by remember { mutableStateOf<Pair<MessageUi, Offset>?>(null) }
    var usageTarget by remember { mutableStateOf<MessageUi?>(null) }
    val context = LocalContext.current
    val settings = remember { io.github.bancott.deepport.data.SettingsStore.get(context) }
    // 只在键盘"弹起"时收面板。原来写的是 imeBottomPx > 0，键盘收起途中每帧都 > 0，
    // 会把刚点加号打开的面板立刻关掉（表现为"点加号没反应"）。
    var lastImePx by remember { mutableIntStateOf(0) }
    // 持续记录"最近一次非零的键盘高度"。键盘收起时 ime 会归零，
    // 但插值仍需要它当起点；不能在点加号那一刻去读——那时 clearFocus 已生效，很可能读到 0。
    var lastNonZeroIme by remember { mutableIntStateOf(0) }
    var dshPermission by remember { mutableIntStateOf(1) }
    var dshWorkspace by remember { mutableStateOf("选择工作区") }
    var dshPreset by remember { mutableStateOf("标准模式") }
    var showPermissionMenu by remember { mutableStateOf(false) }
    var dshPlayKey by remember { mutableIntStateOf(0) }
    var dshCurrent by remember { mutableStateOf(dshSelected) }
    var dshMessages by remember { mutableStateOf<List<io.github.bancott.deepport.data.dsh.remote.DshRepository.Message>>(emptyList()) }
    var dshStreaming by remember { mutableStateOf("") }
    var dshThinking by remember { mutableStateOf("") }
    var dshSending by remember { mutableStateOf(false) }
    var dshTurnStartAt by remember { mutableStateOf(0L) }
    var dshCompletedLabel by remember { mutableStateOf<String?>(null) }
    var dshElapsedSec by remember { mutableStateOf(0f) }
    var dshStepLabel by remember { mutableStateOf<String?>(null) }
    var dshWorkspacePath by remember { mutableStateOf<String?>(null) }
    var dshWorkspaceId by remember { mutableStateOf<String?>(null) }
    var dshError by remember { mutableStateOf<String?>(null) }
    var dshLoading by remember { mutableStateOf(false) }
    var dshModelLabel by remember { mutableStateOf("模型与强度") }
    var dshModelProvider by remember { mutableStateOf<String?>(null) }
    var dshModelId by remember { mutableStateOf<String?>(null) }
    var dshEffort by remember { mutableStateOf("medium") }
    var dshEffortLabel by remember { mutableStateOf("中") }
    var showModelMenu by remember { mutableStateOf(false) }
    var modelMenuPage by remember { mutableIntStateOf(0) }
    var modelBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var dshAgentTeam by remember { mutableStateOf(false) }
    var dshPermissionLabel by remember { mutableStateOf(DshConversationConfig.PERMISSIONS[1].label) }
    val dshConfig = remember { io.github.bancott.deepport.data.dsh.remote.DshConversationConfig() }
    var dshWorkspaceOptions by remember { mutableStateOf<List<io.github.bancott.deepport.ui.chat.DshMenuOption>>(emptyList()) }
    var dshPresetOptions by remember { mutableStateOf<List<io.github.bancott.deepport.ui.chat.DshMenuOption>>(emptyList()) }
    var showWorkspaceMenu by remember { mutableStateOf(false) }
    var showPresetMenu by remember { mutableStateOf(false) }
    var workspaceAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var presetAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var modelMenuHeightPx by remember { mutableIntStateOf(0) }
    var modelMenuItems by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    var modelGroupNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var modelEfforts by remember { mutableStateOf(DshConversationConfig.EFFORTS) }
    val dshScope = rememberCoroutineScope()
    val dshRepoLocal = io.github.bancott.deepport.data.dsh.remote.DshRepository
    var permissionBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var inputBarBoxBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val dshRepo = io.github.bancott.deepport.data.dsh.remote.DshRepository
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > lastImePx) attachOpen = false
        if (imeBottomPx > 0) lastNonZeroIme = imeBottomPx
        lastImePx = imeBottomPx
    }
    LaunchedEffect(state.messages.size) { attachOpen = false }
    // 向右滑出历史会话（或点菜单键）时，如果输入栏正被键盘/附件面板顶着，一并收起
    LaunchedEffect(drawerOpen) {
        if (drawerOpen) {
            attachOpen = false
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(dshNewChatTick) {
        if (dshNewChatTick > 0) {
            dshCurrent = null
            dshMessages = emptyList()
            dshStreaming = ""
            dshThinking = ""
            dshError = null
            dshPermissionLabel = DshConversationConfig.PERMISSIONS[1].label
            dshConfig.permission = DshConversationConfig.PERMISSIONS[1]
        }
    }

    LaunchedEffect(dshMode, dshSelected?.id) {
        dshCurrent = dshSelected
        dshMessages = emptyList()
        dshStreaming = ""
        dshThinking = ""
        val session = dshSelected
        if (dshMode && session != null) {
            dshLoading = true
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dshRepoLocal.follow(context, session.id).onSuccess { history ->
                    android.util.Log.d("DSHDBG", "hist roles=" + history.joinToString(",") { it.role } + " texts=" + history.joinToString("|") { it.text.take(20) })
                    val dbg = io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.call("historyDebug")
                    dbg.getOrNull()?.let { android.util.Log.d("DSHDBG", "hist raw=" + it.take(3000)) }
                    val localUsers = dshMessages.filter { it.role == "user" }
                    dshMessages = if (history.none { it.role == "user" } && localUsers.isNotEmpty()) {
                        localUsers + history
                    } else {
                        history
                    }
                }
                dshRepoLocal.detail(context, session.id).onSuccess { raw ->
                    runCatching {
                        Regex("\"agentPreset\"\\s*:\\s*\"([a-z0-9-]+)\"").find(raw)?.groupValues?.getOrNull(1)?.let { id ->
                            DshConversationConfig.PRESET_LABELS[id]?.let { dshPreset = it }
                        }
                    }
                }
                dshRepoLocal.runCommand(context, session.id, "/permission").onSuccess { out ->
                    val current = Regex("current preset ([a-z0-9-]+)").find(out.lowercase())?.groupValues?.getOrNull(1)
                    val found = DshConversationConfig.PERMISSIONS.firstOrNull { it.id == current }
                    if (found != null) {
                        dshConfig.permission = found
                        dshPermissionLabel = found.label
                    }
                }
                dshLoading = false
                dshRepoLocal.models(context, session.id).onSuccess { json ->
                    runCatching {
                        val root = org.json.JSONObject(json)
                        val groups = root.optJSONArray("groups") ?: root.optJSONArray("providers") ?: root.optJSONArray("items")
                        val list = ArrayList<Triple<String, String, String>>()
                        val groupTitles = HashMap<String, String>()
                        if (groups != null) {
                            for (i in 0 until groups.length()) {
                                val group = groups.optJSONObject(i) ?: continue
                                val pid = group.optString("id").ifBlank { group.optString("provider") }
                                groupTitles[pid] = group.optString("name").ifBlank { pid }
                                val models = group.optJSONArray("models") ?: continue
                                for (j in 0 until models.length()) {
                                    val m = models.optJSONObject(j) ?: continue
                                    val mid = m.optString("id").ifBlank { m.optString("model") }
                                    val name = m.optString("name").ifBlank { mid }
                                    if (mid.isNotBlank()) list += Triple(pid, mid, name)
                                }
                            }
                        }
                        modelMenuItems = list
                        modelGroupNames = groupTitles
                        val effortMap = LinkedHashMap<String, String>()
                        runCatching {
                            val g = root.optJSONArray("groups")
                            if (g != null) {
                                for (gi in 0 until g.length()) {
                                    val grp = g.optJSONObject(gi) ?: continue
                                    val ms = grp.optJSONArray("models") ?: continue
                                    for (mi in 0 until ms.length()) {
                                        val m = ms.optJSONObject(mi) ?: continue
                                        val es = m.optJSONObject("reasoning")?.optJSONArray("efforts") ?: continue
                                        for (ei in 0 until es.length()) {
                                            val e = es.optJSONObject(ei) ?: continue
                                            val id = e.optString("id")
                                            if (id.isBlank() || effortMap.containsKey(id)) continue
                                            effortMap[id] = when (id) {
                                                "off" -> "关闭"
                                                "low" -> "低"
                                                "high" -> "高"
                                                "max" -> "最高"
                                                else -> e.optString("name").ifBlank { id }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (effortMap.isNotEmpty()) {
                            modelEfforts = effortMap.map { (id, label) -> DshMenuOption(id, label) }
                        }
                        val current = root.optJSONObject("current")
                        if (current != null) {
                            val pid = current.optString("provider")
                            val mid = current.optString("model")
                            val effort = current.optString("reasoningEffort")
                            dshModelProvider = pid.ifBlank { null }
                            dshModelId = mid.ifBlank { null }
                            if (effort.isNotBlank()) dshEffort = effort
                            val name = list.firstOrNull { it.second == mid && it.first == pid }?.third ?: mid
                            val effortLabel = modelEfforts.firstOrNull { it.id == effort }?.label
                            if (name.isNotBlank()) {
                                dshModelLabel = if (effortLabel != null) "$name · $effortLabel" else name
                            }
                            if (effortLabel != null) dshEffortLabel = effortLabel
                        }
                    }
                }
            }
        }
    }

    // 流式增量
    androidx.compose.runtime.DisposableEffect(dshCurrent?.id, dshMode) {
        val sessionId = dshCurrent?.id
        if (dshMode && sessionId != null) {
            io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.eventListener = { json ->
                runCatching {
                    val payload = org.json.JSONObject(json).optJSONObject("data")?.optJSONObject("payload")
                    if (payload != null && payload.optString("sessionId") == sessionId) {
                        android.util.Log.d("DSHDBG", "frame=" + payload.optString("type") + " ev=" + payload.optJSONObject("event")?.optString("type"))
                        if (payload.optString("type") == "session/event") {
                            val event = payload.optJSONObject("event")
                            val eventType = event?.optString("type").orEmpty()
                            when (eventType) {
                                "step/start" -> dshStepLabel = "正在分析请求"
                                "tool/call" -> {
                                    val name = event?.optJSONObject("data")?.optString("name").orEmpty()
                                    dshStepLabel = when {
                                        name.contains("command") || name.contains("bash") || name.contains("shell") -> "正在运行命令"
                                        name.contains("read") -> "正在读取文件"
                                        name.contains("write") || name.contains("edit") -> "正在写入文件"
                                        name.contains("search") -> "正在搜索代码"
                                        name.contains("web") -> "正在搜索网页"
                                        name.contains("agent") || name.contains("task") -> "正在协调子智能体"
                                        name.isBlank() -> "正在调用工具"
                                        else -> "正在调用工具"
                                    }
                                }
                                "turn/end" -> dshStepLabel = null
                            }
                            if (eventType == "assistant/message") {
                                runCatching {
                                    val msg = event?.optJSONObject("data")?.optJSONObject("message")
                                    val content = msg?.optJSONArray("content")
                                    var text = ""
                                    var thinking = ""
                                    if (content != null) {
                                        for (i in 0 until content.length()) {
                                            val block = content.optJSONObject(i) ?: continue
                                            when (block.optString("type")) {
                                                "text" -> text += block.optString("text")
                                                "reasoning" -> thinking += block.optString("text")
                                            }
                                        }
                                    }
                                    if (text.isNotBlank()) {
                                        val last = dshMessages.lastOrNull()
                                        if (last?.role != "assistant" || last.text != text) {
                                            dshMessages = dshMessages + io.github.bancott.deepport.data.dsh.remote.DshRepository.Message(
                                                role = "assistant",
                                                text = text,
                                                thinking = thinking,
                                                time = event?.optLong("time") ?: 0L,
                                            )
                                        }
                                    }
                                }
                            }
                            if (eventType == "assistant/chunk") {
                                android.util.Log.d("DSHDBG", "chunk=" + event?.optJSONObject("data")?.optJSONObject("chunk"))
                                val chunk = event?.optJSONObject("data")?.optJSONObject("chunk")
                                when (chunk?.optString("type")) {
                                    "text-delta" -> dshStreaming += chunk.optString("text")
                                    "reasoning-delta" -> dshThinking += chunk.optString("text")
                                }
                            }
                            if (eventType == "turn/end") {
                                dshStreaming = ""
                                dshThinking = ""
                                val elapsed = ((System.currentTimeMillis() - dshTurnStartAt) / 1000).coerceAtLeast(1)
                                val sec2 = elapsed
                                dshCompletedLabel = "已完成，用时 " + (if (sec2 >= 60) (sec2 / 60).toString() + "分" + (sec2 % 60).toString() + "秒" else sec2.toString() + "秒")
                                dshSending = false
                                dshRepoLocal.invalidate()
                                io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.bumpRefresh()
                                dshScope.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        dshRepoLocal.detail(context, sessionId).onSuccess { raw ->
                                            val title = runCatching { org.json.JSONObject(raw).optString("title") }.getOrDefault("")
                                            if (title.isNotBlank()) {
                                                dshCurrent = dshCurrent?.copy(title = title)
                                            }
                                        }
                                    }
                                }
                                dshScope.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        dshRepoLocal.messages(context, sessionId).onSuccess { dshMessages = it }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        onDispose { io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.eventListener = null }
    }

    fun dshSend() {
        val text = state.input.text.trim()
        if (text.isEmpty() || dshSending) return
        dshSending = true
        dshTurnStartAt = System.currentTimeMillis()
        dshCompletedLabel = null
        onTextChange("")
        dshMessages = dshMessages + io.github.bancott.deepport.data.dsh.remote.DshRepository.Message("user", text, "")
        dshScope.launch {
            var session = dshCurrent
            if (session == null) {
                var cwd = dshWorkspacePath
                if (cwd.isNullOrBlank()) {
                    dshRepoLocal.invalidate()
                    dshRepoLocal.load(context).onSuccess { list ->
                        dshWorkspaceOptions = list.map { w -> DshMenuOption(w.path, w.path.substringAfterLast('\\').ifBlank { w.path }) }
                        dshWorkspacePath = list.firstOrNull()?.path
                        dshWorkspace = list.firstOrNull()?.path?.substringAfterLast('\\')?.ifBlank { null } ?: "选择工作区"
                    }
                    cwd = dshWorkspacePath
                }
                if (cwd.isNullOrBlank()) {
                    dshError = "工作区未加载，无法创建会话"
                    dshSending = false
                    return@launch
                }
                val created = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    var ws = dshWorkspaceId
                    if (ws.isNullOrBlank() && cwd.isNotBlank()) {
                        ws = dshRepoLocal.ensureWorkspace(context, cwd).getOrNull()
                        if (!ws.isNullOrBlank()) dshWorkspaceId = ws
                    }
                    if (!ws.isNullOrBlank()) dshRepoLocal.createSessionIn(context, ws)
                    else dshRepoLocal.createSession(context, cwd)
                }
                created.onFailure { dshError = it.message; dshSending = false; return@launch }
                session = io.github.bancott.deepport.data.dsh.remote.DshRepository.Session(
                    id = created.getOrThrow(), title = text.take(20), cwd = cwd,
                    running = true, updatedAt = System.currentTimeMillis(),
                )
                dshCurrent = session
                dshRepoLocal.invalidate()
                io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.bumpRefresh()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { dshConfig.applyAll(context, session.id) }
                    dshRepoLocal.follow(context, session.id).onSuccess { history ->
                        if (history.isNotEmpty()) dshMessages = history
                    }
                }
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dshRepoLocal.send(context, session.id, text).onFailure { dshError = it.message }
            }
            dshRepoLocal.invalidate()
            io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.bumpRefresh()
        }
    }

    LaunchedEffect(dshMode) {
        if (dshMode) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.start(context)
                dshRepo.load(context).onSuccess { list ->
                    io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.seed(list.flatMap { it.sessions })
                    dshWorkspaceOptions = list.map { w ->
                        DshMenuOption(w.path, w.path.substringAfterLast('\\').ifBlank { w.path })
                    }
                    dshWorkspacePath = list.firstOrNull()?.path
                    dshWorkspace = list.firstOrNull()?.path?.substringAfterLast('\\')?.ifBlank { null } ?: "选择工作区"
                    val probe = list.flatMap { it.sessions }.firstOrNull()
                    if (probe != null && modelMenuItems.isEmpty()) {
                        dshRepoLocal.models(context, probe.id).onSuccess { mjson ->
                            runCatching {
                                val root = org.json.JSONObject(mjson)
                                val groups = root.optJSONArray("groups") ?: return@runCatching
                                val list2 = ArrayList<Triple<String, String, String>>()
                                val names2 = HashMap<String, String>()
                                for (i in 0 until groups.length()) {
                                    val g = groups.optJSONObject(i) ?: continue
                                    val pid = g.optString("id")
                                    names2[pid] = g.optString("name").ifBlank { pid }
                                    val ms = g.optJSONArray("models") ?: continue
                                    for (j in 0 until ms.length()) {
                                        val m = ms.optJSONObject(j) ?: continue
                                        val mid = m.optString("id")
                                        val name = m.optString("name").ifBlank { mid }
                                        if (mid.isNotBlank()) list2 += Triple(pid, mid, name)
                                    }
                                }
                                if (list2.isNotEmpty()) {
                                    modelMenuItems = list2
                                    modelGroupNames = names2
                                }
                                val cur = root.optJSONObject("current")
                                if (cur != null) {
                                    val pid = cur.optString("provider")
                                    val mid = cur.optString("model")
                                    val effort = cur.optString("reasoningEffort")
                                    val name = list2.firstOrNull { it.second == mid && it.first == pid }?.third ?: mid
                                    if (mid.isNotBlank()) {
                                        dshModelProvider = pid.ifBlank { null }
                                        dshModelId = mid.ifBlank { null }
                                        dshConfig.provider = pid.ifBlank { null }
                                        dshConfig.model = name.takeIf { it.isNotBlank() }?.let { DshMenuOption(mid, it) }
                                        val eff = DshConversationConfig.EFFORTS.firstOrNull { it.id == effort }
                                        if (eff != null) {
                                            dshEffort = eff.id
                                            dshEffortLabel = eff.label
                                            dshConfig.effort = eff
                                            dshModelLabel = "$name · ${eff.label}"
                                        } else {
                                            dshModelLabel = name
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                dshRepo.presets(context).onSuccess { json ->
                    runCatching {
                        val root = org.json.JSONObject(json)
                        val arr = root.optJSONArray("presets") ?: root.optJSONArray("items") ?: org.json.JSONArray()
                        val opts = ArrayList<DshMenuOption>()
                        var defaultLabel: String? = null
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString("id")
                            if (id.isBlank()) continue
                            val name = o.optString("name").ifBlank { DSH_PRESET_LABELS[id] ?: id }
                            opts += DshMenuOption(id, name)
                            if (o.optBoolean("isDefault")) defaultLabel = name
                        }
                        dshPresetOptions = opts
                        if (opts.isNotEmpty()) {
                            val picked = defaultLabel ?: opts.first().label
                            dshPreset = picked
                            if (dshConfig.preset == null) {
                                dshConfig.preset = opts.firstOrNull { it.label == picked }
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(dshSending) {
        if (dshSending) {
            val start = System.currentTimeMillis()
            while (true) {
                dshElapsedSec = (System.currentTimeMillis() - start) / 1000f
                kotlinx.coroutines.delay(200)
            }
        } else {
            dshElapsedSec = 0f
        }
    }

    // 面板进度同时驱动两件事：输入栏让出的键盘留白、面板自身高度。
    // 用一个值驱动，两者之和只会单调变化——不会再出现"先被面板顶上去、再被键盘留白拽下来"的折返。
    val panelVisible = attachOpen && !voiceRecording
    // 官方面板尺寸变化走 150ms、ease-out（cubic-bezier(0,0,0.58,1)）
    val panelEasing = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    val panelProgress by animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 150, easing = panelEasing),
        label = "panelProgress",
    )
    // 键盘留白补偿：只在「面板展开中」用锁存的键盘高度做过渡（否则输入栏会先掉下去再被面板顶上来）；
    // 关闭时 keyboard 已经收起，必须按当前 ime（=0）算，否则会把几百 px 的留白重新加回来，
    // 表现就是收起面板时输入栏先往上弹一下。
    val padSourcePx = if (panelVisible) maxOf(lastNonZeroIme, imeBottomPx) else imeBottomPx
    val inputBottomPadding = with(density) {
        val gapPx = 8.dp.toPx()
        val extra = (padSourcePx - disclaimerBlockPx).coerceAtLeast(0f)
        val gap = gapPx * (extra / gapPx).coerceIn(0f, 1f)
        ((extra + gap) * (1f - panelProgress)).toDp()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
    val inputBarSlot: @Composable (Modifier) -> Unit = { barModifier ->
                DsInputBar(
        modifier = barModifier,
                    state = state.input,
                    generating = state.isGenerating,
                    attachOpen = attachOpen,
                    editing = state.editing != null,
                    onCancelEdit = onCancelEdit,
                    onTextChange = onTextChange,
                    onToggleDeepThinking = onToggleDeepThinking,
                    onToggleSmartSearch = onToggleSmartSearch,
                    onAttachClick = {
                        if (attachOpen) {
                            attachOpen = false
                        } else {
                            // 先收键盘再开面板：键盘还在时开面板会被 ime 变化逻辑立刻关掉
                            focusManager.clearFocus()
                            attachOpen = true
                        }
                    },
                    onRemoveAttachment = onRemoveAttachment,
                    onToggleMode = onToggleInputMode,
                    onDismissTranscribedNotice = onDismissTranscribedNotice,
                    onVoiceStart = onVoiceStart,
                    onVoiceCancelChange = onVoiceCancelChange,
                    onVoiceEnd = onVoiceEnd,
                    // 发送后如果输入栏是被顶起来的状态（键盘弹着 / 附件面板展开），先收起再发，
                    // 让消息列表立刻占满下半屏，而不是停在半截。
                    onSend = {
                        if (attachOpen) attachOpen = false
                        focusManager.clearFocus()
                        if (dshMode) dshSend() else onSend()
                    },
                    onStop = {
                        if (dshMode) {
                            val session = dshCurrent
                            if (session != null) {
                                dshScope.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        dshRepoLocal.cancel(context, session.id)
                                    }
                                }
                            }
                            dshSending = false
                        } else {
                            onStop()
                        }
                    },
                    dshMode = dshMode,
                    permissionLabel = dshPermissionLabel,
                    onPermissionClick = { showPermissionMenu = true },
                    onPermissionBounds = { permissionBounds = it },
                    modelLabel = dshModelLabel,
                    onModelClick = { modelMenuPage = 0; showModelMenu = true },
                    onModelBounds = { modelBounds = it },
                    permissionIconRes = dshConfig.permission.iconRes,
                )
    }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            DeepSeekTopBar(
                title = if (dshMode) (dshCurrent?.title ?: "DSH 远程") else state.title,
                titleMarquee = dshMode,
                onMenuClick = onMenuClick,
                menuDescription = menuDescription,
                onTitleDoubleTap = { scrollToTopTick++ },
            ) {
                // 顶栏朗读按钮：朗读中显示喇叭 + 两道声波呼吸（与消息动作条同一套节奏），
                // 空闲时仍是官方三态喇叭图标。
                val reading = state.readingState != ReadAloudState.Idle
                val speechOn = state.isSpeechOutputOn
                val dshTint by androidx.compose.animation.animateColorAsState(
                    targetValue = if (dshMode) colors.primary else colors.textPrimary,
                    animationSpec = androidx.compose.animation.core.tween(200),
                    label = "dshTint",
                )
                val dshShift by androidx.compose.animation.core.animateDpAsState(
                    targetValue = if (dshMode) 48.dp else 0.dp,
                    animationSpec = androidx.compose.animation.core.tween(240),
                    label = "dshShift",
                )
                CircleIconButton(
                    contentDescription = "切换到 DSH 远程",
                    onClick = onToggleDsh,
                    modifier = Modifier
                        .offset(x = dshShift)
                        .zIndex(if (dshMode) 2f else 0f)
                        .onGloballyPositioned {
                        },
                ) {
                    SvgIcon(R.drawable.dsh_remote_connect, tint = dshTint, size = 22.dp)
                }
                Spacer(Modifier.width(8.dp))
                val speakerAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (dshMode) 0f else 1f,
                    animationSpec = androidx.compose.animation.core.tween(180),
                    label = "speakerAlpha",
                )
                Box(
                    Modifier
                        .width(40.dp)
                        .alpha(speakerAlpha),
                ) {
                CircleIconButton(
                    contentDescription = if (speechOn) "关闭自动朗读" else "开启自动朗读",
                    ripple = false,
                    enabled = !dshMode,
                    modifier = Modifier.onGloballyPositioned {
                    },
                    onClick = {
                        if (reading) {
                            // 朗读中：一次点击就停，而不是先切开关
                            onStopSpeaking()
                        } else {
                            onToggleSpeechOutput()
                            toastText = if (speechOn) "已关闭自动朗读" else "已开启自动朗读"
                        }
                    },
                ) {
                    if (reading) {
                        SpeakerWaveGlyph(color = colors.primary, iconSize = 24.dp)
                    } else {
                        // 官方图标：关闭 = mute 位图（自带斜线），开启 = play 位图；动效暂时不做
                        SpeakerGlyph(
                            color = colors.textPrimary,
                            muted = !speechOn,
                            reading = false,
                            iconSize = 24.dp,
                        )
                    }
                }
                }

                Spacer(Modifier.width(8.dp))
                CircleIconButton(
                    contentDescription = "新建对话",
                    onClick = {
                        if (!dshMode && state.isEmpty) toastText = "已经在新对话中" else onNewChatClick()
                    },
                ) {
                    NewChatGlyph(colors.textPrimary, iconSize = 24.dp)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (dshMode && dshCurrent != null) {
                    if (dshLoading) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) { androidx.compose.material3.CircularProgressIndicator(color = colors.primary) }
                        return@Box
                    }
                    if (dshError != null) {
                        Column(Modifier.fillMaxWidth().padding(20.dp)) {
                            Text(
                                text = dshError.orEmpty(),
                                style = DsText.caption.copy(fontSize = 13.sp),
                                color = colors.textSecondary,
                            )
                        }
                    }
                    val dshUi = buildList {
                        dshMessages.forEachIndexed { index, m ->
                            add(
                                MessageUi(
                                    id = "dsh-$index",
                                    role = if (m.role == "user") ChatRole.User else ChatRole.Assistant,
                                    text = m.text,
                                    reasoning = m.thinking,
                                    status = MessageStatus.Completed,
                                    reasoningLabel = if (m.role != "user" && m.thinking.isNotBlank()) "已完成" else null,
                                    usageTokens = m.usageTokens,
                                    timeLabel = if (m.time > 0) {
                                        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(m.time))
                                    } else {
                                        null
                                    },
                                ),
                            )
                        }
                        if (dshSending) {
                            add(
                                MessageUi(
                                    id = "dsh-thinking",
                                    role = ChatRole.Assistant,
                                    text = "",
                                    reasoning = "",
                                    status = MessageStatus.Reasoning,
                                    dshRunning = true,
                                    dshStep = dshStepLabel,
                                    reasoningLabel = "深度求索中，用时 " + run {
                                        val sec = dshElapsedSec.toInt()
                                        if (sec >= 60) (sec / 60).toString() + "分" + (sec % 60).toString() + "秒" else sec.toString() + "秒"
                                    } + " ···",
                                ),
                            )
                        }
                        if (dshStreaming.isNotBlank() || dshThinking.isNotBlank()) {
                            add(
                                MessageUi(
                                    id = "dsh-streaming",
                                    role = ChatRole.Assistant,
                                    text = dshStreaming,
                                    reasoning = dshThinking,
                                    status = MessageStatus.Streaming,
                                    reasoningExpanded = true,
                                    reasoningLabel = if (dshThinking.isNotBlank() && dshStreaming.isBlank()) "思考中…" else "分析中…",
                                    timeLabel = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()),
                                ),
                            )
                        }
                    }
                    WebChatList(
                        messages = dshUi,
                        sessionTokens = dshCurrent?.tokens?.toInt() ?: 0,
                        dshActions = true,
                        drawerProgress = drawerProgress,
                        drawerTravelPx = drawerTravelPx,
                        drawerOpen = drawerOpen,
                        onSettle = onDrawerSettle,
                        onDragStart = onDrawerDragStart,
                        clearSelectionTick = clearSelectionTick,
                        readingMessageId = null,
                        onSpeakSelection = { _, _ -> },
                        generating = dshSending,
                        scrollToTopTick = scrollToTopTick,
                        onMessageAction = { _, _ -> },
                        onUserMessageMenu = { _, _, _ -> },
                    )
                } else if (state.isEmpty || dshMode) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = dshMode,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)) +
                                androidx.compose.animation.slideInVertically(
                                    animationSpec = androidx.compose.animation.core.tween(280),
                                ) { it / 10 }) togetherWith androidx.compose.animation.fadeOut(
                                androidx.compose.animation.core.tween(140),
                            )
                        },
                        label = "dshEmptySwitch",
                    ) { isDsh ->
                    if (isDsh) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { dshPlayKey++ },
                        ) {
                            HomeWhale(
                                color = colors.textPrimary,
                                playKey = dshPlayKey,
                                modifier = Modifier.matchParentSize(),
                            )
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_deepseek_whale),
                                    contentDescription = "DeepSeek",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(44.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "探索未至之境",
                                    style = DsText.display,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                        }
                    } else {
                        EmptyState(greeting = state.greeting)
                    }
                    }
                } else {
                    // 批次 A：整个消息区换成一个 WebView，网页自己滚动（不再有多个 WebView 抢手势）
                    WebChatList(
                        messages = state.messages,
                        sessionTokens = state.sessionTokens,
                        drawerProgress = drawerProgress,
                        drawerTravelPx = drawerTravelPx,
                        drawerOpen = drawerOpen,
                        onSettle = onDrawerSettle,
                        onDragStart = onDrawerDragStart,
                        clearSelectionTick = clearSelectionTick,
                        readingMessageId = state.readingMessageId,
                        onSpeakSelection = onSpeakSelection,
                        generating = state.isGenerating,
                        scrollToTopTick = scrollToTopTick,
                        onMessageAction = { m, action ->
                            when (action) {
                                "continue" -> onContinueMessage(m)
                                "copy" -> onCopyMessage(m)
                                "speak" -> onSpeakMessage(m)
                                "share" -> onShareMessage(m)
                                "regenerate" -> onRegenerate(m)
                                "retry" -> onRetryMessage(m)
                                "branch-prev" -> onBranchPrev(m)
                                "branch-next" -> onBranchNext(m)
                                "reasoning" -> onToggleReasoning(m)
                                // 回答下方的「N 个网页」：打开原生来源列表
                                "sources" -> sourcesSheet = m.sources
                                "usage" -> usageTarget = m
                                "settings" -> onOpenModelSettings()
                            }
                        },
                        onUserMessageMenu = { m, x, y -> userMenu = m to Offset(x, y) },
                    )
                    // 消息区底部不加渐隐：官方是输入栏自己带一条硬边背景，不是渐变
                    // 用户消息长按菜单：锚在气泡上沿（网页给的 CSS px → dp）
                    userMenu?.let { (msg, at) ->
                        // 网页里的 clientX/Y 是 CSS px（= dp），不能再除以 density
                        val anchorX = at.x.dp
                        val anchorY = at.y.dp
                        MessageMenuPopup(
                            message = msg,
                            expanded = true,
                            onExpandedChange = { if (!it) userMenu = null },
                            anchorX = anchorX,
                            anchorY = anchorY,
                            onRegenerate = {
                                userMenu = null
                                onRegenerate(msg)
                            },
                            onEdit = {
                                userMenu = null
                                onEditMessage(msg)
                            },
                            showSelectText = false,
                        )
                    }
                }
            }

            if (dshMode && dshCurrent == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = DsDimen.InputHorizontalPadding + 12.dp, end = DsDimen.InputHorizontalPadding + 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    DshSelector(
                        text = dshWorkspace,
                        iconRes = R.drawable.ic_folder_outline_20,
                        onBounds = { workspaceAnchor = it },
                    ) { showWorkspaceMenu = true }
                    DshSelector(
                        text = dshPreset,
                        iconRes = if (dshPreset.contains("标准")) R.drawable.dsh_agent_preset else R.drawable.ic_enhance_outline_20,
                        onBounds = { presetAnchor = it },
                    ) { showPresetMenu = true }
                }
            }
            Box(
                Modifier.onGloballyPositioned { inputBarBoxBounds = it.boundsInWindow() },
            ) {
                inputBarSlot(
                    Modifier
                        .padding(bottom = inputBottomPadding)
                        .alpha(if (voiceRecording) 0f else 1f),
                )
                DshPickerPopup(
                    expanded = showPermissionMenu,
                    onDismissRequest = { showPermissionMenu = false },
                    anchor = permissionBounds,
                    options = DshConversationConfig.PERMISSIONS,
                    selectedId = dshConfig.permission.id,
                    onSelect = { option ->
                        dshConfig.permission = option
                        dshPermissionLabel = option.label
                        showPermissionMenu = false
                        val session = dshCurrent
                        if (session != null) {
                            dshScope.launch {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    dshConfig.applyPermission(context, session.id)
                                }
                            }
                        }
                    },
                )
                if (showModelMenu) {
                    val mb = modelBounds
                    val boxb = inputBarBoxBounds
                    val menuWidthPx = with(density) { 200.dp.toPx() }
                    val itemHeightPx = with(density) { 48.dp.toPx() }
                    val gapPx2 = with(density) { 8.dp.toPx() }
                    val rows = when (modelMenuPage) {
                        1 -> 1 + modelMenuItems.size.coerceAtMost(8)
                        2 -> 4
                        else -> 3
                    }
                    Popup(
                        popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                            override fun calculatePosition(
                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                windowSize: androidx.compose.ui.unit.IntSize,
                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                popupContentSize: androidx.compose.ui.unit.IntSize,
                            ): androidx.compose.ui.unit.IntOffset {
                                val anchor = modelBounds
                                return if (anchor != null) {
                                    androidx.compose.ui.unit.IntOffset(
                                        (anchor.center.x - popupContentSize.width / 2f).toInt(),
                                        (anchor.top - popupContentSize.height - gapPx2).toInt(),
                                    )
                                } else {
                                    androidx.compose.ui.unit.IntOffset(16, 200)
                                }
                            }
                        },
                        onDismissRequest = { showModelMenu = false },
                        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(200.dp)
                                .onSizeChanged { modelMenuHeightPx = it.height },
                            shape = RoundedCornerShape(MenuCorner),
                            color = colors.surface3,
                            shadowElevation = 8.dp,
                        ) {
                            Column {
                                when (modelMenuPage) {
                                    0 -> {
                                        DshMenuRow("模型", arrow = true) { modelMenuPage = 1 }
                                        SessionMenuDivider()
                                        DshMenuRow("推理等级", arrow = true) { modelMenuPage = 2 }
                                        SessionMenuDivider()
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .padding(start = 16.dp, end = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "启用智能体协作",
                                                style = DsText.body.copy(fontSize = 15.sp),
                                                color = colors.textPrimary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Switch(
                                                checked = dshAgentTeam,
                                                colors = androidx.compose.material3.SwitchDefaults.colors(
                                                    uncheckedThumbColor = colors.textSecondary,
                                                    uncheckedTrackColor = colors.surface1,
                                                    uncheckedBorderColor = colors.outline,
                                                ),
                                                onCheckedChange = { value ->
                                                    dshAgentTeam = value
                                                    val session = dshCurrent
                                                    if (session != null) {
                                                        dshScope.launch {
                                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                                dshRepoLocal.setAgentTeam(context, session.id, value)
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                    1 -> {
                                        DshMenuRow("返回", arrow = false) { modelMenuPage = 0 }
                                        SessionMenuDivider()
                                        if (modelMenuItems.isEmpty()) {
                                            DshMenuRow("暂无可用模型", arrow = false) {}
                                        } else {
                                            var lastGroup: String? = null
                                            modelMenuItems.take(12).forEachIndexed { index, item ->
                                                val (provider, modelId, name) = item
                                                val groupName = modelGroupNames[provider] ?: provider
                                                if (groupName != lastGroup) {
                                                    if (index > 0) SessionMenuDivider()
                                                    Row(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                                                    ) {
                                                        Text(
                                                            text = groupName,
                                                            style = DsText.caption.copy(fontSize = 12.sp),
                                                            color = colors.textSecondary,
                                                        )
                                                    }
                                                    lastGroup = groupName
                                                } else {
                                                    SessionMenuDivider()
                                                }
                                                DshMenuRow(name, arrow = false, dot = modelId == dshModelId && provider == dshModelProvider) {
                                                    dshModelProvider = provider
                                                    dshModelId = modelId
                                                    dshModelLabel = name.take(10)
                                                    showModelMenu = false
                                                    val session = dshCurrent
                                                    if (session != null) {
                                                        dshScope.launch {
                                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                                dshRepoLocal.selectModel(context, session.id, provider, modelId, dshEffort)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        DshMenuRow("返回", arrow = false) { modelMenuPage = 0 }
                                        SessionMenuDivider()
                                        modelEfforts.forEachIndexed { index, effortOption ->
                                            if (index > 0) SessionMenuDivider()
                                            DshMenuRow("推理等级：" + effortOption.label, arrow = false, dot = effortOption.id == dshEffort) {
                                                dshEffort = effortOption.id
                                                dshModelLabel = (dshModelId ?: "模型") + " · " + effortOption.label
                                                dshEffortLabel = effortOption.label
                                                showModelMenu = false
                                                val session = dshCurrent
                                                val provider = dshModelProvider
                                                val model = dshModelId
                                                if (session != null && provider != null && model != null) {
                                                    dshScope.launch {
                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            dshRepoLocal.selectModel(context, session.id, provider, model, effortOption.id)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            DshPickerPopup(
                expanded = showWorkspaceMenu,
                onDismissRequest = { showWorkspaceMenu = false },
                anchor = workspaceAnchor,
                options = dshWorkspaceOptions,
                selectedId = dshWorkspacePath,
                onSelect = { option ->
                    showWorkspaceMenu = false
                    dshWorkspaceId = option.id
                    dshWorkspacePath = option.id
                    dshWorkspace = option.label
                },
            )
            DshPickerPopup(
                expanded = showPresetMenu,
                onDismissRequest = { showPresetMenu = false },
                anchor = presetAnchor,
                options = dshPresetOptions,
                selectedId = dshPresetOptions.firstOrNull { it.label == dshPreset }?.id,
                onSelect = { option ->
                    showPresetMenu = false
                    dshPreset = option.label
                    dshConfig.preset = option
                    val session = dshCurrent
                    if (session != null) {
                        dshScope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                dshConfig.applyPreset(context, session.id)
                            }
                        }
                    }
                },
            )

            AnimatedVisibility(
                visible = panelVisible,
                // 只要「高度展开/收起」：面板从输入栏下方长出来，把输入栏自然顶上去；
                // 关闭时按同一路径收回，不做缩放/横向生长，避免三个块像从左往右冒出来。
                enter = expandVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top,
                ) + fadeIn(tween(120)),
                exit = shrinkVertically(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(tween(100)),
            ) {
                AttachmentPanel(
                    onCamera = {
                        attachOpen = false
                        onPickCamera()
                    },
                    onGallery = {
                        attachOpen = false
                        onPickGallery()
                    },
                    onFile = {
                        attachOpen = false
                        onPickFile()
                    },
                )
            }

            // 附件面板展开 / 录音中让位（官方这两块内容都不显示）。
            // 免责声明的收放和面板用同一组时长（展开 220 / 收起 200），两条高度曲线形状一致，
            // 叠在一起时输入栏只会单调移动，不会先向下再被顶上去。
            AnimatedVisibility(
                visible = !attachOpen && !voiceRecording,
                enter = fadeIn(tween(120)) + expandVertically(tween(200, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing)),
            ) {
                Text(
                    text = "回答由 AI 生成，仅供参考",
                    style = DsText.meta.copy(fontSize = 12.sp),
                    color = if (state.isEmpty) androidx.compose.ui.graphics.Color.Transparent else colors.textTertiary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = DisclaimerBlockTopPadding, bottom = DisclaimerBlockBottomPadding),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // 按住说话：整屏泛光 + 提示 + 波形（盖在最上层；纯绘制，不拦触摸）
        if (voiceRecording) {
            VoiceOverlay(cancel = voiceCancel, levels = voiceLevels)
        }

        toastText?.let { text ->
            // 形制按官方 toast 实测：高 50dp、圆角 15dp、白字 16sp、左右内边距 14.5dp
            val toastDark = colors.bg.luminance() < 0.5f
            val toastBg = if (toastDark) androidx.compose.ui.graphics.Color(0xFF47484A) else androidx.compose.ui.graphics.Color(0xFF333333)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .height(50.dp)
                        .background(
                            toastBg,
                            androidx.compose.foundation.shape.RoundedCornerShape(15.dp),
                        )
                        .padding(horizontal = 14.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        style = DsText.bodyTight.copy(fontSize = 16.sp),
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }

        usageTarget?.let { target ->
            // 上下文占用 = 本轮请求的输入总量（未命中 + 命中），不是历史累加
            val usedTokens = (target.usage?.prompt ?: 0) + (target.usage?.cacheHit ?: 0)
            val usageDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = usageDensity.density,
                    fontScale = minOf(usageDensity.fontScale, 1f),
                ),
            ) {
                UsageSheet(
                    message = target,
                    contextWindowK = settings.contextWindowK,
                    model = settings.model,
                    contextTokens = usedTokens,
                    onDismiss = { usageTarget = null },
                )
            }
        }

        sourcesSheet?.let { list ->
            SourcesSheet(
                sources = list,
                onDismiss = { sourcesSheet = null },
                onOpen = { url -> onOpenSource(url) },
            )
        }
    }
}

@Composable
private fun DshSelector(
    text: String,
    iconRes: Int,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onClick: () -> Unit,
) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SvgIcon(iconRes, tint = colors.textSecondary, size = 15.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = DsText.caption.copy(fontSize = 14.sp),
            color = colors.textPrimary,
            maxLines = 1,
        )
    }
}

private val DSH_PERMISSION_ACTIONS = listOf(
    "仅可查看" to R.drawable.ic_select_outline,
    "工作区内修改" to R.drawable.ic_edit_outline_20,
    "完全权限" to R.drawable.ic_share_outline_20,
)

@Composable
private fun DshMenuRow(label: String, arrow: Boolean, dot: Boolean = false, onClick: () -> Unit) {
    val colors = DsTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = DsText.body.copy(fontSize = 15.sp),
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (dot) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .padding(end = 8.dp)
                    .size(7.dp)
                    .background(androidx.compose.ui.graphics.Color(0xFF34C759), androidx.compose.foundation.shape.CircleShape),
            )
        }
        if (arrow) {
            Text("›", style = DsText.body.copy(fontSize = 18.sp), color = colors.textSecondary)
        }
    }
}

@Composable
private fun DshMenuOptionConfigSelect(
    option: io.github.bancott.deepport.ui.chat.DshMenuOption?,
    onSelected: (io.github.bancott.deepport.ui.chat.DshMenuOption) -> Unit,
) {
    if (option == null) return
    SessionMenuItem(option.label, R.drawable.ic_edit_outline_20) { onSelected(option) }
}

private val DSH_PRESET_LABELS = mapOf(
    "standard" to "标准模式",
    "ptc" to "PTC 模式",
    "minimal" to "极简模式",
    "cordis" to "创造模式",
    "creative" to "创造模式",
    "plan" to "计划模式",
    "ask" to "问答模式",
    "debug" to "调试模式",
)

private val DSH_PERMISSIONS = listOf("仅可查看", "工作区内修改", "完全权限")

@Composable
private fun EmptyState(greeting: String, dshMode: Boolean = false) {
    val colors = DsTheme.colors
    val displayGreeting = if (dshMode) "探索未至之境" else greeting
    // 官方首页的鲸鱼：点空白处游一次；这里再自动游一次，进新对话就能看到
    var playKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(350)
        playKey++
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { playKey++ },
    ) {
        HomeWhale(
            color = colors.primary,
            playKey = playKey,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier = if (dshMode) Modifier.wrapContentSize() else Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_deepseek_whale),
                    contentDescription = "DeepSeek",
                    tint = if (dshMode) colors.textPrimary else colors.primary,
                    modifier = Modifier.size(44.dp),
                )
                if (dshMode) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = displayGreeting,
                        style = DsText.display,
                        color = colors.textPrimary,
                    )
                }
            }
            if (!dshMode) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = displayGreeting,
                    style = DsText.display,
                    color = colors.textPrimary,
                )
            }
        }
    }
}

@Preview(name = "浅色 · 空态", widthDp = 400, heightDp = 890, showBackground = true)
@Composable
private fun ChatEmptyLightPreview() {
    DeepSeekTheme(darkTheme = false) {
        ChatScreen(state = ChatUiState())
    }
}

@Preview(
    name = "深色 · 空态",
    widthDp = 400,
    heightDp = 890,
    showBackground = true,
    backgroundColor = 0xFF0F0F0F,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ChatEmptyDarkPreview() {
    DeepSeekTheme(darkTheme = true) {
        ChatScreen(state = ChatUiState(greeting = "你好，让我们开始聊天吧"))
    }
}

@Preview(
    name = "深色 · 输入中",
    widthDp = 400,
    heightDp = 890,
    showBackground = true,
    backgroundColor = 0xFF0F0F0F,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ChatTypingDarkPreview() {
    DeepSeekTheme(darkTheme = true) {
        ChatScreen(
            state = ChatUiState(
                input = InputUiState(
                    text = "如何做一个软件",
                    transcribedNotice = "🎙 已转为文字，可编辑",
                ),
            ),
        )
    }
}

@Preview(
    name = "浅色 · 语音模式",
    widthDp = 400,
    heightDp = 890,
    showBackground = true,
)
@Composable
private fun ChatVoiceLightPreview() {
    DeepSeekTheme(darkTheme = false) {
        ChatScreen(
            state = ChatUiState(
                input = InputUiState(mode = InputMode.Voice),
            ),
        )
    }
}








/** 免责声明区块尺寸（文字行高 14 + 上 3 + 下 10），键盘弹起时由输入栏抵消 */
private val DisclaimerBlockTopPadding = 3.dp
private val DisclaimerBlockBottomPadding = 10.dp
private val DisclaimerBlockHeight = 27.dp








