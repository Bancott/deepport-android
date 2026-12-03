package io.github.bancott.deepport.ui.settings

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.delay

private const val LOGIN_URL = "https://dsh.r2049.cn"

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

/**
 * 打开 DSH 远程官方登录页，登录完成后自动从 WebView 存储里取回账号 token。
 * 取不到时可通过外部按钮改用手动 token。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DshLoginDialog(
    onDismiss: () -> Unit,
    onToken: (String) -> Unit,
    onManualInput: () -> Unit,
) {
    val colors = DsTheme.colors
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().padding(top = 24.dp)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.userAgentString = settings.userAgentString + " DeepPort"
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                loading = false
                            }
                        }
                        loadUrl("$LOGIN_URL/")
                        webView = this
                    }
                },
            )
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.primary)
                }
            }
            androidx.compose.foundation.layout.Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Color(0xCC111111))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                TextButton(onClick = onDismiss) { Text("关闭") }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                TextButton(onClick = onManualInput) { Text("手动输入 token") }
            }
        }
    }
}
