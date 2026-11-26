package io.github.bancott.deepport.ui.web

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import io.github.bancott.deepport.ui.common.AppText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/**
 * 页面登录后只注入一次观察器。DOM 变化后延迟读取，兼容登录页整页跳转和 React 路由切换，
 * 同时避免高频 setInterval 在 WebView 生命周期内持续占用资源。
 */
private val ProfileUserScript = """
(function () {
  function readProfile() {
    try {
      var link = null;
      var anchors = document.querySelectorAll('a[href]');
      for (var i = 0; i < anchors.length; i++) {
        var href = anchors[i].getAttribute('href') || '';
        if (href === '/profile' || href.slice(-8) === '/profile') {
          link = anchors[i];
          break;
        }
      }
      var img = link ? link.querySelector('img') : null;
      if (!img) img = document.querySelector('.ds-avatar img');
      if (!img) img = document.querySelector('[class*=avatar] img, img[class*=avatar]');

      var name = '';
      var nameNode = link ? link.querySelector('[class*=name], span') : null;
      if (!nameNode) {
        nameNode = document.querySelector(
          '[class*=userName], [class*=username], [class*=accountName], [class*=account-name], [class*=nickname], [class*=nickName]'
        );
      }
      if (nameNode) name = (nameNode.innerText || '').trim();
      // 兜底 1：头像所在的 /profile 链接本身通常就是昵称文本
      if (!name && link) {
        name = (link.innerText || '').replace(/\s+/g, ' ').trim();
      }
      // 兜底 2：官方的「当前帐户（182******20）」文案
      if (!name && document.body) {
        var bodyText = document.body.innerText || '';
        var m = bodyText.match(/当前帐[户号][（(]([^）)\n]{1,40})[）)]/);
        if (m) name = m[1].trim();
      }
      // 兜底 3：头像的 alt / title
      if (!name && img) {
        name = (img.getAttribute('alt') || img.getAttribute('title') || '').trim();
      }
      // 兜底 4：头像附近的叶子文本（控制台右上角的用户菜单通常是 img + 昵称）
      if (!name && img) {
        var el = img;
        for (var d = 0; d < 4 && el && !name; d++) {
          el = el.parentElement;
          if (!el) break;
          var leaves = el.querySelectorAll('span, div, p, a');
          for (var k = 0; k < leaves.length; k++) {
            var leaf = leaves[k];
            if (leaf.children && leaf.children.length) continue;
            var t = (leaf.innerText || '').replace(/\s+/g, ' ').trim();
            if (
              t &&
              t.length >= 2 &&
              t.length <= 40 &&
              !/登录|注册|控制台|文档|API|充值|退出|设置|帮助/.test(t)
            ) {
              name = t;
              break;
            }
          }
        }
      }
      // 兜底 5：localStorage 里缓存的用户信息
      if (!name) {
        try {
          for (var li = 0; li < localStorage.length; li++) {
            var key = localStorage.key(li) || '';
            if (!/user|profile|account|auth/i.test(key)) continue;
            var raw = localStorage.getItem(key);
            if (!raw || raw.charAt(0) !== '{') continue;
            var v = JSON.parse(raw);
            var nn = v.name || v.nickname || v.display_name || v.displayName || '';
            var aa = v.avatar || v.avatar_url || v.avatarUrl || '';
            if (nn) {
              name = String(nn);
              if (!avatar && aa) avatar = String(aa);
              break;
            }
          }
        } catch (e) {}
      }
      if (name.length > 40) name = name.slice(0, 40);

      var avatar = img ? (img.currentSrc || img.src || '') : '';
      if ((name || avatar) && window.DSBridge) {
        var payload = JSON.stringify({ avatar: avatar, name: name });
        if (payload !== window.__dsLastProfile) {
          window.__dsLastProfile = payload;
          DSBridge.post(payload);
        }
      }
    } catch (e) {}
  }

  // 平台控制台不一定把昵称渲染在 DOM 里，直接问接口（带登录 Cookie）更可靠
  function readProfileApi() {
    var urls = ['/api/v0/users/current', '/api/v0/user/current', '/api/v0/users/me'];
    var i = 0;
    function post(n, a) {
      if (!window.DSBridge) return;
      var payload = JSON.stringify({ avatar: a || '', name: n || '' });
      if (payload !== window.__dsLastProfile) {
        window.__dsLastProfile = payload;
        DSBridge.post(payload);
      }
    }
    function next() {
      if (i >= urls.length || !window.DSBridge) return;
      var url = urls[i++];
      fetch(url, { credentials: 'include', headers: { Accept: 'application/json' } })
        .then(function (r) { return r.ok ? r.json() : null; })
        .then(function (j) {
          if (!j) return next();
          var d = j.data || j.result || j;
          var n = d.name || d.display_name || d.nickname || d.username || d.email || d.phone || '';
          var a = d.avatar || d.avatar_url || d.avatarUrl || '';
          if (n || a) post(n, a);
          else next();
        })
        .catch(next);
    }
    next();
  }

  function scheduleProfile() {
    if (window.__dsProfilePending) return;
    window.__dsProfilePending = true;
    setTimeout(function () {
      window.__dsProfilePending = false;
      readProfile();
      readProfileApi();
    }, 250);
  }

  window.__dsReadProfile = readProfile;
  if (!window.__dsProfileObserver && window.MutationObserver && document.documentElement) {
    window.__dsProfileObserver = new MutationObserver(scheduleProfile);
    window.__dsProfileObserver.observe(document.documentElement, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['href', 'src']
    });
  }
  readProfile();
  setTimeout(readProfile, 900);
})()
""".trimIndent()

/**
 * 内置网页容器：服务协议、帮助与反馈、DeepSeek 官方充值都走这里。
 * 顶部固定返回键 + 标题，下方是 WebView（带加载进度条）。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
    onUserInfo: (name: String, avatar: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    var progress by remember { mutableStateOf(0) }
    // 首帧网页通常是白的：在内容真正可见之前先把它藏起来，露出 App 背景（深色），
    // 避免"点账号管理先闪一下白"。
    var contentVisible by remember { mutableStateOf(false) }
    val webAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (contentVisible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(120),
        label = "webAlpha",
    )
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    // 网页内部还能后退时，返回键优先走历史；历史空了才交给外层关掉页面
    var canGoBack by remember { mutableStateOf(false) }
    // 弹窗宿主：window.open / target=_blank 的内容放进同尺寸的覆盖层，而不是被吞掉
    val popupHost = remember { mutableStateOf<FrameLayout?>(null) }
    var popupOpen by remember { mutableStateOf(false) }

    fun closePopup() {
        popupHost.value?.let { host ->
            host.removeAllViews()
            host.visibility = View.GONE
        }
        popupOpen = false
    }
    // 关闭时整页向下滑出后再移除：不做系统预测性返回那种跟手/缩放，
    // 就是很直接地"往下收走"。
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenHeightPx = with(density) {
        LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    val offsetY = remember { Animatable(0f) }
    var dismissing by remember { mutableStateOf(false) }

    fun dismiss() {
        if (dismissing) return
        dismissing = true
        scope.launch {
            offsetY.animateTo(
                targetValue = screenHeightPx,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            onBack()
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewRef.value?.goBack()
    }
    // 历史空了：由这里接管返回，先播下滑动画再让宿主移除页面
    // （注册顺序比宿主晚，所以优先于宿主的 BackHandler）
    BackHandler(enabled = !canGoBack) {
        dismiss()
    }

    BackHandler(enabled = popupOpen) { closePopup() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg)
            .graphicsLayer { translationY = offsetY.value }
            .statusBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            CircleIconButton(
                contentDescription = "返回",
                onClick = { dismiss() },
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

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = colors.primary,
                trackColor = colors.outline,
            )
        }

        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = webAlpha },
            factory = { ctx ->
                val root = FrameLayout(ctx)
                val popupLayer = FrameLayout(ctx).apply { visibility = View.GONE }
                popupHost.value = popupLayer
                val main = WebView(ctx).apply {
                    // WebView 首帧默认是白底：深色主题下从设置点进来会先闪一下白，再被网页覆盖。
                    // 把底色设成 App 页面背景，闪白就没了（网页本身是浅色，加载完仍然是白的，但那是内容）。
                    setBackgroundColor(colors.bg.toArgb())
                    // 支付/登录依赖 Cookie，第三方 Cookie 默认是关的
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    // 显式钉死 LTR：某些系统区域设置 / 输入法会让 WebView 把输入框按 RTL 处理，
                    // 表现就是手机号"从右往左"填、页面元素左右镜像。
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        // 允许新窗口：由下面的 onCreateWindow 接到覆盖层里打开
                        setSupportMultipleWindows(true)
                        javaScriptCanOpenWindowsAutomatically = true
                        // 设置里的"字体大小"只作用于 App 自身，别让系统字体缩放把网页排版撑乱
                        textZoom = 100
                        // 按页面自带 viewport 自适应宽度，避免桌面版布局被横向裁切
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        setSupportZoom(false)
                        builtInZoomControls = false
                        displayZoomControls = false
                    }
                    webViewClient = object : WebViewClient() {
                        // 收银台会唤起 weixin:// / alipays:// 这类 scheme，交给系统 App 处理；
                        // http(s) 仍然留在内置 WebView 里。
                        private fun openExternallyIfNeeded(url: String?): Boolean {
                            val u = url ?: return false
                            if (u.startsWith("http://") || u.startsWith("https://") ||
                                u.startsWith("about:") || u.startsWith("javascript:")
                            ) {
                                return false
                            }
                            return runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                                true
                            }.getOrDefault(false)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = openExternallyIfNeeded(request?.url?.toString())

                        @Deprecated("Deprecated in Java")
                        override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                            openExternallyIfNeeded(url)

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            contentVisible = true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            progress = 100
                            contentVisible = true
                            canGoBack = view?.canGoBack() == true
                            // 页面是 React 渲染的，输入框拿到焦点后会被组件重新写成 RTL
                            // （dir="auto" 那套逻辑），所以三管齐下：
                            // 1) 注入带 !important 的样式表——优先级高于页面自己的内联 direction；
                            // 2) MutationObserver 监听 dir/style 属性变化，改了就打回去；
                            // 3) focusin 时再强制一次。
                            view?.evaluateJavascript(
                                "(function(){" +
                                    "var id='__ds_ltr_style';" +
                                    "if(!document.getElementById(id)){" +
                                    "var s=document.createElement('style');s.id=id;" +
                                    "s.textContent='input,textarea{direction:ltr !important;unicode-bidi:normal !important;text-align:left !important;}';" +
                                    "(document.head||document.documentElement).appendChild(s);}" +
                                    "document.documentElement.setAttribute('dir','ltr');" +
                                    "if(document.body){document.body.setAttribute('dir','ltr');}" +
                                    "var fix=function(){" +
                                    "document.querySelectorAll('input,textarea').forEach(function(e){" +
                                    "if(e.getAttribute('dir')!=='ltr'){e.setAttribute('dir','ltr');}" +
                                    "var p=e.parentElement;" +
                                    "while(p&&p!==document.documentElement){if(p.getAttribute('dir')!=='ltr'){p.setAttribute('dir','ltr');}p=p.parentElement;}" +
                                    "});};" +
                                    "fix();" +
                                    "if(!window.__dsCaretWatch){window.__dsCaretWatch=1;" +
                                    "/* 注意：整段脚本是一行，注释只能用块注释，行注释会把后面全部吞掉 */" +
                                    "/* 这个登录组件每次输入后把光标重置成 (0,0)，下一个字符就插到最前面，看起来像从右往左 */" +
                                    "document.addEventListener('beforeinput',function(ev){" +
                                    "var e=ev.target;if(!e||e.tagName!=='INPUT')return;" +
                                    "var t=ev.inputType;" +
                                    "if(t==='insertText'&&ev.data){" +
                                    "ev.preventDefault();" +
                                    "e.setRangeText(ev.data,e.value.length,e.value.length,'end');" +
                                    "e.dispatchEvent(new Event('input',{bubbles:true}));" +
                                    "}else if(t==='deleteContentBackward'){" +
                                    "ev.preventDefault();" +
                                    "var v=e.value||'';" +
                                    "if(v.length>0){e.setRangeText('',v.length-1,v.length,'end');" +
                                    "e.dispatchEvent(new Event('input',{bubbles:true}));}" +
                                    "}" +
                                    "},true);" +
                                    "new MutationObserver(fix).observe(document.documentElement," +
                                    "{childList:true,subtree:true,attributes:true,attributeFilter:['dir','style','class']});" +
                                    "document.addEventListener('focusin',function(ev){var t=ev.target;" +
                                    "if(t&&(t.tagName==='INPUT'||t.tagName==='TEXTAREA')){t.setAttribute('dir','ltr');}},true);" +
                                    "document.addEventListener('input',function(ev){var e=ev.target;" +
                                    "if(e&&(e.tagName==='INPUT'||e.tagName==='TEXTAREA')){" +
                                    "console.log('IP val=['+e.value+'] sel='+e.selectionStart+','+e.selectionEnd);}},true);}" +
                                    "})()",
                                null,
                            )
                            // 诊断：把页面真实的方向信息打到 logcat
                            view?.evaluateJavascript(
                                "(function(){var o={ua:navigator.userAgent,lang:navigator.language," +
                                    "htmlDir:document.documentElement.getAttribute('dir')," +
                                    "bodyDir:getComputedStyle(document.body).direction," +
                                    "inputs:[].map.call(document.querySelectorAll('input'),function(e){return e.type+'|'+getComputedStyle(e).direction+'|'+getComputedStyle(e).textAlign+'|'+getComputedStyle(e).unicodeBidi})};" +
                                    "return JSON.stringify(o)})()",
                            ) { r -> android.util.Log.i("WebProbe", "dir=$r") }
                            // 登录态回传：监听 React 路由/DOM 变化，昵称和头像变化后立即同步原生。
                            view?.evaluateJavascript(ProfileUserScript, null)
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            canGoBack = view?.canGoBack() == true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        /**
                         * 充值页的二维码常以 target=_blank 打开；默认 WebView 会直接吞掉。
                         * 这里用一个探针 WebView 接住新窗口 URL，再交给当前 WebView 打开，
                         * 这样二维码仍在应用内显示。
                         */
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?,
                        ): Boolean {
                            val ctx = view?.context ?: return false
                            val host = popupHost.value ?: return false
                            val popup = WebView(ctx).apply {
                                setBackgroundColor(colors.bg.toArgb())
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCloseWindow(window: WebView?) {
                                        closePopup()
                                    }
                                }
                            }
                            host.removeAllViews()
                            host.addView(popup, FrameLayout.LayoutParams(-1, -1))
                            host.visibility = View.VISIBLE
                            popupOpen = true
                            (resultMsg?.obj as? WebView.WebViewTransport)?.webView = popup
                            resultMsg?.sendToTarget()
                            return true
                        }

                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            android.util.Log.i("WebConsole", "${msg.message()} @${msg.lineNumber()}")
                            return true
                        }
                    }
                    webViewRef.value = this
                    // 登录后把昵称/头像回传给原生：头像在 .ds-avatar img，
                    // 昵称在页面文本「当前帐户（182******20）」里
                    val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                    addJavascriptInterface(
                        object {
                            @android.webkit.JavascriptInterface
                            fun post(json: String) {
                                runCatching {
                                    val o = org.json.JSONObject(json)
                                    val n = o.optString("name")
                                    val a = o.optString("avatar")
                                    if (n.isNotBlank() || a.isNotBlank()) {
                                        mainHandler.post { onUserInfo(n, a) }
                                    }
                                }
                            }
                        },
                        "DSBridge",
                    )
                    loadUrl(url)
                }
                root.addView(main, FrameLayout.LayoutParams(-1, -1))
                root.addView(popupLayer, FrameLayout.LayoutParams(-1, -1))
                webViewRef.value = main
                root
            },
            update = { view ->
                if (view is FrameLayout) {
                    webViewRef.value = view.getChildAt(0) as? WebView
                }
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.apply {
                stopLoading()
                removeJavascriptInterface("DSBridge")
                destroy()
            }
            webViewRef.value = null
        }
    }
}
