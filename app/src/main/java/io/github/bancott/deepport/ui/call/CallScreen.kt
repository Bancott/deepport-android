package io.github.bancott.deepport.ui.call

import android.app.Activity
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.chat.CallPhase
import io.github.bancott.deepport.ui.chat.CallUiState
import io.github.bancott.deepport.ui.chat.MessageUi
import io.github.bancott.deepport.ui.chat.NumberedSource
import io.github.bancott.deepport.ui.chat.SourcesSheet
import io.github.bancott.deepport.ui.chat.numberedSources
import io.github.bancott.deepport.ui.chat.web.WebChatList
import io.github.bancott.deepport.ui.common.AppText as Text
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsDarkColors
import io.github.bancott.deepport.ui.theme.DsLightColors
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.LocalDsColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 当前会话的语音通话页。
 *
 * 大光球视图和字幕视图共用一个消息 WebView：展开时用不透明光球场景盖住它，
 * 点「文」或把大光球向下拖就露出当前会话的完整聊天记录；「文」在字幕视图里
 * 变成小光球，再把小光球向上拖（或点上箭头）回到大光球。
 */
@Composable
fun CallScreen(
    title: String,
    call: CallUiState,
    messages: List<MessageUi>,
    sessionTokens: Int,
    isGenerating: Boolean,
    voiceTone: String,
    smartSearch: Boolean,
    isDarkTheme: Boolean,
    onHangup: () -> Unit,
    onToggleMute: () -> Unit = {},
    onToggleCaptions: () -> Unit = {},
    onInterrupt: () -> Unit = {},
    onSmartSearchChange: (Boolean) -> Unit = {},
    onVoiceToneChange: (String) -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    onOpenCodeViewer: (String, String, String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    var showHangupDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var sourcesSheet by remember { mutableStateOf<List<NumberedSource>?>(null) }

    val dsColors = if (isDarkTheme) DsDarkColors else DsLightColors
    // 通话页和消息区使用同一块底色，收起光球露出消息时不会出现第二种背景。
    val callColors = (if (isDarkTheme) CallDarkColors else CallLightColors).copy(bg = dsColors.bg)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // 0 = 大光球展开态，1 = 小光球字幕态。拖动时直接跟手，点按/松手后由补间动画接管。
    var progress by remember { mutableFloatStateOf(if (call.captionsVisible) 1f else 0f) }
    val progressRunner = remember { object { var job: Job? = null } }
    fun animateProgress(target: Float, durationMillis: Int = 340) {
        progressRunner.job?.cancel()
        progressRunner.job = scope.launch {
            animate(
                initialValue = progress,
                targetValue = target,
                animationSpec = tween(durationMillis, easing = FastOutSlowInEasing),
            ) { value, _ ->
                progress = value
            }
        }
    }
    LaunchedEffect(call.captionsVisible) {
        animateProgress(if (call.captionsVisible) 1f else 0f)
    }

    // 刚接通的一瞬间，光球从“接通中”的较大尺寸平滑缩回正常尺寸。
    val connectionShrink = remember { Animatable(1.16f) }
    var wasConnected by remember { mutableStateOf(false) }
    LaunchedEffect(call.connected) {
        if (call.connected) {
            if (!wasConnected) {
                connectionShrink.snapTo(1.16f)
                connectionShrink.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
            }
        } else {
            connectionShrink.snapTo(1.16f)
        }
        wasConnected = call.connected
    }

    // 这些块的位置只由固定布局决定；动画只改块内的图形。
    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    var contentBounds by remember { mutableStateOf<Rect?>(null) }
    var controlRowBounds by remember { mutableStateOf<Rect?>(null) }
    val expandedStatusShown by remember { derivedStateOf { progress < StatusExpandedHideAt } }
    val collapsedStatusShown by remember { derivedStateOf { progress > StatusCollapsedShowAt } }

    BackHandler(enabled = call.active && !showSettings && !showHangupDialog) {
        showHangupDialog = true
    }

    // 通话页跟随 App 的深浅主题；状态栏/导航栏图标也跟着背景一起切换，
    // 退出通话时再按主主题恢复。
    val view = LocalView.current
    DisposableEffect(isDarkTheme) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !isDarkTheme
        controller?.isAppearanceLightNavigationBars = !isDarkTheme
        onDispose {
            controller?.isAppearanceLightStatusBars = !isDarkTheme
            controller?.isAppearanceLightNavigationBars = !isDarkTheme
        }
    }

    CompositionLocalProvider(
        LocalDsColors provides dsColors,
        LocalCallColors provides callColors,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(callColors.bg)
                .onGloballyPositioned { rootBounds = it.boundsInRoot() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                CallHeader(
                    title = title.ifBlank { "新对话" },
                    call = call,
                    onSettingsClick = { showSettings = true },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { contentBounds = it.boundsInRoot() },
                ) {
                    // 字幕视图始终挂载消息 WebView；展开态由不透明遮罩盖住。
                    WebChatList(
                        messages = messages,
                        onOpenLink = onOpenLink,
                        pendingReading = false,
                        thinkingEnabled = false,
                        sessionTokens = sessionTokens,
                        modifier = Modifier.fillMaxSize(),
                        generating = isGenerating,
                        conversationKey = "chat-" + (messages.firstOrNull()?.id ?: "new"),
                        onOpenCodeViewer = onOpenCodeViewer,
                        onMessageAction = { message, action ->
                            if (action.startsWith("citation:")) {
                                val numbers = action.removePrefix("citation:")
                                    .split(',')
                                    .mapNotNull { it.trim().toIntOrNull() }
                                    .distinct()
                                sourcesSheet = numberedSources(message, numbers)
                            } else if (action == "sources") {
                                sourcesSheet = numberedSources(message, null)
                            }
                        },
                        callMode = true,
                    )
                    if (!call.captionsVisible) {
                        // 遮挡聊天内容时也拦截触摸，避免点到看不见的消息。
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                },
                        )
                    }
                    // 随光球下移逐渐露出字幕。只画不占布局，因此不会挤动任何块。
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = 1f - progress }
                            .background(callColors.bg),
                    )
                    // 字幕态底部羽化：底色块上移到「轻触打断」上方一点（纯色从距底
                    // 57dp 开始，正好在提示 pill 顶上方约 13dp），上缘 27dp 透明→底色渐变，
                    // 滚动内容柔和淡出，不再被底栏平直切断。
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(84.dp)
                            .graphicsLayer { alpha = progress }
                            .background(
                                Brush.verticalGradient(
                                    0f to callColors.bg.copy(alpha = 0f),
                                    0.32f to callColors.bg,
                                    1f to callColors.bg,
                                ),
                            ),
                    )
                }

                CallFooter(
                    call = call,
                    progress = { progress },
                    onControlRowPositioned = { controlRowBounds = it },
                    onToggleMute = onToggleMute,
                    onHangup = { onHangup() },
                    onToggleCaptions = onToggleCaptions,
                )
            }

            val root = rootBounds
            val content = contentBounds
            val row = controlRowBounds
            if (root != null && content != null && row != null) {
                val localContentCenter = Offset(
                    content.center.x - root.left,
                    content.center.y - root.top,
                )
                val localRowTop = row.top - root.top
                val localRowCenter = Offset(
                    row.center.x - root.left,
                    row.center.y - root.top,
                )
                val containerSizePx = root.width * 0.96f
                val expandedCenter = Offset(
                    localContentCenter.x,
                    localContentCenter.y - with(density) { 23.dp.toPx() },
                )
                val finalCenter = Offset(
                    localRowCenter.x,
                    localRowCenter.y + with(density) { 8.dp.toPx() },
                )
                val baseCorePx = containerSizePx * CallOrbCoreRatio
                val finalCorePx = with(density) { 64.dp.toPx() }
                val pathLengthPx = finalCenter.y - expandedCenter.y
                if (pathLengthPx > 1f) {
                    CallOrbLayer(
                        phase = call.phase,
                        progress = { progress },
                        connectionShrink = { connectionShrink.value },
                        expandedCenter = expandedCenter,
                        finalCenter = finalCenter,
                        containerSizePx = containerSizePx,
                        baseCorePx = baseCorePx,
                        finalCorePx = finalCorePx,
                        pathLengthPx = pathLengthPx,
                        captionsVisible = call.captionsVisible,
                        onDragStart = { progressRunner.job?.cancel() },
                        onDragProgress = { value -> progress = value },
                        onDragEnd = { flingVelocityPxPerSec ->
                            val flingThresholdPx = with(density) { CallOrbFlingThreshold.toPx() }
                            val collapseNow = when {
                                flingVelocityPxPerSec > flingThresholdPx -> true
                                flingVelocityPxPerSec < -flingThresholdPx -> false
                                else -> progress > 0.5f
                            }
                            if (collapseNow != call.captionsVisible) {
                                onToggleCaptions()
                            } else {
                                animateProgress(if (call.captionsVisible) 1f else 0f, 280)
                            }
                        },
                        onOrbTap = onToggleCaptions,
                    )

                    if (!call.captionsVisible && expandedStatusShown) {
                        FloatingCallStatus(
                            call = call,
                            onInterrupt = onInterrupt,
                            anchorTopPx = expandedCenter.y +
                                containerSizePx * CallOrbRestingScale / 2f +
                                with(density) { 26.dp.toPx() },
                            anchorBottomPx = null,
                            alpha = {
                                ((StatusExpandedHideAt - progress) / StatusExpandedFadeSpan)
                                    .coerceIn(0f, 1f)
                            },
                        )
                    }
                    if (call.captionsVisible && collapsedStatusShown) {
                        FloatingCallStatus(
                            call = call,
                            onInterrupt = onInterrupt,
                            anchorTopPx = 0f,
                            anchorBottomPx = localRowTop - with(density) { 4.dp.toPx() },
                            alpha = {
                                ((progress - StatusCollapsedShowAt) / StatusCollapsedFadeSpan)
                                    .coerceIn(0f, 1f)
                            },
                        )
                    }
                }
            }

            sourcesSheet?.let { list ->
                SourcesSheet(
                    sources = list,
                    onDismiss = { sourcesSheet = null },
                    onOpen = { url ->
                        sourcesSheet = null
                        onOpenLink(url)
                    },
                )
            }
        }
    }

    if (showSettings) {
        CallSettingsSheet(
            initialVoice = voiceTone,
            smartSearch = smartSearch,
            darkTheme = isDarkTheme,
            onConfirm = { voice, search ->
                onVoiceToneChange(voice)
                onSmartSearchChange(search)
            },
            onDismiss = { showSettings = false },
        )
    }

    if (showHangupDialog) {
        CompositionLocalProvider(
            LocalDsColors provides dsColors,
            LocalCallColors provides callColors,
        ) {
            HangupConfirmDialog(
                onConfirm = {
                    showHangupDialog = false
                    onHangup()
                },
                onDismiss = { showHangupDialog = false },
            )
        }
    }
}

/* --------------------------------- 顶部 --------------------------------- */

@Composable
private fun CallHeader(
    title: String,
    call: CallUiState,
    onSettingsClick: () -> Unit,
) {
    val colors = LocalCallColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 33.dp, end = 14.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = DsText.titleBar,
                color = colors.text,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 2.dp),
            )
            // 接通前也保留这一行高度，避免计时出现时整个光球区被顶一下。
            Text(
                text = if (call.connected) {
                    "通话中 " + formatCallTime(call.elapsedSeconds)
                } else {
                    ""
                },
                style = DsText.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colors.textSecondary,
            )
        }
        CircleIconButton(
            contentDescription = "通话设置",
            onClick = onSettingsClick,
            size = 44.dp,
        ) {
            // 官方 CallHeader.kt 用 ic_checklist_outline_24 作为通话设置入口。
            SvgIcon(
                resId = R.drawable.ic_checklist_outline_24,
                tint = colors.text,
                size = 24.dp,
            )
        }
    }
}

/* --------------------------------- 光球 --------------------------------- */

private const val CallOrbCoreRatio = 0.70f
/** 接通后大光球的静止比例（相对于展开遮罩的最大尺寸）。 */
private const val CallOrbRestingScale = 0.90f
/** 快速上/下滑的松手速度阈值：超过后不看进度，直接吸附到底部或回到原位。 */
private val CallOrbFlingThreshold = 150.dp
/**
 * 状态文字的淡出/淡入只留在光球还没有碰到它的进度区间里。
 * 否则从底部把光球向上拉时，还没淡完的“正在聆听”会压在光球上。
 */
private const val StatusExpandedHideAt = 0.24f
private const val StatusExpandedFadeSpan = 0.05f
private const val StatusCollapsedShowAt = 0.97f
private const val StatusCollapsedFadeSpan = 0.03f

@Composable
private fun CallOrbVisual(phase: CallPhase, modifier: Modifier = Modifier) {
    val colors = LocalCallColors.current
    val transition = rememberInfiniteTransition(label = "callOrbBreath")
    val breath by transition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.018f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "callOrbScale",
    )
    val tint = when (phase) {
        CallPhase.Thinking -> colors.orbPhaseTints[0]
        CallPhase.Speaking -> colors.orbPhaseTints[1]
        else -> colors.orbPhaseTints[2]
    }

    BoxWithConstraints(
        modifier = modifier.graphicsLayer {
            scaleX = breath
            scaleY = breath
        },
        contentAlignment = Alignment.Center,
    ) {
        val orbSize = maxWidth * CallOrbCoreRatio
        // 贴身内层光晕：半径以当前球半径 r 为基准，整颗球随进度缩放时
        // 光晕范围也按同样比例变化。
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val r = orbSize.toPx() / 2f
            val haloRadius = r * 1.42f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = colors.orbInnerGlow,
                    center = center,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = center,
            )
        }

        Box(
            modifier = Modifier
                .size(orbSize)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CallOrbFluid(phase = phase)
            // 顶部偏左的柔和高光，让球有玻璃/珍珠的立体感
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.5f
                val center = Offset(size.width * 0.36f, size.height * 0.28f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tint.copy(alpha = 0.40f),
                            tint.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = r * 0.9f,
                    ),
                    radius = r * 0.9f,
                    center = center,
                )
            }
            // 亮环：比实线更柔和，并且上暗下亮，和录屏里的球边一致
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 2.2.dp.toPx()
                val r = size.minDimension * 0.5f - stroke / 2f
                drawCircle(
                    brush = Brush.sweepGradient(colors = colors.orbRim),
                    radius = r,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = colors.orbRimSoft,
                    radius = r,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = Stroke(width = stroke * 2.6f),
                )
            }
        }
    }
}

/**
 * 唯一一颗光球：展开态在内容区，字幕态落到底栏中间。
 * 整个光球（含外圈光晕）按进度线性缩放，位置从 [expandedCenter] 线性移动到 [finalCenter]。
 * 它只绘制/拦截自己的区域，不参与主布局，所以标题和免责声明这些块永远不参与重排。
 */
@Composable
private fun CallOrbLayer(
    phase: CallPhase,
    progress: () -> Float,
    connectionShrink: () -> Float,
    expandedCenter: Offset,
    finalCenter: Offset,
    containerSizePx: Float,
    baseCorePx: Float,
    finalCorePx: Float,
    pathLengthPx: Float,
    captionsVisible: Boolean,
    onDragStart: () -> Unit,
    onDragProgress: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onOrbTap: () -> Unit,
) {
    val colors = LocalCallColors.current
    val density = LocalDensity.current
    val containerDp = with(density) { containerSizePx.toDp() }
    val finalScale = finalCorePx / baseCorePx
    fun dragScale(progress: Float): Float =
        CallOrbRestingScale + (finalScale - CallOrbRestingScale) * progress
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragProgress by rememberUpdatedState(onDragProgress)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val interactionSource = remember { MutableInteractionSource() }

    Box(modifier = Modifier.fillMaxSize()) {
        // 外层大范围光晕。光晕半径 = 当前球半径 × 2.0，约为此前外圈范围的 1.4 倍；
        // 这里不再受球形容器裁切，因此可以向外扩散得更远。整层透明、不拦触摸。
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress()
            val scale = dragScale(p) * connectionShrink()
            val center = Offset(
                expandedCenter.x + (finalCenter.x - expandedCenter.x) * p,
                expandedCenter.y + (finalCenter.y - expandedCenter.y) * p,
            )
            val coreRadius = baseCorePx / 2f * scale
            val auraRadius = coreRadius * 2.0f
            // 先画一层略向下偏移的接触阴影，给发光球一个“落点”；它被球体遮住后
            // 只在边缘和下方透出一点暗部，和柔和的光晕叠在一起更有体积感。
            val shadowCenter = Offset(center.x, center.y + coreRadius * 0.10f)
            val shadowRadius = coreRadius * 1.38f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.orbContactShadow, Color.Transparent),
                    center = shadowCenter,
                    radius = shadowRadius,
                ),
                radius = shadowRadius,
                center = shadowCenter,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = colors.orbAura,
                    center = center,
                    radius = auraRadius,
                ),
                radius = auraRadius,
                center = center,
            )
        }
        Box(
            modifier = Modifier
                .size(containerDp)
                .graphicsLayer {
                    val p = progress()
                    val scale = dragScale(p) * connectionShrink()
                    val centerX = expandedCenter.x + (finalCenter.x - expandedCenter.x) * p
                    val centerY = expandedCenter.y + (finalCenter.y - expandedCenter.y) * p
                    translationX = centerX - containerSizePx / 2f
                    translationY = centerY - containerSizePx / 2f
                    scaleX = scale
                    scaleY = scale
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    enabled = captionsVisible,
                    onClick = onOrbTap,
                )
                .pointerInput(containerSizePx, pathLengthPx, finalScale) {
                    val velocityTracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            currentOnDragStart()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val p = progress()
                            val scale = dragScale(p) * connectionShrink()
                            // 光球会随进度被缩放，本地坐标的拖动量要乘回当前图形缩放才是手指位移。
                            val next = (p + dragAmount * scale / pathLengthPx).coerceIn(0f, 1f)
                            currentOnDragProgress(next)
                            // 用“进度对应的球心行程”作为速度坐标，避免球体缩放影响速度计算。
                            velocityTracker.addPosition(
                                change.uptimeMillis,
                                Offset(next * pathLengthPx, 0f),
                            )
                        },
                        onDragEnd = {
                            // 补一个松手时刻的采样：如果手指在松手前停住，速度会自然归零。
                            velocityTracker.addPosition(
                                SystemClock.uptimeMillis(),
                                Offset(progress() * pathLengthPx, 0f),
                            )
                            currentOnDragEnd(velocityTracker.calculateVelocity().x)
                        },
                        onDragCancel = { currentOnDragEnd(0f) },
                    )
                }
                .semantics {
                    contentDescription = if (captionsVisible) {
                        "展开通话"
                    } else {
                        "通话光球，向下拖动收起"
                    }
                },
        ) {
            CallOrbVisual(phase = phase, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CallOrbFluid(phase: CallPhase) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslCallOrbFluid(phase = phase)
    } else {
        GradientCallOrbFluid(phase = phase)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslCallOrbFluid(phase: CallPhase) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val source = remember {
        context.resources.openRawResource(R.raw.fluid_blob).bufferedReader().use { it.readText() }
    }
    val shader = remember(source) { runCatching { RuntimeShader(source) }.getOrNull() }
    if (shader == null) {
        GradientCallOrbFluid(phase = phase)
        return
    }
    var fluidTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            fluidTime = ((nowNs - startNs) / 1_000_000_000.0 * 0.8).toFloat()
        }
    }
    val palette = LocalCallColors.current.orbFluid
    Canvas(modifier = Modifier.fillMaxSize()) {
        shader.setFloatUniform("color1", palette[0].red, palette[0].green, palette[0].blue, 1f)
        shader.setFloatUniform("color2", palette[1].red, palette[1].green, palette[1].blue, 1f)
        shader.setFloatUniform("color3", palette[2].red, palette[2].green, palette[2].blue, 1f)
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("offset", 0f, 0.8f)
        shader.setFloatUniform("time", fluidTime)
        shader.setFloatUniform("pixelRatio", density)
        shader.setFloatUniform("scale", 1.74f)
        shader.setFloatUniform("rotation", 0.23333333f)
        shader.setFloatUniform("colorCount", 3f)
        shader.setFloatUniform("grain", 0f)
        shader.setFloatUniform("proportion", 0.45f)
        shader.setFloatUniform("softness", 1f)
        shader.setFloatUniform("shape", 0f)
        shader.setFloatUniform("shapeScale", 0.18f)
        shader.setFloatUniform("distortion", 0.55f)
        shader.setFloatUniform("swirl", 0.08f)
        shader.setFloatUniform("swirlIterations", 10f)
        drawRect(brush = ShaderBrush(shader))
    }
}

/** API 33 以下的退化流体：三团柔光缓慢绕动，保证观感接近且不崩。 */
@Composable
private fun GradientCallOrbFluid(phase: CallPhase) {
    val transition = rememberInfiniteTransition(label = "callOrbFallback")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "callOrbFallbackPhase",
    )
    val palette = LocalCallColors.current.orbFluid
    val base = palette[0]
    val mid = palette[1]
    val deep = palette[2]
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(base)
        val blobs = listOf(
            Triple(0.33f, 0.28f, 0.55f),
            Triple(0.72f, 0.57f, 0.38f),
            Triple(0.48f, 0.82f, 0.35f),
        )
        blobs.forEachIndexed { index, (bx, by, alpha) ->
            val p = (t + index * 0.31f) % 1f
            val angle = p * 2f * Math.PI.toFloat()
            val cx = (bx + 0.10f * kotlin.math.cos(angle)) * size.width
            val cy = (by + 0.08f * kotlin.math.sin(angle)) * size.height
            val r = (0.62f + 0.08f * kotlin.math.sin(angle * 1.7f)) * size.minDimension
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(if (index == 0) base else deep, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r.coerceAtLeast(1f),
                ),
                radius = r.coerceAtLeast(1f),
                center = Offset(cx, cy),
                alpha = alpha * 0.8f,
            )
        }
        drawCircle(
            color = mid.copy(alpha = 0.18f),
            radius = size.minDimension * 0.5f,
            center = Offset(size.width / 2f, size.height / 2f),
        )
    }
}

/* --------------------------------- 状态 --------------------------------- */

@Composable
private fun CallStatus(call: CallUiState, onInterrupt: () -> Unit) {
    when {
        call.muted -> StatusText(text = "你已静音", dots = false)
        call.phase == CallPhase.Speaking -> InterruptHint(onClick = onInterrupt)
        else -> {
            val label = when (call.phase) {
                CallPhase.Connecting -> "接通中"
                CallPhase.Listening -> "正在聆听"
                CallPhase.Thinking -> "正在思考"
                CallPhase.Speaking -> "正在说话"
                CallPhase.Idle -> ""
            }
            StatusText(text = label, dots = label.isNotEmpty())
        }
    }
}

/**
 * 悬浮的状态文字/打断提示。只做整体位移和透明度，不占布局，也不会推动免责声明。
 * [anchorBottomPx] 不为空时以状态底部对齐到该像素位置；否则用顶部对齐。
 */
@Composable
private fun FloatingCallStatus(
    call: CallUiState,
    onInterrupt: () -> Unit,
    anchorTopPx: Float,
    anchorBottomPx: Float?,
    alpha: () -> Float,
) {
    val density = LocalDensity.current
    val statusBoxHeight = 96.dp
    val statusBoxHeightPx = with(density) { statusBoxHeight.toPx() }
    if (anchorBottomPx != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusBoxHeight)
                .graphicsLayer {
                    translationY = anchorBottomPx - statusBoxHeightPx
                    this.alpha = alpha()
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            CallStatus(call = call, onInterrupt = onInterrupt)
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = anchorTopPx
                    this.alpha = alpha()
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            CallStatus(call = call, onInterrupt = onInterrupt)
        }
    }
}

@Composable
private fun StatusText(text: String, dots: Boolean) {
    val colors = LocalCallColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dots) {
            ThreeDots()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = DsText.caption.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = colors.statusText,
        )
    }
}

@Composable
private fun ThreeDots() {
    val colors = LocalCallColors.current
    val transition = rememberInfiniteTransition(label = "callStatusDots")
    val a1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(620, delayMillis = 0), RepeatMode.Reverse),
        label = "callDot1",
    )
    val a2 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(620, delayMillis = 140), RepeatMode.Reverse),
        label = "callDot2",
    )
    val a3 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(620, delayMillis = 280), RepeatMode.Reverse),
        label = "callDot3",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(a1, a2, a3).forEach { alpha ->
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(colors.statusText.copy(alpha = alpha)),
            )
        }
    }
}

@Composable
private fun InterruptHint(onClick: () -> Unit) {
    val colors = LocalCallColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.hintBg)
            .border(1.dp, colors.hintBorder, RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "轻触打断回答" }
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(colors.statusText),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "轻触打断",
            style = DsText.caption.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = colors.statusText,
        )
    }
}

/* --------------------------------- 底栏 --------------------------------- */

@Composable
private fun CallFooter(
    call: CallUiState,
    progress: () -> Float,
    onControlRowPositioned: (Rect) -> Unit,
    onToggleMute: () -> Unit,
    onHangup: () -> Unit,
    onToggleCaptions: () -> Unit,
) {
    val colors = LocalCallColors.current
    val density = LocalDensity.current
    val footerDownShiftPx = with(density) { 8.dp.toPx() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 底栏高度和三个槽位始终固定。光球切换只改变按钮自己的 graphicsLayer，
        // 不触发任何 Row/Column 重新测量，因此免责声明不会跟着颤动。
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .onGloballyPositioned { onControlRowPositioned(it.boundsInRoot()) },
        ) {
            val rightShiftPx = with(density) { maxWidth.toPx() / 2f - 80.dp.toPx() }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                // 左：麦克风。只做轻微下移和缩小，中心始终在左槽位。
                Box(
                    modifier = Modifier.size(80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(CallButtonLayerSize)
                            .graphicsLayer {
                                translationY = footerDownShiftPx * footerPhaseOne(progress())
                                val scale = footerButtonScale(progress())
                                scaleX = scale
                                scaleY = scale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        CallMicButton(
                            muted = call.muted,
                            size = 80.dp,
                            iconSize = 40.dp,
                            onClick = onToggleMute,
                        )
                    }
                }
                // 中：展开态是挂断按钮的起点；字幕态这里留给光球，槽位本身不参与动画。
                Box(modifier = Modifier.size(80.dp))
                // 右：“文”按钮。第一阶段随圆下移而渐隐，第二阶段开始前已经彻底消失。
                Box(
                    modifier = Modifier.size(80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(CallButtonLayerSize)
                            .graphicsLayer {
                                val e1 = footerPhaseOne(progress())
                                translationY = footerDownShiftPx * e1
                                alpha = 1f - e1
                                val scale = 1f - 0.10f * e1
                                scaleX = scale
                                scaleY = scale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        CallRoundButton(
                            contentDescription = "通话字幕",
                            size = 80.dp,
                            enabled = !call.captionsVisible,
                            onClick = onToggleCaptions,
                        ) {
                            // 官方中文通话页使用 ic_text_mode_outline_20（不是文字“文”）。
                            SvgIcon(
                                resId = R.drawable.ic_text_mode_outline_20,
                                tint = colors.controlIcon,
                                size = 40.dp,
                            )
                        }
                    }
                }
            }
            // 挂断按钮作为独立一层盖在槽位上方：它从中间滑到右侧，最后落在“文”原来的位置。
            // 独立一层也保证滑到右侧之后，点击命中的是挂断而不是下面残留的“文”。
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(CallButtonLayerSize)
                        .graphicsLayer {
                            val p = progress()
                            val e1 = footerPhaseOne(p)
                            translationX = rightShiftPx * e1
                            translationY = footerDownShiftPx * e1
                            val scale = footerButtonScale(p)
                            scaleX = scale
                            scaleY = scale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CallHangupButton(
                        size = 80.dp,
                        iconSize = 40.dp,
                        onClick = onHangup,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.graphicsLayer { alpha = progress() }) {
                CallExpandChevron(
                    onClick = onToggleCaptions,
                    enabled = call.captionsVisible,
                )
            }
        }
        Text(
            text = "回答由 AI 生成，仅供参考",
            style = DsText.meta.copy(fontSize = 12.sp),
            color = colors.disclaimer,
            textAlign = TextAlign.Center,
        )
    }
}

private const val FooterPhaseOneFraction = 0.58f

/**
 * 按钮的 graphicsLayer 必须比按钮本身大一圈，阴影才有地方绘制。
 * 只有 80dp 的图层在动画缩放/渐隐时会裁掉向下伸出的阴影。
 */
private val CallButtonLayerSize = 128.dp

/** 第一阶段：挂断右移、文渐隐、三个按钮轻微下移并略微缩小。 */
private fun footerPhaseOne(progress: Float): Float {
    val t = (progress / FooterPhaseOneFraction).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 第一阶段 80dp→72dp；文完全隐藏后，剩下的两个按钮继续 72dp→64dp。 */
private fun footerButtonScale(progress: Float): Float {
    return if (progress <= FooterPhaseOneFraction) {
        1f - 0.10f * footerPhaseOne(progress)
    } else {
        val t = ((progress - FooterPhaseOneFraction) / (1f - FooterPhaseOneFraction))
            .coerceIn(0f, 1f)
        val e2 = t * t * (3f - 2f * t)
        0.90f - 0.10f * e2
    }
}

@Composable
private fun CallMicButton(
    muted: Boolean,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val colors = LocalCallColors.current
    CallRoundButton(
        contentDescription = if (muted) "取消静音" else "静音",
        size = size,
        onClick = onClick,
    ) {
        SvgIcon(
            resId = if (muted) {
                R.drawable.ic_mute_filled_20
            } else {
                R.drawable.ic_mic_filled_20
            },
            tint = colors.controlIcon,
            size = iconSize,
        )
    }
}

@Composable
private fun CallHangupButton(
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val colors = LocalCallColors.current
    CallRoundButton(
        contentDescription = "挂断",
        size = size,
        onClick = onClick,
    ) {
        SvgIcon(
            resId = R.drawable.ic_call_hang_up,
            tint = colors.hangup,
            size = iconSize,
        )
    }
}

@Composable
private fun CallExpandChevron(
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalCallColors.current
    Box(
        modifier = Modifier
            .width(120.dp)
            .height(32.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            )
            .semantics { contentDescription = "展开通话" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .width(26.dp)
                .height(14.dp),
        ) {
            val path = Path().apply {
                moveTo(size.width * 0.16f, size.height * 0.62f)
                lineTo(size.width * 0.5f, size.height * 0.28f)
                lineTo(size.width * 0.84f, size.height * 0.62f)
            }
            drawPath(
                path = path,
                color = colors.statusText.copy(alpha = 0.38f),
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

@Composable
private fun CallRoundButton(
    contentDescription: String,
    size: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalCallColors.current
    Box(
        modifier = Modifier
            .size(size)
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = colors.controlShadow,
                spotColor = colors.controlShadow,
            )
            .clip(CircleShape)
            .background(colors.controlBg)
            .border(1.dp, colors.controlBorder, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(
                    color = if (colors.isDark) Color.White else colors.controlIcon.copy(alpha = 0.15f),
                ),
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/* --------------------------------- 弹窗 --------------------------------- */

@Composable
private fun HangupConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCallColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(312.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.dialogBg),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "是否挂断当前通话？",
                    style = DsText.h2.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium),
                    color = colors.text,
                    textAlign = TextAlign.Center,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.dialogDivider),
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogButton(
                    text = "取消",
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                    rippleColor = colors.textSecondary,
                    onClick = onDismiss,
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(54.dp)
                        .background(colors.dialogDivider),
                )
                DialogButton(
                    text = "确认",
                    color = colors.hangup,
                    modifier = Modifier.weight(1f),
                    // 默认水波纹自己会叠透明度。这里要传红色本体，
                    // 它在白色弹窗上自然合成出的浅红才是 254/238/239；直接传浅红会几乎看不见。
                    rippleColor = colors.hangup,
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun DialogButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    rippleColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = rippleColor),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = DsText.button.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
            color = color,
        )
    }
}

/* --------------------------------- 工具 --------------------------------- */

private fun formatCallTime(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

/**
 * 通话页的两套视觉。深色版沿用之前的配色；浅色版跟随 App 的浅色主题。
 * 两套都走同一套布局、动画和交互，只替换颜色。
 */
private data class CallColors(
    val isDark: Boolean,
    val bg: Color,
    val text: Color,
    val textSecondary: Color,
    val statusText: Color,
    val controlBg: Color,
    val controlBorder: Color,
    val controlIcon: Color,
    val controlShadow: Color,
    val hangup: Color,
    val disclaimer: Color,
    val hintBg: Color,
    val hintBorder: Color,
    val dialogBg: Color,
    val dialogDivider: Color,
    /** 球体流体三色：亮、中、深。 */
    val orbFluid: List<Color>,
    /** 球面高光色：思考中、说话中、其他状态。 */
    val orbPhaseTints: List<Color>,
    /** 球体亮环的环形渐变与外侧柔边。 */
    val orbRim: List<Color>,
    val orbRimSoft: Color,
    /** 贴近球边的一圈内层光晕（半径约为球半径的 1.42 倍）。 */
    val orbInnerGlow: List<Color>,
    /** 向外扩散的大范围柔光（半径约为球半径的 2 倍）。 */
    val orbAura: List<Color>,
    /** 球体下方略向下偏移的接触阴影，给光球增加落点的体积感。 */
    val orbContactShadow: Color,
)

private val CallDarkColors = CallColors(
    isDark = true,
    bg = Color(0xFF0F0F0F),
    text = Color(0xFFF7F7F8),
    textSecondary = Color(0xFF8E9095),
    statusText = Color(0xFFA6A9AF),
    controlBg = Color(0xFF1C1D20),
    controlBorder = Color(0x24FFFFFF),
    controlIcon = Color(0xFFF7F7F8),
    controlShadow = Color.Black.copy(alpha = 0.65f),
    hangup = Color(0xFFF1665C),
    disclaimer = Color(0xFF696C72),
    hintBg = Color(0xFF18191C),
    hintBorder = Color(0x1FFFFFFF),
    dialogBg = Color(0xFF202124),
    dialogDivider = Color(0x1FFFFFFF),
    orbFluid = listOf(Color(0xFFF4FAFF), Color(0xFFBBD9FA), Color(0xFF7BA4E9)),
    orbPhaseTints = listOf(Color(0xFFBFD9FF), Color(0xFFD9EBFF), Color(0xFFC4DDF8)),
    orbRim = listOf(
        Color.White.copy(alpha = 0.60f),
        Color.White.copy(alpha = 0.96f),
        Color.White.copy(alpha = 0.78f),
        Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.60f),
    ),
    orbRimSoft = Color.White.copy(alpha = 0.16f),
    orbInnerGlow = listOf(
        Color(0xFFDDEBFF).copy(alpha = 0.50f),
        Color(0xFFA9C8FF).copy(alpha = 0.30f),
        Color(0xFF7DA7EE).copy(alpha = 0.13f),
        Color.Transparent,
    ),
    orbAura = listOf(
        Color(0xFF9EC5FF).copy(alpha = 0.55f),
        Color(0xFF77A6F8).copy(alpha = 0.36f),
        Color(0xFF5C86E0).copy(alpha = 0.22f),
        Color(0xFF4264B5).copy(alpha = 0.08f),
        Color.Transparent,
    ),
    orbContactShadow = Color.Black.copy(alpha = 0.55f),
)

private val CallLightColors = CallColors(
    isDark = false,
    bg = Color(0xFFFFFFFF),
    text = Color(0xFF101217),
    textSecondary = Color(0xFF666E7F),
    statusText = Color(0xFF60697A),
    controlBg = Color(0xFFFFFFFF),
    controlBorder = Color(0x1F1B2A45),
    controlIcon = Color(0xFF171C27),
    controlShadow = Color(0xFF1D365E).copy(alpha = 0.30f),
    hangup = Color(0xFFE85D55),
    disclaimer = Color(0xFF8C94A4),
    hintBg = Color(0xFFFFFFFF),
    hintBorder = Color(0x201B2A45),
    dialogBg = Color(0xFFFFFFFF),
    dialogDivider = Color(0xFFE6EAF2),
    orbFluid = listOf(Color(0xFFF9FCFF), Color(0xFFB4D3FB), Color(0xFF6F9BE3)),
    orbPhaseTints = listOf(Color(0xFFC1DAFF), Color(0xFFD6E8FF), Color(0xFFCFE0FA)),
    orbRim = listOf(
        Color(0xFF8FAFDF).copy(alpha = 0.55f),
        Color.White.copy(alpha = 0.97f),
        Color(0xFFA7C5EE).copy(alpha = 0.72f),
        Color.White.copy(alpha = 0.85f),
        Color(0xFF8FAFDF).copy(alpha = 0.55f),
    ),
    orbRimSoft = Color(0xFF6F95CD).copy(alpha = 0.14f),
    orbInnerGlow = listOf(
        Color(0xFFF2F8FF).copy(alpha = 0.46f),
        Color(0xFFC7DDFF).copy(alpha = 0.26f),
        Color(0xFF9BB9EA).copy(alpha = 0.09f),
        Color.Transparent,
    ),
    orbAura = listOf(
        Color(0xFF9DC0FF).copy(alpha = 0.36f),
        Color(0xFF7EA8EC).copy(alpha = 0.24f),
        Color(0xFF6793DE).copy(alpha = 0.13f),
        Color(0xFF4B72BA).copy(alpha = 0.04f),
        Color.Transparent,
    ),
    orbContactShadow = Color(0xFF2A4B80).copy(alpha = 0.24f),
)

private val LocalCallColors = compositionLocalOf { CallDarkColors }
