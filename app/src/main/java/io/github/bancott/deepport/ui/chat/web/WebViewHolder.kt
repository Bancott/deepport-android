package io.github.bancott.deepport.ui.chat.web

import android.webkit.WebView
import java.lang.ref.WeakReference

/** 持有一个当前消息 WebView 的弱引用，供全局内存回调清理缓存 */
object WebViewHolder {
    @Volatile
    var current: WeakReference<WebView>? = null
}
