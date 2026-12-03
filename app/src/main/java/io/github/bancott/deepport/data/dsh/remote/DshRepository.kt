package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** DSH 侧边栏与对话数据。 */
object DshRepository {

    data class Session(
        val id: String,
        val title: String,
        val cwd: String,
        val running: Boolean,
        val updatedAt: Long,
        val turns: Int = 0,
        val tokens: Long = 0L,
        val contextWindow: Long = 0L,
        val model: String = "",
        val failed: Boolean = false,
    )
    data class Workspace(val path: String, val sessions: List<Session>)
    data class Message(val role: String, val text: String, val thinking: String)

    @Volatile
    private var connected = false
    private val connectLock = Mutex()
    @Volatile
    private var cache: List<Workspace>? = null
    @Volatile
    private var cacheAt = 0L

    fun invalidate() { cache = null; cacheAt = 0L }

    private suspend fun ensureConnected(context: Context) {
        connectLock.withLock {
        if (connected) return
        val auth = RemoteAuth(context)
        require(auth.accountToken.isNotBlank()) { "未设置账号 token，请先在设置里测试连接" }
        val identity = RemoteIdentity.loadOrCreate(context)
        if (auth.refreshToken.isBlank()) {
            auth.register(identity)
        } else {
            runCatching { auth.refresh() }.onFailure { auth.register(identity) }
        }
        val hosts = auth.hosts(identity)
        require(hosts.isNotEmpty()) { "没有在线 Host" }
        DshBridgeHost.init(context)
        DshBridgeHost.connect(identity, auth.accessToken, hosts.first()).getOrThrow()
        connected = true
        }
    }


    /** bridge 调用包装：遇到「连接已关闭」时重建连接并重试一次。 */
    private suspend fun bridgeCall(
        context: Context,
        name: String,
        args: JSONArray = JSONArray(),
    ): Result<String> {
        ensureConnected(context)
        val first = DshBridgeHost.call(name, args)
        val message = first.exceptionOrNull()?.message.orEmpty()
        if (first.isFailure && (message.contains("closed") || message.contains("not connected"))) {
            connected = false
            ensureConnected(context)
            return DshBridgeHost.call(name, args)
        }
        return first
    }

    suspend fun load(context: Context): Result<List<Workspace>> = withContext(Dispatchers.IO) {
        runCatching {
            cache?.let { if (System.currentTimeMillis() - cacheAt < 60_000) return@runCatching it }
            ensureConnected(context)
            val listJson = bridgeCall(context, "sessionList").getOrThrow()
            val items = runCatching { JSONArray(listJson) }.getOrNull() ?: return@runCatching emptyList()
            val sessions = ArrayList<Session>()
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                val id = o.optString("sessionId")
                if (id.isBlank()) continue
                val timeline = o.optJSONObject("projections")
                    ?.optJSONObject("values")
                    ?.optJSONObject("contextTimeline")
                val counts = timeline?.optJSONObject("counts")
                val total = timeline?.optJSONObject("current")?.optLong("total") ?: 0L
                val window = timeline?.optLong("contextWindow") ?: 0L
                val turns = counts?.optInt("turns") ?: 0
                val model = timeline?.optString("model").orEmpty()
                val failed = o.optBoolean("failed") ||
                    o.optString("status").equals("failed", ignoreCase = true) ||
                    o.optString("lastError").isNotBlank()
                sessions += Session(
                    id = id,
                    title = o.optString("title").ifBlank { id.take(24) },
                    cwd = o.optString("cwd").ifBlank { "未命名工作区" },
                    running = o.optBoolean("running"),
                    updatedAt = o.optLong("updatedAt"),
                    failed = failed,
                    turns = turns,
                    tokens = total,
                    contextWindow = window,
                    model = model,
                )
            }
            sessions
                .groupBy { it.cwd }
                .map { (path, list) -> Workspace(path, list.sortedByDescending { it.updatedAt }) }
                .sortedByDescending { w -> w.sessions.maxOfOrNull { it.updatedAt } ?: 0L }
                .also { cache = it; cacheAt = System.currentTimeMillis() }
        }
    }

    suspend fun messages(context: Context, sessionId: String): Result<List<Message>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(80)
            val json = bridgeCall(context, "sessionMessages", args).getOrThrow()
            val arr = JSONArray(json)
            val out = ArrayList<Message>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out += Message(
                    role = o.optString("role"),
                    text = o.optString("text"),
                    thinking = o.optString("thinking"),
                )
            }
            out
        }
    }

    suspend fun send(context: Context, sessionId: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(text)
            bridgeCall(context, "sessionPromptText", args).getOrThrow()
            Unit
        }
    }

    suspend fun createSession(context: Context, cwd: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "sessionCreate", JSONArray().put(cwd)).getOrThrow()
            JSONObject(json).optString("sessionId")
        }
    }

    suspend fun selectPermission(context: Context, sessionId: String, preset: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "selectPermission", JSONArray().put(sessionId).put(preset)).getOrThrow()
            Unit
        }
    }

    suspend fun models(context: Context, sessionId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "sessionModels", JSONArray().put(sessionId)).getOrThrow()
        }
    }

    suspend fun selectModel(context: Context, sessionId: String, provider: String, model: String, effort: String?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(provider).put(model)
            if (effort != null) args.put(effort)
            bridgeCall(context, "selectModel", args).getOrThrow()
            Unit
        }
    }

    suspend fun presets(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "agentPresets").getOrThrow()
        }
    }

    suspend fun selectPreset(context: Context, sessionId: String, preset: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "selectPreset", JSONArray().put(sessionId).put(preset)).getOrThrow()
            Unit
        }
    }

    suspend fun follow(context: Context, sessionId: String): Result<List<Message>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "sessionFollow", JSONArray().put(sessionId).put(80)).getOrThrow()
            val arr = JSONArray(json)
            val out = ArrayList<Message>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out += Message(
                    role = o.optString("role"),
                    text = o.optString("text"),
                    thinking = o.optString("thinking"),
                )
            }
            out
        }
    }

    suspend fun cancel(context: Context, sessionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "cancel", JSONArray().put(sessionId)).getOrThrow()
            Unit
        }
    }

    suspend fun setAgentTeam(context: Context, sessionId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("setAgentTeam", JSONArray().put(sessionId).put(enabled)).getOrThrow()
            Unit
        }
    }

    suspend fun detail(context: Context, sessionId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("sessionDetail", JSONArray().put(sessionId)).getOrThrow()
        }
    }

    suspend fun runCommand(context: Context, sessionId: String, line: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("runCommand", JSONArray().put(sessionId).put(line)).getOrThrow()
        }
    }

    suspend fun permissionCatalog(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("permissionCatalog").getOrThrow()
        }
    }

    data class WorkspaceRef(val id: String, val path: String, val title: String)

    suspend fun workspaces(context: Context): Result<List<WorkspaceRef>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "workspaces").getOrThrow()
            val root = JSONObject(json)
            val items = root.optJSONArray("items") ?: JSONArray()
            val out = ArrayList<WorkspaceRef>()
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                out += WorkspaceRef(
                    id = o.optString("workspaceId"),
                    path = o.optString("path"),
                    title = o.optString("title").ifBlank { o.optString("path") },
                )
            }
            out
        }
    }

    suspend fun createSessionIn(context: Context, workspaceId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "createSessionIn", JSONArray().put(workspaceId)).getOrThrow()
            JSONObject(json).optString("sessionId")
        }
    }

    suspend fun workspaceRaw(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "workspaceRaw").getOrThrow()
        }
    }

    suspend fun ensureWorkspace(context: Context, path: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "workspaceEnsure", JSONArray().put(path)).getOrThrow()
            val root = JSONObject(json)
            val value = root.optJSONObject("value") ?: root
            val workspace = value.optJSONObject("workspace") ?: value
            workspace.optString("workspaceId").ifBlank { workspace.optString("id") }
        }
    }

    suspend fun modelProviders(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "modelProviders").getOrThrow()
        }
    }

    suspend fun respondQuestion(context: Context, rpcId: String, sessionId: String, answerJson: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "respondQuestion", JSONArray().put(rpcId).put(sessionId).put(answerJson)).getOrThrow()
            Unit
        }
    }
}
