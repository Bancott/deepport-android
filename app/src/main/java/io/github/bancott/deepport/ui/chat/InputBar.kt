package io.github.bancott.deepport.ui.chat

import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.SvgIcon
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import io.github.bancott.deepport.ui.common.AppText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.SendCircleGlyph
import io.github.bancott.deepport.ui.common.DeepThinkGlyph
import io.github.bancott.deepport.ui.common.DsAssistChip
import io.github.bancott.deepport.ui.common.GlobeGlyph
import io.github.bancott.deepport.ui.common.KeyboardGlyph
import io.github.bancott.deepport.ui.common.PlusCircleGlyph
import io.github.bancott.deepport.ui.common.SendArrowGlyph
import io.github.bancott.deepport.ui.common.StopSquareGlyph
import io.github.bancott.deepport.ui.common.VoiceGlyph
import io.github.bancott.deepport.ui.theme.DsDimen
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/**
 * 官方输入卡（本项目的视觉重心）：
 * - 376dp 宽、圆角 28dp、1dp 描边、左右 12dp 外边距
 * - 第一行：文本框 / 按住说话 / 转写中
 * - 第二行：深度思考 + 智能搜索 + 加号 + 麦克风 + 发送/停止
 */
@Composable
fun DsInputBar(
    state: InputUiState,
    generating: Boolean,
    modifier: Modifier = Modifier,
    attachOpen: Boolean = false,
    editing: Boolean = false,
    onCancelEdit: () -> Unit = {},
    onTextChange: (String) -> Unit = {},
    onToggleDeepThinking: () -> Unit = {},
    onToggleSmartSearch: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onRemoveAttachment: (AttachmentUi) -> Unit = {},
    onToggleMode: () -> Unit = {},
    onDismissTranscribedNotice: () -> Unit = {},
    onVoiceStart: () -> Unit = {},
    onVoiceCancelChange: (Boolean) -> Unit = {},
    onVoiceEnd: (Boolean) -> Unit = {},
    onSend: () -> Unit = {},
    onStop: () -> Unit = {},
    dshMode: Boolean = false,
    modelLabel: String = "模型与强度",
    permissionLabel: String = "工作区写入",
    onPermissionClick: () -> Unit = {},
    modelInitial: String = "默",
    onModelClick: () -> Unit = {},
    onPermissionBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onModelBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    permissionIconRes: Int? = null,
) {
    val colors = DsTheme.colors
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // 转写提示（成功或失败）统一走头部块样式：失败时文本框是空的，也照样显示
    val noticeVisible = state.transcribedNotice != null && !editing
    // 点「修改并创建分支」后输入栏自动抬起：请求焦点并唤起键盘
    LaunchedEffect(editing) {
        if (editing) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }
    Surface(
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = DsDimen.InputHorizontalPadding)
            // 左右下三边阴影：elevation 阴影本身下沉，顶部几乎不出现。
            // 深色底上黑色阴影更弱，需要更大的 elevation 与 alpha 才看得出层次。
            .shadow(
                elevation = if (colors.bg.luminance() < 0.5f) 20.dp else 12.dp,
                shape = RoundedCornerShape(DsDimen.InputCornerRadius),
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (colors.bg.luminance() < 0.5f) 0.42f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (colors.bg.luminance() < 0.5f) 0.62f else 0.26f),
            ),
        shape = RoundedCornerShape(DsDimen.InputCornerRadius),
        color = colors.surface1,
        border = BorderStroke(1.dp, colors.outline),
    ) {
    Column {
    // 编辑状态与“语音识别后转写编辑”共用分支样式头部；普通按住说话保持原样。
    if (editing) {
        Box(
            Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
        ) {
            EditingNotice(onCancel = onCancelEdit)
        }
    } else if (noticeVisible) {
        Box(
            Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
        ) {
            TranscribedEditNotice(
                text = state.transcribedNotice.orEmpty(),
                onDismiss = onDismissTranscribedNotice,
            )
        }
    }
    Column(
        modifier = Modifier.padding(
            start = 12.dp,
            end = 10.dp,
            // 状态块自身带 4dp 上边距，正文与块之间再留 10dp
            top = if (editing || noticeVisible) 10.dp else 16.dp,
            bottom = 12.dp,
        ),
    ) {

            if (state.attachments.isNotEmpty()) {
                PendingAttachmentRow(
                    items = state.attachments,
                    onRemove = onRemoveAttachment,
                )
            }

            // 官方建议词条行：带附件且未输入文字时，文本行上方出现「这是什么 →」等提示 pills
            // （导入文件时对话框状态.jpg），1dp 描边全圆角胶囊、横向可滑
            if (state.attachments.isNotEmpty() && state.text.isEmpty()) {
                SuggestionRow(onPick = onTextChange)
                Spacer(Modifier.height(10.dp))
            }

            when {
                state.transcribing -> TranscribingRow()
                state.mode == InputMode.Voice -> HoldToTalkRow(
                    onStart = onVoiceStart,
                    onCancelChange = onVoiceCancelChange,
                    onEnd = onVoiceEnd,
                )
                else -> InputTextField(
                    text = state.text,
                    onTextChange = onTextChange,
                    focusRequester = focusRequester,
                    keyboardVisible = keyboardVisible,
                )
            }

            Spacer(Modifier.height(20.dp))

            ActionRow(
                state = state,
                generating = generating,
                attachOpen = attachOpen,
                onToggleDeepThinking = onToggleDeepThinking,
                onToggleSmartSearch = onToggleSmartSearch,
                onAttachClick = onAttachClick,
                onToggleMode = onToggleMode,
                onSend = onSend,
                onStop = onStop,
                dshMode = dshMode,
                modelLabel = modelLabel,
                permissionLabel = permissionLabel,
                onPermissionClick = onPermissionClick,
                modelInitial = modelInitial,
                onModelClick = onModelClick,
                onPermissionBounds = onPermissionBounds,
                onModelBounds = onModelBounds,
                permissionIconRes = permissionIconRes,
            )
        }
        }
    }
}

/** 官方建议词条（导入文件时对话框状态.jpg）：带附件时的快捷提问 pills */
private val SuggestionPrompts = listOf("分析一下", "总结", "答案是什么", "解释一下")

@Composable
private fun SuggestionRow(onPick: (String) -> Unit) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SuggestionPrompts.forEach { prompt ->
            Row(
                modifier = Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, colors.outline, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onPick(prompt) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = prompt,
                    style = DsText.bodyTight.copy(fontSize = 13.sp),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "→",
                    style = DsText.bodyTight.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                )
            }
        }
    }
}

/** 分支编辑头部：分支图标 + 16sp 标题 + 30dp 圆形关闭钮。 */
@Composable
private fun EditingNotice(onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val colors = DsTheme.colors
    InputModeHeader(modifier = modifier) {
        SvgIcon(
            R.drawable.ic_branch_outline_20,
            tint = colors.primary,
            size = 16.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "修改并创建分支",
            style = DsText.bodyTight.copy(fontSize = 16.sp),
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        CircleIconButton(
            contentDescription = "取消编辑",
            onClick = onCancel,
            size = 30.dp,
            containerColor = colors.surface1,
        ) {
            SvgIcon(
                R.drawable.ic_close_outline_16,
                tint = colors.textSecondary,
                size = 16.dp,
            )
        }
    }
}

@Composable
private fun TranscribedEditNotice(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    InputModeHeader(modifier = modifier) {
        VoiceGlyph(color = colors.primary, iconSize = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = DsText.bodyTight.copy(fontSize = 16.sp),
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        CircleIconButton(
            contentDescription = "关闭转写提示",
            onClick = onDismiss,
            size = 30.dp,
            containerColor = colors.surface1,
        ) {
            SvgIcon(
                R.drawable.ic_close_outline_16,
                tint = colors.textSecondary,
                size = 16.dp,
            )
        }
    }
}

@Composable
private fun InputModeHeader(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = DsTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 等距内缩：卡片圆角 28dp、内缩 4dp，块顶角同心 = 24dp
            .height(41.dp)
            .clip(
                RoundedCornerShape(
                    topStart = 24.dp,
                    topEnd = 24.dp,
                    bottomStart = 4.dp,
                    bottomEnd = 4.dp,
                ),
            )
            .background(colors.primaryContainer)
            .padding(start = 14.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 「按住说话」保持原样：进入语音模式时不加灰色头部，长按标题即开始录音。
 */
@Composable
private fun HoldToTalkRow(
    onStart: () -> Unit,
    onCancelChange: (Boolean) -> Unit,
    onEnd: (Boolean) -> Unit,
) {
    val colors = DsTheme.colors
    val cancelThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "按住说话",
            style = DsText.bodyTight,
            color = colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        onStart()
                        var cancel = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dragging = change.position.y - down.position.y < -cancelThreshold
                            if (dragging != cancel) {
                                cancel = dragging
                                onCancelChange(cancel)
                            }
                            change.consume()
                        }
                        onEnd(cancel)
                    }
                }
                .padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun InputTextField(
    text: String,
    onTextChange: (String) -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    keyboardVisible: Boolean = false,
) {
    val colors = DsTheme.colors
    // 外部回填（例如点「修改并创建分支」）时把光标放到文本结尾，
    // 否则 String 版 BasicTextField 会默认落在开头。
    var fieldValue by remember {
        mutableStateOf(
            androidx.compose.ui.text.input.TextFieldValue(
                text,
                androidx.compose.ui.text.TextRange(text.length),
            ),
        )
    }
    LaunchedEffect(text) {
        if (fieldValue.text != text) {
            fieldValue = androidx.compose.ui.text.input.TextFieldValue(
                text,
                androidx.compose.ui.text.TextRange(text.length),
            )
        }
    }
    BasicTextField(
        value = fieldValue,
        onValueChange = { value ->
            fieldValue = value
            onTextChange(value.text)
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 26.dp)
            .padding(start = 6.dp)
            .then(
                if (focusRequester != null) {
                    Modifier.focusRequester(focusRequester)
                } else {
                    Modifier
                },
            ),
        textStyle = DsText.bodyTight.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.primary),
        maxLines = 5,
        decorationBox = { innerTextField ->
            Box {
                if (text.isEmpty()) {
                    Text(
                        text = if (keyboardVisible) "发消息" else "发消息或按住说话",
                        style = DsText.bodyTight,
                        color = colors.textTertiary,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun TranscribingRow() {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VoiceGlyph(color = colors.primary, iconSize = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "正在转写…",
            style = DsText.bodyTight,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun TranscribedNotice(
    text: String,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.primaryContainer)
            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = DsText.caption.copy(fontSize = 12.sp),
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        CircleIconButton(
            contentDescription = "关闭转写提示",
            onClick = onDismiss,
            size = 24.dp,
        ) {
            SvgIcon(
                R.drawable.ic_close_outline_16,
                tint = colors.textSecondary,
                size = 14.dp,
            )
        }
    }
}

@Composable
private fun ActionRow(
    state: InputUiState,
    generating: Boolean,
    attachOpen: Boolean,
    onToggleDeepThinking: () -> Unit,
    onToggleSmartSearch: () -> Unit,
    onAttachClick: () -> Unit,
    onToggleMode: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    dshMode: Boolean,
    modelLabel: String,
    permissionLabel: String,
    onPermissionClick: () -> Unit,
    modelInitial: String,
    onModelClick: () -> Unit,
    onPermissionBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    onModelBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    permissionIconRes: Int?,
) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dshMode) {
            Box(Modifier.onGloballyPositioned { onModelBounds(it.boundsInWindow()) }) {
                DsAssistChip(
                    label = modelLabel,
                    selected = true,
                    onClick = onModelClick,
                    iconRes = R.raw.chip_think,
                    fixedWidth = 100.dp,
                    marquee = true,
                )
            }
        } else {
            DsAssistChip(
                label = "深度思考",
                selected = state.deepThinking,
                onClick = onToggleDeepThinking,
                iconRes = R.raw.chip_think,
            )
        }

        Spacer(Modifier.width(8.dp))

        if (dshMode) {
            Box(
                Modifier.onGloballyPositioned { onPermissionBounds(it.boundsInWindow()) },
            ) {
                DsAssistChip(
                    label = permissionLabel,
                    selected = true,
                    onClick = onPermissionClick,
                    icon = { color ->
                        SvgIcon(
                            permissionIconRes ?: R.drawable.ic_redirect_regular,
                            tint = color,
                            size = 16.dp,
                        )
                    },
                    danger = permissionLabel == "完全权限",
                    fixedWidth = 100.dp,
                    marquee = true,
                )
            }
        } else {
            DsAssistChip(
                label = "智能搜索",
                selected = state.smartSearch,
                onClick = onToggleSmartSearch,
                iconRes = R.raw.chip_globe,
            )
        }

        Spacer(Modifier.weight(1f))

        // 加号：面板展开时转 45° 变成叉号。
        // 官方 ChatInputAddActionButton 用的是 animateFloatAsState(target, spec = null)，
        // 即默认 spring(dampingRatio 1.0, stiffness 1500)，代码里没有毫秒数。
        val plusRotation by animateFloatAsState(
            targetValue = if (attachOpen) 45f else 0f,
            label = "attachPlusRotation",
        )
        // 官方操作行高 32dp：图标 26dp 居中，触摸盒同为 32dp（64dp 的触摸层不会撑高行）；
        // 右侧按钮中心距 44dp（32dp 盒 + 12dp 间距，官方实测 269.8/313.8/357.8 均匀分布）
        CircleIconButton(
            contentDescription = if (attachOpen) "收起附件" else "添加附件",
            onClick = onAttachClick,
            size = 32.dp,
        ) {
            Box(Modifier.rotate(plusRotation)) {
                PlusCircleGlyph(color = colors.textPrimary, iconSize = 26.dp)
            }
        }

        Spacer(Modifier.width(12.dp))

        // 语音按钮常驻第二位（官方发送态三钮并存：加号/语音/发送，导入文件时对话框状态.jpg），
        // 文本/语音模式就地切换图标。
        CircleIconButton(
            contentDescription = if (state.mode == InputMode.Text) {
                "切换到按住说话"
            } else {
                "切换到键盘输入"
            },
            onClick = onToggleMode,
            size = 32.dp,
        ) {
            if (state.mode == InputMode.Text) {
                VoiceGlyph(color = colors.textPrimary, iconSize = 26.dp)
            } else {
                KeyboardGlyph(color = colors.textPrimary, iconSize = 26.dp)
            }
        }

        // 发送：可发送时作为第三颗按钮“新增”出来——31dp 蓝色实心圆↑（官方实测 31.3dp）
        if (state.canSend && !generating) {
            Spacer(Modifier.width(12.dp))
            CircleIconButton(
                contentDescription = "发送",
                onClick = onSend,
                size = 32.dp,
            ) {
                SendCircleGlyph(
                    background = colors.primary,
                    arrowColor = colors.onPrimary,
                    iconSize = 31.dp,
                )
            }
        }

        // 生成中：第三颗位置换成停止（30dp 实心圆）
        if (generating) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                SendOrStopButton(
                    generating = true,
                    enabled = true,
                    onSend = onSend,
                    onStop = onStop,
                )
            }
        }
    }
}

@Composable
private fun SendOrStopButton(
    generating: Boolean,
    enabled: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = DsTheme.colors
    val label = if (generating) "停止生成" else "发送"
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (enabled) colors.primary else colors.primary.copy(alpha = 0.35f))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onClick = { if (generating) onStop() else onSend() },
            )
            .semantics { contentDescription = label }
            .padding(0.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (generating) {
            StopSquareGlyph(color = Color.White, iconSize = 15.dp)
        } else {
            SendArrowGlyph(color = Color.White, iconSize = 14.dp)
        }
    }
}















