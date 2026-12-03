package io.github.bancott.deepport.ui.settings

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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

private val JWT_SCAN_JS = """
(function () {
  try {
    var re = /eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}/;
    for (var i = 0; i < localStorage.length; i++) {
      var k = localStorage.key(i);
      var v = localStorage.getItem(k) || '';
      var m = v.match(re) || k.match(re);
      if (m) return m[0];
    }
    var c = document.cookie || '';
    var mc = c.match(re);
    if (mc) return mc[0];
    var html = document.documentElement.innerHTML || '';
    var mh = html.match(re);
    return mh ? mh[0] : '';
  } catch (e) { return ''; }
})()
"""

/** 与「账号管理 / WebScreen」同一套外壳：顶部返回栏 + 网页内容，登录成功后自动取回 token。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DshLoginScreen(
    onBack: () -> Unit,
    onToken: (String) -> Unit,
) {
    val colors = DsTheme.colors
    var webView by remember { mutableStateOf<WebView?>(null) }
    BackHandler(enabled = true) { onBack() }

    LaunchedEffect(webView) {
        while (true) {
            delay(1200)
            val view = webView ?: continue
            view.evaluateJavascript(JWT_SCAN_JS) { result ->
                val token = result?.trim()?.removeSurrounding("\"")
                if (!token.isNullOrBlank() && token != "null" && token.startsWith("eyJ")) {
                    onToken(token)
                }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f),
        color = colors.bg,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(contentDescription = "返回", onClick = onBack) {
                    SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
                }
                Text(
                    text = "登录 DSH 远程",
                    style = DsText.titleBar.copy(fontSize = 18.sp),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl("https://dsh.r2049.cn/")
                        webView = this
                    }
                },
            )
        }
    }
}
