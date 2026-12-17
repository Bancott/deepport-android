package io.github.bancott.deepport

import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import android.app.Activity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.bancott.deepport.data.AppLocale
import io.github.bancott.deepport.data.AttachmentStore
import io.github.bancott.deepport.data.SettingsStore
import io.github.bancott.deepport.ui.camera.CameraScreen
import io.github.bancott.deepport.BuildConfig
import io.github.bancott.deepport.ui.common.AppStrings
import io.github.bancott.deepport.ui.common.LocalAppStrings
import io.github.bancott.deepport.ui.chat.ChatScreen
import io.github.bancott.deepport.ui.chat.ChatViewModel
import io.github.bancott.deepport.ui.chat.ConfirmDialog
import io.github.bancott.deepport.ui.chat.ConversationDrawer
import io.github.bancott.deepport.ui.chat.DshDrawer
import io.github.bancott.deepport.ui.chat.ConversationUi
import io.github.bancott.deepport.ui.chat.DrawerUiState
import io.github.bancott.deepport.ui.chat.PushDrawerLayout
import io.github.bancott.deepport.ui.chat.web.ChatWeb
import io.github.bancott.deepport.ui.chat.ReadAloudState
import io.github.bancott.deepport.ui.chat.RenameConversationDialog
import io.github.bancott.deepport.ui.chat.SearchOverlay
import io.github.bancott.deepport.ui.chat.SearchScreen
import io.github.bancott.deepport.ui.chat.rememberVoiceInput
import io.github.bancott.deepport.ui.call.CallScreen
import io.github.bancott.deepport.ui.web.WebScreen
import io.github.bancott.deepport.ui.web.openInBrowserTab
import io.github.bancott.deepport.ui.settings.AboutScreen
import io.github.bancott.deepport.ui.settings.AppearanceOptions
import io.github.bancott.deepport.ui.settings.FontSizeScreen
import io.github.bancott.deepport.ui.settings.HelpScreen
import io.github.bancott.deepport.ui.settings.LanguageOptions
import io.github.bancott.deepport.ui.settings.SingleChoiceDialog
import io.github.bancott.deepport.ui.settings.DataScreen
import io.github.bancott.deepport.ui.settings.ModelSettingsScreen
import io.github.bancott.deepport.ui.settings.PersonalizationScreen
import io.github.bancott.deepport.ui.settings.SettingsScreen
import io.github.bancott.deepport.ui.settings.VoiceToneDialog
import io.github.bancott.deepport.ui.share.ShareCard
import io.github.bancott.deepport.ui.theme.DeepSeekTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val language = SettingsStore.get(newBase).language
        super.attachBaseContext(AppLocale.wrapContext(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        io.github.bancott.deepport.data.dsh.remote.DshBridgeHost.init(this)
        io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.start(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 注意：这里不做 WebView 预热。窗口就绪前创建的 WebView 在之后挂到 AndroidView 上时
        // 会一直不绘制（Chromium 认为它仍不可见），表现就是冷启动后消息区一片空白。
        // 复用池本身保留：第一次进入会话时创建，之后空态↔会话、切换对话都不再重建。
        setContent {
            val context = LocalContext.current
            val store = remember { SettingsStore.get(context) }
            val dark = when (store.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            // 主题切换时同步状态栏/导航栏图标明暗，否则浅色下仍是白图标、深色下仍是黑图标（看起来"乱"）
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }

            val appStrings = remember(store.language, context) {
                AppStrings.load(context, store.language)
            }
            CompositionLocalProvider(LocalAppStrings provides appStrings) {
                DeepSeekTheme(
                    darkTheme = dark,
                    // 自定义字体全局生效：换字体时 remember 重建，整棵树跟着换
                    fontFamily = io.github.bancott.deepport.ui.theme.DsFonts.custom(store.fontPath),
                    boldText = store.fontBold,
                ) {
                    val density = LocalDensity.current
                    val scale = if (store.fontScale > 0f) store.fontScale else density.fontScale
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, scale),
                    ) {
                        App(isDark = dark)
                    }
                }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 内存/缓存压力大时清一次 WebView 缓存，避免 app_webview 无限增长
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching {
                io.github.bancott.deepport.ui.chat.web.WebViewHolder.current?.get()?.clearCache(true)
            }
        }
    }

    override fun onDestroy() {
        // WebView 绑在当前 Activity 的 context 上，Activity 走了就必须销毁，不能跨实例复用
        ChatWeb.destroy()
        super.onDestroy()
    }
}

private enum class Screen { Chat, Search, Settings, Model, Data, Personalization, FontSize, Font, Help, About }

/**
 * 导航栈的一层。抽屉展开状态记在这一层上：
 * 从打开的抽屉进设置，会话页那层仍然是 open，返回时抽屉自然恢复，不会"跳一步"。
 */
private data class NavEntry(val screen: Screen, val drawerOpen: Boolean = false)

@Composable
private fun App(isDark: Boolean) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val vm: ChatViewModel = viewModel()
    val chat by vm.state.collectAsStateWithLifecycle()

    // 导航栈：栈底永远是会话页，每进一层 push，返回就 pop 一层。
    // 抽屉状态挂在栈顶元素上，所以从抽屉进设置再返回时，抽屉会自动回到展开态。
    val navStack = remember { mutableStateListOf(NavEntry(Screen.Chat)) }
    val nav = navStack.last()
    val screen = nav.screen
    val drawerOpen = nav.drawerOpen
    // Custom Tabs 的顶栏配色（在组合里取好，回调里不能再读 MaterialTheme）
    val browserChromeColor = MaterialTheme.colorScheme.background.toArgb()
    // 转场方向：+1 = 进页（新页从右侧滑入），-1 = 返回（新页从左侧滑入）。
    // 官方 2.8.0 的录屏里返回就是「新页自左 1/12 屏宽滑入 + 淡入，旧页向右滑出 + 快速淡出」。
    var navForward by remember { mutableStateOf(true) }
    // 搜索是从抽屉里进的：进搜索时把历史界面收掉，返回时再恢复
    var searchFromDrawer by remember { mutableStateOf(false) }

    fun navPush(target: Screen) {
        if (navStack.last().screen == target) return
        navForward = true
        navStack.add(NavEntry(target))
    }

    /** 返回一层；已经在栈底时返回 false，把返回键交还给系统 */
    fun navBack(): Boolean {
        if (navStack.size <= 1) return false
        navForward = false
        navStack.removeAt(navStack.lastIndex)
        return true
    }

    /** 回到会话页并清掉中间层，用于点会话项 / 搜索结果 / 新建对话 */
    fun navResetToChat(drawerOpen: Boolean = false) {
        navForward = false
        while (navStack.size > 1) navStack.removeAt(navStack.lastIndex)
        navStack[0] = NavEntry(Screen.Chat, drawerOpen)
    }

    /** 只改栈顶的抽屉状态；不能动更下层的记录，否则返回时还原不回来 */
    fun setDrawerOpen(open: Boolean) {
        navStack[navStack.lastIndex] = navStack.last().copy(drawerOpen = open)
    }
    // 消息区（WebView）和顶栏（Compose 手势）共用同一份抽屉进度：
    // 顶栏用 dragAmount，消息区用 MotionEvent.rawX，两者都是"没有被图层平移污染"的坐标，
    // 所以 1:1 的换算完全一致，手感也就一致。
    val drawerProgress = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val drawerDensity = LocalDensity.current
    val drawerTravelPx = with(drawerDensity) {
        LocalConfiguration.current.screenWidthDp.dp.toPx() * 0.825f - 10.dp.toPx()
    }
    var drawerSettleSignal by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var drawerSettleTarget by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var drawerCancelAnimSignal by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    /** 松手结算：目标态没变时，让 PushDrawerLayout 把进度收到锚点 */
    fun settleDrawer(open: Boolean) {
        if (drawerOpen != open) {
            setDrawerOpen(open)
        } else {
            drawerSettleTarget = if (open) 1f else 0f
            drawerSettleSignal++
        }
    }
    var drawer by remember { mutableStateOf(DrawerUiState()) }
    // 抽屉内的搜索展开层：不换页，只把抽屉原地展开到全屏
    var drawerSearchOpen by remember { mutableStateOf(false) }
    // 搜索模式：点开搜索结果后仍保留搜索词与结果；重新拉出侧边栏时继续显示搜索界面，
    // 只有退出搜索才恢复历史会话列表。
    var searchMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchHits by remember {
        mutableStateOf<List<io.github.bancott.deepport.ui.chat.SearchHit>>(emptyList())
    }
    fun updateSearchQuery(next: String) {
        if (next != searchQuery) {
            searchQuery = next
            searchHits = emptyList()
        }
    }
    fun closeSearch() {
        drawerSearchOpen = false
        searchMode = false
    }
    fun openSearchResult(id: String) {
        vm.open(id)
        drawerSearchOpen = false
        setDrawerOpen(false)
    }
    var renameTarget by remember { mutableStateOf<ConversationUi?>(null) }
    var deleteTarget by remember { mutableStateOf<ConversationUi?>(null) }
    var showAppearance by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var showDshTest by remember { mutableStateOf(false) }
    var showDshLogin by remember { mutableStateOf(false) }
    var dshAutoStart by remember { mutableStateOf(false) }
    var dshLoginTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var dshMode by remember { mutableStateOf(false) }
    var dshSession by remember { mutableStateOf<io.github.bancott.deepport.data.dsh.remote.DshRepository.Session?>(null) }
    var dshNewChatTick by remember { mutableIntStateOf(0) }
    val dshQuestions = io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.questions.value
    if (dshQuestions.isNotEmpty()) {
        val question = dshQuestions.first()
        val questionScope = androidx.compose.runtime.rememberCoroutineScope()
        io.github.bancott.deepport.ui.chat.DshQuestionDialog(
            question = question,
            onAnswer = { json ->
                // 先发应答再移除：网络慢时弹窗保持"提交中…"，不会点完就消失得莫名其妙
                questionScope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        io.github.bancott.deepport.data.dsh.remote.DshRepository.respondQuestion(context, question.rpcId, question.sessionId, json)
                    }
                    io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.removeQuestion(question.rpcId)
                }
            },
            onDismiss = {
                // 关闭等同跳过：否则 harness 会一直等这个提问
                questionScope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        io.github.bancott.deepport.data.dsh.remote.DshRepository.respondQuestion(
                            context, question.rpcId, question.sessionId, "{\"answers\":[]}",
                        )
                    }
                    io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.removeQuestion(question.rpcId)
                }
            },
        )
    }

    val dshApprovals = io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.approvals.value
    if (dshApprovals.isNotEmpty()) {
        val approval = dshApprovals.first()
        val approvalScope = androidx.compose.runtime.rememberCoroutineScope()
        io.github.bancott.deepport.ui.chat.DshApprovalDialog(
            approval = approval,
            onAllow = {
                approvalScope.launch { io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.respond(context, approval, true) }
            },
            onDeny = {
                approvalScope.launch { io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.respond(context, approval, false) }
            },
        )
    }

    if (showDshTest) {
        io.github.bancott.deepport.ui.settings.DshRemoteTestDialog(
            onDismiss = { showDshTest = false; dshAutoStart = false },
            autoStart = dshAutoStart,
        )
    }
    if (showDshLogin) {
        io.github.bancott.deepport.ui.settings.DshLoginScreen(
            onBack = { showDshLogin = false },
            onToken = { token ->
                io.github.bancott.deepport.data.dsh.remote.RemoteAuth(context).accountToken = token
                showDshLogin = false
                dshAutoStart = true
                showDshTest = true
            },
        )
    }
    var webTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 长截图预览卡片覆盖时关掉抽屉手势（与搜索层同一套开关）
    var shareOverlayOpen by remember { mutableStateOf(false) }
    var codeViewerPayload by remember { mutableStateOf<io.github.bancott.deepport.ui.chat.CodeViewerPayload?>(null) }
    var codeViewerOpen by remember { mutableStateOf(false) }
    val codeChatSlide by animateFloatAsState(
        targetValue = if (codeViewerOpen) 1f else 0f,
        animationSpec = tween(250),
        label = "codeChatSlide",
    )
    val codeChatAlpha by animateFloatAsState(
        targetValue = if (codeViewerOpen) 0f else 1f,
        animationSpec = tween(if (codeViewerOpen) 100 else 200),
        label = "codeChatAlpha",
    )
    val codePageWidthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }
    var showCamera by remember { mutableStateOf(false) }
    var showVoiceTone by remember { mutableStateOf(false) }

    // 选区朗读：读的是「选区起点 → 消息结尾」，读完才退出选择（期间不打断）
    var selectionClearTick by remember { mutableIntStateOf(0) }
    var pendingSelectionClear by remember { mutableStateOf(false) }
    LaunchedEffect(chat.readingState) {
        if (pendingSelectionClear && chat.readingState == ReadAloudState.Idle) {
            pendingSelectionClear = false
            selectionClearTick++
        }
    }

    // 朗读失败（Key 未填 / 合成报错）用 toast 提示后清掉，避免重复弹
    LaunchedEffect(chat.speechError) {
        chat.speechError?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            vm.dismissSpeechError()
        }
    }

    val attachmentStore = remember { AttachmentStore(context) }
    val scope = rememberCoroutineScope()

    // 相册 / 文件都先把内容复制进私有目录，再作为待发送附件挂到输入卡
    fun importAttachment(uri: android.net.Uri) {
        scope.launch {
            val item = withContext(Dispatchers.IO) { attachmentStore.importUri(uri) }
            item?.let { vm.addAttachments(listOf(it)) }
        }
    }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let { importAttachment(it) } }
    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { importAttachment(it) } }
    // 通话页要连续收音；进入前先确保拿到麦克风权限。
    val callMicPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            setDrawerOpen(false)
            vm.startCall()
        } else {
            Toast.makeText(context, "需要麦克风权限才能打电话", Toast.LENGTH_SHORT).show()
        }
    }
    val startCallWithPermission: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            setDrawerOpen(false)
            vm.startCall()
        } else {
            callMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // 自定义字体：支持一次选多个，逐个拷进私有目录后追加到字体列表
    val pickFont = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = mutableListOf<String>()
            runCatching {
                withContext(Dispatchers.IO) {
                    val dir = java.io.File(context.filesDir, "fonts").apply { mkdirs() }
                    uris.forEachIndexed { i, uri ->
                        val isOtf = context.contentResolver.getType(uri)?.contains("otf") == true
                        val ext = if (isOtf) "otf" else "ttf"
                        // 用原始文件名当显示名（列表里看到的是用户认得出的名字），
                        // 重名时追加序号；取不到就退回 font_<时间戳>
                        val display = runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null, null, null,
                            )?.use { c ->
                                if (c.moveToFirst()) c.getString(0) else null
                            }
                        }.getOrNull()
                        val base = display
                            ?.substringBeforeLast('.')
                            ?.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            ?.take(40)
                            ?.takeIf { it.isNotBlank() }
                            ?: "font_${System.currentTimeMillis()}_$i"
                        var name = "$base.$ext"
                        var n = 2
                        while (java.io.File(dir, name).exists()) {
                            name = "${base}_$n.$ext"
                            n++
                        }
                        val dest = java.io.File(dir, name)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            dest.outputStream().use { out -> input.copyTo(out) }
                        }
                        if (dest.length() in 1..(40L * 1024 * 1024)) {
                            added += dest.absolutePath
                        } else {
                            dest.delete()
                        }
                    }
                }
            }.onFailure { e ->
                Toast.makeText(context, "导入失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
            if (added.isNotEmpty()) {
                store.addFontPaths(added)
                store.updateFontPath(added.first())
            } else {
                Toast.makeText(context, "没有可用的字体文件", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 按住说话：录音 → 转写 → 回填输入框
    val voice = rememberVoiceInput(
        onRecorded = { file -> vm.transcribeAudio(file) },
        onDenied = { vm.failTranscription("需要麦克风权限才能使用语音输入") },
    )

    // 重命名 / 置顶 / 删除之后都要从存储里重算分组，否则抽屉还显示旧标题。
    // 必须切到 IO：conversationGroups() 里面是 runBlocking 的 Room 查询，
    // 直接在组合里调用会把主线程钉住，抽屉动画首帧必掉帧。
    fun refreshDrawer() {
        scope.launch {
            val groups = withContext(Dispatchers.IO) { vm.conversationGroups() }
            // 顺带把"当前会话"带上，抽屉里要给它蓝色高亮；还有登录后的昵称/头像
            drawer = drawer.copy(
                groups = groups,
                currentId = vm.currentConversationId(),
                userName = vm.userName(),
                avatarUrl = vm.userAvatar(),
            )
        }
    }

    // 导入历史对话：选一个 JSON 文件，解析后写入本地库并刷新抽屉
    val importHistory = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    Toast.makeText(context, "文件是空的或无法读取", Toast.LENGTH_SHORT).show()
                } else {
                    val count = withContext(Dispatchers.IO) { vm.importConversations(text) }
                    refreshDrawer()
                    Toast.makeText(
                        context,
                        if (count > 0) "已导入 $count 条对话" else "没有识别到可导入的对话",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // 启动时先备好列表，抽屉打开就能直接出内容，不用等一次查询
    LaunchedEffect(Unit) { refreshDrawer() }

    // 搜索输入防抖 + 后台查询；结果保存在外层，切到会话后再拉出侧边栏仍能直接显示
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            searchHits = emptyList()
            return@LaunchedEffect
        }
        delay(140)
        searchHits = withContext(Dispatchers.IO) {
            runCatching { vm.search(searchQuery) }.getOrDefault(emptyList())
        }
    }
    // 搜索模式下重新拉出侧边栏（右滑或点菜单）：显示搜索界面而不是历史会话
    LaunchedEffect(drawerOpen, searchMode) {
        if (drawerOpen && searchMode && !drawerSearchOpen) drawerSearchOpen = true
    }

    // 返回优先级（同一个 Dispatcher 上后注册的先响应）：网页 → 上一页 → 关抽屉 → 系统退出。
    // 网页层必须单独兜住，否则它会跳过设置直接落在会话页，再按一次就退出了。
    // 跟官方 2.8.0 录屏一致：拖拽期不做页面缩小预览（页面纹丝不动，只有系统返回把手），
    // 松手完成才走 pop 转场（下方 AnimatedContent 的 slide+fade）。
    BackHandler(enabled = webTarget == null && navStack.size > 1) {
        navBack()
    }
    BackHandler(enabled = webTarget == null && navStack.size == 1 && drawerOpen) {
        setDrawerOpen(false)
    }
    BackHandler(enabled = webTarget != null) {
        webTarget = null
    }

    if (showAppearance) {
        SingleChoiceDialog(
            title = "外观",
            options = AppearanceOptions,
            selected = store.themeMode,
            darkTheme = isDark,
            onSelect = {
                store.updateThemeMode(it)
                showAppearance = false
            },
            onDismiss = { showAppearance = false },
        )
    }
    if (showLanguage) {
        SingleChoiceDialog(
            title = "语言",
            options = LanguageOptions,
            selected = store.language,
            darkTheme = isDark,
            onSelect = { tag ->
                val normalized = AppLocale.normalizeTag(tag)
                store.updateLanguage(normalized)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.getSystemService(android.app.LocaleManager::class.java).applicationLocales =
                        if (normalized == AppLocale.SYSTEM) {
                            LocaleList.getEmptyLocaleList()
                        } else {
                            LocaleList.forLanguageTags(normalized)
                        }
                } else {
                    (context as? Activity)?.recreate()
                }
                showLanguage = false
            },
            onDismiss = { showLanguage = false },
        )
    }
    if (showVoiceTone) {
        VoiceToneDialog(
            selected = store.ttsVoice,
            onConfirm = { store.updateTtsVoice(it) },
            onDismiss = { showVoiceTone = false },
        )
    }

    renameTarget?.let { target ->
        RenameConversationDialog(
            initial = target.title,
            onConfirm = { newTitle ->
                vm.renameConversation(target.id, newTitle)
                refreshDrawer()
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除对话",
            message = "「${target.title}」删除后不可恢复。",
            onConfirm = {
                vm.deleteConversation(target.id)
                refreshDrawer()
            },
            onDismiss = { deleteTarget = null },
        )
    }

    // 打开抽屉时用真实会话列表刷新一次
    LaunchedEffect(drawerOpen) {
        if (drawerOpen) refreshDrawer()
    }

    // 应用内相机：拍完把临时文件导入附件，回到会话页
    if (showCamera) {
        CameraScreen(
            onClose = { showCamera = false },
            onCaptured = { file ->
                showCamera = false
                scope.launch {
                    val name = "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date())}.jpg"
                    val item = withContext(Dispatchers.IO) { attachmentStore.importFile(file, name) }
                    item?.let { vm.addAttachments(listOf(it)) }
                }
            },
        )
        return
    }

    // 官方 2.8.0 返回转场（录屏 VID_20261119_185507 逐帧实测）：
    // 新页自左滑入 1/12 屏宽（≈33dp）+ fadeIn(200)，旧页向右滑出 1/12 + fadeOut(~100)；
    // 逐帧量到：新页位移 -76px→0（864px 宽 ≈ 1/11.4），约 230ms 落定，无缩放、无圆角。
    // 进页方向相反（新页自右滑入、旧页向左滑出），保持同一节奏。
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
    AnimatedContent(
        targetState = screen,
        modifier = Modifier.graphicsLayer {
            // 和 App 其它页面一样：新页面打开时主页面左移/淡出，返回时从左滑回/淡入
            translationX = -codeChatSlide * codePageWidthPx / 12f
            alpha = codeChatAlpha
        },
        transitionSpec = {
            val enteringSearch = targetState == Screen.Search && initialState == Screen.Chat
            val leavingSearch = initialState == Screen.Search && targetState == Screen.Chat
            if (enteringSearch) {
                // 搜索页直接出现；会话页整体向右移出屏幕，不再让两页互相挤
                fadeIn(tween(80)) togetherWith
                    (slideOutHorizontally(tween(260)) { w -> w } + fadeOut(tween(260)))
            } else if (leavingSearch) {
                // 返回：会话页从右侧滑回，搜索页淡出
                (slideInHorizontally(tween(260)) { w -> w } + fadeIn(tween(200))) togetherWith
                    fadeOut(tween(160))
            } else {
                val dir = if (navForward) 1 else -1
                (slideInHorizontally(tween(250)) { w -> dir * (w / 12) } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(250)) { w -> -dir * (w / 12) } + fadeOut(tween(100)))
            }
        },
        label = "pageTransition",
    ) { target ->
    when (target) {
        Screen.Search -> SearchScreen(
            onBack = { navBack() },
            onOpenConversation = { id ->
                vm.open(id)
                navResetToChat()
            },
            search = { vm.search(it) },
        )

        Screen.FontSize -> FontSizeScreen(
            current = store.fontScale,
            onBack = { navBack() },
            onSelect = { store.updateFontScale(it) },
        )

        Screen.Data -> {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            DataScreen(
                onBack = { navBack() },
                onShareCurrent = { vm.currentConversationText() },
                onImport = {
                    runCatching {
                        importHistory.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }.onFailure {
                        Toast.makeText(context, "没有可用的文件选择器", Toast.LENGTH_SHORT).show()
                    }
                },
                onExportAll = {
                    scope.launch {
                        val text = withContext(Dispatchers.IO) { vm.exportAllText() }
                        if (text.isBlank()) {
                            Toast.makeText(ctx, "还没有可导出的对话", Toast.LENGTH_SHORT).show()
                        } else {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "DeepSeek 对话导出")
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            ctx.startActivity(Intent.createChooser(intent, "导出对话"))
                        }
                    }
                },
                onCleanupStorage = { vm.cleanupStorage() },
                onDeleteAll = {
                    scope.launch {
                        withContext(Dispatchers.IO) { vm.deleteAllConversations() }
                        refreshDrawer()
                        Toast.makeText(ctx, "已删除所有历史对话", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }

        Screen.Personalization -> PersonalizationScreen(
            autoCollapse = store.autoCollapseReasoning,
            onAutoCollapseChange = { store.updateAutoCollapseReasoning(it) },
            roleDefinition = store.roleDefinition,
            onRoleDefinitionChange = { store.updateRoleDefinition(it) },
            temperature = store.temperature,
            onTemperatureChange = { store.updateTemperature(it) },
            thinkingEffort = store.thinkingEffort,
            onThinkingEffortChange = { store.updateThinkingEffort(it) },
            contextWindowK = store.contextWindowK,
            onContextWindowChange = { store.updateContextWindowK(it) },
            darkTheme = isDark,
            onBack = { navBack() },
        )

        Screen.Help -> HelpScreen(onBack = { navBack() })

        Screen.About -> AboutScreen(
            versionName = "${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})",
            darkTheme = isDark,
            onBack = { navBack() },
            onOpenGitHub = {
                openInBrowserTab(
                    context = context,
                    url = "https://github.com/Bancott/deepport-android",
                    toolbarColor = browserChromeColor,
                )
            },
            onOpenHelp = { navPush(Screen.Help) },
            onOpenAgreement = {
                webTarget = "https://cdn.deepseek.com/policies/zh-CN/deepseek-terms-of-use.html" to "服务协议"
            },
        )

        Screen.Font -> io.github.bancott.deepport.ui.settings.FontSettingsScreen(
            fontPath = store.fontPath,
            fontPaths = store.fontPaths,
            fontBold = store.fontBold,
            fontScale = store.fontScale,
            onBack = { navBack() },
            onPickFont = { pickFont.launch(arrayOf("*/*")) },
            onSelectSystem = { store.updateFontPath("") },
            onSelectBuiltin = {
                // 内置宋体释放到私有目录：网页 @font-face 只能读文件
                io.github.bancott.deepport.ui.theme.DsFonts.materializeBuiltin(context)
                    ?.let { store.updateFontPath(it) }
            },
            onSelectFont = { store.updateFontPath(it) },
            onDeleteFonts = { paths ->
                // 先删文件再删记录，避免留下孤儿文件占空间
                runCatching { paths.forEach { java.io.File(it).delete() } }
                store.removeFontPaths(paths)
            },
            onBoldChange = { store.updateFontBold(it) },
            onScaleChange = { store.updateFontScale(it) },
        )

        Screen.Model -> ModelSettingsScreen(
            store = store,
            onBack = { navBack() },
        )

        Screen.Settings -> SettingsScreen(
            modelLabel = store.model.ifBlank { "未配置" },
            fontLabel = io.github.bancott.deepport.ui.theme.DsFonts.displayName(store.fontPath),
            onFont = { navPush(Screen.Font) },
            accountLabel = store.userName.ifBlank {
                if (store.userAvatar.isNotBlank()) "已登录" else "未登录"
            },
            themeLabel = AppearanceOptions.firstOrNull { it.first == store.themeMode }?.second ?: "跟随系统",
            languageLabel = LanguageOptions.firstOrNull { it.first == store.language }?.second ?: "系统",
            // 图标跟“最终生效主题”走，而不是系统深色；system 模式下两者相等，
            // 但用户强制浅色/深色时必须以 store.themeMode 的结果为准。
            isDarkTheme = isDark,
            voiceLabel = SettingsStore.TTS_VOICES.firstOrNull { it.first == store.ttsVoice }?.second ?: "海星",
            // 返回时 pop 回上一层，会话页那层记着"抽屉是开着的"，所以能还原成推页形态
            onBack = { navBack() },
            onModel = { navPush(Screen.Model) },
            onAccount = {
                // 已登录就直接进控制台，避免先闪一下登录页
                val loggedIn = store.userName.isNotBlank() || store.userAvatar.isNotBlank()
                webTarget = if (loggedIn) {
                    "https://platform.deepseek.com/usage" to "DeepSeek 控制台"
                } else {
                    "https://platform.deepseek.com/sign_in" to "登录 DeepSeek"
                }
            },
            onData = { navPush(Screen.Data) },
            onPersonalization = { navPush(Screen.Personalization) },
            onFontSize = { navPush(Screen.FontSize) },
            onLanguage = { showLanguage = true },
            onVoiceTone = { showVoiceTone = true },
            onAbout = { navPush(Screen.About) },
            onDshConnect = { showDshLogin = true },
            onAppearance = { showAppearance = true },
        )

        Screen.Chat -> Box(Modifier.fillMaxSize()) {
        PushDrawerLayout(
            drawerOpen = drawerOpen,
            onDrawerOpenChange = { setDrawerOpen(it) },
            externalProgress = drawerProgress,
            settleSignal = drawerSettleSignal,
            settleTarget = drawerSettleTarget,
            cancelAnimationSignal = drawerCancelAnimSignal,
            // 搜索层 / 长截图预览盖在上面时关掉抽屉手势，避免滑动穿透改 progress
            gesturesEnabled = !drawerSearchOpen && !shareOverlayOpen && !chat.call.active,
            drawer = { modifier ->
                if (dshMode) {
                    DshDrawer(
                        modifier = modifier,
                        onClose = { setDrawerOpen(false) },
                        onSessionClick = { session ->
                            dshSession = session
                            setDrawerOpen(false)
                        },
                        userName = store.userName,
                        avatarUrl = store.userAvatar,
                        onFooterClick = {
                            setDrawerOpen(false)
                            navPush(Screen.Settings)
                        },
                        onRemoteClick = {
                            setDrawerOpen(false)
                            dshMode = false
                        },
                    )
                } else if (searchMode) {
                    // 搜索模式下的侧边栏内容就是搜索界面：右滑跟手时看到的就是搜索页，
                    // 松手打开后外层 SearchOverlay 再把它从抽屉宽度展开到全屏。
                    SearchOverlay(
                        visible = true,
                        query = searchQuery,
                        onQueryChange = { updateSearchQuery(it) },
                        hits = searchHits,
                        onClose = { closeSearch() },
                        onOpenConversation = { id -> openSearchResult(id) },
                        modifier = modifier,
                        inDrawer = true,
                    )
                } else {
                ConversationDrawer(
                    state = drawer,
                    modifier = modifier,
                    onSearchClick = {
                        searchMode = true
                        searchQuery = ""
                        searchHits = emptyList()
                        drawerSearchOpen = true
                    },
                    onConversationClick = { conversation ->
                        vm.open(conversation.id)
                        setDrawerOpen(false)
                    },
                    onLongPress = { conversation -> deleteTarget = conversation },
                    onRename = { conversation -> renameTarget = conversation },
                    onPin = { conversation ->
                        vm.togglePin(conversation.id)
                        refreshDrawer()
                    },
                    onToggleMultiSelect = { drawer = drawer.copy(multiSelect = true) },
                    onToggleSelect = { conversation ->
                        drawer = drawer.copy(
                            selectedIds = if (conversation.id in drawer.selectedIds) {
                                drawer.selectedIds - conversation.id
                            } else {
                                drawer.selectedIds + conversation.id
                            },
                        )
                    },
                    onExitMultiSelect = {
                        drawer = drawer.copy(multiSelect = false, selectedIds = emptySet())
                    },
                    onPinSelected = {
                        vm.setPinned(drawer.selectedIds, true)
                        drawer = drawer.copy(multiSelect = false, selectedIds = emptySet())
                        refreshDrawer()
                    },
                    onDeleteSelected = {
                        vm.deleteConversations(drawer.selectedIds)
                        drawer = drawer.copy(multiSelect = false, selectedIds = emptySet())
                        refreshDrawer()
                    },
                    onFooterClick = {
                        // 官方 2.8.0：从抽屉进设置时就收起抽屉，返回直接落在会话页
                        // （不是「左历史右会话」的推页态）。
                        setDrawerOpen(false)
                        navPush(Screen.Settings)
                    },
                    onRemoteClick = {
                        setDrawerOpen(false)
                        dshMode = true
                    },
                )
                }
            },
        ) {
            if (chat.call.active) {
                CallScreen(
                    title = chat.title,
                    call = chat.call,
                    messages = chat.messages,
                    sessionTokens = chat.sessionTokens,
                    isGenerating = chat.isGenerating,
                    voiceTone = store.ttsVoice,
                    smartSearch = chat.input.smartSearch,
                    isDarkTheme = isDark,
                    onHangup = { vm.endCall() },
                    onToggleMute = { vm.toggleCallMuted() },
                    onToggleCaptions = { vm.toggleCallCaptions() },
                    onInterrupt = { vm.interruptCall() },
                    onSmartSearchChange = { vm.setSmartSearch(it) },
                    onVoiceToneChange = { store.updateTtsVoice(it) },
                    onOpenLink = { url -> webTarget = url to "" },
                    onOpenCodeViewer = { lang, code, html ->
                        codeViewerPayload = io.github.bancott.deepport.ui.chat.CodeViewerPayload(lang, code, html)
                        codeViewerOpen = true
                    },
                )
            } else {
            ChatScreen(
                state = chat,
                onOpenLink = { url -> webTarget = url to "" },
                drawerOpen = drawerOpen,
                // 官方顶栏左键是「开/关侧边栏」：抽屉开着时同一按钮点一下收起
                onMenuClick = { setDrawerOpen(!drawerOpen) },
                menuDescription = if (drawerOpen) "关闭会话列表" else "打开会话列表",
                onNewChatClick = {
                    if (dshMode) {
                        dshSession = null
                        dshNewChatTick++
                    } else {
                        vm.newChat()
                    }
                },
                onToggleSpeechOutput = { vm.toggleSpeechOutput() },
                onOpenModelSettings = { navPush(Screen.Model) },
                onStartCall = startCallWithPermission,
                dshMode = dshMode,
                dshSelected = dshSession,
                dshNewChatTick = dshNewChatTick,
                onTextChange = { vm.updateInput(it) },
                onToggleDeepThinking = { vm.toggleDeepThinking() },
                onToggleSmartSearch = { vm.toggleSmartSearch() },
                onToggleInputMode = { vm.toggleInputMode() },
                onDismissTranscribedNotice = { vm.dismissTranscribedNotice() },
                onRemoveAttachment = { vm.removeAttachment(it.id) },
                onPickCamera = { showCamera = true },
                onPickGallery = {
                    pickImage.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onPickFile = { pickFile.launch(arrayOf("*/*")) },
                voiceRecording = voice.recording,
                voiceCancel = voice.cancelHint,
                voiceLevels = voice.levels,
                onVoiceStart = { voice.start() },
                onVoiceCancelChange = { voice.updateCancel(it) },
                onVoiceEnd = { cancel -> voice.finish(cancel) },
                onSend = { vm.send() },
                onStop = { vm.stop() },
                onToggleReasoning = { vm.toggleReasoning(it.id) },
                onRegenerate = { vm.regenerate(it) },
                onRetryMessage = { vm.retry(it) },
                onBranchPrev = { vm.selectBranch(it, -1) },
                onBranchNext = { vm.selectBranch(it, 1) },
                onEditMessage = { vm.beginEdit(it) },
                onCancelEdit = { vm.cancelEdit() },
                onOpenSource = { url -> webTarget = url to "来源" },
                onCopyMessage = { message ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("message", message.text))
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                },
                onSpeakSelection = { text, messageId ->
                    if (vm.speakSelection(text, messageId)) pendingSelectionClear = true
                },
                onStopSpeaking = { vm.stopSpeaking() },
                onContinueMessage = { vm.continueMessage(it) },
                clearSelectionTick = selectionClearTick,
                drawerProgress = drawerProgress,
                drawerTravelPx = drawerTravelPx,
                onDrawerSettle = { settleDrawer(it) },
                onDrawerDragStart = { drawerCancelAnimSignal++ },
                onSpeakMessage = { message ->
                    if (!vm.speakMessage(message)) {
                        Toast.makeText(context, "这条回答还没有可朗读的正文", Toast.LENGTH_SHORT).show()
                    }
                },
                onShareMessage = { _ ->
                    val items = chat.messages
                        .filter {
                            it.text.isNotBlank() &&
                                it.status != io.github.bancott.deepport.ui.chat.MessageStatus.Streaming
                        }
                        .map {
                            io.github.bancott.deepport.ui.share.ShareMessage(
                                fromUser = it.role == io.github.bancott.deepport.ui.chat.ChatRole.User,
                                text = it.text,
                            )
                        }
                    if (items.isEmpty()) {
                        Toast.makeText(context, "这段对话还没有可分享的内容", Toast.LENGTH_SHORT).show()
                    } else {
                        Thread {
                            val files = ShareCard.render(context, chat.title, items)
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                if (files.isNullOrEmpty()) {
                                    Toast.makeText(context, "生成分享图片失败", Toast.LENGTH_SHORT).show()
                                } else {
                                    android.app.AlertDialog.Builder(context)
                                        .setTitle("分享对话")
                                        .setItems(arrayOf("分享", "保存到相册")) { _, which ->
                                            if (which == 0) {
                                                ShareCard.share(context, files)
                                            } else {
                                                val saved = ShareCard.saveToGallery(context, files)
                                                Toast.makeText(
                                                    context,
                                                    if (saved > 0) "已保存 $saved 张到相册" else "保存失败，请检查存储权限",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                        .setNegativeButton("取消", null)
                                        .show()
                                }
                            }
                        }.start()
                    }
                },
                onOverlayGesturesBlocked = { shareOverlayOpen = it },
                onOpenCodeViewer = { lang, code, html ->
                    codeViewerPayload = io.github.bancott.deepport.ui.chat.CodeViewerPayload(lang, code, html)
                    codeViewerOpen = true
                },
                webPageOpen = webTarget != null,
            )
            }
        }

            // 抽屉内搜索层：从抽屉宽度连续展开到全屏，不换页
            SearchOverlay(
                visible = drawerSearchOpen,
                query = searchQuery,
                onQueryChange = { updateSearchQuery(it) },
                hits = searchHits,
                onClose = { closeSearch() },
                onOpenConversation = { id -> openSearchResult(id) },
            )
        }
    }
    }
    // 新页面盖在聊天页上方：聊天页不销毁，返回时滚动位置/消息状态原样保留。
    AnimatedContent(
        targetState = codeViewerOpen,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(250)) { w -> w / 12 } + fadeIn(tween(200))) togetherWith
                    fadeOut(tween(80))
            } else {
                fadeIn(tween(80)) togetherWith
                    (slideOutHorizontally(tween(250)) { w -> w / 12 } + fadeOut(tween(100)))
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "codeViewerOverlay",
    ) { open ->
        if (open) {
            io.github.bancott.deepport.ui.chat.CodeViewerScreen(
                payload = codeViewerPayload,
                onBack = { codeViewerOpen = false },
            )
        }
    }

    // WebView 页面盖在上一层之上：不销毁下层，返回时保留消息滚动位置和来源卡片
    webTarget?.let { (url, title) ->
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            WebScreen(
                url = url,
                title = title,
                onBack = { webTarget = null },
                onUserInfo = { n, a ->
                    vm.updateUserInfo(n, a)
                    refreshDrawer()
                },
            )
        }
    }
    }
}
