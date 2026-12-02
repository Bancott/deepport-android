package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 隐藏 WebView 宿主：加载 MIT 协议库 bundle，暴露 connect / rpc。
 * 必须在主线程初始化。
 */
object DshBridgeHost {

    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var ready = false
    private var readyLatch = CountDownLatch(1)

    private val rpcLatch = ConcurrentHashMap<Int, CountDownLatch>()
    private val rpcResult = ConcurrentHashMap<Int, String>()
    private val rpcError = ConcurrentHashMap<Int, String>()
    private var nextRpcId = 1

    @Volatile
    private var connectDone = CountDownLatch(1)
    @Volatile
    private var connectError: String? = null

    fun init(context: Context) {
        if (web != null) return
        main.post {
            if (web != null) return@post
            val view = WebView(context.applicationContext)
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.allowFileAccess = true
            view.addJavascriptInterface(Bridge(), "AndroidHost")
            web = view
            readyLatch = CountDownLatch(1)
            view.loadUrl("file:///android_asset/web/dshbridge.html")
        }
        // 最多等 8 秒，避免首次启动阻塞
        readyLatch.await(8, TimeUnit.SECONDS)
    }

    fun connect(identity: RemoteIdentity, accessToken: String, host: RemoteAuth.HostInfo): Result<Unit> {
        val view = web ?: return Result.failure(IllegalStateException("bridge 未初始化"))
        waitReady() ?: return Result.failure(IllegalStateException("bridge 未就绪"))
        connectError = null
        connectDone = CountDownLatch(1)
        val payload = JSONObject()
            .put(
                "identity",
                JSONObject()
                    .put("deviceId", identity.deviceId)
                    .put("name", identity.name)
                    .put("platform", identity.platform)
                    .put("publicKey", identity.publicKey)
                    .put("privateKey", identity.privateKey),
            )
            .put("accessToken", accessToken)
            .put("hostId", host.deviceId)
            .put(
                "host",
                JSONObject()
                    .put("deviceId", host.deviceId)
                    .put("identityKey", host.identityKey),
            )
        val script = "connectRemote(${JSONObject.quote(payload.toString())})"
        main.post { view.evaluateJavascript(script, null) }
        val ok = connectDone.await(25, TimeUnit.SECONDS)
        return if (ok && connectError == null) Result.success(Unit)
        else Result.failure(IllegalStateException(connectError ?: "握手超时"))
    }

    fun rpc(method: String, params: JSONObject = JSONObject()): Result<JSONObject> {
        val view = web ?: return Result.failure(IllegalStateException("bridge 未初始化"))
        val id = synchronized(this) { nextRpcId++ }
        val latch = CountDownLatch(1)
        rpcLatch[id] = latch
        val script = "rpcCall($id, ${JSONObject.quote(method)}, ${JSONObject.quote(params.toString())})"
        main.post { view.evaluateJavascript(script, null) }
        val done = latch.await(30, TimeUnit.SECONDS)
        rpcLatch.remove(id)
        val error = rpcError.remove(id)
        val result = rpcResult.remove(id)
        return when {
            !done -> Result.failure(IllegalStateException("RPC 超时: $method"))
            error != null -> Result.failure(IllegalStateException(error))
            result != null -> Result.success(runCatching { JSONObject(result) }.getOrDefault(JSONObject()))
            else -> Result.failure(IllegalStateException("RPC 无结果: $method"))
        }
    }

    private fun waitReady(): Boolean {
        if (ready) return true
        readyLatch.await(8, TimeUnit.SECONDS)
        return ready
    }

    fun close() {
        web?.let { view -> main.post { view.evaluateJavascript("closeRemote()", null) } }
    }

    private class Bridge {
        @JavascriptInterface
        fun onReady() {
            ready = true
            readyLatch.countDown()
        }

        @JavascriptInterface
        fun onConnectResult(success: Boolean, error: String) {
            connectError = if (success) null else error
            connectDone.countDown()
        }

        @JavascriptInterface
        fun onRpcResult(id: Int, result: String) {
            rpcResult[id] = result
            rpcLatch[id]?.countDown()
        }

        @JavascriptInterface
        fun onRpcError(id: Int, error: String) {
            rpcError[id] = error
            rpcLatch[id]?.countDown()
        }

        @JavascriptInterface
        fun onEvent(json: String) { /* 后续接流式事件 */ }

        @JavascriptInterface
        fun onLog(text: String) { /* 调试日志 */ }
    }
}
