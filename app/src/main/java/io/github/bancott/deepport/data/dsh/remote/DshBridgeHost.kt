package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.util.Base64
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

    private val http = OkHttpClient.Builder().build()
    val sockets = ConcurrentHashMap<String, WebSocket>()
    private val rpcLatch = ConcurrentHashMap<Int, CountDownLatch>()
    private val rpcResult = ConcurrentHashMap<Int, String>()
    private val rpcError = ConcurrentHashMap<Int, String>()
    private var nextRpcId = 1
    private val jsLatch = ConcurrentHashMap<Int, CountDownLatch>()
    private val jsResult = ConcurrentHashMap<Int, String>()
    private val jsError = ConcurrentHashMap<Int, String>()
    private var nextJsId = 1
    @Volatile
    var frameListener: ((String) -> Unit)? = null
    @Volatile
    var eventListener: ((String) -> Unit)? = null
    private val extraListeners = java.util.concurrent.CopyOnWriteArrayList<(String) -> Unit>()

    fun addEventListener(listener: (String) -> Unit) { extraListeners.add(listener) }
    fun removeEventListener(listener: (String) -> Unit) { extraListeners.remove(listener) }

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

    fun call(name: String, args: org.json.JSONArray = org.json.JSONArray()): Result<String> {
        val view = web ?: return Result.failure(IllegalStateException("bridge 未初始化"))
        val id = synchronized(this) { nextJsId++ }
        val latch = CountDownLatch(1)
        jsLatch[id] = latch
        val script = "bridgeCall($id, ${JSONObject.quote(name)}, ${JSONObject.quote(args.toString())})"
        main.post { view.evaluateJavascript(script, null) }
        val done = latch.await(30, TimeUnit.SECONDS)
        jsLatch.remove(id)
        val error = jsError.remove(id)
        val result = jsResult.remove(id)
        return when {
            !done -> Result.failure(IllegalStateException("调用超时: $name"))
            error != null -> Result.failure(IllegalStateException(error))
            else -> Result.success(result.orEmpty())
        }
    }

    fun openWs(id: String, url: String) {
        val request = Request.Builder().url(url).build()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                dispatch(id, "open", "null")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                dispatch(id, "message", JSONObject.quote(text))
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                val b64 = Base64.getEncoder().encodeToString(bytes.toByteArray())
                dispatch(id, "message", "window.__wsBytes(\"$b64\")")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                sockets.remove(id)
                dispatch(id, "close", "null")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                sockets.remove(id)
                dispatch(id, "close", "null")
            }
        })
        sockets[id] = socket
    }

    private fun dispatch(id: String, type: String, payloadJs: String) {
        web?.let { view ->
            main.post {
                view.evaluateJavascript(
                    "window.__wsDispatch && window.__wsDispatch(${JSONObject.quote(id)}, ${JSONObject.quote(type)}, $payloadJs)",
                    null,
                )
            }
        }
    }

    private class Bridge {
        @JavascriptInterface
        fun onJsResult(id: Int, result: String) {
            jsResult[id] = result
            jsLatch[id]?.countDown()
        }

        @JavascriptInterface
        fun onJsError(id: Int, error: String) {
            jsError[id] = error
            jsLatch[id]?.countDown()
        }

        @JavascriptInterface
        fun onFrame(json: String) {
            frameListener?.invoke(json)
        }

        @JavascriptInterface
        fun wsOpen(id: String, url: String) = DshBridgeHost.openWs(id, url)

        @JavascriptInterface
        fun wsSendText(id: String, text: String) {
            DshBridgeHost.sockets[id]?.send(text)
        }

        @JavascriptInterface
        fun wsSendBinary(id: String, base64: String) {
            val bytes = Base64.getDecoder().decode(base64)
            DshBridgeHost.sockets[id]?.send(bytes.toByteString())
        }

        @JavascriptInterface
        fun wsClose(id: String, code: String, reason: String) {
            DshBridgeHost.sockets.remove(id)?.close(code.toIntOrNull() ?: 1000, reason)
        }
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
        fun onEvent(json: String) {
            DshBridgeHost.eventListener?.invoke(json)
            DshBridgeHost.extraListeners.forEach { runCatching { it(json) } }
        }

        @JavascriptInterface
        fun onLog(text: String) { /* 调试日志 */ }
    }
}
