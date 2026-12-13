package io.github.bancott.deepport.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import io.github.bancott.deepport.ui.common.AppText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import io.github.bancott.deepport.ui.web.openInBrowserTab

/** 官方开关是绿色（#34C759 左右），与主题蓝区分 */
private val SwitchGreen = Color(0xFF2FCC71)

@Composable
fun SettingsSubPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DsTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgGrouped)
            .statusBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            CircleIconButton(
                contentDescription = "返回",
                onClick = onBack,
                containerColor = colors.surface2,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp),
            ) {
                SvgIcon(
                    R.drawable.ic_chevron_left_outline_20,
                    tint = colors.textPrimary,
                    size = 20.dp,
                )
            }
            Text(
                text = title,
                style = DsText.h2.copy(fontSize = 18.sp),
                color = colors.textPrimary,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            content = content,
        )
    }
}

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = DsTheme.colors.surface2,
        content = { Column(content = content) },
    )
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(DsTheme.colors.outline),
    )
}

@Composable
private fun RowItem(
    title: String,
    value: String? = null,
    titleColor: Color? = null,
    leading: (@Composable () -> Unit)? = null,
    showChevron: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let {
            it()
            Spacer(Modifier.width(14.dp))
        }
        Text(
            text = title,
            style = DsText.label.copy(fontSize = 16.sp),
            color = titleColor ?: colors.textPrimary,
            // 单行语义：换字体后字形变宽也不要折成两行
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
        if (value != null) {
            Text(
                text = value,
                style = DsText.caption.copy(fontSize = 14.sp),
                color = colors.textSecondary,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (showChevron && onClick != null) {
            Spacer(Modifier.width(4.dp))
            SvgIcon(
                R.drawable.ic_chevron_right_outline_20,
                tint = colors.textSecondary,
                size = 20.dp,
            )
        }
    }
}

@Composable
private fun GreenSwitch(checked: Boolean, onChange: (Boolean) -> Unit) =
    io.github.bancott.deepport.ui.common.DsSwitch(checked = checked, onCheckedChange = onChange)

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        style = DsText.caption.copy(fontSize = 14.sp, lineHeight = 22.sp),
        color = DsTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
    )
}

/* ------------------------------ 数据管理 ------------------------------ */

@Composable
fun DataScreen(
    onBack: () -> Unit,
    onShareCurrent: () -> String? = { null },
    onExportAll: () -> Unit = {},
    onImport: () -> Unit = {},
    onDeleteAll: () -> Unit = {},
    onCleanupStorage: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    // 存储占用明细：先量清楚再决定清什么，避免"看着大就全删"
    var storage by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    var storageTick by remember { mutableStateOf(0) }
    val storageScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(storageTick) {
        storage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val data = context.dataDir
            listOf(
                "数据库（对话记录）" to dirSize(java.io.File(data, "databases")),
                "附件（图片 / 文档）" to dirSize(java.io.File(context.filesDir, "attachments")),
                "字体" to dirSize(java.io.File(context.filesDir, "fonts")),
                "网页数据（WebView）" to dirSize(java.io.File(data, "app_webview")),
                "缓存" to dirSize(context.cacheDir),
            )
        }
    }
    // "数据用于优化体验"已移除：这是自建壳，没有官方后端，这个开关没有任何实际作用。
    SettingsSubPage("数据管理", onBack) {
        Card {
            // 官方这里是「我共享的链接」（服务端托管的 URL）。没有后端生成不了真链接，
            // 改成把当前对话交给系统分享面板（文本/邮件/IM 都能接）。
            RowItem(
                title = "分享当前对话",
                onClick = {
                    val text = onShareCurrent()
                    if (text.isNullOrBlank()) {
                        android.widget.Toast.makeText(context, "当前还没有可分享的内容", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "分享对话"))
                    }
                },
            )
        }

        Spacer(Modifier.height(12.dp))
        Card {
            RowItem(title = "导出所有历史对话", onClick = onExportAll)
            RowItem(title = "导入历史对话", onClick = onImport)
        }

        Spacer(Modifier.height(12.dp))
        Card {
            storage?.forEach { (label, bytes) ->
                RowItem(
                    title = label,
                    value = formatSize(bytes),
                    showChevron = false,
                    onClick = null,
                )
            } ?: RowItem(title = "正在统计…", showChevron = false, onClick = null)
        }

        Spacer(Modifier.height(12.dp))
        Card {
            RowItem(
                title = "清理未引用附件",
                value = "删除对话后释放空间",
                showChevron = false,
                onClick = {
                    onCleanupStorage()
                    storageScope.launch {
                        kotlinx.coroutines.delay(800)
                        storageTick++
                    }
                },
            )
            RowItem(
                title = "清理缓存",
                value = "不影响对话",
                showChevron = false,
                onClick = {
                    storageScope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                            val web = java.io.File(context.dataDir, "app_webview")
                            listOf("Cache", "Code Cache", "GPUCache", "Service Worker")
                                .forEach { java.io.File(web, it).deleteRecursively() }
                        }
                        storageTick++
                    }
                },
            )
        }

        Spacer(Modifier.height(12.dp))
        Card {
            RowItem(
                title = "删除所有历史对话",
                titleColor = DsTheme.colors.danger,
                onClick = { confirmDelete = true },
            )
        }
    }

    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除所有历史对话？", color = DsTheme.colors.textPrimary) },
            text = { Text("删除后无法恢复，当前会话也会一并清空。", color = DsTheme.colors.textSecondary) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteAll()
                    },
                ) {
                    Text("删除", color = DsTheme.colors.danger)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) {
                    Text("取消", color = DsTheme.colors.textSecondary)
                }
            },
            containerColor = DsTheme.colors.dialog,
        )
    }
}

/* ------------------------------ 个性化 ------------------------------ */

@Composable
fun PersonalizationScreen(
    autoCollapse: Boolean,
    onAutoCollapseChange: (Boolean) -> Unit,
    roleDefinition: String,
    onRoleDefinitionChange: (String) -> Unit,
    temperature: Float,
    onTemperatureChange: (Float) -> Unit,
    thinkingEffort: Int,
    onThinkingEffortChange: (Int) -> Unit,
    contextWindowK: Int,
    onContextWindowChange: (Int) -> Unit,
    darkTheme: Boolean,
    onBack: () -> Unit,
) {
    var showRole by remember { mutableStateOf(false) }
    var showTemperature by remember { mutableStateOf(false) }
    var showEffort by remember { mutableStateOf(false) }
    var showContext by remember { mutableStateOf(false) }
    val contextOptions = listOf("300" to "300K", "600" to "600K", "900" to "900K", "1000" to "1M")
    val contextLabel = contextOptions.firstOrNull { it.first == contextWindowK.toString() }?.second ?: "1M"

    val role = roleDefinition.trim()
    val roleSummary = when {
        role.isEmpty() -> "未设置"
        role.length > 10 -> role.take(10) + "…"
        else -> role
    }
    val effortOptions = listOf("0" to "低", "1" to "中", "2" to "高")
    val effortLabel = effortOptions.firstOrNull { it.first == thinkingEffort.toString() }?.second ?: "中"
    val tempLabel = String.format(java.util.Locale.CHINA, "%.1f", temperature)

    SettingsSubPage("个性化", onBack) {
        SectionLabel("对话")
        Card {
            RowItem(
                title = "角色定义",
                value = roleSummary,
                onClick = { showRole = true },
            )
        }
        Caption("为助手设定身份、语气或边界，会附加在系统提示末尾")

        SectionLabel("生成参数")
        Card {
            RowItem(
                title = "温度",
                value = tempLabel,
                onClick = { showTemperature = true },
            )
            Divider()
            RowItem(
                title = "思考强度",
                value = effortLabel,
                onClick = { showEffort = true },
            )
            Divider()
            RowItem(
                title = "上下文窗口",
                value = contextLabel,
                onClick = { showContext = true },
            )
        }
        Caption("温度越高回答越发散；思考强度决定开启深度思考时的推理预算（低 1k / 中 4k / 高 8k）")

        SectionLabel("思考内容")
        Card {
            RowItem(
                title = "思考内容自动折叠",
                showChevron = false,
                trailing = { GreenSwitch(autoCollapse, onAutoCollapseChange) },
            )
        }
        Caption("开启后，思考结束后将自动折叠思考内容")
    }

    if (showRole) {
        RoleDefinitionDialog(
            initial = roleDefinition,
            darkTheme = darkTheme,
            onConfirm = { onRoleDefinitionChange(it); showRole = false },
            onDismiss = { showRole = false },
        )
    }
    if (showTemperature) {
        TemperatureDialog(
            initial = temperature,
            darkTheme = darkTheme,
            onConfirm = { onTemperatureChange(it); showTemperature = false },
            onDismiss = { showTemperature = false },
        )
    }
    if (showContext) {
        SingleChoiceDialog(
            title = "上下文窗口",
            options = contextOptions,
            selected = contextWindowK.toString(),
            darkTheme = darkTheme,
            onSelect = {
                onContextWindowChange(it.toIntOrNull() ?: 1000)
                showContext = false
            },
            onDismiss = { showContext = false },
        )
    }
    if (showEffort) {
        SingleChoiceDialog(
            title = "思考强度",
            options = effortOptions,
            selected = thinkingEffort.toString(),
            darkTheme = darkTheme,
            onSelect = {
                onThinkingEffortChange(it.toIntOrNull() ?: 1)
                showEffort = false
            },
            onDismiss = { showEffort = false },
        )
    }
}

/* ------------------------------ 帮助与反馈 ------------------------------ */

@Composable
private fun HelpParagraph(text: String, top: Dp = 0.dp) {
    Text(
        text = text,
        style = DsText.body.copy(fontSize = 15.sp, lineHeight = 23.sp),
        color = DsTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 4.dp),
    )
}

/**
 * 帮助与反馈：原生页面（不再打开 chat.deepseek.com）。
 * 内容是第三方免责声明 + 项目主页 + API Key 获取教程 + 远程连接 + 安全提醒。
 */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    SettingsSubPage("帮助与反馈", onBack) {
        SectionLabel("关于本应用")
        Card {
            HelpParagraph(
                "本应用由第三方开发者制作，基于 DeepSeek 开放 API 构建，并非 DeepSeek 官方产品，也不代表官方立场。应用本身免费，但调用模型需要你自备 API Key（由服务商按量计费）。",
                top = 16.dp,
            )
            Spacer(Modifier.height(12.dp))
        }

        SectionLabel("项目主页")
        Card {
            RowItem(
                title = "deepport-android",
                value = "GitHub",
                onClick = {
                    openInBrowserTab(
                        context = context,
                        url = "https://github.com/Bancott/deepport-android",
                        toolbarColor = colors.dialog.toArgb(),
                    )
                },
            )
        }
        Caption("遇到问题、需要源码或想反馈建议，请前往项目主页")

        SectionLabel("获取 API Key")
        Card {
            HelpParagraph("只要准备一个自己的 API Key 即可使用。", top = 16.dp)
            HelpParagraph("获取步骤：", top = 12.dp)
            HelpParagraph("1. 在浏览器打开 https://www.deepseek.com/ ，点击「API 开放平台」。", top = 6.dp)
            HelpParagraph("2. 登录账号（没有账号先注册）。", top = 2.dp)
            HelpParagraph("3. 左侧栏选择「API keys」→「创建 API Key」→ 填写名称 → 复制保存。", top = 2.dp)
            HelpParagraph("4. 回到本应用「设置 → 模型设置」，把 Key 粘贴进去即可。", top = 2.dp)
            HelpParagraph("Key 只在创建时完整显示一次，关闭后无法再次查看；如果泄露或不再使用，请直接删除。账户余额、充值等操作请在你自己的开放平台账号里完成，本应用不代办。", top = 10.dp)
            Spacer(Modifier.height(12.dp))
        }

        SectionLabel("账号与充值")
        Card {
            HelpParagraph(
                "「设置 → 账号管理」可以登录你的 DeepSeek 账号，用于显示昵称与头像；不登录也不影响对话，只要配好 API Key 就能用。",
                top = 16.dp,
            )
            HelpParagraph(
                "关于充值：手机浏览器打开充值页时，受移动端限制往往无法直接弹出充值二维码，页面会给出对应提示。",
                top = 10.dp,
            )
            HelpParagraph(
                "· 微信支付：按页面提示复制链接，到微信里打开后继续完成支付；",
                top = 6.dp,
            )
            HelpParagraph(
                "· 支付宝 / 银行卡：同样按页面提示跳转到对应 App 完成；",
                top = 2.dp,
            )
            HelpParagraph(
                "· 若始终弹不出二维码，可在电脑浏览器登录同一账号完成充值，余额是账号级的，手机端登录后即可使用。",
                top = 2.dp,
            )
            Spacer(Modifier.height(12.dp))
        }

        SectionLabel("远程连接 DSH")
        Card {
            HelpParagraph(
                "DSH 远程可以让你在手机上继续电脑上的 DSH 会话。需要电脑端和手机端登录同一个 DSH 远程账号。",
                top = 16.dp,
            )
            HelpParagraph("一、电脑端准备", top = 14.dp)
            HelpParagraph("1. 在电脑上安装并打开 DSH（DeepSeek Harness）桌面端。", top = 6.dp)
            HelpParagraph(
                "2. 安装 DS Harness Remote 插件：在 DSH 的插件/扩展入口搜索「DS Harness Remote」并安装，或从项目主页 github.com/liguobao/ds-harness-remote 安装。安装后启用插件。",
                top = 2.dp,
            )
            HelpParagraph("3. 在插件里登录 DSH 远程账号（支持 QQ / 知乎 / GitHub），登录后保持 DSH 运行、插件在线。", top = 2.dp)
            HelpParagraph("二、手机端登录", top = 14.dp)
            HelpParagraph("1. 打开本应用：设置 → 远程连接 DSH。", top = 6.dp)
            HelpParagraph("2. 在打开的登录页里用同一个账号登录；登录成功后会自动注册本机设备并连接你的电脑。", top = 2.dp)
            HelpParagraph("3. 回到聊天页，点顶栏的远程连接按钮进入 DSH 模式（按钮变蓝），侧栏会列出电脑上的工作区和会话。", top = 2.dp)
            HelpParagraph("三、使用与设置", top = 14.dp)
            HelpParagraph("点开会话即可继续对话；输入栏上方可选择工作区和模式，输入栏内可切换模型、推理强度和权限。新对话会创建在你选中的工作区里。", top = 6.dp)
            HelpParagraph("当权限为「工作区内修改」时，需要授权的操作会在手机弹出审批；DSH 向你提问时也会弹出需求选择器。", top = 2.dp)
            HelpParagraph("四、常见问题", top = 14.dp)
            HelpParagraph("· 看不到电脑：确认电脑 DSH 正在运行、插件已启用并登录同一账号。", top = 6.dp)
            HelpParagraph("· 提示重新登录：登录状态过期，重新走一次「远程连接 DSH」。", top = 2.dp)
            HelpParagraph("· 会话不在列表：重新打开侧栏刷新；电脑端显示为「未分组」的会话，通常是创建时没有选中工作区。", top = 2.dp)
            Spacer(Modifier.height(12.dp))
        }

        SectionLabel("安全提醒")
        Card {
            HelpParagraph(
                "请认准官网 deepseek.com，不要在其他网站输入密钥或付款。" +
                    "你的 Key 只保存在本机，仅用于向你设置的 API 服务发起请求。",
                top = 16.dp,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
/* ------------------------------ 字体大小 ------------------------------ */

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun FontSizeScreen(
    current: Float,
    onBack: () -> Unit,
    onSelect: (Float) -> Unit,
) {
    val colors = DsTheme.colors
    val steps = listOf(
        0.85f to "小",
        0.925f to "较小",
        1.0f to "标准",
        1.1f to "较大",
        1.2f to "大",
        1.3f to "特大",
    )
    var followSystem by remember { mutableStateOf(current == 0f) }
    var index by remember {
        val found = steps.indexOfFirst { kotlin.math.abs(it.first - current) < 0.01f }
        mutableStateOf(if (found >= 0) found else 2)
    }
    val colors2 = colors
    val systemScale = LocalContext.current.resources.configuration.fontScale
    val previewBody = DsText.body.copy(fontSize = 16.sp, lineHeight = 28.sp)
    val previewBubble = previewBody.copy(lineHeight = 24.sp)
    // 预览区按当前档位缩放，页面其他部分保持 1 倍
    val previewScale = if (followSystem) systemScale else steps[index].first
    // 整页的字号锁成 1 倍：调档时不希望下面的档位卡片一起变大变小，只有上方示例需要缩放
    androidx.compose.runtime.CompositionLocalProvider(
        LocalDensity provides Density(LocalDensity.current.density, 1f),
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors2.bg)
            .statusBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            CircleIconButton(
                contentDescription = "返回",
                onClick = onBack,
                containerColor = colors2.surface2,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp),
            ) {
                SvgIcon(
                    R.drawable.ic_chevron_left_outline_20,
                    tint = colors2.textPrimary,
                    size = 20.dp,
                )
            }
            Text(
                text = "字体大小",
                style = DsText.h2.copy(fontSize = 18.sp),
                color = colors2.textPrimary,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // 预览区：一条用户气泡 + 两段正文
        Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, previewScale),
            ) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors2.bubble)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("预览文字大小", style = previewBubble, color = colors2.textPrimary)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "你可以拖动滑块来调整字体大小。",
                style = previewBody,
                color = colors2.textPrimary,
            )
            Spacer(Modifier.height(20.dp))
            // 替换原先「反馈给 DeepSeek 团队」的示例段落：改成免责声明 + API Key 获取要点，
            // 字号跟随预览缩放，正好让用户看到长文在目标字号下的观感。
            Text(
                text = "本应用为第三方作品，基于 DeepSeek 开放 API，应用免费但需自备 API Key；请认准官网，勿在其他网站填写密钥。",
                style = previewBody,
                color = colors2.textPrimary,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "获取 Key：官网 →「API 开放平台」→「API keys」→ 创建并复制（只显示一次），再回本应用「设置 → 模型设置」粘贴。",
                style = previewBody,
                color = colors2.textPrimary,
            )
            }
        }

        // 底部面板
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors2.surface2,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "跟随系统",
                        style = DsText.label.copy(fontSize = 16.sp),
                        color = colors2.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    GreenSwitch(followSystem) { enabled ->
                        followSystem = enabled
                        onSelect(if (enabled) 0f else steps[index].first)
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("A", style = DsText.caption.copy(fontSize = 14.sp), color = colors2.textPrimary)
                    StepSlider(
                        index = index,
                        count = steps.size,
                        onChange = { i ->
                            if (i != index) {
                                index = i
                                followSystem = false
                                onSelect(steps[i].first)
                            }
                        },
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                    )
                    Text("A", style = DsText.h2.copy(fontSize = 20.sp), color = colors2.textPrimary)
                }

                Text(
                    text = if (followSystem) "跟随系统" else steps[index].second,
                    style = DsText.caption.copy(fontSize = 12.sp),
                    color = colors2.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
    }
}


/**
 * 自绘档位条：一条从最左贯到最右的灰线 + 均匀刻度点 + 白色圆点滑块。
 * 不用 Material3 的 Slider，是因为它两端有 inset、滑块两侧有 gap，怎么调都留缝。
 */
@Composable
private fun StepSlider(
    index: Int,
    count: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    var widthPx by remember { mutableStateOf(1f) }
    fun pick(x: Float): Int =
        (x / widthPx * (count - 1)).roundToInt().coerceIn(0, count - 1)

    Box(
        modifier = modifier
            .height(36.dp)
            .onGloballyPositioned { widthPx = it.size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(count) {
                detectTapGestures { o ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    onChange((o.x / w * (count - 1)).roundToInt().coerceIn(0, count - 1))
                }
            }
            .pointerInput(count) {
                detectHorizontalDragGestures { change, _ ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    onChange((change.position.x / w * (count - 1)).roundToInt().coerceIn(0, count - 1))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val cy = size.height / 2f
            val w = size.width
            drawLine(
                color = colors.outline,
                start = Offset(0f, cy),
                end = Offset(w, cy),
                strokeWidth = 16.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val frac = if (count > 1) index.toFloat() / (count - 1) else 0f
            drawLine(
                color = colors.textTertiary,
                start = Offset(0f, cy),
                end = Offset(w * frac, cy),
                strokeWidth = 16.dp.toPx(),
                cap = StrokeCap.Round,
            )
            for (i in 0 until count) {
                val x = if (count > 1) w * i / (count - 1) else w / 2
                drawCircle(
                    color = if (i <= index) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
                    radius = 5.dp.toPx(),
                    center = Offset(x, cy),
                )
            }
        }
        val density = LocalDensity.current
        val frac = if (count > 1) index.toFloat() / (count - 1) else 0f
        val thumbX = with(density) { (widthPx * frac).toDp() }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbX - 8.dp)
                .size(16.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.White),
        )
    }
}

/* ------------------------------ 字体（类型 / 大小 / 字重） ------------------------------ */

/**
 * 字体设置二级页。三块：
 * 1. 字体类型——系统默认 / 内置思源宋体 / 用户导入的字体 / 导入新文件；
 * 2. 字体大小——沿用原来的六档（0 = 跟随系统）；
 * 3. 字重——全局正文加粗，问候语固定宋体 Bold 不受此开关影响。
 */
@Composable
fun FontSettingsScreen(
    fontPath: String,
    fontPaths: List<String>,
    fontBold: Boolean,
    fontScale: Float,
    onBack: () -> Unit,
    onPickFont: () -> Unit,
    onSelectSystem: () -> Unit,
    onSelectBuiltin: () -> Unit,
    onSelectFont: (String) -> Unit,
    onDeleteFonts: (List<String>) -> Unit,
    onBoldChange: (Boolean) -> Unit,
    onScaleChange: (Float) -> Unit,
) {
    val colors = DsTheme.colors
    val steps = listOf(
        0.85f to "小",
        0.925f to "较小",
        1.0f to "标准",
        1.1f to "较大",
        1.2f to "大",
        1.3f to "特大",
    )
    var followSystem by remember { mutableStateOf(fontScale == 0f) }
    var index by remember {
        val found = steps.indexOfFirst { kotlin.math.abs(it.first - fontScale) < 0.01f }
        mutableStateOf(if (found >= 0) found else 2)
    }
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    val builtin = io.github.bancott.deepport.ui.theme.DsFonts.isBuiltin(fontPath)
    val imported = fontPaths.filterNot { io.github.bancott.deepport.ui.theme.DsFonts.isBuiltin(it) }

    // 退出编辑时清空勾选，避免下次进来残留
    fun exitEditing() {
        editing = false
        selected = emptySet()
    }

    SettingsSubPage("字体", onBack) {
        // 导入放最上面：以后每导入一个就在下面追加一行
        Card {
            RowItem(
                title = "导入字体文件…",
                showChevron = true,
                onClick = onPickFont,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "字体类型",
                style = DsText.caption.copy(fontSize = 13.sp),
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (editing) {
                Text(
                    text = "删除 (${selected.size})",
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = if (selected.isEmpty()) colors.textTertiary else colors.danger,
                    modifier = Modifier
                        .then(
                            if (selected.isEmpty()) Modifier
                            else Modifier.clickable {
                                onDeleteFonts(selected.toList())
                                exitEditing()
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(
                    text = "完成",
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = colors.primary,
                    modifier = Modifier
                        .clickable { exitEditing() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            } else if (imported.isNotEmpty()) {
                Text(
                    text = "编辑",
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = colors.primary,
                    modifier = Modifier
                        .clickable {
                            editing = true
                            selected = emptySet()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        Card {
            RowItem(
                title = "系统默认",
                value = if (fontPath.isBlank()) "✓" else null,
                showChevron = false,
                titleColor = if (editing) colors.textTertiary else null,
                onClick = if (editing) null else onSelectSystem,
            )
            RowItem(
                title = "思源宋体",
                value = if (builtin) "✓" else null,
                showChevron = false,
                titleColor = if (editing) colors.textTertiary else null,
                onClick = if (editing) null else onSelectBuiltin,
            )
            imported.forEach { path ->
                val name = io.github.bancott.deepport.ui.theme.DsFonts.displayName(path)
                if (editing) {
                    RowItem(
                        title = name,
                        showChevron = false,
                        leading = { SelectDot(path in selected) },
                        onClick = {
                            selected = if (path in selected) selected - path else selected + path
                        },
                    )
                } else {
                    RowItem(
                        title = name,
                        value = if (path == fontPath) "✓" else null,
                        showChevron = false,
                        onClick = { onSelectFont(path) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "字体大小",
                style = DsText.caption.copy(fontSize = 13.sp),
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
        }
        Card {
            RowItem(
                title = "跟随系统",
                showChevron = false,
                trailing = {
                    io.github.bancott.deepport.ui.common.DsSwitch(
                        checked = followSystem,
                        onCheckedChange = { enabled ->
                            followSystem = enabled
                            onScaleChange(if (enabled) 0f else steps[index].first)
                        },
                    )
                },
                onClick = null,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = steps.first().second,
                    style = DsText.caption.copy(fontSize = 12.sp),
                    color = colors.textTertiary,
                )
                androidx.compose.material3.Slider(
                    value = index.toFloat(),
                    onValueChange = { v ->
                        index = v.toInt().coerceIn(0, steps.size - 1)
                        followSystem = false
                        onScaleChange(steps[index].first)
                    },
                    valueRange = 0f..(steps.size - 1).toFloat(),
                    steps = steps.size - 2,
                    enabled = !followSystem,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                Text(
                    text = steps.last().second,
                    style = DsText.caption.copy(fontSize = 12.sp),
                    color = colors.textTertiary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "字重",
                style = DsText.caption.copy(fontSize = 13.sp),
                color = colors.textSecondary,
            )
        }
        Card {
            RowItem(
                title = "正文加粗",
                showChevron = false,
                trailing = { io.github.bancott.deepport.ui.common.DsSwitch(fontBold, onBoldChange) },
                onClick = { onBoldChange(!fontBold) },
            )
        }
        Text(
            text = "问候语固定使用思源宋体加粗，不受此开关影响。",
            style = DsText.caption.copy(fontSize = 12.sp),
            color = colors.textTertiary,
            modifier = Modifier.padding(start = 32.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        )
    }
}

/** 批量删除时的勾选圆点：选中为主色实心 + 白色对勾 */
@Composable
private fun SelectDot(selected: Boolean) {
    val colors = DsTheme.colors
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        if (selected) {
            drawCircle(colors.primary)
            val mark = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.68f)
                lineTo(size.width * 0.73f, size.height * 0.34f)
            }
            drawPath(
                path = mark,
                color = Color.White,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        } else {
            drawCircle(
                color = colors.outline,
                radius = size.minDimension / 2f - 1.dp.toPx(),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}

/** 目录递归求大小（不存在的目录算 0） */
private fun dirSize(dir: java.io.File): Long {
    if (!dir.exists()) return 0L
    return runCatching {
        dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)
}

/** 10.4MB / 512KB */
private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.2fGB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1fMB", bytes / 1024.0 / 1024)
    bytes >= 1024L -> String.format(java.util.Locale.US, "%dKB", bytes / 1024)
    else -> "${bytes}B"
}
