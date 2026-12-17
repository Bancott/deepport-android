package io.github.bancott.deepport.ui.chat

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.delay

/** 从聊天代码块放大后带过来的数据。 */
data class CodeViewerPayload(
    val lang: String,
    val code: String,
    val codeHtml: String,
) {
    val isHtml: Boolean get() = lang.equals("html", ignoreCase = true) || lang.equals("htm", ignoreCase = true)
}

private fun hex(color: Color): String = String.format("#%06X", 0xFFFFFF and color.toArgb())

/**
 * 独立的全屏代码 / HTML 预览页。
 * 作为 App 的一个普通页面进入，返回沿用现有页面返回动效，不在抽屉容器内。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodeViewerScreen(
    payload: CodeViewerPayload?,
    onBack: () -> Unit,
) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    BackHandler(enabled = true) { onBack() }

    if (payload == null) {
        Surface(Modifier.fillMaxSize(), color = colors.bg) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有可显示的代码", color = colors.textSecondary)
            }
        }
        return
    }

    val dark = colors.bg.luminance() < 0.5f
    var preview by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val showPreview = payload.isHtml && preview
    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    Surface(Modifier.fillMaxSize().zIndex(2f), color = colors.bg) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                CircleIconButton(
                    contentDescription = "返回",
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                ) {
                    SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
                }
                if (payload.isHtml) {
                    CodeSegmented(
                        preview = preview,
                        dark = dark,
                        colors = colors,
                        onSelect = { preview = it },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .size(40.dp)
                        .alpha(if (!showPreview) 1f else 0f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("code", payload.code))
                            copied = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (copied) {
                        SvgIcon(R.drawable.ic_checked_filled_16, tint = colors.primary, size = 22.dp)
                    } else {
                        Image(
                            painter = painterResource(R.drawable.ic_copy_outline),
                            contentDescription = "复制",
                            colorFilter = ColorFilter.tint(colors.textPrimary),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                CodeView(
                    payload = payload,
                    dark = dark,
                    colors = colors,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (showPreview) 1f else 2f)
                        .alpha(if (showPreview) 0f else 1f),
                )
                if (payload.isHtml) {
                    HtmlPreview(
                        code = payload.code,
                        bgColor = colors.bg,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (showPreview) 2f else 1f)
                            .alpha(if (showPreview) 1f else 0f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeSegmented(
    preview: Boolean,
    dark: Boolean,
    colors: io.github.bancott.deepport.ui.theme.DsColors,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val width = 126.dp
    val pad = 2.dp
    val inner = width - pad * 2
    val half = inner / 2
    val offset by animateDpAsState(
        targetValue = if (preview) half else 0.dp,
        animationSpec = tween(240),
        label = "codeTabOffset",
    )
    Box(
        modifier
            .width(width)
            .height(34.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Color(0x297F7F7F)),
    ) {
        Box(
            Modifier
                .offset(x = pad + offset, y = pad)
                .width(half)
                .height(30.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (dark) Color(0xFF48484A) else Color(0xFF5F5F5F)),
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(false) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "代码",
                    color = if (!preview) Color.White else colors.textSecondary,
                    style = DsText.label.copy(fontSize = 14.sp),
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(true) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "预览",
                    color = if (preview) Color.White else colors.textSecondary,
                    style = DsText.label.copy(fontSize = 14.sp),
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CodeView(
    payload: CodeViewerPayload,
    dark: Boolean,
    colors: io.github.bancott.deepport.ui.theme.DsColors,
    modifier: Modifier = Modifier,
) {
    val lines = payload.code.split("\n")
    val gutter = lines.indices.joinToString("\n") { (it + 1).toString() }
    val ctx = LocalContext.current
    val highlightCss = remember {
        runCatching {
            ctx.assets.open("web/highlight.css").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }
    val html = """
        <!doctype html>
        <html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>$highlightCss</style>
        <style>
        html, body { margin:0; padding:0; background:${hex(colors.bg)}; color:${hex(colors.textPrimary)}; }
        .wrap { display:flex; height:100vh; box-sizing:border-box; overflow:auto; background:${hex(colors.surface2)}; }
        .gutter { flex:none; padding:14px 10px 24px 16px; font:13px/22px 'Roboto Mono',monospace; color:${hex(colors.textSecondary)}; text-align:right; white-space:pre; user-select:none; opacity:.7; }
        pre { margin:0; padding:14px 16px 24px 12px; font:13px/22px 'Roboto Mono',monospace; color:${hex(colors.textPrimary)}; white-space:pre; overflow:visible; }
        pre code { font:inherit; background:transparent; padding:0; white-space:pre; }
        </style></head>
        <body class="${if (dark) "dark" else "light"}">
        <div class="wrap"><div class="gutter">${android.text.TextUtils.htmlEncode(gutter)}</div>
        <pre class="md-code-block"><code class="language-${payload.lang}">${payload.codeHtml}</code></pre></div>
        </body></html>
    """.trimIndent()
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = false
                setBackgroundColor(colors.bg.toArgb())
                loadDataWithBaseURL(
                    null,
                    html,
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlPreview(code: String, bgColor: Color, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                setBackgroundColor(bgColor.toArgb())
                loadDataWithBaseURL(null, code, "text/html", "utf-8", null)
            }
        },
    )
}
