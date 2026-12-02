package io.github.bancott.deepport.data.dsh.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * DSH Remote 控制通道（P0）：连 /ws/v1/connect，发 hello，等 hello.ack。
 * Noise 握手与 RPC 在其上继续实现。
 */
class RemoteControl(
    private val auth: RemoteAuth,
    private val identity: RemoteIdentity,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var socket: WebSocket? = null

    @Volatile
    var connected: Boolean = false
        private set

    @Volatile
    var lastError: String? = null
        private set

    private val helloLatch = CountDownLatch(1)
    private val messages = LinkedHashMap<String, (JSONObject) -> Unit>()

    fun connect(host: RemoteAuth.HostInfo, timeoutSeconds: Long = 20): Boolean {
        lastError = null
        val request = Request.Builder().url(WS_URL).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sendControl(
                    webSocket,
                    "hello",
                    JSONObject()
                        .put("role", "client")
                        .put("deviceId", identity.deviceId)
                        .put("accessToken", auth.accessToken)
                        .put("protocols", JSONArray().put(1))
                        .put(
                            "capabilities",
                            JSONArray()
                                .put("transport.relay")
                                .put("transport.relay.attach")
                                .put("harness.api.v1"),
                        ),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val frame = JSONObject(text)
                    val type = frame.optString("type")
                    val payload = frame.optJSONObject("payload") ?: JSONObject()
                    when (type) {
                        "hello.ack" -> helloLatch.countDown()
                        "error" -> lastError = payload.optString("message")
                    }
                    messages[type]?.invoke(payload)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                lastError = t.message
                connected = false
                helloLatch.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected = false
                helloLatch.countDown()
            }
        })
        val ok = helloLatch.await(timeoutSeconds, TimeUnit.SECONDS)
        connected = ok && lastError == null
        return connected
    }

    fun on(type: String, handler: (JSONObject) -> Unit) {
        messages[type] = handler
    }

    private fun sendControl(webSocket: WebSocket, type: String, payload: JSONObject) {
        val frame = JSONObject()
            .put("v", 1)
            .put("id", UUID.randomUUID().toString())
            .put("type", type)
            .put("timestamp", System.currentTimeMillis())
            .put("payload", payload)
        webSocket.send(frame.toString())
    }

    fun close() {
        socket?.close(1000, "bye")
        socket = null
        connected = false
    }

    companion object {
        const val WS_URL = "wss://dsh.r2049.cn/ws/v1/connect"
    }
}
