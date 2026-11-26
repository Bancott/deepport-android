package io.github.bancott.deepport.data.dsh

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/** ACP 会话摘要 */
data class DshSession(val id: String, val cwd: String)

/** 渲染用的 DSH 消息 */
data class DshMessage(
    val id: String,
    val role: String,
    var text: String = "",
    var thinking: String = "",
    var status: String = "completed",
)

sealed interface DshEvent {
    data class Sessions(val items: List<DshSession>) : DshEvent
    data class Delta(val sessionId: String, val text: String, val thinking: Boolean) : DshEvent
    data class TurnEnd(val sessionId: String) : DshEvent
    data class Permission(val sessionId: String, val requestId: Long, val title: String) : DshEvent
    data class Error(val message: String) : DshEvent
}

/**
 * ACP 客户端（P0 子集）：TCP 一行一个 JSON-RPC，对着 dsh-bridge/relay.mjs。
 */
class DshClient {

    private var socket: Socket? = null
    private var writer: OutputStreamWriter? = null
    private val nextId = AtomicInteger(1)
    private val pending = mutableMapOf<Int, (JSONObject) -> Unit>()
    private val lock = Any()

    val events = MutableSharedFlow<DshEvent>(extraBufferCapacity = 256)
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    @Volatile
    private var currentSessionId: String = ""

    fun connect(host: String, port: Int, token: String): Result<Unit> = runCatching {
        val s = Socket()
        s.connect(InetSocketAddress(host, port), 5000)
        socket = s
        writer = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
        s.getOutputStream().write((JSONObject().put("token", token).toString() + "\n").toByteArray())
        s.getOutputStream().flush()
        _connected.value = true
        Thread({ readLoop(s) }, "dsh-reader").apply { isDaemon = true }.start()
        initialize()
    }

    fun disconnect() {
        runCatching { socket?.close() }
        socket = null
        writer = null
        _connected.value = false
    }

    private fun readLoop(s: Socket) {
        runCatching {
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                val id = obj.optInt("id", 0)
                if (id != 0) {
                    val cb = synchronized(lock) { pending.remove(id) }
                    cb?.invoke(obj)
                } else {
                    handleNotification(obj)
                }
            }
        }.onFailure { events.tryEmit(DshEvent.Error(it.message ?: "连接断开")) }
        _connected.value = false
    }

    private fun handleNotification(obj: JSONObject) {
        val method = obj.optString("method")
        val params = obj.optJSONObject("params") ?: return
        when (method) {
            "session/update" -> {
                val sid = params.optString("sessionId")
                val update = params.optJSONObject("update") ?: return
                when (update.optString("sessionUpdate")) {
                    "agent_message_chunk" -> {
                        val text = update.optJSONObject("content")?.optString("text").orEmpty()
                        if (text.isNotEmpty()) events.tryEmit(DshEvent.Delta(sid, text, false))
                    }
                    "agent_thought_chunk" -> {
                        val text = update.optJSONObject("content")?.optString("text").orEmpty()
                        if (text.isNotEmpty()) events.tryEmit(DshEvent.Delta(sid, text, true))
                    }
                    "turn_end" -> events.tryEmit(DshEvent.TurnEnd(sid))
                }
            }
            "session/request_permission" -> {
                events.tryEmit(
                    DshEvent.Permission(
                        params.optString("sessionId"),
                        obj.optLong("id"),
                        params.optString("title").ifBlank { "工具请求权限" },
                    ),
                )
            }
        }
    }

    private fun request(method: String, params: JSONObject, onResult: (JSONObject) -> Unit = {}) {
        val id = nextId.getAndIncrement()
        synchronized(lock) { pending[id] = onResult }
        val msg = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("method", method)
            .put("params", params)
        runCatching {
            writer?.apply { write(msg.toString()); write("\n"); flush() }
        }.onFailure { events.tryEmit(DshEvent.Error("发送失败：${it.message}")) }
    }

    private fun initialize() {
        request(
            "initialize",
            JSONObject()
                .put("protocolVersion", 1)
                .put("clientCapabilities", JSONObject())
                .put("clientInfo", JSONObject().put("name", "DeepPort").put("version", "0.1")),
        ) { listSessions() }
    }

    fun listSessions() {
        request("session/list", JSONObject()) { res ->
            val arr = res.optJSONObject("result")?.optJSONArray("sessions") ?: JSONArray()
            val out = ArrayList<DshSession>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out += DshSession(o.optString("sessionId"), o.optString("cwd"))
            }
            events.tryEmit(DshEvent.Sessions(out))
        }
    }

    fun openSession(session: DshSession, onDone: () -> Unit) {
        currentSessionId = session.id
        request(
            "session/resume",
            JSONObject().put("sessionId", session.id).put("cwd", session.cwd),
        ) { onDone() }
    }

    fun prompt(text: String) {
        val sid = currentSessionId
        if (sid.isEmpty()) return
        val prompt = JSONArray().put(JSONObject().put("type", "text").put("text", text))
        request("session/prompt", JSONObject().put("sessionId", sid).put("prompt", prompt))
    }

    fun cancel() {
        val sid = currentSessionId
        if (sid.isEmpty()) return
        request("session/cancel", JSONObject().put("sessionId", sid))
    }

    fun respondPermission(requestId: Long, allow: Boolean) {
        val msg = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", requestId)
            .put(
                "result",
                JSONObject().put("outcome", JSONObject().put("outcome", if (allow) "selected" else "cancelled")),
            )
        runCatching { writer?.apply { write(msg.toString()); write("\n"); flush() } }
    }
}
