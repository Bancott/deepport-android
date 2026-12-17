package io.github.bancott.deepport.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import io.github.bancott.deepport.data.UpdateChecker
import io.github.bancott.deepport.ui.chat.DialogTextButton
import io.github.bancott.deepport.ui.common.AppText as Text
import io.github.bancott.deepport.ui.theme.DeepSeekTheme
import io.github.bancott.deepport.ui.theme.DsColors
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import java.util.Locale

private const val UPDATE_MARKDOWN_MIN_HEIGHT_DP = 140
private const val UPDATE_MARKDOWN_MAX_HEIGHT_DP = 360

/**
 * 新版本提示卡片。
 * 卡片本身沿用设置/会话弹窗的样式，更新内容用 App 的 Markdown 渲染器完整渲染；
 * 内容超过上限时只在卡片内部滚动，不截断更新说明。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun UpdateDialog(
    release: UpdateChecker.Release,
    currentVersion: String,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        DeepSeekTheme(darkTheme = darkTheme, inheritTextStyles = true) {
            val colors = DsTheme.colors
            val context = LocalContext.current
            val fontScale = LocalDensity.current.fontScale
            val notes = release.notes.ifBlank { "新版本已发布，建议下载更新。" }
            val html = remember(notes, darkTheme, fontScale) {
                buildUpdateHtml(
                    context = context,
                    notes = notes,
                    dark = darkTheme,
                    fontScale = fontScale,
                    colors = colors,
                )
            }

            var contentHeightPx by remember { mutableIntStateOf(0) }
            val mainHandler = remember { Handler(Looper.getMainLooper()) }
            val heightBridge = remember {
                HeightBridge { height ->
                    if (height > 0) mainHandler.post { contentHeightPx = height }
                }
            }
            val maxBodyHeight = (
                LocalConfiguration.current.screenHeightDp * 0.46f
                ).dp.coerceAtMost(UPDATE_MARKDOWN_MAX_HEIGHT_DP.dp)
                .coerceAtLeast(160.dp)
            val bodyHeight = if (contentHeightPx > 0) {
                contentHeightPx.dp.coerceAtMost(maxBodyHeight)
            } else {
                UPDATE_MARKDOWN_MIN_HEIGHT_DP.dp
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.dialog),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "发现新版本",
                        style = DsText.h2.copy(fontSize = 19.sp),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "v${release.version} · 当前版本 v$currentVersion",
                        style = DsText.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(bodyHeight),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                settings.javaScriptEnabled = true
                                settings.setSupportZoom(false)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val url = request?.url?.toString().orEmpty()
                                        if (url.startsWith("http://") || url.startsWith("https://")) {
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                            return true
                                        }
                                        return false
                                    }
                                }
                                addJavascriptInterface(heightBridge, "UpdateHeightBridge")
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

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outline),
                )
                Row(Modifier.fillMaxWidth().height(56.dp)) {
                    DialogTextButton(
                        text = "稍后",
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                    DialogTextButton(
                        text = "去下载",
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                        onClick = onDownload,
                    )
                }
            }
        }
    }
}

private class HeightBridge(private val onHeight: (Int) -> Unit) {
    @JavascriptInterface
    fun setHeight(height: Int) {
        onHeight(height)
    }
}

private fun hex(color: Color): String =
    String.format(Locale.US, "#%06X", 0xFFFFFF and color.toArgb())

private fun readWebAsset(context: Context, name: String): String =
    runCatching {
        context.assets.open("web/$name").bufferedReader().use { it.readText() }
    }.getOrDefault("")

/**
 * 用聊天页同一套 Markdown 渲染器和样式，直接内联资源，避免 data HTML 访问本地文件被拦截。
 */
private fun buildUpdateHtml(
    context: Context,
    notes: String,
    dark: Boolean,
    fontScale: Float,
    colors: DsColors,
): String {
    val styleCss = readWebAsset(context, "style.css")
    val highlightCss = readWebAsset(context, "highlight.css")
    val renderJs = readWebAsset(context, "render.bundle.js")

    val fg = hex(colors.textPrimary)
    val fg2 = hex(colors.textSecondary)
    val bg = hex(colors.bg)
    val outline = hex(colors.outline)
    val link = hex(colors.primary)
    val surface2 = hex(colors.surface2)
    val bubble = hex(colors.bubble)
    val codeBg = surface2
    val codeBlock = if (dark) "#1B1B1C" else "#F2F3F5"
    val codeBanner = if (dark) "#2C2C2E" else "#F2F3F5"
    val inlineCode = if (dark) "#2C2C2E" else "#EBEEF2"
    val thinkLine = if (dark) "rgba(255,255,255,.14)" else "#e5e5e5"
    val thinkDot = if (dark) "#adb2b8" else "#a2a4a6"
    val baseFontPx = 14f * fontScale
    val bodyClass = if (dark) "dark" else "light"
    val notesBase64 = Base64.encodeToString(
        notes.toByteArray(Charsets.UTF_8),
        Base64.NO_WRAP,
    )

    return """
        <!doctype html>
        <html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
        <style>$styleCss</style>
        <style>$highlightCss</style>
        <style>
        :root {
          --bg: $bg; --fg: $fg; --fg2: $fg2; --outline: $outline; --link: $link;
          --codeBg: $codeBg; --bubble: $bubble; --surface2: $surface2;
          --codeBlock: $codeBlock; --codeBanner: $codeBanner; --inlineCode: $inlineCode;
          --thinkLine: $thinkLine; --thinkDot: $thinkDot;
        }
        html, body { margin: 0 !important; padding: 0 !important; background: transparent !important; }
        html { font-size: ${baseFontPx}px !important; }
        body { color: var(--fg); }
        #md { display: flow-root; padding: 10px 0 8px; }
        #md > :first-child { margin-top: 0 !important; }
        #md > :last-child { margin-bottom: 0 !important; }
        img { max-width: 100%; height: auto; }
        </style></head>
        <body class="$bodyClass"><div id="md" class="ds-markdown"></div>
        <script>$renderJs</script>
        <script>
        (function () {
          var b64 = "$notesBase64";
          var bin = atob(b64);
          var bytes = new Uint8Array(bin.length);
          for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
          var md = new TextDecoder("utf-8").decode(bytes);
          var root = document.getElementById("md");
          try {
            root.innerHTML = window.DP.renderMarkdown(md);
          } catch (e) {
            root.textContent = md;
          }
          function report() {
            if (!window.UpdateHeightBridge) return;
            var h = Math.ceil(root.getBoundingClientRect().height);
            if (h > 0) window.UpdateHeightBridge.setHeight(h);
          }
          report();
          requestAnimationFrame(report);
          setTimeout(report, 120);
          setTimeout(report, 360);
          var imgs = root.querySelectorAll("img");
          for (var i = 0; i < imgs.length; i++) {
            imgs[i].addEventListener("load", report);
            imgs[i].addEventListener("error", report);
          }
          if (window.ResizeObserver) new ResizeObserver(report).observe(root);
          if (document.fonts && document.fonts.ready) document.fonts.ready.then(report);
        })();
        </script></body></html>
    """.trimIndent()
}
